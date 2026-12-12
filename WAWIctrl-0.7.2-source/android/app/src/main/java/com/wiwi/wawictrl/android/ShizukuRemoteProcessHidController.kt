package com.wiwi.wawictrl.android

import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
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
    private val lastOutput = AtomicReference("")

    @Synchronized
    fun startDevice(): String {
        val existing = hidProcess
        if (existing != null && existing.isAlive) {
            return "El proceso HID ya está iniciado."
        }

        val process = createRemoteProcess()
        hidProcess = process
        lastOutput.set("")

        startOutputReader(process.inputStream, "3DS-HID-Remote-Stdout")
        startOutputReader(process.errorStream, "3DS-HID-Remote-Stderr")

        val writer = BufferedWriter(OutputStreamWriter(process.outputStream, StandardCharsets.UTF_8))
        hidWriter = writer
        writer.write(HidDeviceProtocol.registrationCommand())
        writer.newLine()
        writer.flush()

        Thread.sleep(350)
        if (!process.isAlive) {
            hidWriter = null
            hidProcess = null
            throw IllegalStateException(
                "hid terminó al registrar el mando: ${lastOutput.get().ifBlank { "sin diagnóstico" }}"
            )
        }
        return "Registro enviado a Android; esperando que aparezca como mando."
    }

    @Suppress("DEPRECATION")
    private fun createRemoteProcess(): Process {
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
                arrayOf("/system/bin/hid", "-"),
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
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isNotBlank()) lastOutput.set(line.take(300))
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
        if (process == null || !process.isAlive || writer == null) {
            throw IllegalStateException("El dispositivo HID remoto no está activo.")
        }
        writer.write(HidDeviceProtocol.reportCommand(report))
        writer.newLine()
        writer.flush()
    }

    @Synchronized
    fun stopDevice() {
        val writer = hidWriter
        val process = hidProcess
        hidWriter = null
        hidProcess = null

        try {
            writer?.close() // EOF asks hid to unregister the virtual device.
        } catch (_: Exception) {
        }
        try {
            if (process != null && !process.waitFor(1500, TimeUnit.MILLISECONDS)) {
                process.destroy()
                if (!process.waitFor(500, TimeUnit.MILLISECONDS)) process.destroyForcibly()
            }
        } catch (_: Exception) {
            try {
                process?.destroyForcibly()
            } catch (_: Exception) {
            }
        }
    }
}
