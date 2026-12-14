package com.wiwi.wawictrl.android

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyMapperTriggerTrackerTest {
    @Test
    fun validatesKeyMapperUuidFormat() {
        assertEquals(true, KeyMapperIntegrationStore.isValidUuid("a12b34cd-5678-90ef-ab12-34567890abcd"))
        assertEquals(false, KeyMapperIntegrationStore.isValidUuid("not-a-uuid"))
    }

    @Test
    fun acceptsTheKeyMapperIdReportedByTheUser() {
        assertEquals(
            true,
            KeyMapperIntegrationStore.isValidUuid("02001fd6-3450-43d3-b0e1-748edd378363")
        )
    }

    @Test
    fun firesOnlyOnReleasedToPressedTransition() {
        val tracker = KeyMapperTriggerTracker()
        assertEquals(setOf("A"), tracker.newlyPressed(setOf("A")))
        assertEquals(emptySet<String>(), tracker.newlyPressed(setOf("A")))
        assertEquals(emptySet<String>(), tracker.newlyPressed(emptySet()))
        assertEquals(setOf("A"), tracker.newlyPressed(setOf("A")))
    }

    @Test
    fun controlsCanPressIndependently() {
        val tracker = KeyMapperTriggerTracker()
        assertEquals(setOf("A", "B"), tracker.newlyPressed(setOf("A", "B")))
        assertEquals(setOf("X"), tracker.newlyPressed(setOf("B", "X")))
        assertEquals(emptySet<String>(), tracker.newlyPressed(setOf("B", "X")))
    }

    @Test
    fun resetAllowsHeldControlsToTriggerAgain() {
        val tracker = KeyMapperTriggerTracker()
        tracker.newlyPressed(setOf("START"))
        tracker.reset()
        assertEquals(setOf("START"), tracker.newlyPressed(setOf("START")))
    }
}
