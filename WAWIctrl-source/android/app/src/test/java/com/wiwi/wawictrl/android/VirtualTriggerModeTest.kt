package com.wiwi.wawictrl.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VirtualTriggerModeTest {
    @Before
    fun resetState() {
        VirtualControlsState.setLeftTriggerMode(VirtualTriggerMode.ANALOG)
        VirtualControlsState.setRightTriggerMode(VirtualTriggerMode.ANALOG)
        VirtualControlsState.reset()
    }

    @Test
    fun analogTriggerUsesAxisAndDoesNotSetDigitalButton() {
        val input = ControllerInputState(leftTrigger = 173, rightTrigger = 91)
        val report = HidReportEncoder.encodeState(input)

        assertEquals(HidDeviceProtocol.REPORT_SIZE, report.size)
        assertEquals(173, report[7].toInt() and 0xFF)
        assertEquals(91, report[8].toInt() and 0xFF)
        assertEquals(0, report[1].toInt() and 0x0C)
    }

    @Test
    fun digitalTriggerUsesL2R2ButtonBitsAndZeroesAnalogAxes() {
        val input = ControllerInputState(buttonMask = (1 shl 10) or (1 shl 11))
        val report = HidReportEncoder.encodeState(input)

        assertEquals(0, report[7].toInt() and 0xFF)
        assertEquals(0, report[8].toInt() and 0xFF)
        assertEquals(0x0C, report[1].toInt() and 0x0C)
    }

    @Test
    fun touchInputFollowsEachTriggersSelectedMode() {
        VirtualControlsState.setLeftTriggerMode(VirtualTriggerMode.ANALOG)
        VirtualControlsState.setLeftTriggerTouch(127)
        var state = VirtualControlsState.snapshot()
        assertEquals(127, state.leftTrigger)
        assertFalse(state.leftTriggerPressed)

        VirtualControlsState.setRightTriggerMode(VirtualTriggerMode.DIGITAL)
        VirtualControlsState.setRightTriggerTouch(255)
        state = VirtualControlsState.snapshot()
        assertEquals(0, state.rightTrigger)
        assertTrue(state.rightTriggerPressed)

        VirtualControlsState.setRightTriggerTouch(0)
        assertFalse(VirtualControlsState.snapshot().rightTriggerPressed)
    }

    @Test
    fun resetReleasesInputsButPreservesTriggerModes() {
        VirtualControlsState.setLeftTriggerMode(VirtualTriggerMode.DIGITAL)
        VirtualControlsState.setRightTriggerMode(VirtualTriggerMode.ANALOG)
        VirtualControlsState.setLeftTriggerTouch(255)
        VirtualControlsState.setRightTriggerTouch(200)
        VirtualControlsState.setRightStick(100, -100)

        VirtualControlsState.reset()
        val state = VirtualControlsState.snapshot()

        assertEquals(VirtualTriggerMode.DIGITAL, state.leftTriggerMode)
        assertEquals(VirtualTriggerMode.ANALOG, state.rightTriggerMode)
        assertFalse(state.leftTriggerPressed)
        assertEquals(0, state.leftTrigger)
        assertEquals(0, state.rightTrigger)
        assertEquals(0, state.rightStickX)
        assertEquals(0, state.rightStickY)
    }
}
