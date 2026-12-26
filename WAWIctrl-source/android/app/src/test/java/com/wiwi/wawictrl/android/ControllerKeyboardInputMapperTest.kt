package com.wiwi.wawictrl.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerKeyboardInputMapperTest {
    private fun packet(
        buttons: Long = 0L,
        circleX: Int = 0,
        circleY: Int = 0,
        leftTriggerValue: Int = 0,
        rightTriggerValue: Int = 0,
        leftTriggerDigitalMode: Boolean = false,
        rightTriggerDigitalMode: Boolean = false,
        leftTriggerPressed: Boolean = false,
        rightTriggerPressed: Boolean = false,
        new3dsInputsEnabled: Boolean = false,
        new3dsCStickX: Int = 0,
        new3dsCStickY: Int = 0
    ) = ControllerPacket(
        sequence = 1, buttons = buttons, circleX = circleX, circleY = circleY,
        touching = false, touchX = 0, touchY = 0, protocolVersion = 5,
        leftTriggerValue = leftTriggerValue, rightTriggerValue = rightTriggerValue,
        leftTriggerDigitalMode = leftTriggerDigitalMode,
        rightTriggerDigitalMode = rightTriggerDigitalMode,
        leftTriggerPressed = leftTriggerPressed, rightTriggerPressed = rightTriggerPressed,
        new3dsInputsEnabled = new3dsInputsEnabled,
        new3dsCStickX = new3dsCStickX, new3dsCStickY = new3dsCStickY
    )

    @Test
    fun exposesAllStickActionButtonAndTriggerTargets() {
        val buttons = (1L shl 12) or (1L shl 13) or (1L shl 14) or
            (1L shl 15) or (1L shl 16) or (1L shl 17) or (1L shl 18)
        val controls = ControllerKeyboardInputMapper.desiredControls(
            packet(
                buttons = buttons,
                leftTriggerDigitalMode = true,
                leftTriggerPressed = true,
                rightTriggerValue = 200
            )
        )
        for (id in listOf("L3", "R3", "M1", "M2", "M3", "M4", "HOME", "L2", "R2")) {
            assertTrue("Missing $id", id in controls)
        }
    }

    @Test
    fun preservesTriggerOnlyChangesAsKeyboardInputs() {
        val neutral = packet(leftTriggerDigitalMode = true, leftTriggerPressed = false)
        val pressed = neutral.copy(sequence = 2, leftTriggerPressed = true)
        val analog = neutral.copy(sequence = 3, leftTriggerValue = 170)
        assertFalse(neutral.hasSameKeyboardInput(pressed))
        assertFalse(neutral.hasSameKeyboardInput(analog))
    }

    @Test
    fun inversionFlagsReverseStickAndDpadDirectionsIndependently() {
        val stickSource = packet(circleX = 120, circleY = 120)
        val normalStick = ControllerKeyboardInputMapper.desiredControls(stickSource)
        assertTrue("UP" in normalStick)
        assertTrue("RIGHT" in normalStick)

        val invertStick = ControllerKeyboardInputMapper.desiredControls(
            stickSource, ControllerTuningStore.Settings(invertStickX = true, invertStickY = true)
        )
        assertTrue("DOWN" in invertStick)
        assertTrue("LEFT" in invertStick)

        val dpadSource = packet(buttons = (1L shl 8) or (1L shl 11))
        val normalDpad = ControllerKeyboardInputMapper.desiredControls(dpadSource)
        assertTrue("UP" in normalDpad)
        assertTrue("RIGHT" in normalDpad)
        val invertDpad = ControllerKeyboardInputMapper.desiredControls(
            dpadSource, ControllerTuningStore.Settings(invertDpadX = true, invertDpadY = true)
        )
        assertTrue("DOWN" in invertDpad)
        assertTrue("LEFT" in invertDpad)
    }

    @Test
    fun new3dsCStickDirectionsFollowStickInversion() {
        val source = packet(new3dsInputsEnabled = true, new3dsCStickX = 140, new3dsCStickY = 140)
        val normal = ControllerKeyboardInputMapper.desiredControls(source)
        assertTrue("CSTICK_UP" in normal)
        assertTrue("CSTICK_RIGHT" in normal)
        val inverted = ControllerKeyboardInputMapper.desiredControls(
            source, ControllerTuningStore.Settings(invertStickX = true, invertStickY = true)
        )
        assertTrue("CSTICK_DOWN" in inverted)
        assertTrue("CSTICK_LEFT" in inverted)
    }
}
