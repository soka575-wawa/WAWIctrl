package com.wiwi.wawictrl.android

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** Converts 3DS protocol input into a compact 4-byte HID gamepad report. */
object HidReportEncoder {
    fun encode(
        packet: ControllerPacket,
        tuning: ControllerTuningStore.Settings = ControllerTuningStore.current
    ): ByteArray {
        // HID usage order: A(1), B(2), X(4), Y(5), L1(7), R1(8),
        // Select(11), Start(12). The last two 3DS bits are swapped because
        // the wire protocol stores Start before Select.
        val rawButtons = packet.buttons
        var buttons = (rawButtons and 0x3FL).toInt()
        if (bit(rawButtons, 7)) buttons = buttons or (1 shl 6) // Select
        if (bit(rawButtons, 6)) buttons = buttons or (1 shl 7) // Start

        val up = bit(rawButtons, 8)
        val down = bit(rawButtons, 9)
        val left = bit(rawButtons, 10)
        val right = bit(rawButtons, 11)
        val hat = hatValue(up, down, left, right)
        val x = axis(packet.circleX, invert = false, tuning = tuning)
        // 3DS Circle Pad Y is positive upward; HID/Android joystick Y is positive downward.
        val y = axis(packet.circleY, invert = true, tuning = tuning)
        return byteArrayOf(buttons.toByte(), hat.toByte(), x, y)
    }

    fun neutral(): ByteArray = byteArrayOf(0, 8, 0, 0)

    private fun bit(value: Long, index: Int): Boolean = (value and (1L shl index)) != 0L

    /**
     * HID Hat Switch values increase clockwise from Up:
     * 0=Up, 1=Up-Right, 2=Right, 3=Down-Right,
     * 4=Down, 5=Down-Left, 6=Left, 7=Up-Left.
     * 8 is the null/centered state declared by the report descriptor.
     */
    private fun hatValue(upRaw: Boolean, downRaw: Boolean, leftRaw: Boolean, rightRaw: Boolean): Int {
        val up = upRaw && !downRaw
        val down = downRaw && !upRaw
        val left = leftRaw && !rightRaw
        val right = rightRaw && !leftRaw
        return when {
            up && right -> 1
            down && right -> 3
            down && left -> 5
            up && left -> 7
            up -> 0
            right -> 2
            down -> 4
            left -> 6
            else -> 8 // Out-of-range null state; logical directions are 0..7.
        }
    }

    private fun axis(value: Int, invert: Boolean, tuning: ControllerTuningStore.Settings): Byte {
        val normalized = value.coerceIn(-156, 156) / 156f
        val deadzone = tuning.deadzonePercent.coerceIn(0, 50) / 100f
        val magnitude = abs(normalized)
        val adjusted = if (magnitude <= deadzone) {
            0f
        } else {
            sign(normalized) * ((magnitude - deadzone) / (1f - deadzone))
        }
        val sensitivity = tuning.sensitivityPercent.coerceIn(50, 150) / 100f
        var scaled = (adjusted * sensitivity).coerceIn(-1f, 1f)
        if (invert) scaled = -scaled
        return (scaled * 127f).roundToInt().toByte()
    }
}
