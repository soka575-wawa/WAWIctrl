package com.wiwi.wawictrl.android

import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/**
 * This class is instantiated by Shizuku as a shell-identity UserService.
 * It keeps /system/bin/hid alive and streams HID reports to its stdin.
 */
class HidUserService : IHidUserService.Stub() {
    @Volatile private var hidProcess: Process? = null
    @Volatile private var hidWriter: BufferedWriter? = null
    @Volatile private var lastOutput: String = ""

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
                InputStreamReader(process.inputStream, StandardCharsets.UTF_8).buffered().use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        lastOutput = line.take(300)
                        handleHidOutputLine(line, writer)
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
            writer.write(HidDeviceProtocol.sensorRegistrationCommand())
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
    override fun sendReport(report: ByteArray) {
        require(report.size == HidDeviceProtocol.REPORT_SIZE ||
            report.size == HidDeviceProtocol.MOUSE_REPORT_SIZE ||
            report.size == HidDeviceProtocol.SENSOR_REPORT_SIZE) {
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

    private fun handleHidOutputLine(line: String, writer: BufferedWriter) {
        try {
            val event = JSONObject(line)
            // HID Sensor Hub drivers send SET_REPORT when powering sensors or
            // changing their reporting interval. Acknowledge the sensor device.
            if (event.optInt("eventId") == 13 && event.optInt("deviceId") == 3) {
                synchronized(writer) {
                    writer.write("""{"id":3,"command":"send_set_report_reply","success":"true"}""")
                    writer.newLine()
                    writer.flush()
                }
            }
        } catch (_: Exception) {
            // Ordinary hid diagnostics are not JSON device events.
        }
    }

    @Synchronized
    override fun stopDevice() {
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
