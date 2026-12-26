package com.wiwi.wawictrl.android

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Decodes 3DCP v1/v2/v4/v5 datagrams. */
data class ControllerPacket(
    val sequence: Int,
    val buttons: Long,
    val circleX: Int,
    val circleY: Int,
    val touching: Boolean,
    val touchX: Int,
    val touchY: Int,
    val protocolVersion: Int = 1,
    val rightStickX: Int = 0,
    val rightStickY: Int = 0,
    val leftTriggerValue: Int = 0,
    val rightTriggerValue: Int = 0,
    val leftTriggerDigitalMode: Boolean = false,
    val rightTriggerDigitalMode: Boolean = false,
    val leftTriggerPressed: Boolean = false,
    val rightTriggerPressed: Boolean = false,
    val physicalEnabled: Boolean = true,
    val touchscreenEnabled: Boolean = true,
    val new3dsInputsEnabled: Boolean = false,
    val new3dsCStickX: Int = 0,
    val new3dsCStickY: Int = 0,
    val new3dsZlPressed: Boolean = false,
    val new3dsZrPressed: Boolean = false,
    val touchpadContact: Boolean = false,
    val mouseDx: Int = 0,
    val mouseDy: Int = 0,
    val mouseLeftClick: Boolean = false,
    val mouseRightClick: Boolean = false,
    val mouseLeftHeld: Boolean = false,
    val mouseRightHeld: Boolean = false
) {
    fun hasSameControllerState(other: ControllerPacket): Boolean =
        buttons == other.buttons &&
            circleX == other.circleX && circleY == other.circleY &&
            touching == other.touching &&
            (!touching || (touchX == other.touchX && touchY == other.touchY)) &&
            protocolVersion == other.protocolVersion &&
            rightStickX == other.rightStickX && rightStickY == other.rightStickY &&
            leftTriggerValue == other.leftTriggerValue &&
            rightTriggerValue == other.rightTriggerValue &&
            leftTriggerDigitalMode == other.leftTriggerDigitalMode &&
            rightTriggerDigitalMode == other.rightTriggerDigitalMode &&
            leftTriggerPressed == other.leftTriggerPressed &&
            rightTriggerPressed == other.rightTriggerPressed &&
            physicalEnabled == other.physicalEnabled &&
            touchscreenEnabled == other.touchscreenEnabled &&
            new3dsInputsEnabled == other.new3dsInputsEnabled &&
            new3dsCStickX == other.new3dsCStickX &&
            new3dsCStickY == other.new3dsCStickY &&
            new3dsZlPressed == other.new3dsZlPressed &&
            new3dsZrPressed == other.new3dsZrPressed &&
            touchpadContact == other.touchpadContact &&
            mouseDx == other.mouseDx && mouseDy == other.mouseDy &&
            mouseLeftClick == other.mouseLeftClick &&
            mouseRightClick == other.mouseRightClick &&
            mouseLeftHeld == other.mouseLeftHeld &&
            mouseRightHeld == other.mouseRightHeld

    fun hasSameKeyboardInput(other: ControllerPacket): Boolean =
        buttons == other.buttons &&
            circleX == other.circleX && circleY == other.circleY &&
            leftTriggerValue == other.leftTriggerValue &&
            rightTriggerValue == other.rightTriggerValue &&
            leftTriggerDigitalMode == other.leftTriggerDigitalMode &&
            rightTriggerDigitalMode == other.rightTriggerDigitalMode &&
            leftTriggerPressed == other.leftTriggerPressed &&
            rightTriggerPressed == other.rightTriggerPressed &&
            new3dsInputsEnabled == other.new3dsInputsEnabled &&
            new3dsCStickX == other.new3dsCStickX &&
            new3dsCStickY == other.new3dsCStickY &&
            new3dsZlPressed == other.new3dsZlPressed &&
            new3dsZrPressed == other.new3dsZrPressed

    companion object {
        const val SIZE = 20
        const val SIZE_V1 = 20
        const val SIZE_V2 = 26
        const val SIZE_V4 = 32
        const val SIZE_V5 = 37

        private val MAGIC = byteArrayOf(
            '3'.code.toByte(), 'D'.code.toByte(),
            'C'.code.toByte(), 'P'.code.toByte()
        )
        private const val FLAG_TOUCH_ACTIVE = 1 shl 0
        private const val FLAG_L2_DIGITAL = 1 shl 1
        private const val FLAG_R2_DIGITAL = 1 shl 2
        private const val FLAG_L2_PRESSED = 1 shl 3
        private const val FLAG_R2_PRESSED = 1 shl 4
        private const val SOURCE_PHYSICAL_ENABLED = 1 shl 2
        private const val SOURCE_TOUCHSCREEN_ENABLED = 1 shl 3
        private const val SOURCE_NEW3DS_ENABLED = 1 shl 4
        private const val TOUCHPAD_CONTACT = 1 shl 0
        private const val TOUCHPAD_LEFT_CLICK = 1 shl 1
        private const val TOUCHPAD_RIGHT_CLICK = 1 shl 2
        private const val TOUCHPAD_LEFT_HELD = 1 shl 3
        private const val TOUCHPAD_RIGHT_HELD = 1 shl 4

        fun encodeAck(sequence: Int): ByteArray =
            ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
                .put(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'A'.code.toByte()))
                .put(1.toByte()).put(0.toByte()).putShort(sequence.toShort()).array()

        fun decode(data: ByteArray, length: Int): ControllerPacket? {
            if (length < 5 || length > data.size) return null
            val input = ByteBuffer.wrap(data, 0, length).order(ByteOrder.BIG_ENDIAN)
            for (expected in MAGIC) if (input.get() != expected) return null
            val version = input.get().toInt() and 0xFF
            val expectedLength = when (version) {
                1 -> SIZE_V1
                2 -> SIZE_V2
                3 -> return null
                4 -> SIZE_V4
                5 -> SIZE_V5
                else -> return null
            }
            if (length != expectedLength) return null

            val flags = input.get().toInt() and 0xFF
            val sequence = input.short.toInt() and 0xFFFF
            val buttons = input.int.toLong() and 0xFFFF_FFFFL
            val circleX = input.short.toInt()
            val circleY = input.short.toInt()
            val touchX = input.short.toInt() and 0xFFFF
            val touchY = input.short.toInt() and 0xFFFF
            var rightStickX = 0
            var rightStickY = 0
            var leftTriggerValue = 0
            var rightTriggerValue = 0
            if (version >= 2) {
                rightStickX = input.short.toInt()
                rightStickY = input.short.toInt()
                leftTriggerValue = input.get().toInt() and 0xFF
                rightTriggerValue = input.get().toInt() and 0xFF
            }

            var physicalEnabled = true
            var touchscreenEnabled = true
            var new3dsInputsEnabled = false
            var new3dsCStickX = 0
            var new3dsCStickY = 0
            var new3dsZlPressed = false
            var new3dsZrPressed = false
            var touchpadContact = false
            var mouseDx = 0
            var mouseDy = 0
            var mouseLeftClick = false
            var mouseRightClick = false
            var mouseLeftHeld = false
            var mouseRightHeld = false
            if (version == 4 || version == 5) {
                val sourceFlags = input.get().toInt() and 0xFF
                val touchpadFlags = input.get().toInt() and 0xFF
                physicalEnabled = (sourceFlags and SOURCE_PHYSICAL_ENABLED) != 0
                touchscreenEnabled = (sourceFlags and SOURCE_TOUCHSCREEN_ENABLED) != 0
                new3dsInputsEnabled = version >= 4 && (sourceFlags and SOURCE_NEW3DS_ENABLED) != 0
                touchpadContact = (touchpadFlags and TOUCHPAD_CONTACT) != 0
                mouseLeftClick = (touchpadFlags and TOUCHPAD_LEFT_CLICK) != 0
                mouseRightClick = (touchpadFlags and TOUCHPAD_RIGHT_CLICK) != 0
                if (version == 5) {
                    mouseLeftHeld = (touchpadFlags and TOUCHPAD_LEFT_HELD) != 0
                    mouseRightHeld = (touchpadFlags and TOUCHPAD_RIGHT_HELD) != 0
                }
                mouseDx = input.short.toInt()
                mouseDy = input.short.toInt()
                if (version == 5) {
                    new3dsCStickX = input.short.toInt()
                    new3dsCStickY = input.short.toInt()
                    val new3dsButtonFlags = input.get().toInt() and 0xFF
                    new3dsZlPressed = (new3dsButtonFlags and 1) != 0
                    new3dsZrPressed = (new3dsButtonFlags and 2) != 0
                }
            }
            return ControllerPacket(
                sequence = sequence,
                buttons = buttons,
                circleX = circleX,
                circleY = circleY,
                touching = (flags and FLAG_TOUCH_ACTIVE) != 0,
                touchX = touchX,
                touchY = touchY,
                protocolVersion = version,
                rightStickX = rightStickX,
                rightStickY = rightStickY,
                leftTriggerValue = leftTriggerValue,
                rightTriggerValue = rightTriggerValue,
                leftTriggerDigitalMode = version >= 2 && (flags and FLAG_L2_DIGITAL) != 0,
                rightTriggerDigitalMode = version >= 2 && (flags and FLAG_R2_DIGITAL) != 0,
                leftTriggerPressed = version >= 2 && (flags and FLAG_L2_PRESSED) != 0,
                rightTriggerPressed = version >= 2 && (flags and FLAG_R2_PRESSED) != 0,
                physicalEnabled = physicalEnabled,
                touchscreenEnabled = touchscreenEnabled,
                new3dsInputsEnabled = new3dsInputsEnabled,
                new3dsCStickX = new3dsCStickX,
                new3dsCStickY = new3dsCStickY,
                new3dsZlPressed = new3dsZlPressed,
                new3dsZrPressed = new3dsZrPressed,
                touchpadContact = touchpadContact,
                mouseDx = mouseDx,
                mouseDy = mouseDy,
                mouseLeftClick = mouseLeftClick,
                mouseRightClick = mouseRightClick,
                mouseLeftHeld = mouseLeftHeld,
                mouseRightHeld = mouseRightHeld
            )
        }
    }
}

/** Refreshes packet-driven UI immediately on input transitions and periodically for keepalives. */
internal class ControllerPacketUiRefreshGate(
    private val periodicRefreshMs: Long = 50L
) {
    private var lastPacket: ControllerPacket? = null
    private var lastRefreshAtMs: Long = Long.MIN_VALUE

    fun shouldRefresh(packet: ControllerPacket, nowMs: Long): Boolean {
        val stateChanged = lastPacket?.hasSameControllerState(packet) != true
        val periodicRefreshDue = lastRefreshAtMs == Long.MIN_VALUE ||
            nowMs - lastRefreshAtMs >= periodicRefreshMs
        if (!stateChanged && !periodicRefreshDue) return false

        lastPacket = packet
        lastRefreshAtMs = nowMs
        return true
    }

    fun reset() {
        lastPacket = null
        lastRefreshAtMs = Long.MIN_VALUE
    }
}
