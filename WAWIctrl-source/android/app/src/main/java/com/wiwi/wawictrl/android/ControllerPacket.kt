package com.wiwi.wawictrl.android

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Decodes 3DCP v1 (20 bytes), v2 (26 bytes) and v3 (44 bytes). */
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
    val gyroActive: Boolean = false,
    val accelActive: Boolean = false,
    val physicalEnabled: Boolean = true,
    val touchscreenEnabled: Boolean = true,
    val touchpadContact: Boolean = false,
    val mouseDx: Int = 0,
    val mouseDy: Int = 0,
    val mouseLeftClick: Boolean = false,
    val mouseRightClick: Boolean = false,
    val gyroX: Int = 0,
    val gyroY: Int = 0,
    val gyroZ: Int = 0,
    val accelX: Int = 0,
    val accelY: Int = 0,
    val accelZ: Int = 0
) {
    /** True when all fields that affect the received controller state are unchanged. */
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
            gyroActive == other.gyroActive && accelActive == other.accelActive &&
            physicalEnabled == other.physicalEnabled &&
            touchscreenEnabled == other.touchscreenEnabled &&
            touchpadContact == other.touchpadContact &&
            mouseDx == other.mouseDx && mouseDy == other.mouseDy &&
            mouseLeftClick == other.mouseLeftClick &&
            mouseRightClick == other.mouseRightClick &&
            gyroX == other.gyroX && gyroY == other.gyroY && gyroZ == other.gyroZ &&
            accelX == other.accelX && accelY == other.accelY && accelZ == other.accelZ

    /** Keyboard mode only consumes button and Circle Pad state; touch telemetry is irrelevant. */
    fun hasSameKeyboardInput(other: ControllerPacket): Boolean =
        buttons == other.buttons && circleX == other.circleX && circleY == other.circleY

    companion object {
        // SIZE remains an alias for v1 to preserve existing callers and tests.
        const val SIZE = 20
        const val SIZE_V1 = 20
        const val SIZE_V2 = 26
        const val SIZE_V3 = 44

        private val MAGIC = byteArrayOf(
            '3'.code.toByte(), 'D'.code.toByte(),
            'C'.code.toByte(), 'P'.code.toByte()
        )

        private const val FLAG_TOUCH_ACTIVE = 1 shl 0
        private const val FLAG_L2_DIGITAL = 1 shl 1
        private const val FLAG_R2_DIGITAL = 1 shl 2
        private const val FLAG_L2_PRESSED = 1 shl 3
        private const val FLAG_R2_PRESSED = 1 shl 4
        private const val SOURCE_GYRO_ACTIVE = 1 shl 0
        private const val SOURCE_ACCEL_ACTIVE = 1 shl 1
        private const val SOURCE_PHYSICAL_ENABLED = 1 shl 2
        private const val SOURCE_TOUCHSCREEN_ENABLED = 1 shl 3
        private const val TOUCHPAD_CONTACT = 1 shl 0
        private const val TOUCHPAD_LEFT_CLICK = 1 shl 1
        private const val TOUCHPAD_RIGHT_CLICK = 1 shl 2

        /** ACK 3DCA v1 remains unchanged for both input versions. */
        fun encodeAck(sequence: Int): ByteArray {
            return ByteBuffer.allocate(8)
                .order(ByteOrder.BIG_ENDIAN)
                .put(byteArrayOf(
                    '3'.code.toByte(), 'D'.code.toByte(),
                    'C'.code.toByte(), 'A'.code.toByte()
                ))
                .put(1.toByte())
                .put(0.toByte())
                .putShort(sequence.toShort())
                .array()
        }

        fun decode(data: ByteArray, length: Int): ControllerPacket? {
            if (length < 5 || length > data.size) return null

            val input = ByteBuffer.wrap(data, 0, length)
                .order(ByteOrder.BIG_ENDIAN)

            for (expected in MAGIC) {
                if (input.get() != expected) return null
            }

            val version = input.get().toInt() and 0xFF
            val expectedLength = when (version) {
                1 -> SIZE_V1
                2 -> SIZE_V2
                3 -> SIZE_V3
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

            var gyroActive = false
            var accelActive = false
            var physicalEnabled = true
            var touchscreenEnabled = true
            var touchpadContact = false
            var mouseDx = 0
            var mouseDy = 0
            var mouseLeftClick = false
            var mouseRightClick = false
            var gyroX = 0
            var gyroY = 0
            var gyroZ = 0
            var accelX = 0
            var accelY = 0
            var accelZ = 0

            if (version == 3) {
                val sourceFlags = input.get().toInt() and 0xFF
                val touchpadFlags = input.get().toInt() and 0xFF
                gyroActive = (sourceFlags and SOURCE_GYRO_ACTIVE) != 0
                accelActive = (sourceFlags and SOURCE_ACCEL_ACTIVE) != 0
                physicalEnabled = (sourceFlags and SOURCE_PHYSICAL_ENABLED) != 0
                touchscreenEnabled = (sourceFlags and SOURCE_TOUCHSCREEN_ENABLED) != 0
                touchpadContact = (touchpadFlags and TOUCHPAD_CONTACT) != 0
                mouseLeftClick = (touchpadFlags and TOUCHPAD_LEFT_CLICK) != 0
                mouseRightClick = (touchpadFlags and TOUCHPAD_RIGHT_CLICK) != 0
                mouseDx = input.short.toInt()
                mouseDy = input.short.toInt()
                gyroX = input.short.toInt()
                gyroY = input.short.toInt()
                gyroZ = input.short.toInt()
                accelX = input.short.toInt()
                accelY = input.short.toInt()
                accelZ = input.short.toInt()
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
                leftTriggerDigitalMode = version == 2 &&
                    (flags and FLAG_L2_DIGITAL) != 0,
                rightTriggerDigitalMode = version == 2 &&
                    (flags and FLAG_R2_DIGITAL) != 0,
                leftTriggerPressed = version == 2 &&
                    (flags and FLAG_L2_PRESSED) != 0,
                rightTriggerPressed = version >= 2 &&
                    (flags and FLAG_R2_PRESSED) != 0,
                gyroActive = gyroActive,
                accelActive = accelActive,
                physicalEnabled = physicalEnabled,
                touchscreenEnabled = touchscreenEnabled,
                touchpadContact = touchpadContact,
                mouseDx = mouseDx,
                mouseDy = mouseDy,
                mouseLeftClick = mouseLeftClick,
                mouseRightClick = mouseRightClick,
                gyroX = gyroX, gyroY = gyroY, gyroZ = gyroZ,
                accelX = accelX, accelY = accelY, accelZ = accelZ
            )
        }
    }
}
