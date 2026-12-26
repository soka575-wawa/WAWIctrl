package com.wiwi.wawictrl.android

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import java.util.UUID

/** Optional bridge to Key Mapper through its documented explicit broadcast receiver. */
object KeyMapperIntegrationStore {
    private const val PREFS = "key_mapper_integration"
    private const val KEY_ENABLED = "enabled"

    const val PACKAGE_NAME = "io.github.sds100.keymapper"
    const val ACTION_TRIGGER_KEYMAP_BY_UID = "io.github.sds100.keymapper.ACTION_TRIGGER_KEYMAP_BY_UID"
    const val EXTRA_KEYMAP_UID = "io.github.sds100.keymapper.EXTRA_KEYMAP_UID"
    const val RECEIVER_CLASS = "io.github.sds100.keymapper.api.TriggerKeyMapsBroadcastReceiver"

    val motionEntries = listOf(
        KeyboardMappingStore.Entry("MOTION_UP", "Movimiento ↑", 0),
        KeyboardMappingStore.Entry("MOTION_DOWN", "Movimiento ↓", 0),
        KeyboardMappingStore.Entry("MOTION_LEFT", "Movimiento ←", 0),
        KeyboardMappingStore.Entry("MOTION_RIGHT", "Movimiento →", 0)
    )

    private fun isSupportedControl(controlId: String): Boolean =
        controlId in KeyboardMappingStore.entries.map { it.id } ||
            controlId in motionEntries.map { it.id }

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getUuid(context: Context, controlId: String): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("uuid_$controlId", "")?.trim().orEmpty()

    fun setUuid(context: Context, controlId: String, value: String) {
        require(isSupportedControl(controlId))
        val normalized = value.trim()
        require(normalized.isEmpty() || isValidUuid(normalized))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("uuid_$controlId", normalized).apply()
    }

    /**
     * Persists text as it is edited, including temporarily incomplete UUIDs.
     * Invalid drafts are harmless: trigger() validates the UUID before broadcasting.
     */
    fun saveUuidDraft(context: Context, controlId: String, value: String) {
        require(isSupportedControl(controlId))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("uuid_$controlId", value.trim()).apply()
    }

    fun isValidUuid(value: String): Boolean = try {
        value.matches(Regex("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) &&
            UUID.fromString(value).toString().equals(value, ignoreCase = true)
    } catch (_: IllegalArgumentException) {
        false
    }

    /** Called once per physical press edge, not on every UDP frame. */
    fun trigger(context: Context, controlId: String): Boolean {
        if (!isEnabled(context)) return false
        val uid = getUuid(context, controlId)
        if (!isValidUuid(uid)) return false
        val intent = Intent(ACTION_TRIGGER_KEYMAP_BY_UID).apply {
            component = ComponentName(PACKAGE_NAME, RECEIVER_CLASS)
            putExtra(EXTRA_KEYMAP_UID, uid)
        }
        return try {
            context.sendBroadcast(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
