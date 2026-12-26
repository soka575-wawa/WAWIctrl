package com.wiwi.wawictrl.android

import android.content.Context
import android.view.KeyEvent
import java.util.Locale

/** Persistent, user-editable mapping from 3DS controls to Android key codes. */
object KeyboardMappingStore {
    private const val PREFS = "keyboard_mapping"

    data class Entry(val id: String, val label: String, val defaultKeyCode: Int)

    val entries = listOf(
        Entry("A", "Botón A", KeyEvent.KEYCODE_Z),
        Entry("B", "Botón B", KeyEvent.KEYCODE_X),
        Entry("X", "Botón X", KeyEvent.KEYCODE_C),
        Entry("Y", "Botón Y", KeyEvent.KEYCODE_V),
        Entry("L", "Botón L", KeyEvent.KEYCODE_Q),
        Entry("R", "Botón R", KeyEvent.KEYCODE_E),
        Entry("START", "Start", KeyEvent.KEYCODE_ENTER),
        Entry("SELECT", "Select", KeyEvent.KEYCODE_ESCAPE),
        Entry("UP", "Cruceta ↑ / Circle Pad ↑", KeyEvent.KEYCODE_W),
        Entry("DOWN", "Cruceta ↓ / Circle Pad ↓", KeyEvent.KEYCODE_S),
        Entry("LEFT", "Cruceta ← / Circle Pad ←", KeyEvent.KEYCODE_A),
        Entry("RIGHT", "Cruceta → / Circle Pad →", KeyEvent.KEYCODE_D),
        Entry("ZL", "New 3DS · ZL", KeyEvent.KEYCODE_U),
        Entry("ZR", "New 3DS · ZR", KeyEvent.KEYCODE_O),
        Entry("CSTICK_UP", "New 3DS · C-Stick ↑", KeyEvent.KEYCODE_I),
        Entry("CSTICK_DOWN", "New 3DS · C-Stick ↓", KeyEvent.KEYCODE_K),
        Entry("CSTICK_LEFT", "New 3DS · C-Stick ←", KeyEvent.KEYCODE_J),
        Entry("CSTICK_RIGHT", "New 3DS · C-Stick →", KeyEvent.KEYCODE_L),
        Entry("L3", "Stick izquierdo · L3", KeyEvent.KEYCODE_UNKNOWN),
        Entry("R3", "Stick derecho · R3", KeyEvent.KEYCODE_UNKNOWN),
        Entry("L2", "Gatillo izquierdo · L2", KeyEvent.KEYCODE_UNKNOWN),
        Entry("R2", "Gatillo derecho · R2", KeyEvent.KEYCODE_UNKNOWN),
        Entry("HOME", "HOME", KeyEvent.KEYCODE_UNKNOWN),
        Entry("M1", "Macro M1", KeyEvent.KEYCODE_UNKNOWN),
        Entry("M2", "Macro M2", KeyEvent.KEYCODE_UNKNOWN),
        Entry("M3", "Macro M3", KeyEvent.KEYCODE_UNKNOWN),
        Entry("M4", "Macro M4", KeyEvent.KEYCODE_UNKNOWN),
        Entry("MOTION_UP", "Movimiento ↑", KeyEvent.KEYCODE_W),
        Entry("MOTION_DOWN", "Movimiento ↓", KeyEvent.KEYCODE_S),
        Entry("MOTION_LEFT", "Movimiento ←", KeyEvent.KEYCODE_A),
        Entry("MOTION_RIGHT", "Movimiento →", KeyEvent.KEYCODE_D)
    )

    fun load(context: Context): Map<String, Int> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return entries.associate { entry ->
            entry.id to prefs.getInt(entry.id, entry.defaultKeyCode)
        }
    }

    fun get(context: Context, id: String): Int {
        val entry = entries.firstOrNull { it.id == id } ?: return KeyEvent.KEYCODE_UNKNOWN
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(id, entry.defaultKeyCode)
    }

    fun set(context: Context, id: String, keyCode: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(id, keyCode).apply()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun keyName(keyCode: Int): String {
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN) return "NINGUNA"
        return KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
    }

    /** Accepts letters, digits, F1–F12, common named keys, or NONE. */
    fun parseKeyName(raw: String): Int? {
        val value = raw.trim().uppercase(Locale.ROOT).replace(" ", "_")
        if (value.isEmpty()) return null
        if (value in setOf("NONE", "NINGUNA", "DESACTIVAR")) return KeyEvent.KEYCODE_UNKNOWN

        val aliases = mapOf(
            "ESC" to KeyEvent.KEYCODE_ESCAPE,
            "RETURN" to KeyEvent.KEYCODE_ENTER,
            "SPACEBAR" to KeyEvent.KEYCODE_SPACE,
            "DEL" to KeyEvent.KEYCODE_FORWARD_DEL,
            "BACKSPACE" to KeyEvent.KEYCODE_DEL,
            "CTRL" to KeyEvent.KEYCODE_CTRL_LEFT,
            "CONTROL" to KeyEvent.KEYCODE_CTRL_LEFT,
            "ALT" to KeyEvent.KEYCODE_ALT_LEFT,
            "SHIFT" to KeyEvent.KEYCODE_SHIFT_LEFT,
            "PAGEUP" to KeyEvent.KEYCODE_PAGE_UP,
            "PAGEDOWN" to KeyEvent.KEYCODE_PAGE_DOWN
        )
        val alias = aliases[value]
        if (alias != null) return alias

        val token = if (value.startsWith("KEYCODE_")) value else "KEYCODE_$value"
        val code = KeyEvent.keyCodeFromString(token)
        return code.takeIf { it != KeyEvent.KEYCODE_UNKNOWN }
    }
}
