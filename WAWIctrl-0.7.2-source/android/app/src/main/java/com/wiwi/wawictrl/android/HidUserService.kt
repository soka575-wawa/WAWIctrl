package com.wiwi.wawictrl.android

import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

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

        Thread({
            try {
                InputStreamReader(process.inputStream, StandardCharsets.UTF_8).buffered().use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        lastOutput = line.take(300)
                    }
                }
            } catch (_: Exception) {
            }
        }, "3DS-HID-Output").apply {
            isDaemon = true
            start()
        }

        val writer = BufferedWriter(OutputStreamWriter(process.outputStream, StandardCharsets.UTF_8))
        hidWriter = writer

        val descriptor = listOf(
            0x05, 0x01,       // Usage Page (Generic Desktop)
            0x09, 0x05,       // Usage (Game Pad)
            0xA1, 0x01,       // Collection (Application)
            0x05, 0x09,       // Usage Page (Button)
            0x09, 0x01,       // Usage (Button 1: Android A)
            0x09, 0x02,       // Usage (Button 2: Android B)
            0x09, 0x04,       // Usage (Button 4: Android X)
            0x09, 0x05,       // Usage (Button 5: Android Y)
            0x09, 0x07,       // Usage (Button 7: Android L1)
            0x09, 0x08,       // Usage (Button 8: Android R1)
            0x09, 0x0B,       // Usage (Button 11: Select)
            0x09, 0x0C,       // Usage (Button 12: Start)
            0x15, 0x00,       // Logical Minimum (0)
            0x25, 0x01,       // Logical Maximum (1)
            0x75, 0x01,       // Report Size (1)
            0x95, 0x08,       // Report Count (8)
            0x81, 0x02,       // Input (Data, Variable, Absolute)
            0x05, 0x01,       // Usage Page (Generic Desktop)
            0x09, 0x39,       // Usage (Hat Switch)
            0x15, 0x00,       // Logical Minimum (0)
            0x25, 0x07,       // Logical Maximum (7)
            0x35, 0x00,       // Physical Minimum (0)
            0x46, 0x3B, 0x01, // Physical Maximum (315)
            0x65, 0x14,       // Unit (Degrees)
            0x75, 0x04,       // Report Size (4)
            0x95, 0x01,       // Report Count (1)
            0x81, 0x42,       // Input (Data, Variable, Absolute, Null State)
            0x75, 0x04,       // Report Size (4)
            0x95, 0x01,       // Report Count (1)
            0x81, 0x03,       // Input (Constant)
            0x09, 0x30,       // Usage (X)
            0x09, 0x31,       // Usage (Y)
            0x15, 0x81,       // Logical Minimum (-127)
            0x25, 0x7F,       // Logical Maximum (127)
            0x75, 0x08,       // Report Size (8)
            0x95, 0x02,       // Report Count (2)
            0x81, 0x02,       // Input (Data, Variable, Absolute)
            0xC0              // End Collection
        )

        val descriptorJson = descriptor.joinToString(",") { "0x${it.toString(16)}" }
        val register = """{"id":1,"command":"register","name":"WAWIctrl Gamepad","vid":0x18d1,"pid":0x3d01,"bus":"bluetooth","descriptor":[$descriptorJson]}"""
        writer.write(register)
        writer.newLine()
        writer.flush()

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
        require(report.size == 4) { "El informe HID debe medir 4 bytes." }
        val process = hidProcess
        val writer = hidWriter
        if (process == null || !process.isAlive || writer == null) {
            throw IllegalStateException("El dispositivo HID no está activo.")
        }
        val values = report.joinToString(",") { (it.toInt() and 0xFF).toString() }
        writer.write("{\"id\":1,\"command\":\"report\",\"report\":[${values}]}")
        writer.newLine()
        writer.flush()
    }

    @Synchronized
    override fun stopDevice() {
        val writer = hidWriter
        val process = hidProcess
        hidWriter = null
        hidProcess = null
        try {
            writer?.close() // EOF makes hid unregister the virtual device.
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
