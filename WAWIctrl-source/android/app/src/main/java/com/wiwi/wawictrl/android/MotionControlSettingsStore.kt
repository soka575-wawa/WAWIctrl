package com.wiwi.wawictrl.android

import android.content.Context

enum class MotionOutputMode { GYROSCOPE, TILT }
enum class MotionTargetStick { LEFT, RIGHT }

/** Preferences for translating 3DS motion into ordinary Android input devices. */
data class MotionControlSettings(
    val enabled: Boolean = false,
    val gamepadEnabled: Boolean = true,
    val gamepadDpadEnabled: Boolean = false,
    val mouseEnabled: Boolean = false,
    val touchEnabled: Boolean = false,
    val touchSensitivityPercent: Int = 100,
    val touchAnchorXPercent: Int = 75,
    val touchAnchorYPercent: Int = 55,
    val keyboardEnabled: Boolean = false,
    val inputDeviceSensorsEnabled: Boolean = false,
    val keyMapperEnabled: Boolean = false,
    val outputMode: MotionOutputMode = MotionOutputMode.GYROSCOPE,
    val targetStick: MotionTargetStick = MotionTargetStick.RIGHT,
    val xAxis: Int = 2,
    val yAxis: Int = 1,
    val tiltXAxis: Int = 0,
    val tiltYAxis: Int = 1,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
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
            touchEnabled = prefs.getBoolean("touch", false),
            touchSensitivityPercent = prefs.getInt("touch_sensitivity", 100).coerceIn(25, 400),
            touchAnchorXPercent = prefs.getInt("touch_anchor_x", 75).coerceIn(10, 90),
            touchAnchorYPercent = prefs.getInt("touch_anchor_y", 55).coerceIn(10, 90),
            keyboardEnabled = prefs.getBoolean("keyboard", false),
            inputDeviceSensorsEnabled = prefs.getBoolean("input_device_sensors", false),
            keyMapperEnabled = prefs.getBoolean("key_mapper", false),
            outputMode = runCatching {
                MotionOutputMode.valueOf(prefs.getString("mode", MotionOutputMode.GYROSCOPE.name)!!)
            }.getOrDefault(MotionOutputMode.GYROSCOPE),
            targetStick = runCatching {
                MotionTargetStick.valueOf(prefs.getString("stick", MotionTargetStick.RIGHT.name)!!)
            }.getOrDefault(MotionTargetStick.RIGHT),
            xAxis = prefs.getInt("x_axis", 2).coerceIn(0, 2),
            yAxis = prefs.getInt("y_axis", 1).coerceIn(0, 2),
            tiltXAxis = prefs.getInt("tilt_x_axis", 0).coerceIn(0, 1),
            tiltYAxis = prefs.getInt("tilt_y_axis", 1).coerceIn(0, 1),
            invertX = prefs.getBoolean("invert_x", false),
            invertY = prefs.getBoolean("invert_y", false),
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
            mouseSensitivityPercent = settings.mouseSensitivityPercent.coerceIn(25, 400),
            touchSensitivityPercent = settings.touchSensitivityPercent.coerceIn(25, 400),
            touchAnchorXPercent = settings.touchAnchorXPercent.coerceIn(10, 90),
            touchAnchorYPercent = settings.touchAnchorYPercent.coerceIn(10, 90)
        )

    fun save(context: Context, settings: MotionControlSettings): MotionControlSettings {
        val safe = normalize(settings)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", safe.enabled)
            .putBoolean("gamepad", safe.gamepadEnabled)
            .putBoolean("gamepad_dpad", safe.gamepadDpadEnabled)
            .putBoolean("mouse", safe.mouseEnabled)
            .putBoolean("touch", safe.touchEnabled)
            .putInt("touch_sensitivity", safe.touchSensitivityPercent)
            .putInt("touch_anchor_x", safe.touchAnchorXPercent)
            .putInt("touch_anchor_y", safe.touchAnchorYPercent)
            .putBoolean("keyboard", safe.keyboardEnabled)
            .putBoolean("input_device_sensors", safe.inputDeviceSensorsEnabled)
            .putBoolean("key_mapper", safe.keyMapperEnabled)
            .putString("mode", safe.outputMode.name)
            .putString("stick", safe.targetStick.name)
            .putInt("x_axis", safe.xAxis)
            .putInt("y_axis", safe.yAxis)
            .putInt("tilt_x_axis", safe.tiltXAxis)
            .putInt("tilt_y_axis", safe.tiltYAxis)
            .putBoolean("invert_x", safe.invertX)
            .putBoolean("invert_y", safe.invertY)
            .putInt("sensitivity", safe.sensitivityPercent)
            .putInt("deadzone", safe.deadzonePercent)
            .putInt("button_threshold", safe.buttonThresholdPercent)
            .putInt("mouse_sensitivity", safe.mouseSensitivityPercent)
            .apply()
        current = safe
        return safe
    }
}
