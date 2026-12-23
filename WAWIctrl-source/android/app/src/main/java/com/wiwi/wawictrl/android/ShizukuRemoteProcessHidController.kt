package com.wiwi.wawictrl.android

import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.lang.reflect.InvocationTargetException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject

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
        if (existing != null && isRemoteProcessAlive(existing)) {
            return "El proceso HID ya está iniciado."
        }

        val process = createRemoteProcess()
        hidProcess = process
        lastOutput.set("")

        val writer = BufferedWriter(OutputStreamWriter(process.outputStream, StandardCharsets.UTF_8))
        hidWriter = writer
        startOutputReader(process.inputStream, "3DS-HID-Remote-Stdout", writer)
        startOutputReader(process.errorStream, "3DS-HID-Remote-Stderr")

        synchronized(writer) {
            writer.write(HidDeviceProtocol.registrationCommand())
            writer.newLine()
            writer.write(HidDeviceProtocol.mouseRegistrationCommand())
            writer.newLine()
            writer.write(HidDeviceProtocol.sensorRegistrationCommand())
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

    private fun startOutputReader(
        stream: InputStream,
        threadName: String,
        writer: BufferedWriter? = null
    ) {
        Thread({
            try {
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isNotBlank()) {
                            lastOutput.set(line.take(300))
                            if (writer != null) handleHidOutputLine(line, writer)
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

    private fun handleHidOutputLine(line: String, writer: BufferedWriter) {
        try {
            val event = JSONObject(line)
            if (event.optInt("eventId") == 13 && event.optInt("deviceId") == 3) {
                synchronized(writer) {
                    writer.write("""{"id":3,"command":"send_set_report_reply","success":"true"}""")
                    writer.newLine()
                    writer.flush()
                }
            }
        } catch (_: Exception) {
            // Ignore ordinary diagnostics; only UHID SET_REPORT events are JSON.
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
        val writer = hidWriter
        val process = hidProcess
        hidWriter = null
        hidProcess = null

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
