package com.wiwi.wawictrl.android

import android.content.Context
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * This class is instantiated by Shizuku as a shell-identity UserService.
 * It keeps /system/bin/hid alive, streams HID reports and hosts optional sensor injection.
 */
class HidUserService : IHidUserService.Stub() {
    @Volatile private var serviceContext: Context? = null
    @Volatile private var hidProcess: Process? = null
    @Volatile private var hidWriter: BufferedWriter? = null
    @Volatile private var lastOutput: String = ""
    @Volatile private var motionUinputDevice: MotionUinputDevice? = null
    @Volatile private var globalMotionInjection: GlobalMotionSensorInjection? = null

    // Shizuku's UserService factory prefers this constructor and supplies a package Context
    // while the process itself keeps the shell UID. The shell process has no hidden-API block.
    constructor(context: Context) {
        serviceContext = context
    }

    // Retain a no-arg constructor for older Shizuku launchers; global injection stays unavailable.
    constructor()

    @Synchronized
    override fun startDevice(): String {
        val existing = hidProcess
        if (existing != null && existing.isAlive) {
            return "El proceso HID ya está iniciado."
        }

        val hidBinary = File("/system/bin/hid")
        if (!hidBinary.exists()) {
            throw IllegalStateException("No existe /system/bin/hid en esta ROM de Android.")
        }

        val process = ProcessBuilder(hidBinary.absolutePath, "-")
            .redirectErrorStream(true)
            .start()
        hidProcess = process
        lastOutput = ""

        val writer = BufferedWriter(OutputStreamWriter(process.outputStream, StandardCharsets.UTF_8))
        hidWriter = writer

        Thread({
            try {
                InputStreamReader(process.inputStream, StandardCharsets.UTF_8).use { reader ->
                    HidOutputStreamParser.consume(reader) { message ->
                        lastOutput = message.take(300)
                    }
                }
            } catch (_: Exception) {
            }
        }, "3DS-HID-Output").apply {
            isDaemon = true
            start()
        }

        synchronized(writer) {
            writer.write(HidDeviceProtocol.registrationCommand())
            writer.newLine()
            writer.write(HidDeviceProtocol.mouseRegistrationCommand())
            writer.newLine()
            writer.flush()
        }

        // This only confirms that /system/bin/hid accepted the command. The app
        // waits for InputManager.onInputDeviceAdded before sending any gamepad report.
        Thread.sleep(350)
        if (!process.isAlive) {
            hidWriter = null
            hidProcess = null
            throw IllegalStateException("hid terminó al registrar el mando: ${lastOutput.ifBlank { "sin diagnóstico" }}")
        }
        return "Registro enviado a Android; esperando que aparezca como mando."
    }

    @Synchronized
    override fun startMotionDevice(): String {
        val existing = motionUinputDevice
        if (existing != null) return existing.startDevice()
        val device = MotionUinputDevice(
            processFactory = {
                ProcessBuilder("/system/bin/uinput", "-").redirectErrorStream(true).start()
            },
            processIsAlive = { it.isAlive },
            processWaitFor = { process, timeout, unit -> process.waitFor(timeout, unit) },
            processDestroy = { it.destroyForcibly() }
        )
        motionUinputDevice = device
        return try {
            device.startDevice()
        } catch (error: Exception) {
            motionUinputDevice = null
            throw error
        }
    }

    @Synchronized
    override fun sendMotionSamples(
        sequence: Int, flags: Int, accelRawPerG: Int, gyroRawPerDpsX1000: Int,
        timestampsUs: LongArray, sensorTypes: IntArray, x: IntArray, y: IntArray, z: IntArray
    ) {
        val device = motionUinputDevice
            ?: throw IllegalStateException("El dispositivo de sensores uinput no está iniciado.")
        device.sendSamples(
            sequence, flags, accelRawPerG, gyroRawPerDpsX1000,
            timestampsUs, sensorTypes, x, y, z
        )
    }

    @Synchronized
    override fun stopMotionDevice() {
        val device = motionUinputDevice
        motionUinputDevice = null
        device?.stopDevice()
    }

    @Synchronized
    override fun startGlobalMotionInjection(): String {
        val existing = globalMotionInjection
        if (existing != null) return existing.start()
        val context = serviceContext
            ?: throw IllegalStateException(
                "El UserService se inició sin Contexto. Actualiza Shizuku y vuelve a conectar el mando."
            )
        val injector = GlobalMotionSensorInjection(context)
        return try {
            val result = injector.start()
            globalMotionInjection = injector
            result
        } catch (error: Exception) {
            try { injector.stop() } catch (_: Exception) {}
            globalMotionInjection = null
            throw error
        }
    }

    @Synchronized
    override fun sendGlobalMotionSamples(
        sequence: Int, flags: Int, accelRawPerG: Int, gyroRawPerDpsX1000: Int,
        timestampsUs: LongArray, sensorTypes: IntArray, x: IntArray, y: IntArray, z: IntArray
    ) {
        val injector = globalMotionInjection
            ?: throw IllegalStateException("La inyección global no está iniciada.")
        injector.sendSamples(
            flags, accelRawPerG, gyroRawPerDpsX1000,
            timestampsUs, sensorTypes, x, y, z
        )
    }

    @Synchronized
    override fun stopGlobalMotionInjection(): String {
        val injector = globalMotionInjection
        globalMotionInjection = null
        return injector?.stop() ?: "No había una inyección global activa."
    }

    @Synchronized
    override fun sendReport(report: ByteArray) {
        require(report.size == HidDeviceProtocol.REPORT_SIZE ||
            report.size == HidDeviceProtocol.MOUSE_REPORT_SIZE) {
            "Longitud de informe HID no reconocida: ${report.size} bytes."
        }
        val process = hidProcess
        val writer = hidWriter
        if (process == null || !process.isAlive || writer == null) {
            throw IllegalStateException("El dispositivo HID no está activo.")
        }
        synchronized(writer) {
            writer.write(HidDeviceProtocol.reportCommand(report))
            writer.newLine()
            writer.flush()
        }
    }

    @Synchronized
    override fun stopDevice() {
        try { stopGlobalMotionInjection() } catch (_: Exception) {}
        stopMotionDevice()
        val writer = hidWriter
        val process = hidProcess
        hidWriter = null
        hidProcess = null
        try {
            if (writer != null) synchronized(writer) { writer.close() } // EOF makes hid unregister the virtual device.
        } catch (_: Exception) {
        }
        try {
            if (process != null && !process.waitFor(1500, TimeUnit.MILLISECONDS)) {
                process.destroy()
                if (!process.waitFor(500, TimeUnit.MILLISECONDS)) process.destroyForcibly()
            }
        } catch (_: Exception) {
            try { process?.destroyForcibly() } catch (_: Exception) {}
        }
    }

    override fun destroy() {
        stopDevice()
        System.exit(0)
    }
}
