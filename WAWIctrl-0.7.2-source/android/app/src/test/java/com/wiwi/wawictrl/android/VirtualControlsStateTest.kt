package com.wiwi.wawictrl.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test

class VirtualControlsStateTest {
    @After
    fun resetState() {
        VirtualControlsState.reset()
    }

    @Test
    fun pressAndReleaseUpdatesButtonsAndTriggers() {
        VirtualControlsState.setLeftStickClick(true)
        VirtualControlsState.setRightStickClick(true)
        VirtualControlsState.setLeftTriggerTouch(255)
        VirtualControlsState.setRightTriggerTouch(128)

        val state = VirtualControlsState.snapshot()
        assertTrue(state.leftStickClick)
        assertTrue(state.rightStickClick)
        assertEquals(255, state.leftTrigger)
        assertEquals(128, state.rightTrigger)

        VirtualControlsState.setLeftStickClick(false)
        VirtualControlsState.setRightStickClick(false)
        VirtualControlsState.setLeftTriggerTouch(0)
        VirtualControlsState.setRightTriggerTouch(0)
        val released = VirtualControlsState.snapshot()
        assertFalse(released.leftStickClick)
        assertFalse(released.rightStickClick)
        assertEquals(0, released.leftTrigger)
        assertEquals(0, released.rightTrigger)
    }

    @Test
    fun stickAndTriggersAreClampedToSupportedRanges() {
        VirtualControlsState.setRightStick(999, -999)
        VirtualControlsState.setLeftTriggerTouch(300)
        VirtualControlsState.setRightTriggerTouch(-10)

        val state = VirtualControlsState.snapshot()
        assertEquals(156, state.rightStickX)
        assertEquals(-156, state.rightStickY)
        assertEquals(255, state.leftTrigger)
        assertEquals(0, state.rightTrigger)
    }

    @Test
    fun resetReleasesEveryAdditionalControl() {
        VirtualControlsState.setLeftStickClick(true)
        VirtualControlsState.setRightStickClick(true)
        VirtualControlsState.setRightStick(90, -90)
        VirtualControlsState.setLeftTriggerTouch(255)
        VirtualControlsState.setRightTriggerTouch(255)

        VirtualControlsState.reset()
        assertEquals(ExtendedControllerControls(), VirtualControlsState.snapshot())
    }
}
