package com.wiwi.wawictrl.android

import android.content.Context

enum class MotionOutputMode { GYROSCOPE, TILT }
enum class MotionTargetStick { LEFT, RIGHT }

/** Preferences for translating 3DS motion into Android gamepad, D-pad and relative mouse input. */
data class MotionControlSettings(
    val enabled: Boolean = false,
    val gamepadEnabled: Boolean = true,
    val gamepadDpadEnabled: Boolean = false,
    val mouseEnabled: Boolean = false,
    val touchEnabled: Boolean = false,
    val touchIndicatorEnabled: Boolean = false,
    val outputMode: MotionOutputMode = MotionOutputMode.TILT,
    val targetStick: MotionTargetStick = MotionTargetStick.RIGHT,
    val xAxis: Int = 2,
    val yAxis: Int = 1,
    val tiltXAxis: Int = 0,
    val tiltYAxis: Int = 1,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
    val disableX: Boolean = false,
    val disableY: Boolean = false,
    val sensitivityPercent: Int = 100,
    val deadzonePercent: Int = 5,
    val buttonThresholdPercent: Int = 55,
    val mouseSensitivityPercent: Int = 100
)

object MotionControlSettingsStore {
    private const val PREFS = "motion_control_settings"

    @Volatile
    var current: MotionControlSettings = MotionControlSettings()
        private set

    fun load(context: Context): MotionControlSettings {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val loaded = MotionControlSettings(
            enabled = prefs.getBoolean("enabled", false),
            gamepadEnabled = prefs.getBoolean("gamepad", true),
            gamepadDpadEnabled = prefs.getBoolean("gamepad_dpad", false),
            mouseEnabled = prefs.getBoolean("mouse", false),
            touchEnabled = prefs.getBoolean("touch_enabled", false),
            touchIndicatorEnabled = prefs.getBoolean("touch_indicator", false),
            outputMode = runCatching {
                MotionOutputMode.valueOf(prefs.getString("mode", MotionOutputMode.TILT.name)!!)
            }.getOrDefault(MotionOutputMode.TILT),
            targetStick = runCatching {
                MotionTargetStick.valueOf(prefs.getString("stick", MotionTargetStick.RIGHT.name)!!)
            }.getOrDefault(MotionTargetStick.RIGHT),
            xAxis = prefs.getInt("x_axis", 2).coerceIn(0, 2),
            yAxis = prefs.getInt("y_axis", 1).coerceIn(0, 2),
            tiltXAxis = prefs.getInt("tilt_x_axis", 0).coerceIn(0, 1),
            tiltYAxis = prefs.getInt("tilt_y_axis", 1).coerceIn(0, 1),
            invertX = prefs.getBoolean("invert_x", false),
            invertY = prefs.getBoolean("invert_y", false),
            disableX = prefs.getBoolean("disable_x", false),
            disableY = prefs.getBoolean("disable_y", false),
            sensitivityPercent = prefs.getInt("sensitivity", 100).coerceIn(25, 400),
            deadzonePercent = prefs.getInt("deadzone", 5).coerceIn(0, 50),
            buttonThresholdPercent = prefs.getInt("button_threshold", 55).coerceIn(20, 90),
            mouseSensitivityPercent = prefs.getInt("mouse_sensitivity", 100).coerceIn(25, 400)
        )
        current = loaded
        return loaded
    }

    internal fun normalize(settings: MotionControlSettings): MotionControlSettings =
        settings.copy(
            xAxis = settings.xAxis.coerceIn(0, 2),
            yAxis = settings.yAxis.coerceIn(0, 2),
            tiltXAxis = settings.tiltXAxis.coerceIn(0, 1),
            tiltYAxis = settings.tiltYAxis.coerceIn(0, 1),
            sensitivityPercent = settings.sensitivityPercent.coerceIn(25, 400),
            deadzonePercent = settings.deadzonePercent.coerceIn(0, 50),
            buttonThresholdPercent = settings.buttonThresholdPercent.coerceIn(20, 90),
            mouseSensitivityPercent = settings.mouseSensitivityPercent.coerceIn(25, 400)
        )

    /** Updates the in-memory settings for immediate frame-by-frame processing without disk I/O. */
    fun preview(settings: MotionControlSettings): MotionControlSettings {
        val safe = normalize(settings)
        current = safe
        return safe
    }

    fun save(context: Context, settings: MotionControlSettings): MotionControlSettings {
        val safe = normalize(settings)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", safe.enabled)
            .putBoolean("gamepad", safe.gamepadEnabled)
            .putBoolean("gamepad_dpad", safe.gamepadDpadEnabled)
            .putBoolean("mouse", safe.mouseEnabled)
            .putBoolean("touch_enabled", safe.touchEnabled)
            .putBoolean("touch_indicator", safe.touchIndicatorEnabled)
            .putString("mode", safe.outputMode.name)
            .putString("stick", safe.targetStick.name)
            .putInt("x_axis", safe.xAxis)
            .putInt("y_axis", safe.yAxis)
            .putInt("tilt_x_axis", safe.tiltXAxis)
            .putInt("tilt_y_axis", safe.tiltYAxis)
            .putBoolean("invert_x", safe.invertX)
            .putBoolean("invert_y", safe.invertY)
            .putBoolean("disable_x", safe.disableX)
            .putBoolean("disable_y", safe.disableY)
            .putInt("sensitivity", safe.sensitivityPercent)
            .putInt("deadzone", safe.deadzonePercent)
            .putInt("button_threshold", safe.buttonThresholdPercent)
            .putInt("mouse_sensitivity", safe.mouseSensitivityPercent)
            .apply()
        current = safe
        return safe
    }
}