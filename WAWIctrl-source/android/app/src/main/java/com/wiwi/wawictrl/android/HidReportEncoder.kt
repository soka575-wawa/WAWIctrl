package com.wiwi.wawictrl.android

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** Converts controller input into the 9-byte Android-compatible HID gamepad report. */
object HidReportEncoder {
    /** Backwards-compatible adapter for the existing 3DCP v1 packet source. */
    fun encode(
        packet: ControllerPacket,
        tuning: ControllerTuningStore.Settings = ControllerTuningStore.current
    ): ByteArray = encodeState(ControllerInputState.fromPacket(packet, VirtualControlsState.snapshot()), tuning)

    internal fun encodeExtended(
        packet: ControllerPacket,
        extended: ExtendedControllerControls,
        tuning: ControllerTuningStore.Settings = ControllerTuningStore.current
    ): ByteArray = encodeState(ControllerInputState.fromPacket(packet, extended), tuning)

    internal fun encodeState(
        input: ControllerInputState,
        tuning: ControllerTuningStore.Settings = ControllerTuningStore.current
    ): ByteArray {
        val buttons = input.buttonMask and BUTTON_MASK
        val hat = input.hat.takeIf { it in 0..8 } ?: 8
        return byteArrayOf(
            buttons.toByte(),
            (buttons ushr 8).toByte(),
            hat.toByte(),
            axis(input.leftStickX, invert = false, tuning.deadzonePercent, tuning.sensitivityPercent),
            axis(input.leftStickY, invert = true, tuning.deadzonePercent, tuning.sensitivityPercent),
            axis(input.rightStickX, invert = false, tuning.rightDeadzonePercent, tuning.rightSensitivityPercent),
            axis(input.rightStickY, invert = true, tuning.rightDeadzonePercent, tuning.rightSensitivityPercent),
            input.leftTrigger.coerceIn(0, 255).toByte(),
            input.rightTrigger.coerceIn(0, 255).toByte()
        )
    }

    fun neutral(): ByteArray = encodeState(ControllerInputState())

    private fun axis(value: Int, invert: Boolean, deadzonePercent: Int, sensitivityPercent: Int): Byte {
        val normalized = value.coerceIn(-156, 156) / 156f
        val deadzone = deadzonePercent.coerceIn(0, 50) / 100f
        val magnitude = abs(normalized)
        val adjusted = if (magnitude <= deadzone) {
            0f
        } else {
            sign(normalized) * ((magnitude - deadzone) / (1f - deadzone))
        }
        val sensitivity = sensitivityPercent.coerceIn(50, 150) / 100f
        var scaled = (adjusted * sensitivity).coerceIn(-1f, 1f)
        if (invert) scaled = -scaled
        return (scaled * 127f).roundToInt().toByte()
    }

    // Existing ten buttons plus the new digital L2/R2 bits (bits 10 and 11).
    private const val BUTTON_MASK = 0x0FFF
}
