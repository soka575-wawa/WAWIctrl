package com.wiwi.wawictrl.android

import android.content.Context

/** Shared controller tuning, cached in memory so the packet loop does not read preferences. */
object ControllerTuningStore {
    private const val PREFS = "controller_tuning"
    private const val DEADZONE_KEY = "deadzone_percent"
    private const val SENSITIVITY_KEY = "sensitivity_percent"

    data class Settings(val deadzonePercent: Int = 8, val sensitivityPercent: Int = 100)

    @Volatile
    var current: Settings = Settings()
        private set

    fun load(context: Context): Settings {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val settings = Settings(
            deadzonePercent = prefs.getInt(DEADZONE_KEY, 8).coerceIn(0, 50),
            sensitivityPercent = prefs.getInt(SENSITIVITY_KEY, 100).coerceIn(50, 150)
        )
        current = settings
        return settings
    }

    fun save(context: Context, settings: Settings) {
        val safe = Settings(
            deadzonePercent = settings.deadzonePercent.coerceIn(0, 50),
            sensitivityPercent = settings.sensitivityPercent.coerceIn(50, 150)
        )
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(DEADZONE_KEY, safe.deadzonePercent)
            .putInt(SENSITIVITY_KEY, safe.sensitivityPercent)
            .apply()
        current = safe
    }
}
