package com.wiwi.wawictrl.android

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.math.sign

internal data class MotionControlFrame(
    val stickX: Int = 0,
    val stickY: Int = 0,
    val mouseDx: Int = 0,
    val mouseDy: Int = 0,
    val directions: Set<String> = emptySet()
)

/**
 * Converts calibrated 3DMS samples into ordinary controller, mouse and key directions.
 * GYROSCOPE mode is rate-based; TILT mode is gravity-referenced inclination, not compass yaw.
 */
internal class MotionControlEngine {
    private var gyroBiasX = 0f
    private var gyroBiasY = 0f
    private var gyroBiasZ = 0f
    private var gyroCalibrationRemaining = 0
    private var gyroCalibrationCount = 0
    private var gyroCalibrationX = 0f
    private var gyroCalibrationY = 0f
    private var gyroCalibrationZ = 0f
    private var gyroCalibrationCompletedPending = false
    private var tiltRecenterPending = false
    private var tiltRecenterCompletedPending = false

    private var rateX = 0f
    private var rateY = 0f
    private var tiltX = 0f
    private var tiltY = 0f
    private var tiltBaselineX: Float? = null
    private var tiltBaselineY: Float? = null
    private var previousTiltX: Float? = null
    private var previousTiltY: Float? = null
    private var lastGyroTimestampUs = 0L
    private var mouseRemainderX = 0f
    private var mouseRemainderY = 0f
    private val activeDirections = linkedSetOf<String>()

    @Synchronized
    fun process(packet: MotionPacket, settings: MotionControlSettings): MotionControlFrame {
        if (!settings.enabled) activeDirections.clear()

        var mouseFloatX = 0f
        var mouseFloatY = 0f
        val samples = packet.samples.sortedBy { it.timestampUs }

        for (sample in samples) {
            when (sample.sensorType) {
                MOTION_SENSOR_GYRO -> {
                    if (packet.gyroRawPerDpsX1000 <= 0) continue
                    val scale = 1000f / packet.gyroRawPerDpsX1000.toFloat()
                    val rawX = sample.x * scale
                    val rawY = sample.y * scale
                    val rawZ = sample.z * scale

                    if (gyroCalibrationRemaining > 0) {
                        gyroCalibrationX += rawX
                        gyroCalibrationY += rawY
                        gyroCalibrationZ += rawZ
                        gyroCalibrationCount++
                        gyroCalibrationRemaining--
                        if (gyroCalibrationRemaining == 0 && gyroCalibrationCount > 0) {
                            gyroBiasX = gyroCalibrationX / gyroCalibrationCount
                            gyroBiasY = gyroCalibrationY / gyroCalibrationCount
                            gyroBiasZ = gyroCalibrationZ / gyroCalibrationCount
                            gyroCalibrationCompletedPending = true
                        }
                        rateX = 0f
                        rateY = 0f
                        lastGyroTimestampUs = sample.timestampUs
                        continue
                    }

                    val corrected = floatArrayOf(
                        rawX - gyroBiasX,
                        rawY - gyroBiasY,
                        rawZ - gyroBiasZ
                    )
                    val x = corrected[settings.xAxis].let { if (settings.invertX) -it else it }
                    val y = corrected[settings.yAxis].let { if (settings.invertY) -it else it }
                    rateX = x
                    rateY = y

                    if (lastGyroTimestampUs > 0L && sample.timestampUs > lastGyroTimestampUs) {
                        val dt = (sample.timestampUs - lastGyroTimestampUs) / 1_000_000f
                        if (dt in 0.001f..0.05f) {
                            if (settings.outputMode == MotionOutputMode.GYROSCOPE) {
                                val mouseScale = 1f
                                mouseFloatX += x * dt * MOUSE_PIXELS_PER_DEGREE * mouseScale
                                mouseFloatY += y * dt * MOUSE_PIXELS_PER_DEGREE * mouseScale
                            }
                        }
                    }
                    lastGyroTimestampUs = sample.timestampUs
                }

                MOTION_SENSOR_ACCEL -> {
                    if (packet.accelRawPerG <= 0) continue
                    val g = packet.accelRawPerG.toFloat()
                    val ax = sample.x / g
                    val ay = sample.y / g
                    val az = sample.z / g
                    // Gravity gives absolute roll/pitch; yaw cannot be recovered without a compass.
                    val roll = Math.toDegrees(atan2(ay.toDouble(), az.toDouble())).toFloat()
                    val pitch = Math.toDegrees(
                        atan2((-ax).toDouble(), sqrt((ay * ay + az * az).toDouble()))
                    ).toFloat()
                    val tiltAxes = floatArrayOf(roll, pitch)
                    val measuredX = tiltAxes[settings.tiltXAxis.coerceIn(0, 1)]
                    val measuredY = tiltAxes[settings.tiltYAxis.coerceIn(0, 1)]
                    val xAngle = if (settings.invertX) -measuredX else measuredX
                    val yAngle = if (settings.invertY) -measuredY else measuredY
                    tiltX = xAngle
                    tiltY = yAngle
                    if (tiltBaselineX == null) tiltBaselineX = xAngle
                    if (tiltBaselineY == null) tiltBaselineY = yAngle
                    if (tiltRecenterPending) {
                        tiltBaselineX = xAngle
                        tiltBaselineY = yAngle
                        tiltRecenterPending = false
                        tiltRecenterCompletedPending = true
                    }

                    val oldX = previousTiltX
                    val oldY = previousTiltY
                    if (settings.outputMode == MotionOutputMode.TILT && oldX != null && oldY != null) {
                        val mouseScale = 1f
                        mouseFloatX += (xAngle - oldX) * MOUSE_PIXELS_PER_DEGREE * mouseScale
                        mouseFloatY += (yAngle - oldY) * MOUSE_PIXELS_PER_DEGREE * mouseScale
                    }
                    previousTiltX = xAngle
                    previousTiltY = yAngle
                }
            }
        }

        var normalizedX: Float
        var normalizedY: Float
        when (settings.outputMode) {
            MotionOutputMode.GYROSCOPE -> {
                normalizedX = applyDeadzone(rateX / GYRO_FULL_SCALE_DPS, settings)
                normalizedY = applyDeadzone(rateY / GYRO_FULL_SCALE_DPS, settings)
            }
            MotionOutputMode.TILT -> {
                val centeredX = tiltX - (tiltBaselineX ?: tiltX)
                val centeredY = tiltY - (tiltBaselineY ?: tiltY)
                normalizedX = applyDeadzone(centeredX / TILT_FULL_SCALE_DEGREES, settings)
                normalizedY = applyDeadzone(centeredY / TILT_FULL_SCALE_DEGREES, settings)
            }
        }

        // Apply suppression once so every output (stick, D-pad, mouse, touch and Key Mapper)
        // observes the same filtered motion frame.
        if (settings.disableX) {
            normalizedX = 0f
            mouseFloatX = 0f
            mouseRemainderX = 0f
        }
        if (settings.disableY) {
            normalizedY = 0f
            mouseFloatY = 0f
            mouseRemainderY = 0f
        }

        if (!settings.enabled) {
            activeDirections.clear()
            return MotionControlFrame()
        }
        updateDirections(normalizedX, normalizedY, settings.buttonThresholdPercent)
        val mouseX = takeWhole(mouseFloatX, true)
        val mouseY = takeWhole(mouseFloatY, false)
        return MotionControlFrame(
            stickX = (normalizedX * STICK_RANGE).roundToInt().coerceIn(-STICK_RANGE, STICK_RANGE),
            stickY = (normalizedY * STICK_RANGE).roundToInt().coerceIn(-STICK_RANGE, STICK_RANGE),
            mouseDx = mouseX,
            mouseDy = mouseY,
            directions = activeDirections.toSet()
        )
    }

    @Synchronized
    fun beginGyroCalibration(sampleCount: Int = 64) {
        gyroCalibrationRemaining = sampleCount.coerceIn(8, 256)
        gyroCalibrationCompletedPending = false
        gyroCalibrationCount = 0
        gyroCalibrationX = 0f
        gyroCalibrationY = 0f
        gyroCalibrationZ = 0f
        rateX = 0f
        rateY = 0f
    }

    /** Captures the current gravity-referenced inclination as the neutral position. */
    @Synchronized
    fun recenterTilt(): Boolean {
        val hasTiltSample = previousTiltX != null && previousTiltY != null
        if (hasTiltSample) {
            tiltBaselineX = tiltX
            tiltBaselineY = tiltY
            previousTiltX = tiltX
            previousTiltY = tiltY
            tiltRecenterPending = false
        } else {
            // A recenter pressed before the first sensor callback completes on the first valid sample.
            tiltBaselineX = null
            tiltBaselineY = null
            previousTiltX = null
            previousTiltY = null
            tiltRecenterPending = true
        }
        tiltRecenterCompletedPending = false
        mouseRemainderX = 0f
        mouseRemainderY = 0f
        return hasTiltSample
    }

    @Synchronized
    fun isGyroCalibrating(): Boolean = gyroCalibrationRemaining > 0

    @Synchronized
    fun consumeGyroCalibrationCompleted(): Boolean {
        val completed = gyroCalibrationCompletedPending
        gyroCalibrationCompletedPending = false
        return completed
    }

    @Synchronized
    fun consumeTiltRecenterCompleted(): Boolean {
        val completed = tiltRecenterCompletedPending
        tiltRecenterCompletedPending = false
        return completed
    }

    /** Clears only the gravity reference when tilt axes or inversion settings change. */
    @Synchronized
    fun resetTiltReference() {
        tiltX = 0f
        tiltY = 0f
        tiltBaselineX = null
        tiltBaselineY = null
        previousTiltX = null
        previousTiltY = null
        mouseRemainderX = 0f
        mouseRemainderY = 0f
    }

    /** Releases stale input state while preserving the user's gyro bias calibration. */
    @Synchronized
    fun clearOutputState() {
        rateX = 0f
        rateY = 0f
        tiltX = 0f
        tiltY = 0f
        tiltBaselineX = null
        tiltBaselineY = null
        previousTiltX = null
        previousTiltY = null
        lastGyroTimestampUs = 0L
        mouseRemainderX = 0f
        mouseRemainderY = 0f
        activeDirections.clear()
    }

    @Synchronized
    fun reset() {
        rateX = 0f
        rateY = 0f
        tiltX = 0f
        tiltY = 0f
        tiltBaselineX = null
        tiltBaselineY = null
        previousTiltX = null
        previousTiltY = null
        lastGyroTimestampUs = 0L
        mouseRemainderX = 0f
        mouseRemainderY = 0f
        activeDirections.clear()
        gyroCalibrationRemaining = 0
        gyroCalibrationCount = 0
        gyroBiasX = 0f
        gyroBiasY = 0f
        gyroBiasZ = 0f
    }

    private fun applyDeadzone(value: Float, settings: MotionControlSettings): Float {
        val scaled = (value * settings.sensitivityPercent / 100f).coerceIn(-1f, 1f)
        val deadzone = settings.deadzonePercent / 100f
        val magnitude = abs(scaled)
        if (magnitude <= deadzone) return 0f
        return sign(scaled) * ((magnitude - deadzone) / (1f - deadzone))
    }

    private fun updateDirections(x: Float, y: Float, thresholdPercent: Int) {
        val threshold = thresholdPercent.coerceIn(20, 90) / 100f
        val releaseThreshold = max(0f, threshold - 0.12f)
        updateDirection("MOTION_UP", y, threshold, releaseThreshold)
        updateDirection("MOTION_DOWN", -y, threshold, releaseThreshold)
        updateDirection("MOTION_RIGHT", x, threshold, releaseThreshold)
        updateDirection("MOTION_LEFT", -x, threshold, releaseThreshold)
    }

    private fun updateDirection(id: String, value: Float, press: Float, release: Float) {
        val shouldHold = if (id in activeDirections) value >= release else value >= press
        if (shouldHold) activeDirections += id else activeDirections -= id
    }

    private fun takeWhole(value: Float, xAxis: Boolean): Int {
        val exact = value + if (xAxis) mouseRemainderX else mouseRemainderY
        val whole = exact.toInt().coerceIn(-127, 127)
        val remainder = exact - whole
        if (xAxis) mouseRemainderX = remainder else mouseRemainderY = remainder
        return whole
    }

    companion object {
        private const val STICK_RANGE = 156
        private const val GYRO_FULL_SCALE_DPS = 180f
        private const val TILT_FULL_SCALE_DEGREES = 35f
        private const val MOUSE_PIXELS_PER_DEGREE = 2.5f
    }
}
