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

        val wrongVersion = validPacket().also { it[4] = 3 }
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


    @Test
    fun decodesV2VirtualControlsAndTriggerFlags() {
        val bytes = ByteBuffer.allocate(ControllerPacket.SIZE_V2)
            .order(ByteOrder.BIG_ENDIAN)
            .put(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte()))
            .put(2.toByte())
            // Touch active + L2 digital mode + L2 pressed.
            .put(0x0B.toByte())
            .putShort(0x1234.toShort())
            // A + L3 + R3.
            .putInt(0x00003001)
            .putShort((-156).toShort())
            .putShort(156.toShort())
            .putShort(4095.toShort())
            .putShort(319.toShort())
            .putShort((-120).toShort())
            .putShort(90.toShort())
            .put(255.toByte())
            .put(128.toByte())
            .array()

        val packet = requireNotNull(ControllerPacket.decode(bytes, bytes.size))

        assertEquals(2, packet.protocolVersion)
        assertEquals(0x1234, packet.sequence)
        assertEquals(0x3001L, packet.buttons)
        assertEquals(-120, packet.rightStickX)
        assertEquals(90, packet.rightStickY)
        assertEquals(255, packet.leftTriggerValue)
        assertEquals(128, packet.rightTriggerValue)
        assertEquals(true, packet.touching)
        assertEquals(true, packet.leftTriggerDigitalMode)
        assertEquals(true, packet.leftTriggerPressed)
        assertEquals(false, packet.rightTriggerDigitalMode)
        assertEquals(false, packet.rightTriggerPressed)
    }

    @Test
    fun decodesV4TouchpadAndNew3dsInputSourceFlag() {
        val bytes = ByteBuffer.allocate(ControllerPacket.SIZE_V4).order(ByteOrder.BIG_ENDIAN)
            .put(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte()))
            .put(4.toByte()).put(0x1F.toByte()).putShort(9.toShort()).putInt(0x3001)
            .putShort((-12).toShort()).putShort(34.toShort()).putShort(200.toShort()).putShort(100.toShort())
            .putShort((-56).toShort()).putShort(78.toShort()).put(123.toByte()).put(234.toByte())
            .put(0x1C.toByte()).put(0x07.toByte()).putShort((-11).toShort()).putShort(22.toShort()).array()
        val packet = requireNotNull(ControllerPacket.decode(bytes, bytes.size))
        assertEquals(4, packet.protocolVersion)
        assertEquals(true, packet.physicalEnabled)
        assertEquals(true, packet.touchscreenEnabled)
        assertEquals(true, packet.new3dsInputsEnabled)
        assertEquals(true, packet.touchpadContact)
        assertEquals(true, packet.mouseLeftClick)
        assertEquals(true, packet.mouseRightClick)
        assertEquals(false, packet.mouseLeftHeld)
        assertEquals(false, packet.mouseRightHeld)
        assertEquals(-11, packet.mouseDx)
        assertEquals(22, packet.mouseDy)
        assertEquals(-56, packet.rightStickX)
        assertEquals(78, packet.rightStickY)
    }

    @Test
    fun decodesV5RawNew3dsCStickAndZlZr() {
        val bytes = ByteBuffer.allocate(ControllerPacket.SIZE_V5).order(ByteOrder.BIG_ENDIAN)
            .put(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte()))
            .put(5.toByte()).put(0x1F.toByte()).putShort(10.toShort()).putInt(0)
            .putShort(0).putShort(0).putShort(0).putShort(0)
            .putShort((-31).toShort()).putShort(42.toShort()).put(0).put(0)
            .put(0x1C.toByte()).put(0x18.toByte()).putShort(0).putShort(0)
            .putShort((-31).toShort()).putShort(42.toShort()).put(3.toByte()).array()
        val packet = requireNotNull(ControllerPacket.decode(bytes, bytes.size))
        assertEquals(5, packet.protocolVersion)
        assertEquals(-31, packet.new3dsCStickX)
        assertEquals(42, packet.new3dsCStickY)
        assertEquals(-31, packet.rightStickX)
        assertEquals(42, packet.rightStickY)
        assertEquals(true, packet.new3dsZlPressed)
        assertEquals(true, packet.new3dsZrPressed)
        assertEquals(true, packet.mouseLeftHeld)
        assertEquals(true, packet.mouseRightHeld)
    }

    @Test
    fun inputUiRefreshGateNeverDropsShortButtonOrNew3dsTransitions() {
        val gate = ControllerPacketUiRefreshGate(periodicRefreshMs = 50L)
        val neutral = ControllerPacket(
            sequence = 1, buttons = 0, circleX = 0, circleY = 0,
            touching = false, touchX = 0, touchY = 0, protocolVersion = 5,
            new3dsInputsEnabled = true
        )
        assertEquals(true, gate.shouldRefresh(neutral, 100L))

        val pressed = neutral.copy(sequence = 2, new3dsZlPressed = true)
        assertEquals(true, gate.shouldRefresh(pressed, 105L))
        val released = neutral.copy(sequence = 3)
        assertEquals(true, gate.shouldRefresh(released, 112L))

        val cStickMoved = neutral.copy(
            sequence = 4, rightStickX = -31, rightStickY = 42,
            new3dsCStickX = -31, new3dsCStickY = 42
        )
        assertEquals(true, gate.shouldRefresh(cStickMoved, 118L))
        assertEquals(false, gate.shouldRefresh(cStickMoved.copy(sequence = 5), 130L))
        assertEquals(true, gate.shouldRefresh(cStickMoved.copy(sequence = 6), 170L))
    }

    @Test
    fun v4SourceFlagsCanDisableEachInputSource() {
        val bytes = validV4Packet().also { it[26] = 0 }
        val packet = requireNotNull(ControllerPacket.decode(bytes, bytes.size))
        assertEquals(false, packet.physicalEnabled)
        assertEquals(false, packet.touchscreenEnabled)
        assertEquals(false, packet.new3dsInputsEnabled)
    }

    @Test
    fun semanticControllerStateIgnoresSequenceButDetectsInputChanges() {
        val first = requireNotNull(ControllerPacket.decode(validV2Packet(), ControllerPacket.SIZE_V2))
        val keepalive = requireNotNull(ControllerPacket.decode(
            validV2Packet().also { it[7] = 1 }, ControllerPacket.SIZE_V2
        ))
        assertEquals(true, first.hasSameControllerState(keepalive))

        val moved = requireNotNull(ControllerPacket.decode(
            validV2Packet().also { it[13] = 1 }, ControllerPacket.SIZE_V2
        ))
        assertEquals(false, first.hasSameControllerState(moved))
    }

    @Test
    fun keyboardStateIgnoresTouchTelemetryAndSequence() {
        val firstBytes = validV2Packet().also { it[5] = 1; it[17] = 20; it[19] = 30 }
        val movedTouchBytes = validV2Packet().also {
            it[5] = 1
            it[17] = 90
            it[19] = 100
            it[7] = 1
        }
        val first = requireNotNull(ControllerPacket.decode(firstBytes, firstBytes.size))
        val movedTouch = requireNotNull(ControllerPacket.decode(movedTouchBytes, movedTouchBytes.size))
        assertEquals(true, first.hasSameKeyboardInput(movedTouch))
        assertEquals(false, first.hasSameControllerState(movedTouch))
    }

    @Test
    fun keyboardStateDetectsAnalogAndDigitalTriggerTransitions() {
        val neutral = requireNotNull(ControllerPacket.decode(validV2Packet(), ControllerPacket.SIZE_V2))
        val digital = neutral.copy(leftTriggerDigitalMode = true)
        val pressed = digital.copy(leftTriggerPressed = true)
        val analog = neutral.copy(rightTriggerValue = 160)
        assertEquals(false, neutral.hasSameKeyboardInput(digital))
        assertEquals(false, digital.hasSameKeyboardInput(pressed))
        assertEquals(false, neutral.hasSameKeyboardInput(analog))
        assertEquals(true, neutral.hasSameKeyboardInput(neutral.copy(sequence = 55)))
    }

    @Test
    fun rejectsMismatchedV1AndV2Lengths() {
        val oversizedV1 = validPacket().copyOf(ControllerPacket.SIZE_V2)
        assertNull(ControllerPacket.decode(oversizedV1, oversizedV1.size))

        val undersizedV2 = validV2Packet().copyOf(ControllerPacket.SIZE_V1)
        assertNull(ControllerPacket.decode(undersizedV2, undersizedV2.size))
    }

    private fun validPacket(): ByteArray = ByteBuffer.allocate(ControllerPacket.SIZE)
        .order(ByteOrder.BIG_ENDIAN)
        .put(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte()))
        .put(1.toByte()).put(0.toByte()).putShort(0).putInt(0).putShort(0).putShort(0).putShort(0).putShort(0)
        .array()

    private fun validV4Packet(): ByteArray = ByteBuffer.allocate(ControllerPacket.SIZE_V4)
        .order(ByteOrder.BIG_ENDIAN)
        .put(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte()))
        .put(4.toByte()).put(0.toByte()).putShort(0).putInt(0)
        .putShort(0).putShort(0).putShort(0).putShort(0)
        .putShort(0).putShort(0).put(0).put(0)
        .put(0x1C.toByte()).put(0.toByte()).putShort(0).putShort(0).array()

    private fun validV2Packet(): ByteArray = ByteBuffer.allocate(ControllerPacket.SIZE_V2)
        .order(ByteOrder.BIG_ENDIAN)
        .put(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte()))
        .put(2.toByte()).put(0.toByte()).putShort(0).putInt(0)
        .putShort(0).putShort(0).putShort(0).putShort(0)
        .putShort(0).putShort(0).put(0).put(0)
        .array()
}
