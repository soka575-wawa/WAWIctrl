package com.wiwi.wawictrl.android

import android.content.Context

/** Shared controller tuning, cached in memory so the packet loop does not read preferences. */
object ControllerTuningStore {
    private const val PREFS = "controller_tuning"
    private const val DEADZONE_KEY = "deadzone_percent"
    private const val SENSITIVITY_KEY = "sensitivity_percent"
    private const val RIGHT_DEADZONE_KEY = "right_deadzone_percent"
    private const val RIGHT_SENSITIVITY_KEY = "right_sensitivity_percent"
    private const val TOUCHPAD_SENSITIVITY_KEY = "touchpad_sensitivity_percent"

    /** The original field names remain the Circle Pad values for saved-setting compatibility. */
    data class Settings(
        val deadzonePercent: Int = 8,
        val sensitivityPercent: Int = 100,
        val rightDeadzonePercent: Int = 8,
        val rightSensitivityPercent: Int = 100,
        val touchpadSensitivityPercent: Int = 100
    )

    @Volatile
    var current: Settings = Settings()
        private set

    fun load(context: Context): Settings {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val settings = Settings(
            deadzonePercent = prefs.getInt(DEADZONE_KEY, 8).coerceIn(0, 50),
            sensitivityPercent = prefs.getInt(SENSITIVITY_KEY, 100).coerceIn(50, 150),
            rightDeadzonePercent = prefs.getInt(RIGHT_DEADZONE_KEY, 8).coerceIn(0, 50),
            rightSensitivityPercent = prefs.getInt(RIGHT_SENSITIVITY_KEY, 100).coerceIn(50, 150),
            touchpadSensitivityPercent = prefs.getInt(TOUCHPAD_SENSITIVITY_KEY, 100).coerceIn(25, 400)
        )
        current = settings
        return settings
    }

    fun save(context: Context, settings: Settings) {
        val safe = Settings(
            deadzonePercent = settings.deadzonePercent.coerceIn(0, 50),
            sensitivityPercent = settings.sensitivityPercent.coerceIn(50, 150),
            rightDeadzonePercent = settings.rightDeadzonePercent.coerceIn(0, 50),
            rightSensitivityPercent = settings.rightSensitivityPercent.coerceIn(50, 150),
            touchpadSensitivityPercent = settings.touchpadSensitivityPercent.coerceIn(25, 400)
        )
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(DEADZONE_KEY, safe.deadzonePercent)
            .putInt(SENSITIVITY_KEY, safe.sensitivityPercent)
            .putInt(RIGHT_DEADZONE_KEY, safe.rightDeadzonePercent)
            .putInt(RIGHT_SENSITIVITY_KEY, safe.rightSensitivityPercent)
            .putInt(TOUCHPAD_SENSITIVITY_KEY, safe.touchpadSensitivityPercent)
            .apply()
        current = safe
    }
}
