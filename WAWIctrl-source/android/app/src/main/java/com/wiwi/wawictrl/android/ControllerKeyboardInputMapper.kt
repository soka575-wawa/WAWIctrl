package com.wiwi.wawictrl.android

import kotlin.math.roundToInt

/** Converts all controller and 3DS stick-action signals into keyboard/Key Mapper controls. */
internal object ControllerKeyboardInputMapper {
    fun desiredControls(
        packet: ControllerPacket,
        tuning: ControllerTuningStore.Settings = ControllerTuningStore.current
    ): Set<String> {
        val controls = linkedSetOf<String>()
        fun pressed(bit: Int) = (packet.buttons and (1L shl bit)) != 0L

        if (pressed(0)) controls += "A"
        if (pressed(1)) controls += "B"
        if (pressed(2)) controls += "X"
        if (pressed(3)) controls += "Y"
        if (pressed(4)) controls += "L"
        if (pressed(5)) controls += "R"
        if (pressed(6)) controls += "START"
        if (pressed(7)) controls += "SELECT"
        if (pressed(12)) controls += "L3"
        if (pressed(13)) controls += "R3"
        if (pressed(18)) controls += "HOME"
        for (index in 0 until 4) {
            if (pressed(14 + index)) controls += "M${index + 1}"
        }

        val sensitivityThreshold = (78f * (100f / tuning.sensitivityPercent)).roundToInt()
        val deadzoneThreshold = (156f * tuning.deadzonePercent / 100f).roundToInt()
        val threshold = maxOf(sensitivityThreshold, deadzoneThreshold).coerceIn(25, 145)

        var dpadUp = pressed(8)
        var dpadDown = pressed(9)
        var dpadLeft = pressed(10)
        var dpadRight = pressed(11)
        if (tuning.invertDpadY) {
            val swap = dpadUp
            dpadUp = dpadDown
            dpadDown = swap
        }
        if (tuning.invertDpadX) {
            val swap = dpadLeft
            dpadLeft = dpadRight
            dpadRight = swap
        }

        val stickX = if (tuning.invertStickX) -packet.circleX else packet.circleX
        val stickY = if (tuning.invertStickY) -packet.circleY else packet.circleY
        val up = dpadUp || stickY >= threshold
        val down = dpadDown || stickY <= -threshold
        val left = dpadLeft || stickX <= -threshold
        val right = dpadRight || stickX >= threshold
        if (up && !down) controls += "UP"
        if (down && !up) controls += "DOWN"
        if (left && !right) controls += "LEFT"
        if (right && !left) controls += "RIGHT"

        if (packet.leftTriggerPressed || packet.leftTriggerValue >= 128) controls += "L2"
        if (packet.rightTriggerPressed || packet.rightTriggerValue >= 128) controls += "R2"

        if (packet.new3dsInputsEnabled && packet.protocolVersion >= 5) {
            if (packet.new3dsZlPressed) controls += "ZL"
            if (packet.new3dsZrPressed) controls += "ZR"
            val cStickX = if (tuning.invertStickX) -packet.new3dsCStickX else packet.new3dsCStickX
            val cStickY = if (tuning.invertStickY) -packet.new3dsCStickY else packet.new3dsCStickY
            if (cStickY >= threshold) controls += "CSTICK_UP"
            if (cStickY <= -threshold) controls += "CSTICK_DOWN"
            if (cStickX <= -threshold) controls += "CSTICK_LEFT"
            if (cStickX >= threshold) controls += "CSTICK_RIGHT"
        }
        return controls
    }
}
