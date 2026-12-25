package com.wiwi.wawictrl.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionUinputEncoderTest {
    @Test
    fun registrationSyncUsesTheMotionDeviceIdAndToken() {
        val command = MotionUinputEncoder.registrationSyncCommand("wawi-motion-test-1")
        assertTrue(command.contains("\"id\":3"))
        assertTrue(command.contains("\"command\":\"sync\""))
        assertTrue(command.contains("\"syncToken\":\"wawi-motion-test-1\""))
    }

    @Test
    fun syncAckDetectorHandlesJsonSplitAcrossStreamReads() {
        val detector = MotionUinputSyncAckDetector("wawi-motion-xyz")
        assertEquals(false, detector.append("""{"reason":"sync","id":3,"syncToken":"wawi-"""))
        assertEquals(true, detector.append("""motion-xyz"}"""))
    }

    @Test
    fun convertsAccelerometerToDualShockLinuxUnits() {
        assertEquals(8192, MotionUinputEncoder.accelerometerCount(1000, 1000))
        assertEquals(-8192, MotionUinputEncoder.accelerometerCount(-1000, 1000))
        assertEquals(16384, MotionUinputEncoder.accelerometerCount(3000, 1000))
    }

    @Test
    fun convertsGyroscopeToDualShockLinuxUnits() {
        assertEquals(256000, MotionUinputEncoder.gyroscopeCount(250, 1000))
        assertEquals(-256000, MotionUinputEncoder.gyroscopeCount(-250, 1000))
    }

    @Test
    fun waitsForBothSensorsAndEmitsTimestampedFrame() {
        val encoder = MotionUinputFrameEncoder()
        val notReady = MotionPacket(
            1, MOTION_FLAG_ACCEL_ENABLED or MOTION_FLAG_ACCEL_CALIBRATED,
            1000, 1000,
            listOf(MotionSample(1000, MOTION_SENSOR_ACCEL, 1000, 0, -1000))
        )
        assertNull(encoder.encode(notReady))

        val ready = MotionPacket(
            2, 15, 1000, 1000,
            listOf(
                MotionSample(0x1_0000_0005L, MOTION_SENSOR_ACCEL, 1000, 0, -1000),
                MotionSample(0x1_0000_0005L, MOTION_SENSOR_GYRO, 250, -250, 0)
            )
        )
        val command = encoder.encode(ready)
        assertNotNull(command)
        assertTrue(command!!.contains("\"id\":3"))
        assertTrue(command.contains("3,0,8192"))
        assertTrue(command.contains("3,3,256000"))
        assertTrue(command.contains("4,5,5"))
        assertTrue(command.contains("0,0,0"))
    }

    @Test
    fun clearsCachedSamplesWhenASensorIsDisabled() {
        val encoder = MotionUinputFrameEncoder()
        val ready = MotionPacket(
            1, 15, 1000, 1000,
            listOf(
                MotionSample(1000, MOTION_SENSOR_ACCEL, 1000, 0, 0),
                MotionSample(1000, MOTION_SENSOR_GYRO, 100, 0, 0)
            )
        )
        assertNotNull(encoder.encode(ready))
        val disabled = MotionPacket(
            2, MOTION_FLAG_ACCEL_ENABLED or MOTION_FLAG_ACCEL_CALIBRATED,
            1000, 1000,
            listOf(MotionSample(2000, MOTION_SENSOR_ACCEL, 1000, 0, 0))
        )
        assertNull(encoder.encode(disabled))
    }
}
