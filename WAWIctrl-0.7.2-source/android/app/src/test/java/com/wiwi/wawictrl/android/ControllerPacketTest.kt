package com.wiwi.wawictrl.android

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ControllerPacketTest {
    @Test
    fun decodesUnsignedSequenceButtonsAndTouchCoordinates() {
        val bytes = ByteBuffer.allocate(ControllerPacket.SIZE)
            .order(ByteOrder.BIG_ENDIAN)
            .put(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte()))
            .put(1.toByte())
            .put(1.toByte())
            .putShort(0xFEDC.toShort())
            .putInt(0xF1234567.toInt())
            .putShort((-156).toShort())
            .putShort(156.toShort())
            .putShort(4095.toShort())
            .putShort(319.toShort())
            .array()

        val packet = ControllerPacket.decode(bytes, bytes.size)

        requireNotNull(packet)
        assertEquals(0xFEDC, packet.sequence)
        assertEquals(0xF1234567L, packet.buttons)
        assertEquals(-156, packet.circleX)
        assertEquals(156, packet.circleY)
        assertEquals(true, packet.touching)
        assertEquals(4095, packet.touchX)
        assertEquals(319, packet.touchY)
    }

    @Test
    fun rejectsWrongLengthMagicAndVersion() {
        assertNull(ControllerPacket.decode(ByteArray(ControllerPacket.SIZE - 1), ControllerPacket.SIZE - 1))

        val wrongMagic = validPacket().also { it[0] = 'X'.code.toByte() }
        assertNull(ControllerPacket.decode(wrongMagic, wrongMagic.size))

        val wrongVersion = validPacket().also { it[4] = 2 }
        assertNull(ControllerPacket.decode(wrongVersion, wrongVersion.size))
    }

    @Test
    fun encodesAckInBigEndianAndWrapsSequenceToSixteenBits() {
        assertArrayEquals(
            byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'A'.code.toByte(), 1, 0, 0x12, 0x34),
            ControllerPacket.encodeAck(0x1234)
        )
        assertArrayEquals(
            byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'A'.code.toByte(), 1, 0, 0, 1),
            ControllerPacket.encodeAck(0x10001)
        )
    }

    private fun validPacket(): ByteArray = ByteBuffer.allocate(ControllerPacket.SIZE)
        .order(ByteOrder.BIG_ENDIAN)
        .put(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte()))
        .put(1.toByte()).put(0.toByte()).putShort(0).putInt(0).putShort(0).putShort(0).putShort(0).putShort(0)
        .array()
}
