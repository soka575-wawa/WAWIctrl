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
    private val dispatchLock = Any()
    private var lastQueuedKeyboardPacket: ControllerPacket? = null
    private val heldKeys = linkedMapOf<Int, Long>()
    private val keyMapperTriggerTracker = KeyMapperTriggerTracker()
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
        resetQueuedKeyboardState()
        KeyboardInputBridge.setInputConnectionAvailable(currentInputConnection != null)
    }

    override fun onFinishInput() {
        resetQueuedKeyboardState()
        keyMapperTriggerTracker.reset()
        releaseAllKeys()
        KeyboardInputBridge.setInputConnectionAvailable(false)
        super.onFinishInput()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        // Do not leave a movement key held when Android hides or switches the IME.
        resetQueuedKeyboardState()
        keyMapperTriggerTracker.reset()
        releaseAllKeys()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        resetQueuedKeyboardState()
        keyMapperTriggerTracker.reset()
        releaseAllKeys()
        KeyboardInputBridge.detach(this)
        super.onDestroy()
    }

    fun dispatchPacket(packet: ControllerPacket) {
        val shouldQueue = synchronized(dispatchLock) {
            val previous = lastQueuedKeyboardPacket
            if (previous != null && packet.hasSameKeyboardInput(previous)) {
                false
            } else {
                lastQueuedKeyboardPacket = packet
                true
            }
        }
        if (shouldQueue) mainHandler.post { processPacket(packet) }
    }

    private fun resetQueuedKeyboardState() {
        synchronized(dispatchLock) {
            lastQueuedKeyboardPacket = null
        }
    }

    private fun processPacket(packet: ControllerPacket) {
        // Trigger macros independently from the target app's InputConnection.
        val controls = desiredControls(packet)
        keyMapperTriggerTracker.newlyPressed(controls).forEach { controlId ->
            KeyMapperIntegrationStore.trigger(this, controlId)
        }

        val connection = currentInputConnection
        if (connection == null) {
            releaseAllKeys()
            KeyboardInputBridge.setInputConnectionAvailable(false)
            return
        }
        KeyboardInputBridge.setInputConnectionAvailable(true)
        val wanted = controls.mapNotNull { controlId ->
            keyMapping[controlId]?.takeIf { it != KeyEvent.KEYCODE_UNKNOWN }
        }.toSet()
        val releasing = heldKeys.keys.filter { it !in wanted }
        val pressing = wanted.filter { it !in heldKeys }
        releasing.forEach { sendKeyTransition(connection, it, down = false) }
        pressing.forEach { sendKeyTransition(connection, it, down = true) }
    }

    fun releaseAllFromBridge() {
        resetQueuedKeyboardState()
        mainHandler.post {
            keyMapperTriggerTracker.reset()
            releaseAllKeys()
            resetQueuedKeyboardState()
        }
    }

    fun reloadMappingFromBridge() {
        resetQueuedKeyboardState()
        mainHandler.post {
            keyMapperTriggerTracker.reset()
            releaseAllKeys()
            keyMapping = KeyboardMappingStore.load(this)
            resetQueuedKeyboardState()
        }
    }

    private fun desiredControls(packet: ControllerPacket): Set<String> {
        val controls = linkedSetOf<String>()
        fun pressed(bit: Int) = (packet.buttons and (1L shl bit)) != 0L
        if (pressed(0)) controls += "A"
        if (pressed(1)) controls += "B"
        if (pressed(2)) controls += "X"
        if (pressed(3)) controls += "Y"
        if (pressed(4)) controls += "L"
        if (pressed(5)) controls += "R"
        if (pressed(6)) controls += "START"
        if (pressed(7)) controls += "SELECT"

        // D-pad and Circle Pad share directional mappings.
        val settings = ControllerTuningStore.current
        val sensitivityThreshold = (78f * (100f / settings.sensitivityPercent)).roundToInt()
        val deadzoneThreshold = (156f * settings.deadzonePercent / 100f).roundToInt()
        val threshold = maxOf(sensitivityThreshold, deadzoneThreshold).coerceIn(25, 145)
        val up = pressed(8) || packet.circleY >= threshold
        val down = pressed(9) || packet.circleY <= -threshold
        val left = pressed(10) || packet.circleX <= -threshold
        val right = pressed(11) || packet.circleX >= threshold
        if (up && !down) controls += "UP"
        if (down && !up) controls += "DOWN"
        if (left && !right) controls += "LEFT"
        if (right && !left) controls += "RIGHT"

        // New 3DS inputs are independent keyboard sources and stay inactive when disabled.
        if (packet.new3dsInputsEnabled && packet.protocolVersion >= 5) {
            if (packet.new3dsZlPressed) controls += "ZL"
            if (packet.new3dsZrPressed) controls += "ZR"
            val cUp = packet.new3dsCStickY >= threshold
            val cDown = packet.new3dsCStickY <= -threshold
            val cLeft = packet.new3dsCStickX <= -threshold
            val cRight = packet.new3dsCStickX >= threshold
            if (cUp && !cDown) controls += "CSTICK_UP"
            if (cDown && !cUp) controls += "CSTICK_DOWN"
            if (cLeft && !cRight) controls += "CSTICK_LEFT"
            if (cRight && !cLeft) controls += "CSTICK_RIGHT"
        }
        return controls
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
