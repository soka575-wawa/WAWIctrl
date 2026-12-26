package com.wiwi.wawictrl.android

import rikka.shizuku.Shizuku
import java.io.BufferedWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.lang.reflect.InvocationTargetException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Compatibility fallback for Shizuku builds whose UserService bootstrap fails.
 *
 * It starts only the fixed /system/bin/hid command through Shizuku's legacy
 * remote-process API. This avoids app_process/UserService Application creation
 * (the failing path on affected Transsion OS builds).
 *
 * Shizuku plans to remove newProcess from API 14, so this class is deliberately
 * isolated and must remain a fallback behind HidUserService.
 */
internal class ShizukuRemoteProcessHidController {
    @Volatile private var hidProcess: Process? = null
    @Volatile private var hidWriter: BufferedWriter? = null
    @Volatile private var keyboardRegistered = false
    private val lastOutput = AtomicReference("")
    @Volatile private var motionUinputDevice: MotionUinputDevice? = null

    @Synchronized
    fun startDevice(): String {
        val existing = hidProcess
        if (existing != null && isRemoteProcessAlive(existing)) {
            return "El proceso HID ya está iniciado."
        }

        val process = createRemoteProcess()
        hidProcess = process
        lastOutput.set("")

        val writer = BufferedWriter(OutputStreamWriter(process.outputStream, StandardCharsets.UTF_8))
        hidWriter = writer
        startOutputReader(process.inputStream, "3DS-HID-Remote-Stdout")
        startOutputReader(process.errorStream, "3DS-HID-Remote-Stderr")

        synchronized(writer) {
            writer.write(HidDeviceProtocol.registrationCommand())
            writer.newLine()
            writer.write(HidDeviceProtocol.mouseRegistrationCommand())
            writer.newLine()
            writer.flush()
        }

        Thread.sleep(350)
        if (!isRemoteProcessAlive(process)) {
            hidWriter = null
            hidProcess = null
            throw IllegalStateException(
                "hid terminó al registrar el mando: ${lastOutput.get().ifBlank { "sin diagnóstico" }}"
            )
        }
        return "Registro enviado a Android; esperando que aparezca como mando."
    }

    @Suppress("DEPRECATION")
    private fun createRemoteProcess(command: Array<String> = arrayOf("/system/bin/hid", "-")): Process {
        try {
            // newProcess is deprecated and may be non-public in newer API builds.
            // Reflection keeps the app compilable while limiting this legacy path
            // to the Shizuku API versions that still contain the method.
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val result = method.invoke(
                null,
                command,
                null,
                null
            )
            return result as? Process
                ?: throw IllegalStateException("Shizuku no devolvió un proceso remoto válido.")
        } catch (e: NoSuchMethodException) {
            throw IllegalStateException(
                "Esta API de Shizuku ya no incluye newProcess; actualiza WAWIctrl para otra vía compatible.",
                e
            )
        } catch (e: ReflectiveOperationException) {
            val cause = e.cause ?: e
            throw IllegalStateException(
                "Shizuku no pudo iniciar /system/bin/hid mediante el proceso remoto: ${cause.message}",
                cause
            )
        } catch (e: SecurityException) {
            throw IllegalStateException(
                "Shizuku bloqueó el acceso al proceso remoto: ${e.message}",
                e
            )
        }
    }

    private fun startOutputReader(stream: InputStream, threadName: String) {
        Thread({
            try {
                InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
                    HidOutputStreamParser.consume(reader) { message ->
                        if (message.isNotBlank()) {
                            lastOutput.set(message.take(300))
                        }
                    }
                }
            } catch (_: Exception) {
                // The process may close its streams normally during shutdown.
            }
        }, threadName).apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun sendReport(report: ByteArray) {
        val process = hidProcess
        val writer = hidWriter
        if (process == null || !isRemoteProcessAlive(process) || writer == null) {
            throw IllegalStateException("El dispositivo HID remoto no está activo.")
        }
        synchronized(writer) {
            writer.write(HidDeviceProtocol.reportCommand(report))
            writer.newLine()
            writer.flush()
        }
    }

    @Synchronized
    fun registerMotionKeyboard(): String {
        if (keyboardRegistered) return "El teclado HID de movimiento ya está registrado."
        val process = hidProcess
        val writer = hidWriter
        if (process == null || !isRemoteProcessAlive(process) || writer == null) {
            throw IllegalStateException("El mando HID remoto no está activo.")
        }
        synchronized(writer) {
            writer.write(HidDeviceProtocol.keyboardRegistrationCommand())
            writer.newLine()
            writer.flush()
        }
        Thread.sleep(180)
        if (!isRemoteProcessAlive(process)) {
            throw IllegalStateException("hid terminó al registrar el teclado: ${lastOutput.get().ifBlank { "sin diagnóstico" }}")
        }
        keyboardRegistered = true
        return "Registro del teclado HID solicitado a Android."
    }

    @Synchronized
    fun startMotionDevice(): String {
        val existing = motionUinputDevice
        if (existing != null) return existing.startDevice()
        val device = MotionUinputDevice(
            processFactory = { createRemoteProcess(arrayOf("/system/bin/uinput", "-")) },
            processIsAlive = { isRemoteProcessAlive(it) },
            processWaitFor = { process, timeout, unit -> waitForRemoteProcess(process, timeout, unit) },
            processDestroy = { it.destroy() }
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
    fun sendMotionSamples(
        sequence: Int, flags: Int, accelRawPerG: Int, gyroRawPerDpsX1000: Int,
        timestampsUs: LongArray, sensorTypes: IntArray, x: IntArray, y: IntArray, z: IntArray
    ) {
        val device = motionUinputDevice
            ?: throw IllegalStateException("El dispositivo de sensores uinput remoto no está iniciado.")
        device.sendSamples(
            sequence, flags, accelRawPerG, gyroRawPerDpsX1000,
            timestampsUs, sensorTypes, x, y, z
        )
    }

    @Synchronized
    fun stopMotionDevice() {
        val device = motionUinputDevice
        motionUinputDevice = null
        device?.stopDevice()
    }

    /**
     * Query ShizukuRemoteProcess through its explicit remote-binder methods.
     * The inherited Process helpers call exitValue(), which can propagate
     * "process hasn't exited" across Binder instead of returning local state.
     */
    private fun isRemoteProcessAlive(process: Process): Boolean {
        return invokeRemoteProcessMethod(
            process,
            "alive",
            emptyArray(),
            emptyArray()
        ) as? Boolean ?: throw IllegalStateException(
            "Shizuku no devolvió un estado válido para el proceso remoto."
        )
    }

    private fun waitForRemoteProcess(
        process: Process,
        timeout: Long,
        unit: TimeUnit
    ): Boolean {
        return invokeRemoteProcessMethod(
            process,
            "waitForTimeout",
            arrayOf(java.lang.Long.TYPE, TimeUnit::class.java),
            arrayOf(timeout, unit)
        ) as? Boolean ?: throw IllegalStateException(
            "Shizuku no devolvió un resultado válido al esperar el proceso remoto."
        )
    }

    private fun invokeRemoteProcessMethod(
        process: Process,
        methodName: String,
        parameterTypes: Array<Class<*>>,
        arguments: Array<Any>
    ): Any? {
        try {
            val method = process.javaClass.getMethod(methodName, *parameterTypes)
            return method.invoke(process, *arguments)
        } catch (e: InvocationTargetException) {
            val cause = e.targetException ?: e
            throw IllegalStateException(
                "Falló la operación $methodName del proceso remoto de Shizuku: ${cause.message ?: cause.javaClass.simpleName}",
                cause
            )
        } catch (e: ReflectiveOperationException) {
            throw IllegalStateException(
                "La implementación de Shizuku no ofrece la operación remota $methodName.",
                e
            )
        } catch (e: SecurityException) {
            throw IllegalStateException(
                "Android bloqueó el acceso a la operación remota $methodName.",
                e
            )
        }
    }

    @Synchronized
    fun stopDevice() {
        stopMotionDevice()
        val writer = hidWriter
        val process = hidProcess
        hidWriter = null
        hidProcess = null
        keyboardRegistered = false

        try {
            if (writer != null) synchronized(writer) { writer.close() } // EOF asks hid to unregister the virtual device.
        } catch (_: Exception) {
        }
        try {
            if (process != null && !waitForRemoteProcess(process, 1500, TimeUnit.MILLISECONDS)) {
                process.destroy()
                waitForRemoteProcess(process, 500, TimeUnit.MILLISECONDS)
            }
        } catch (_: Exception) {
            try {
                process?.destroy()
            } catch (_: Exception) {
            }
        }
    }
}
