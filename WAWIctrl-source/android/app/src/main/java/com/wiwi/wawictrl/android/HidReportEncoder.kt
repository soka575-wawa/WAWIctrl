package com.wiwi.wawictrl.android

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Encodes the Android-compatible gamepad report. */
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

    /** Combines motion on the selected stick while retaining every physical 3DS input. */
    internal fun encodeWithMotion(
        packet: ControllerPacket,
        motionX: Int,
        motionY: Int,
        targetStick: MotionTargetStick,
        tuning: ControllerTuningStore.Settings = ControllerTuningStore.current,
        motionDirections: Set<String> = emptySet()
    ): ByteArray {
        val physical = ControllerInputState.fromPacket(packet, VirtualControlsState.snapshot())
        val combined = when (targetStick) {
            MotionTargetStick.LEFT -> physical.copy(
                leftStickX = (physical.leftStickX + motionX).coerceIn(-156, 156),
                leftStickY = (physical.leftStickY + motionY).coerceIn(-156, 156)
            )
            MotionTargetStick.RIGHT -> physical.copy(
                rightStickX = (physical.rightStickX + motionX).coerceIn(-156, 156),
                rightStickY = (physical.rightStickY + motionY).coerceIn(-156, 156)
            )
        }.copy(hat = combineHat(physical.hat, motionDirections))
        return encodeState(combined, tuning)
    }

    /** Motion-only gamepad output for users who keep physical controls in Keyboard mode. */
    internal fun encodeMotionOnly(
        motionX: Int,
        motionY: Int,
        targetStick: MotionTargetStick,
        tuning: ControllerTuningStore.Settings = ControllerTuningStore.current,
        motionDirections: Set<String> = emptySet()
    ): ByteArray {
        val state = when (targetStick) {
            MotionTargetStick.LEFT -> ControllerInputState(leftStickX = motionX, leftStickY = motionY)
            MotionTargetStick.RIGHT -> ControllerInputState(rightStickX = motionX, rightStickY = motionY)
        }.copy(hat = combineHat(8, motionDirections))
        return encodeState(state, tuning)
    }

    private fun combineHat(physicalHat: Int, directions: Set<String>): Int {
        val physical = when (physicalHat) {
            0 -> 0 to -1
            1 -> 1 to -1
            2 -> 1 to 0
            3 -> 1 to 1
            4 -> 0 to 1
            5 -> -1 to 1
            6 -> -1 to 0
            7 -> -1 to -1
            else -> 0 to 0
        }
        val motionX = (if ("MOTION_RIGHT" in directions) 1 else 0) -
            (if ("MOTION_LEFT" in directions) 1 else 0)
        val motionY = (if ("MOTION_DOWN" in directions) 1 else 0) -
            (if ("MOTION_UP" in directions) 1 else 0)
        val x = (physical.first + motionX).coerceIn(-1, 1)
        val y = (physical.second + motionY).coerceIn(-1, 1)
        return when {
            x == 0 && y == -1 -> 0
            x == 1 && y == -1 -> 1
            x == 1 && y == 0 -> 2
            x == 1 && y == 1 -> 3
            x == 0 && y == 1 -> 4
            x == -1 && y == 1 -> 5
            x == -1 && y == 0 -> 6
            x == -1 && y == -1 -> 7
            else -> 8
        }
    }

    internal fun encodeState(
        input: ControllerInputState,
        tuning: ControllerTuningStore.Settings = ControllerTuningStore.current
    ): ByteArray {
        val buttons = input.buttonMask and BUTTON_MASK
        val hat = invertHat(input.hat, tuning.invertDpadX, tuning.invertDpadY)
        val report = ByteBuffer.allocate(HidDeviceProtocol.REPORT_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        report.put(1.toByte()) // Gamepad report ID.
        report.put(byteArrayOf(
            buttons.toByte(),
            (buttons ushr 8).toByte(),
            hat.toByte(),
            axis(input.leftStickX, invert = tuning.invertStickX, tuning.deadzonePercent, tuning.sensitivityPercent),
            axis(input.leftStickY, invert = !tuning.invertStickY, tuning.deadzonePercent, tuning.sensitivityPercent),
            axis(input.rightStickX, invert = tuning.invertStickX, tuning.rightDeadzonePercent, tuning.rightSensitivityPercent),
            axis(input.rightStickY, invert = !tuning.invertStickY, tuning.rightDeadzonePercent, tuning.rightSensitivityPercent),
            input.leftTrigger.coerceIn(0, 255).toByte(),
            input.rightTrigger.coerceIn(0, 255).toByte()
        ))
        return report.array()
    }

    fun neutral(): ByteArray = encodeState(ControllerInputState())

    private fun invertHat(hat: Int, invertX: Boolean, invertY: Boolean): Int {
        val (rawX, rawY) = when (hat) {
            0 -> 0 to -1
            1 -> 1 to -1
            2 -> 1 to 0
            3 -> 1 to 1
            4 -> 0 to 1
            5 -> -1 to 1
            6 -> -1 to 0
            7 -> -1 to -1
            else -> 0 to 0
        }
        val x = if (invertX) -rawX else rawX
        val y = if (invertY) -rawY else rawY
        return when {
            x == 0 && y == -1 -> 0
            x == 1 && y == -1 -> 1
            x == 1 && y == 0 -> 2
            x == 1 && y == 1 -> 3
            x == 0 && y == 1 -> 4
            x == -1 && y == 1 -> 5
            x == -1 && y == 0 -> 6
            x == -1 && y == -1 -> 7
            else -> 8
        }
    }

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

    // Existing controls, digital L2/R2, and the Guide/Home button in bit 12.
    private const val BUTTON_MASK = 0x1FFF
}
