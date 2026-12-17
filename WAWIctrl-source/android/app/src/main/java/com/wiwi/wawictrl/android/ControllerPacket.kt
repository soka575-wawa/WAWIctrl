package com.wiwi.wawictrl.android

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Decodes 3DCP v1 (20 bytes) and v2 (26 bytes). */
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
    val rightTriggerPressed: Boolean = false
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
            rightTriggerPressed == other.rightTriggerPressed

    /** Keyboard mode only consumes button and Circle Pad state; touch telemetry is irrelevant. */
    fun hasSameKeyboardInput(other: ControllerPacket): Boolean =
        buttons == other.buttons && circleX == other.circleX && circleY == other.circleY

    companion object {
        // SIZE remains an alias for v1 to preserve existing callers and tests.
        const val SIZE = 20
        const val SIZE_V1 = 20
        const val SIZE_V2 = 26

        private val MAGIC = byteArrayOf(
            '3'.code.toByte(), 'D'.code.toByte(),
            'C'.code.toByte(), 'P'.code.toByte()
        )

        private const val FLAG_TOUCH_ACTIVE = 1 shl 0
        private const val FLAG_L2_DIGITAL = 1 shl 1
        private const val FLAG_R2_DIGITAL = 1 shl 2
        private const val FLAG_L2_PRESSED = 1 shl 3
        private const val FLAG_R2_PRESSED = 1 shl 4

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

            if (version == 2) {
                rightStickX = input.short.toInt()
                rightStickY = input.short.toInt()
                leftTriggerValue = input.get().toInt() and 0xFF
                rightTriggerValue = input.get().toInt() and 0xFF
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
                rightTriggerPressed = version == 2 &&
                    (flags and FLAG_R2_PRESSED) != 0
            )
        }
    }
}
