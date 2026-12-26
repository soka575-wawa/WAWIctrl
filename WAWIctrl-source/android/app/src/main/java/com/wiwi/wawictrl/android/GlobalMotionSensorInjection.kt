package com.wiwi.wawictrl.android

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.SystemClock
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI

/**
 * LAB-ONLY path into the phone's existing global accelerometer and gyroscope.
 *
 * This does not register a new sensor. DATA_INJECTION temporarily replaces physical
 * readings from existing HAL sensors. It must remain explicitly opt-in and time-limited.
 */
internal class GlobalMotionSensorInjection(
    private val context: Context
) {
    companion object {
        private const val WATCHDOG_TIMEOUT_SECONDS = 90
        // AOSP SensorService uses String.contains() for the DATA_INJECTION allowlist.
        // A dot therefore matches normal application package names and lets games subscribe.
        private const val SENSOR_CLIENT_ALLOWLIST = "."
        private const val GRAVITY_EARTH = 9.80665f
        private const val RAD_PER_DEG = (PI / 180.0).toFloat()
        private const val SENSOR_ACCURACY_HIGH = 3
        private const val NORMAL_MODE_MARKER = "Mode : NORMAL"
        private const val INJECTION_MODE_MARKER = "Mode : DATA_INJECTION"
    }

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer =
        sensorManager.getSensorList(Sensor.TYPE_ACCELEROMETER).firstOrNull()
    private val gyroscope =
        sensorManager.getSensorList(Sensor.TYPE_GYROSCOPE).firstOrNull()

    // These @SystemApi methods are hidden from normal apps. The Shizuku UserService
    // uses a shell process but a Context belonging to the WAWIctrl package.
    private val initInjectionMethod = SensorManager::class.java.getMethod(
        "initDataInjection", Boolean::class.javaPrimitiveType
    )
    private val injectSensorDataMethod = SensorManager::class.java.getMethod(
        "injectSensorData",
        Sensor::class.java,
        FloatArray::class.java,
        Int::class.javaPrimitiveType,
        Long::class.javaPrimitiveType
    )
    private val sensorInjectionSupportMethod =
        Sensor::class.java.getMethod("isDataInjectionSupported")

    @Volatile private var active = false
    @Volatile private var ownsSensorServiceMode = false
    @Volatile private var watchdog: Process? = null
    @Volatile private var watchdogWriter: BufferedWriter? = null
    @Volatile private var inputTimestampBaseUs: Long? = null
    @Volatile private var androidTimestampBaseNs = 0L

    private var lastAccelTimestampNs = 0L
    private var lastGyroTimestampNs = 0L
    private var injectedSamples = 0L
    private var failedSamples = 0L

    @Synchronized
    fun start(): String {
        if (active) return status()

        val packageName = context.packageName
        check(packageName.isNotBlank() && packageName.contains('.')) {
            "Shizuku UserService no recibió el Contexto de WAWIctrl."
        }

        val accel = accelerometer
            ?: throw IllegalStateException("SensorManager global no expone acelerómetro.")
        val gyro = gyroscope
            ?: throw IllegalStateException("SensorManager global no expone giroscopio.")

        // Read the HAL capability bits before taking over SensorService.
        val accelSupported = sensorInjectionSupportMethod.invoke(accel) as Boolean
        val gyroSupported = sensorInjectionSupportMethod.invoke(gyro) as Boolean
        check(accelSupported && gyroSupported) {
            "El HAL no anuncia DATA_INJECTION para ambos sensores " +
                "(ACC=${accelSupported}, GYRO=${gyroSupported}). No se modificó SensorService."
        }

        val before = runDumpsys()
        check(before.contains(NORMAL_MODE_MARKER)) {
            "SensorService no está en modo NORMAL. No se modificó. " +
                before.lineSequence().firstOrNull { it.contains("Mode :") }.orEmpty()
        }

        // The watchdog reads one line from stdin with a 90-second timeout.
        // A manual stop writes a line to cancel it. If this UserService dies, stdin closes
        // and the shell watchdog independently restores SensorService to NORMAL.
        startWatchdog()

        try {
            // AOSP requires "data_injection <package>" (two command arguments).
            // The command itself has no useful output; verify by taking a fresh dump after it.
            runDumpsys("data_injection", SENSOR_CLIENT_ALLOWLIST)
            val after = runDumpsys()
            val expectedMode = "$INJECTION_MODE_MARKER : $SENSOR_CLIENT_ALLOWLIST"
            check(after.contains(expectedMode)) {
                "SensorService no confirmó DATA_INJECTION para WAWIctrl. " +
                    after.lineSequence().firstOrNull { it.contains("Mode :") }.orEmpty()
            }
            ownsSensorServiceMode = true

            val initialized = initInjectionMethod.invoke(sensorManager, true) as Boolean
            check(initialized) {
                "SensorManager rechazó initDataInjection; el HAL no permitió crear el canal."
            }

            active = true
            inputTimestampBaseUs = null
            androidTimestampBaseNs = 0L
            lastAccelTimestampNs = 0L
            lastGyroTimestampNs = 0L
            injectedSamples = 0L
            failedSamples = 0L

            return "DATA_INJECTION activo en $packageName: ACC=${accel.name}; GYRO=${gyro.name}. " +
                "Las lecturas físicas quedan sustituidas durante un máximo de 90 segundos."
        } catch (error: Exception) {
            val recovery = restoreSensorService()
            throw IllegalStateException(
                (error.message ?: "No se pudo activar DATA_INJECTION.") + " " + recovery,
                error
            )
        }
    }

    @Synchronized
    fun sendSamples(
        flags: Int,
        accelRawPerG: Int,
        gyroRawPerDpsX1000: Int,
        timestampsUs: LongArray,
        sensorTypes: IntArray,
        x: IntArray,
        y: IntArray,
        z: IntArray
    ) {
        check(active) { "La inyección global no está activa." }
        val size = timestampsUs.size
        require(size in 1..MotionPacket.MAX_SAMPLES) {
            "Cantidad de muestras IMU no válida: $size."
        }
        require(sensorTypes.size == size && x.size == size && y.size == size && z.size == size) {
            "Los arrays de muestras IMU tienen longitudes diferentes."
        }
        require(accelRawPerG > 0 && gyroRawPerDpsX1000 > 0) {
            "Escalas IMU no válidas."
        }

        try {
            val ordered = (0 until size).sortedBy { timestampsUs[it] }
            for (index in ordered) {
                val timestampNs = toAndroidTimestamp(timestampsUs[index])
                val injected = when (sensorTypes[index]) {
                    MOTION_SENSOR_ACCEL -> {
                        val required =
                            MOTION_FLAG_ACCEL_ENABLED or MOTION_FLAG_ACCEL_CALIBRATED
                        if ((flags and required) != required) continue
                        val sensor = accelerometer ?: continue
                        val values = floatArrayOf(
                            x[index].toFloat() * GRAVITY_EARTH / accelRawPerG,
                            y[index].toFloat() * GRAVITY_EARTH / accelRawPerG,
                            z[index].toFloat() * GRAVITY_EARTH / accelRawPerG
                        )
                        val nextTimestamp = maxOf(timestampNs, lastAccelTimestampNs + 1L)
                        lastAccelTimestampNs = nextTimestamp
                        injectSensorDataMethod.invoke(
                            sensorManager, sensor, values, SENSOR_ACCURACY_HIGH, nextTimestamp
                        ) as Boolean
                    }
                    MOTION_SENSOR_GYRO -> {
                        val required =
                            MOTION_FLAG_GYRO_ENABLED or MOTION_FLAG_GYRO_CALIBRATED
                        if ((flags and required) != required) continue
                        val sensor = gyroscope ?: continue
                        val scale = 1000.0f * RAD_PER_DEG / gyroRawPerDpsX1000
                        val values = floatArrayOf(
                            x[index].toFloat() * scale,
                            y[index].toFloat() * scale,
                            z[index].toFloat() * scale
                        )
                        val nextTimestamp = maxOf(timestampNs, lastGyroTimestampNs + 1L)
                        lastGyroTimestampNs = nextTimestamp
                        injectSensorDataMethod.invoke(
                            sensorManager, sensor, values, SENSOR_ACCURACY_HIGH, nextTimestamp
                        ) as Boolean
                    }
                    else -> false
                }

                if (injected) {
                    injectedSamples++
                } else {
                    failedSamples++
                    throw IllegalStateException(
                        "SensorManager rechazó una muestra global (tipo ${sensorTypes[index]})."
                    )
                }
            }
        } catch (error: Exception) {
            val recovery = restoreSensorService()
            throw IllegalStateException(
                "Falló la inyección global. $recovery " +
                    (error.cause?.message ?: error.message ?: error.javaClass.simpleName),
                error
            )
        }
    }

    @Synchronized
    fun stop(): String = restoreSensorService()

    @Synchronized
    fun status(): String =
        "active=$active samples=$injectedSamples failed=$failedSamples package=${context.packageName}"

    private fun toAndroidTimestamp(timestampUs: Long): Long {
        if (inputTimestampBaseUs == null) {
            inputTimestampBaseUs = timestampUs
            androidTimestampBaseNs = SystemClock.elapsedRealtimeNanos()
            return androidTimestampBaseNs
        }
        val deltaUs = timestampUs - (inputTimestampBaseUs ?: timestampUs)
        val deltaNs = if (deltaUs > Long.MAX_VALUE / 1_000L ||
            deltaUs < Long.MIN_VALUE / 1_000L
        ) 0L else deltaUs * 1_000L
        return (androidTimestampBaseNs + deltaNs).coerceAtLeast(1L)
    }

    private fun startWatchdog() {
        val script =
            "read -r -t $WATCHDOG_TIMEOUT_SECONDS _ || " +
                "/system/bin/dumpsys sensorservice enable >/dev/null 2>&1"
        val process = ProcessBuilder("/system/bin/sh", "-c", script)
            .redirectErrorStream(true)
            .start()
        watchdog = process
        watchdogWriter = BufferedWriter(
            OutputStreamWriter(process.outputStream, StandardCharsets.UTF_8)
        )
    }

    private fun runDumpsys(vararg args: String): String {
        val command = mutableListOf("/system/bin/dumpsys", "sensorservice")
        command.addAll(args)
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = AtomicReference("")
        val reader = Thread({
            try {
                process.inputStream.bufferedReader().use { output.set(it.readText()) }
            } catch (_: Exception) {
            }
        }, "WAWIctrl-SensorService-Dump").apply {
            isDaemon = true
            start()
        }

        if (!process.waitFor(5, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            reader.join(500)
            throw IllegalStateException("dumpsys sensorservice superó 5 segundos.")
        }
        reader.join(500)
        check(process.exitValue() == 0) {
            "dumpsys sensorservice terminó con código ${process.exitValue()}: " +
                output.get().takeLast(400)
        }
        return output.get()
    }

    private fun cancelWatchdog() {
        val writer = watchdogWriter
        val process = watchdog
        watchdogWriter = null
        watchdog = null
        try {
            if (writer != null) {
                writer.write("cancel")
                writer.newLine()
                writer.flush()
                writer.close()
            }
        } catch (_: Exception) {
        }
        try {
            if (process != null && !process.waitFor(1, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                process.waitFor(250, TimeUnit.MILLISECONDS)
            }
        } catch (_: Exception) {
            try { process?.destroyForcibly() } catch (_: Exception) {}
        }
    }

    private fun restoreSensorService(): String {
        active = false

        if (!ownsSensorServiceMode) {
            // A command that failed before changing the mode must not reset another test.
            val process = watchdog
            if (process == null) return "SensorService no fue modificado."
            return try {
                val current = runDumpsys()
                when {
                    current.contains(NORMAL_MODE_MARKER) -> {
                        cancelWatchdog()
                        "SensorService ya estaba en NORMAL."
                    }
                    current.contains("$INJECTION_MODE_MARKER : $SENSOR_CLIENT_ALLOWLIST") -> {
                        ownsSensorServiceMode = true
                        restoreOwnedSensorService()
                    }
                    else -> {
                        cancelWatchdog()
                        "No se restableció un modo de SensorService que no pertenece a WAWIctrl."
                    }
                }
            } catch (error: Exception) {
                "No se pudo verificar SensorService; el watchdog sigue armado: " +
                    (error.message ?: error.javaClass.simpleName)
            }
        }

        return restoreOwnedSensorService()
    }

    private fun restoreOwnedSensorService(): String {
        var restored = false
        val detail: String
        try {
            try {
                initInjectionMethod.invoke(sensorManager, false)
            } catch (_: Exception) {
                // The independent shell command below remains the recovery path.
            }
            val output = runDumpsys("enable")
            restored = output.contains(NORMAL_MODE_MARKER)
            detail = if (restored) {
                "SensorService confirmó NORMAL; sensores físicos restaurados."
            } else {
                "Se ejecutó enable, pero no se confirmó NORMAL: " +
                    output.lineSequence().firstOrNull { it.contains("Mode :") }.orEmpty()
            }
        } catch (error: Exception) {
            detail = "No se confirmó la restauración: " +
                (error.message ?: error.javaClass.simpleName)
        } finally {
            inputTimestampBaseUs = null
            androidTimestampBaseNs = 0L
            lastAccelTimestampNs = 0L
            lastGyroTimestampNs = 0L
        }

        if (restored) {
            ownsSensorServiceMode = false
            cancelWatchdog()
        }
        // When restoration is not verified, keep the watchdog active as final recovery.
        return detail
    }
}
