package com.wiwi.wawictrl.android

import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * IME used as the no-Shizuku/no-root input path.
 * It sends key events through the active InputConnection, like a software keyboard.
 * Android only delivers these events to apps that expose a compatible InputConnection.
 */
class ControllerKeyboardService : InputMethodService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val heldKeys = linkedMapOf<Int, Long>()
    private var keyMapping: Map<String, Int> = emptyMap()

    override fun onCreate() {
        super.onCreate()
        keyMapping = KeyboardMappingStore.load(this)
        KeyboardInputBridge.attach(this)
    }

    override fun onCreateInputView(): View {
        return TextView(this).apply {
            text = "WAWIctrl for Android · TECLADO ACTIVO"
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(21, 27, 39))
            setPadding(10, 8, 10, 8)
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        KeyboardInputBridge.setInputConnectionAvailable(currentInputConnection != null)
    }

    override fun onFinishInput() {
        releaseAllKeys()
        KeyboardInputBridge.setInputConnectionAvailable(false)
        super.onFinishInput()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        // Do not leave a movement key held when Android hides or switches the IME.
        releaseAllKeys()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        releaseAllKeys()
        KeyboardInputBridge.detach(this)
        super.onDestroy()
    }

    fun dispatchPacket(packet: ControllerPacket) {
        // Preserve every press/release transition; the 3DS sends a bounded ~60 Hz stream.
        mainHandler.post { processPacket(packet) }
    }

    private fun processPacket(packet: ControllerPacket) {
        val connection = currentInputConnection
        if (connection == null) {
            releaseAllKeys()
            KeyboardInputBridge.setInputConnectionAvailable(false)
            return
        }
        KeyboardInputBridge.setInputConnectionAvailable(true)
        val wanted = desiredKeys(packet)
        val releasing = heldKeys.keys.filter { it !in wanted }
        val pressing = wanted.filter { it !in heldKeys }
        releasing.forEach { sendKeyTransition(connection, it, down = false) }
        pressing.forEach { sendKeyTransition(connection, it, down = true) }
    }

    fun releaseAllFromBridge() {
        mainHandler.post { releaseAllKeys() }
    }

    fun reloadMappingFromBridge() {
        mainHandler.post {
            releaseAllKeys()
            keyMapping = KeyboardMappingStore.load(this)
        }
    }

    private fun desiredKeys(packet: ControllerPacket): Set<Int> {
        val keys = linkedSetOf<Int>()
        fun pressed(bit: Int) = (packet.buttons and (1L shl bit)) != 0L
        fun add(id: String) {
            val keyCode = keyMapping[id] ?: KeyEvent.KEYCODE_UNKNOWN
            if (keyCode != KeyEvent.KEYCODE_UNKNOWN) keys += keyCode
        }

        if (pressed(0)) add("A")
        if (pressed(1)) add("B")
        if (pressed(2)) add("X")
        if (pressed(3)) add("Y")
        if (pressed(4)) add("L")
        if (pressed(5)) add("R")
        if (pressed(6)) add("START")
        if (pressed(7)) add("SELECT")

        // D-pad and Circle Pad share directional mappings. Sensitivity controls
        // the analog activation threshold; the deadzone prevents accidental drift.
        val settings = ControllerTuningStore.current
        val sensitivityThreshold = (78f * (100f / settings.sensitivityPercent)).roundToInt()
        val deadzoneThreshold = (156f * settings.deadzonePercent / 100f).roundToInt()
        val threshold = maxOf(sensitivityThreshold, deadzoneThreshold).coerceIn(25, 145)
        val up = pressed(8) || packet.circleY >= threshold
        val down = pressed(9) || packet.circleY <= -threshold
        val left = pressed(10) || packet.circleX <= -threshold
        val right = pressed(11) || packet.circleX >= threshold
        if (up && !down) add("UP")
        if (down && !up) add("DOWN")
        if (left && !right) add("LEFT")
        if (right && !left) add("RIGHT")
        return keys
    }

    private fun sendKeyTransition(connection: InputConnection, keyCode: Int, down: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (down) {
            val downTime = now
            heldKeys[keyCode] = downTime
            val event = KeyEvent(
                downTime, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
            )
            connection.sendKeyEvent(event)
        } else {
            val downTime = heldKeys.remove(keyCode) ?: now
            val event = KeyEvent(
                downTime, now, KeyEvent.ACTION_UP, keyCode, 0, 0,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
            )
            connection.sendKeyEvent(event)
        }
    }

    private fun releaseAllKeys() {
        val connection = currentInputConnection
        if (connection != null) {
            heldKeys.keys.toList().forEach { sendKeyTransition(connection, it, down = false) }
        } else {
            heldKeys.clear()
        }
    }
}

/** In-process bridge from the UDP receiver to the currently bound input method. */
object KeyboardInputBridge {
    @Volatile private var service: ControllerKeyboardService? = null
    @Volatile var inputConnectionAvailable: Boolean = false
        private set

    fun attach(instance: ControllerKeyboardService) {
        service = instance
    }

    fun detach(instance: ControllerKeyboardService) {
        if (service === instance) service = null
        inputConnectionAvailable = false
    }

    fun setInputConnectionAvailable(available: Boolean) {
        inputConnectionAvailable = available
    }

    fun dispatch(packet: ControllerPacket) {
        service?.dispatchPacket(packet)
    }

    fun releaseAll() {
        service?.releaseAllFromBridge()
    }

    fun reloadMapping() {
        service?.reloadMappingFromBridge()
    }
}
