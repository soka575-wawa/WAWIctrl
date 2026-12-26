package com.wiwi.wawictrl.android

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.SystemClock
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI

/**
 * LAB-ONLY backend for forwarding WAWIctrl motion into the phone's existing global sensors.
 *
 * This does not create new sensors. It asks SensorService/HAL to enter DATA_INJECTION mode,
 * which replaces physical accelerometer/gyroscope samples while active. The backend is opt-in,
 * verifies the HAL's per-sensor injection flags before changing system state, and keeps a
 * short-lived shell watchdog that restores SensorService to NORMAL if the app/service disappears.
 */
internal class GlobalMotionSensorInjection(
    private val context: Context
) {
    companion object {
        private const val WHITELIST_MATCH_ALL_APP_PACKAGES = "."
        private const val WATCHDOG_TIMEOUT_SECONDS = 90L
        private const val GRAVITY_EARTH = 9.80665f
        private const val RAD_PER_DEG = (PI / 180.0).toFloat()
        private const val SENSOR_ACCURACY_HIGH = 3
    }

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = sensorManager.getSensorList(Sensor.TYPE_ACCELEROMETER).firstOrNull()
    private val gyroscope = sensorManager.getSensorList(Sensor.TYPE_GYROSCOPE).firstOrNull()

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
    private val sensorInjectionSupportMethod = Sensor::class.java.getMethod("isDataInjectionSupported")

    @Volatile private var active = false
    @Volatile private var ownsSensorServiceMode = false
    @Volatile private var watchdog: Process? = null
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
            "El UserService no recibió el Contexto del paquete WAWIctrl."
        }
        val accel = accelerometer
            ?: throw IllegalStateException("El SensorManager global no expone acelerómetro.")
        val gyro = gyroscope
            ?: throw IllegalStateException("El SensorManager global no expone giroscopio.")

        // Check the advertised HAL capability before changing SensorService mode.
        val accelSupported = sensorInjectionSupportMethod.invoke(accel) as Boolean
        val gyroSupported = sensorInjectionSupportMethod.invoke(gyro) as Boolean
        check(accelSupported && gyroSupported) {
            "El HAL no anuncia DATA_INJECTION para ambos sensores " +
                "(ACC=${accelSupported}, GYRO=${gyroSupported}). No se modificó el modo del sistema."
        }

        // Refuse to take over an unrelated diagnostics session.
        val before = runDumpsys()
        check(before.contains("Mode : NORMAL")) {
            "SensorService no está en modo NORMAL. No se modificó. " +
                before.lineSequence().firstOrNull { it.contains("Mode :") }.orEmpty()
        }

        // Only the WAWIctrl injection client is allowlisted; ordinary listener apps
        // continue using normal SensorManager connections while DATA_INJECTION is active.
        startWatchdog()
        try {
            val transition = runDumpsys("data_injection", packageName)
            check(transition.contains("Mode : DATA_INJECTION")) {
                "SensorService no confirmó DATA_INJECTION: " +
                    transition.lineSequence().firstOrNull { it.contains("Mode :") }.orEmpty()
            }

        startWatchdog()
        try {
            val transition = runDumpsys("data_injection", WHITELIST_MATCH_ALL_APP_PACKAGES)
            check(transition.contains("DATA_INJECTION")) {
                "SensorService rechazó DATA_INJECTION: " +
                    transition.takeLast(500).ifBlank { "sin salida de diagnóstico" }
            }

            val initialized = initInjectionMethod.invoke(sensorManager, true) as Boolean
            check(initialized) {
                "SystemSensorManager no pudo crear el canal de inyección. " +
                    "El modo se restauró a NORMAL."
            }

            active = true
            inputTimestampBaseUs = null
            androidTimestampBaseNs = 0L
            lastAccelTimestampNs = 0L
            lastGyroTimestampNs = 0L
            injectedSamples = 0
            failedSamples = 0

            return "DATA_INJECTION activo: ACC=${accel.name}; GYRO=${gyro.name}; " +
                "paquete=$packageName; allowlist='.'. Los sensores físicos quedan sustituidos temporalmente."
        } catch (error: Exception) {
            restoreSensorService()
            throw IllegalStateException(
                error.message ?: "No se pudo iniciar la inyección global; SensorService fue restaurado.",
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
        require(size in 1..MotionPacket.MAX_SAMPLES) { "Cantidad de muestras IMU no válida: $size." }
        require(sensorTypes.size == size && x.size == size && y.size == size && z.size == size) {
            "Los arrays de muestras IMU tienen longitudes diferentes."
        }
        require(accelRawPerG > 0 && gyroRawPerDpsX1000 > 0) { "Escalas IMU no válidas." }

        try {
            val ordered = (0 until size).sortedBy { timestampsUs[it] }
            for (index in ordered) {
                val timestampNs = toAndroidTimestamp(timestampsUs[index])
                val result = when (sensorTypes[index]) {
                    MOTION_SENSOR_ACCEL -> {
                        if ((flags and (MOTION_FLAG_ACCEL_ENABLED or MOTION_FLAG_ACCEL_CALIBRATED)) !=
                            (MOTION_FLAG_ACCEL_ENABLED or MOTION_FLAG_ACCEL_CALIBRATED)
                        ) continue
                        val sensor = accelerometer ?: continue
                        val values = floatArrayOf(
                            x[index].toFloat() * GRAVITY_EARTH / accelRawPerG,
                            y[index].toFloat() * GRAVITY_EARTH / accelRawPerG,
                            z[index].toFloat() * GRAVITY_EARTH / accelRawPerG
                        )
                        val sensorTimestamp = if (timestampNs <= lastAccelTimestampNs) {
                            lastAccelTimestampNs + 1
                        } else timestampNs
                        lastAccelTimestampNs = sensorTimestamp
                        injectSensorDataMethod.invoke(
                            sensorManager, sensor, values, SENSOR_ACCURACY_HIGH, sensorTimestamp
                        ) as Boolean
                    }
                    MOTION_SENSOR_GYRO -> {
                        if ((flags and (MOTION_FLAG_GYRO_ENABLED or MOTION_FLAG_GYRO_CALIBRATED)) !=
                            (MOTION_FLAG_GYRO_ENABLED or MOTION_FLAG_GYRO_CALIBRATED)
                        ) continue
                        val sensor = gyroscope ?: continue
                        val scale = 1000.0f * RAD_PER_DEG / gyroRawPerDpsX1000
                        val values = floatArrayOf(
                            x[index].toFloat() * scale,
                            y[index].toFloat() * scale,
                            z[index].toFloat() * scale
                        )
                        val sensorTimestamp = if (timestampNs <= lastGyroTimestampNs) {
                            lastGyroTimestampNs + 1
                        } else timestampNs
                        lastGyroTimestampNs = sensorTimestamp
                        injectSensorDataMethod.invoke(
                            sensorManager, sensor, values, SENSOR_ACCURACY_HIGH, sensorTimestamp
                        ) as Boolean
                    }
                    else -> false
                }
                if (result) {
                    injectedSamples++
                } else {
                    failedSamples++
                    throw IllegalStateException("SensorManager rechazó una muestra global (tipo ${sensorTypes[index]}).")
                }
            }
        } catch (error: Exception) {
            restoreSensorService()
            throw IllegalStateException(
                "Falló la inyección global; se restauró SensorService: " +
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
        val baseUs = inputTimestampBaseUs
        if (baseUs == null) {
            inputTimestampBaseUs = timestampUs
            androidTimestampBaseNs = SystemClock.elapsedRealtimeNanos()
            return androidTimestampBaseNs
        }
        val deltaUs = timestampUs - baseUs
        val deltaNs = if (deltaUs > Long.MAX_VALUE / 1_000L ||
            deltaUs < Long.MIN_VALUE / 1_000L
        ) 0L else deltaUs * 1_000L
        val candidate = androidTimestampBaseNs + deltaNs
        return candidate.coerceAtLeast(1L)
    }

    private fun startWatchdog() {
        watchdog?.let { previous ->
            try {
                previous.destroyForcibly()
                previous.waitFor(250, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }
        watchdog = ProcessBuilder(
            "/system/bin/sh",
            "-c",
            "sleep $WATCHDOG_TIMEOUT_SECONDS; /system/bin/dumpsys sensorservice enable >/dev/null 2>&1"
        ).start()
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
            throw IllegalStateException("dumpsys sensorservice excedió el tiempo límite.")
        }
        reader.join(500)
        check(process.exitValue() == 0) {
            "dumpsys sensorservice terminó con código ${process.exitValue()}: ${output.get().takeLast(400)}"
        }
        return output.get()
    }

    private fun restoreSensorService(): String {
        active = false
        var restored = false

        // A failed preflight must never reset a SensorService session that belongs to
        // another test/application. Only clean up a mode this instance can identify.
        if (!ownsSensorServiceMode) {
            if (watchdog == null) return "No se modificó SensorService."
            try {
                val current = runDumpsys()
                if (current.contains(NORMAL_MODE_MARKER)) {
                    val process = watchdog
                    watchdog = null
                    try { process?.destroyForcibly() } catch (_: Exception) {}
                    return "SensorService ya estaba en NORMAL; no se necesitó recuperación."
                }
                if (current.contains(INJECTION_MODE_MARKER) && current.contains(context.packageName)) {
                    ownsSensorServiceMode = true
                } else {
                    val process = watchdog
                    watchdog = null
                    try { process?.destroyForcibly() } catch (_: Exception) {}
                    return "No se restableció otro modo de SensorService porque no se confirmó que perteneciera a WAWIctrl."
                }
            } catch (_: Exception) {
                // We initiated a transition but cannot inspect the current mode. Keep the
                // watchdog armed as the only remaining recovery path.
                return "No se pudo inspeccionar SensorService; el watchdog de respaldo sigue activo."
            }
        }

        var detail = "SensorService no ha confirmado todavía el modo NORMAL."
        try {
            try {
                initInjectionMethod.invoke(sensorManager, false)
            } catch (_: Exception) {
                // The shell dumpsys command is the independent recovery path.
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
            if (restored) {
                ownsSensorServiceMode = false
                val process = watchdog
                watchdog = null
                try {
                    process?.destroyForcibly()
                    process?.waitFor(250, TimeUnit.MILLISECONDS)
                } catch (_: Exception) {
                }
            }
            // If NORMAL cannot be verified, keep the watchdog alive for its final recovery attempt.
        }
        return detail
    }
}
