package com.wiwi.wawictrl.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionControlEngineTest {
    @Test
    fun newMotionSettingsDefaultToGravityReferencedTilt() {
        assertEquals(MotionOutputMode.TILT, MotionControlSettings().outputMode)
    }

    @Test
    fun gyroCalibrationAveragesSamplesAndReportsCompletionOnce() {
        val engine = MotionControlEngine()
        val settings = MotionControlSettings(
            enabled = true,
            outputMode = MotionOutputMode.GYROSCOPE,
            xAxis = 0,
            yAxis = 1,
            sensitivityPercent = 100,
            deadzonePercent = 0
        )

        engine.beginGyroCalibration(8)
        assertTrue(engine.isGyroCalibrating())
        val calibrationSamples = (0 until 8).map { index ->
            MotionSample(
                timestampUs = 10_000L + index * 5_000L,
                sensorType = MOTION_SENSOR_GYRO,
                x = if (index < 4) 10 else 14,
                y = -5,
                z = 3
            )
        }
        val calibrationFrame = engine.process(packet(calibrationSamples), settings)

        assertEquals(0, calibrationFrame.stickX)
        assertEquals(0, calibrationFrame.stickY)
        assertFalse(engine.isGyroCalibrating())
        assertTrue(engine.consumeGyroCalibrationCompleted())
        assertFalse(engine.consumeGyroCalibrationCompleted())

        val moved = engine.process(
            packet(
                listOf(
                    MotionSample(
                        timestampUs = 50_000L,
                        sensorType = MOTION_SENSOR_GYRO,
                        x = 102,
                        y = -5,
                        z = 3
                    )
                )
            ),
            settings
        )
        assertEquals(78, moved.stickX)
        assertEquals(0, moved.stickY)
    }

    @Test
    fun tiltRecenterRequestedBeforeFirstSampleCompletesOnFirstValidSample() {
        val engine = MotionControlEngine()
        val settings = MotionControlSettings(
            enabled = true,
            outputMode = MotionOutputMode.TILT,
            deadzonePercent = 0
        )

        assertFalse(engine.recenterTilt())
        assertFalse(engine.consumeTiltRecenterCompleted())

        val frame = engine.process(
            packet(
                listOf(
                    MotionSample(
                        timestampUs = 20_000L,
                        sensorType = MOTION_SENSOR_ACCEL,
                        x = 0,
                        y = 707,
                        z = 707
                    )
                )
            ),
            settings
        )

        assertEquals(0, frame.stickX)
        assertEquals(0, frame.stickY)
        assertTrue(engine.consumeTiltRecenterCompleted())
        assertFalse(engine.consumeTiltRecenterCompleted())
    }

    @Test
    fun selectedGyroscopeAxesAndInversionsDriveStickAndDirectionOutputs() {
        val engine = MotionControlEngine()
        val settings = MotionControlSettings(
            enabled = true,
            outputMode = MotionOutputMode.GYROSCOPE,
            xAxis = 1,
            yAxis = 2,
            invertX = true,
            invertY = false,
            sensitivityPercent = 100,
            deadzonePercent = 0,
            buttonThresholdPercent = 55
        )

        val frame = engine.process(
            packet(
                listOf(
                    MotionSample(
                        timestampUs = 30_000L,
                        sensorType = MOTION_SENSOR_GYRO,
                        x = 10,
                        y = 170,
                        z = -160
                    )
                )
            ),
            settings
        )

        assertEquals(-147, frame.stickX)
        assertEquals(-139, frame.stickY)
        assertEquals(setOf("MOTION_LEFT", "MOTION_DOWN"), frame.directions)

        val report = HidReportEncoder.encodeMotionOnly(
            frame.stickX,
            frame.stickY,
            MotionTargetStick.RIGHT,
            tuning = ControllerTuningStore.Settings(
                deadzonePercent = 0,
                sensitivityPercent = 100,
                rightDeadzonePercent = 0,
                rightSensitivityPercent = 100
            ),
            motionDirections = frame.directions
        )
        assertEquals(5, report[3].toInt() and 0xFF) // Down + Left D-pad output.
    }


    @Test
    fun disablingHorizontalAxisSuppressesStickDpadAndRelativeMouse() {
        val engine = MotionControlEngine()
        val settings = MotionControlSettings(
            enabled = true,
            outputMode = MotionOutputMode.GYROSCOPE,
            xAxis = 0,
            yAxis = 1,
            disableX = true,
            sensitivityPercent = 100,
            deadzonePercent = 0,
            buttonThresholdPercent = 55
        )
        val frame = engine.process(
            packet(
                listOf(
                    MotionSample(10_000L, MOTION_SENSOR_GYRO, 150, 150, 0),
                    MotionSample(20_000L, MOTION_SENSOR_GYRO, 150, 150, 0)
                )
            ),
            settings
        )
        assertEquals(0, frame.stickX)
        assertEquals(0, frame.mouseDx)
        assertFalse("MOTION_RIGHT" in frame.directions)
        assertTrue("MOTION_UP" in frame.directions)
        assertTrue(frame.stickY > 0)
    }

    @Test
    fun disablingVerticalAxisSuppressesStickDpadAndRelativeMouse() {
        val engine = MotionControlEngine()
        val settings = MotionControlSettings(
            enabled = true,
            outputMode = MotionOutputMode.GYROSCOPE,
            xAxis = 0,
            yAxis = 1,
            disableY = true,
            sensitivityPercent = 100,
            deadzonePercent = 0,
            buttonThresholdPercent = 55
        )
        val frame = engine.process(
            packet(
                listOf(
                    MotionSample(10_000L, MOTION_SENSOR_GYRO, 150, 150, 0),
                    MotionSample(20_000L, MOTION_SENSOR_GYRO, 150, 150, 0)
                )
            ),
            settings
        )
        assertEquals(0, frame.stickY)
        assertEquals(0, frame.mouseDy)
        assertFalse("MOTION_UP" in frame.directions)
        assertTrue("MOTION_RIGHT" in frame.directions)
        assertTrue(frame.stickX > 0)
    }

    private fun packet(samples: List<MotionSample>) = MotionPacket(
        sequence = 1,
        flags = MOTION_FLAG_ACCEL_ENABLED or MOTION_FLAG_GYRO_ENABLED or
            MOTION_FLAG_ACCEL_CALIBRATED or MOTION_FLAG_GYRO_CALIBRATED,
        accelRawPerG = 1_000,
        gyroRawPerDpsX1000 = 1_000,
        samples = samples
    )
}
