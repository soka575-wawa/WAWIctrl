package com.wiwi.wawictrl.android

import android.content.Context

/** Three local slots for saving/loading per-game mappings and Circle Pad tuning. */
object ControllerProfileStore {
    private const val PREFS = "controller_profiles"
    const val SLOT_COUNT = 3

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun hasProfile(context: Context, slot: Int): Boolean {
        require(slot in 1..SLOT_COUNT)
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("slot_${slot}_saved", false)
    }

    fun save(context: Context, slot: Int) {
        require(slot in 1..SLOT_COUNT)
        val profiles = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = profiles.edit()
        KeyboardMappingStore.entries.forEach { entry ->
            editor.putInt("slot_${slot}_${entry.id}", KeyboardMappingStore.get(context, entry.id))
        }
        editor.putInt("slot_${slot}_deadzone", ControllerTuningStore.current.deadzonePercent)
        editor.putInt("slot_${slot}_sensitivity", ControllerTuningStore.current.sensitivityPercent)
        editor.putBoolean("slot_${slot}_saved", true)
        editor.apply()
    }

    fun load(context: Context, slot: Int): Boolean {
        require(slot in 1..SLOT_COUNT)
        val profiles = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!profiles.getBoolean("slot_${slot}_saved", false)) return false

        KeyboardMappingStore.entries.forEach { entry ->
            val keyCode = profiles.getInt("slot_${slot}_${entry.id}", entry.defaultKeyCode)
            KeyboardMappingStore.set(context, entry.id, keyCode)
        }
        ControllerTuningStore.save(
            context,
            ControllerTuningStore.Settings(
                deadzonePercent = profiles.getInt("slot_${slot}_deadzone", 8),
                sensitivityPercent = profiles.getInt("slot_${slot}_sensitivity", 100)
            )
        )
        return true
    }
}
