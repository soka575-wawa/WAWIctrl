package com.wiwi.wawictrl.android

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MotionPacketTest {
    private fun validPacket(): ByteArray = ByteBuffer.allocate(44)
        .order(ByteOrder.BIG_ENDIAN)
        .put(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'M'.code.toByte(), 'S'.code.toByte()))
        .put(1.toByte())
        .put(2.toByte())
        .putShort(0x1234.toShort())
        .putShort(0x000F.toShort())
        .putShort(512.toShort())
        .putShort(14375.toShort())
        .putLong(123456789L)
        .put(MOTION_SENSOR_ACCEL.toByte())
        .putShort(512.toShort()).putShort((-256).toShort()).putShort(1024.toShort())
        .putLong(123466690L)
        .put(MOTION_SENSOR_GYRO.toByte())
        .putShort(14375.toShort()).putShort((-7187).toShort()).putShort(0)
        .array()

    @Test
    fun decodesBatchedAccelerometerAndGyroscopeSamples() {
        val packet = requireNotNull(MotionPacket.decode(validPacket(), 44))
        assertEquals(0x1234, packet.sequence)
        assertEquals(0x000F, packet.flags)
        assertEquals(512, packet.accelRawPerG)
        assertEquals(14375, packet.gyroRawPerDpsX1000)
        assertEquals(2, packet.samples.size)
        assertEquals(MotionSample(123456789L, MOTION_SENSOR_ACCEL, 512, -256, 1024), packet.samples[0])
        assertEquals(MotionSample(123466690L, MOTION_SENSOR_GYRO, 14375, -7187, 0), packet.samples[1])
        assertEquals(true, packet.gyroCalibrated)
        assertEquals(true, packet.accelerometerCalibrated)
    }

    @Test
    fun rejectsAccelerometerSamplesUntilScaleCalibrationIsMarked() {
        val valid = validPacket()
        val uncalibrated = valid.copyOf().also {
            it[8] = 0
            it[9] = 7
        }
        assertNull(MotionPacket.decode(uncalibrated, uncalibrated.size))
    }

    @Test
    fun rejectsInvalidMagicVersionLengthFlagsAndSampleType() {
        val valid = validPacket()
        assertNull(MotionPacket.decode(valid.copyOf(valid.size - 1), valid.size - 1))
        assertNull(MotionPacket.decode(valid.copyOf().also { it[0] = 'X'.code.toByte() }, valid.size))
        assertNull(MotionPacket.decode(valid.copyOf().also { it[4] = 2 }, valid.size))
        assertNull(MotionPacket.decode(valid.copyOf().also { it[9] = 0x10.toByte() }, valid.size))
        assertNull(MotionPacket.decode(valid.copyOf().also { it[22] = 9 }, valid.size))
    }
}
