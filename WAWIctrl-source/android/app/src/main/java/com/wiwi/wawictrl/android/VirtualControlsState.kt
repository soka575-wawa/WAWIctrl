package com.wiwi.wawictrl.android

/**
 * Thread-safe extra inputs produced by the Android floating controls.
 * The UDP receiver reads immutable snapshots while the overlay updates them.
 */
internal object VirtualControlsState {
    private val lock = Any()

    @Volatile
    private var current = ExtendedControllerControls()

    fun snapshot(): ExtendedControllerControls = current

    fun setLeftStickClick(pressed: Boolean) = update { it.copy(leftStickClick = pressed) }

    fun setRightStickClick(pressed: Boolean) = update { it.copy(rightStickClick = pressed) }

    fun setLeftTriggerMode(mode: VirtualTriggerMode) = update {
        it.copy(leftTriggerMode = mode, leftTrigger = 0, leftTriggerPressed = false)
    }

    fun setRightTriggerMode(mode: VirtualTriggerMode) = update {
        it.copy(rightTriggerMode = mode, rightTrigger = 0, rightTriggerPressed = false)
    }

    /** value is 0..255; interpreted as axis pressure or a digital down/up state. */
    fun setLeftTriggerTouch(value: Int) = update {
        val bounded = value.coerceIn(0, 255)
        if (it.leftTriggerMode == VirtualTriggerMode.ANALOG) {
            it.copy(leftTrigger = bounded, leftTriggerPressed = false)
        } else {
            it.copy(leftTrigger = 0, leftTriggerPressed = bounded > 0)
        }
    }

    /** value is 0..255; interpreted as axis pressure or a digital down/up state. */
    fun setRightTriggerTouch(value: Int) = update {
        val bounded = value.coerceIn(0, 255)
        if (it.rightTriggerMode == VirtualTriggerMode.ANALOG) {
            it.copy(rightTrigger = bounded, rightTriggerPressed = false)
        } else {
            it.copy(rightTrigger = 0, rightTriggerPressed = bounded > 0)
        }
    }

    fun setRightStick(x: Int, y: Int) = update {
        it.copy(
            rightStickX = x.coerceIn(-156, 156),
            rightStickY = y.coerceIn(-156, 156)
        )
    }

    /** Releases every active input but keeps the user's ANA/DIG mode choices. */
    fun reset() {
        synchronized(lock) {
            current = current.copy(
                leftStickClick = false,
                rightStickClick = false,
                rightStickX = 0,
                rightStickY = 0,
                leftTrigger = 0,
                rightTrigger = 0,
                leftTriggerPressed = false,
                rightTriggerPressed = false
            )
        }
    }

    private inline fun update(transform: (ExtendedControllerControls) -> ExtendedControllerControls) {
        synchronized(lock) {
            current = transform(current)
        }
    }
}
