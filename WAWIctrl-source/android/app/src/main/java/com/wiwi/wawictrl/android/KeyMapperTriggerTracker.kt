package com.wiwi.wawictrl.android

/** Converts sampled button states into one event for each released-to-pressed transition. */
internal class KeyMapperTriggerTracker {
    private var previousPressed: Set<String> = emptySet()

    @Synchronized
    fun newlyPressed(currentPressed: Set<String>): Set<String> {
        val result = currentPressed - previousPressed
        previousPressed = currentPressed.toSet()
        return result
    }

    @Synchronized
    fun reset() {
        previousPressed = emptySet()
    }
}
