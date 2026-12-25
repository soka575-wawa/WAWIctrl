package com.wiwi.wawictrl.android

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal const val MOTION_SENSOR_ACCEL = 1
internal const val MOTION_SENSOR_GYRO = 2
internal const val MOTION_FLAG_ACCEL_ENABLED = 1
internal const val MOTION_FLAG_GYRO_ENABLED = 2
internal const val MOTION_FLAG_GYRO_CALIBRATED = 4
internal const val MOTION_FLAG_ACCEL_CALIBRATED = 8

internal data class MotionSample(
    val timestampUs: Long,
    val sensorType: Int,
    val x: Int,
    val y: Int,
    val z: Int
)

internal data class MotionPacket(
    val sequence: Int,
    val flags: Int,
    val accelRawPerG: Int,
    val gyroRawPerDpsX1000: Int,
    val samples: List<MotionSample>
) {
    val gyroCalibrated: Boolean get() = flags and MOTION_FLAG_GYRO_CALIBRATED != 0
    val accelerometerCalibrated: Boolean get() = flags and MOTION_FLAG_ACCEL_CALIBRATED != 0

    companion object {
        const val HEADER_SIZE = 14
        const val SAMPLE_SIZE = 15
        const val MAX_SAMPLES = 12

        fun decode(data: ByteArray, length: Int): MotionPacket? {
            if (length < HEADER_SIZE || length > data.size) return null
            val input = ByteBuffer.wrap(data, 0, length).order(ByteOrder.BIG_ENDIAN)
            if (input.get() != '3'.code.toByte() ||
                input.get() != 'D'.code.toByte() ||
                input.get() != 'M'.code.toByte() ||
                input.get() != 'S'.code.toByte()
            ) return null

            val version = input.get().toInt() and 0xFF
            val count = input.get().toInt() and 0xFF
            val sequence = input.short.toInt() and 0xFFFF
            val flags = input.short.toInt() and 0xFFFF
            val accelScale = input.short.toInt() and 0xFFFF
            val gyroScale = input.short.toInt() and 0xFFFF

            if (version != 1 || count !in 1..MAX_SAMPLES) return null
            if (length != HEADER_SIZE + count * SAMPLE_SIZE) return null
            if (flags and 0xFFF0 != 0 || accelScale == 0 || gyroScale == 0) return null
            if ((flags and MOTION_FLAG_ACCEL_CALIBRATED) != 0 && (flags and MOTION_FLAG_ACCEL_ENABLED) == 0) return null
            if ((flags and MOTION_FLAG_GYRO_CALIBRATED) != 0 && (flags and MOTION_FLAG_GYRO_ENABLED) == 0) return null

            val samples = ArrayList<MotionSample>(count)
            repeat(count) {
                val timestamp = input.long
                val type = input.get().toInt() and 0xFF
                val x = input.short.toInt()
                val y = input.short.toInt()
                val z = input.short.toInt()
                when (type) {
                    MOTION_SENSOR_ACCEL -> if ((flags and MOTION_FLAG_ACCEL_ENABLED) == 0 || (flags and MOTION_FLAG_ACCEL_CALIBRATED) == 0) return null
                    MOTION_SENSOR_GYRO -> if ((flags and MOTION_FLAG_GYRO_ENABLED) == 0 || (flags and MOTION_FLAG_GYRO_CALIBRATED) == 0) return null
                    else -> return null
                }
                samples += MotionSample(timestamp, type, x, y, z)
            }
            return MotionPacket(sequence, flags, accelScale, gyroScale, samples)
        }
    }
}

/**
 * Public contract for Android apps that want to consume WAWIctrl motion samples.
 * This is an app-to-app stream; it does not register global Android SensorManager sensors.
 */
object MotionSensorContract {
    const val ACTION_MOTION_SAMPLE = "com.wiwi.wawictrl.android.ACTION_MOTION_SAMPLE"
    const val SENSOR_ACCELEROMETER = 1
    const val SENSOR_GYROSCOPE = 2
    const val FLAG_ACCELEROMETER_ENABLED = 1
    const val FLAG_GYROSCOPE_ENABLED = 2
    const val FLAG_GYROSCOPE_CALIBRATED = 4
    const val FLAG_ACCELEROMETER_CALIBRATED = 8
    const val EXTRA_SEQUENCE = "sequence"
    const val EXTRA_FLAGS = "flags"
    const val EXTRA_ACCEL_RAW_PER_G = "accel_raw_per_g"
    const val EXTRA_GYRO_RAW_PER_DPS_X1000 = "gyro_raw_per_dps_x1000"
    const val EXTRA_TIMESTAMPS_US = "timestamps_us"
    const val EXTRA_SENSOR_TYPES = "sensor_types"
    const val EXTRA_X = "x"
    const val EXTRA_Y = "y"
    const val EXTRA_Z = "z"
}

/** Broadcasts a validated, batched 3DMS payload to active companion applications. */
internal object MotionSensorBroadcaster {
    private var packetsSinceLog = 0L
    private var samplesSinceLog = 0L
    private var lastLogAtMs = 0L

    fun publish(context: Context, packet: MotionPacket) {
        MotionSensorInputBridge.publish(packet)
        ControllerDiagnostics.recordMotionPacket(packet)
        val count = packet.samples.size
        val timestamps = LongArray(count) { packet.samples[it].timestampUs }
        val types = IntArray(count) { packet.samples[it].sensorType }
        val x = IntArray(count) { packet.samples[it].x }
        val y = IntArray(count) { packet.samples[it].y }
        val z = IntArray(count) { packet.samples[it].z }

        val intent = Intent(MotionSensorContract.ACTION_MOTION_SAMPLE).apply {
            putExtra(MotionSensorContract.EXTRA_SEQUENCE, packet.sequence)
            putExtra(MotionSensorContract.EXTRA_FLAGS, packet.flags)
            putExtra(MotionSensorContract.EXTRA_ACCEL_RAW_PER_G, packet.accelRawPerG)
            putExtra(MotionSensorContract.EXTRA_GYRO_RAW_PER_DPS_X1000, packet.gyroRawPerDpsX1000)
            putExtra(MotionSensorContract.EXTRA_TIMESTAMPS_US, timestamps)
            putExtra(MotionSensorContract.EXTRA_SENSOR_TYPES, types)
            putExtra(MotionSensorContract.EXTRA_X, x)
            putExtra(MotionSensorContract.EXTRA_Y, y)
            putExtra(MotionSensorContract.EXTRA_Z, z)
        }
        try {
            context.sendBroadcast(intent)
            // sendBroadcast returning means Android accepted the call; it does not
            // prove that a third-party application had a matching receiver.
            ControllerDiagnostics.recordMotionBroadcast(success = true)
        } catch (error: Exception) {
            ControllerDiagnostics.recordMotionBroadcast(success = false)
            ControllerDiagnostics.recordEvent(
                "IMU app broadcast failed: ${error.javaClass.simpleName}: ${error.message}"
            )
        }

        synchronized(this) {
            packetsSinceLog++
            samplesSinceLog += count.toLong()
            val now = SystemClock.elapsedRealtime()
            if (lastLogAtMs == 0L) lastLogAtMs = now
            if (now - lastLogAtMs >= 5_000L) {
                ControllerDiagnostics.recordEvent(
                    "IMU stream: " + samplesSinceLog + " samples in " + packetsSinceLog +
                        " datagrams; accel calibrated=" + packet.accelerometerCalibrated +
                        "; gyro calibrated=" + packet.gyroCalibrated
                )
                packetsSinceLog = 0L
                samplesSinceLog = 0L
                lastLogAtMs = now
            }
        }
    }
}
