package com.wiwi.wawictrl.android

/**
 * Scales relative mouse deltas while carrying fractional motion between UDP
 * packets. This prevents low sensitivities from dropping repeated small moves.
 */
internal class RelativeMotionScaler {
    private var remainderX = 0
    private var remainderY = 0
    private var lastSensitivityPercent = 100

    @Synchronized
    fun scale(dx: Int, dy: Int, sensitivityPercent: Int): Pair<Int, Int> {
        val sensitivity = sensitivityPercent.coerceIn(25, 400)
        if (sensitivity != lastSensitivityPercent) {
            remainderX = 0
            remainderY = 0
            lastSensitivityPercent = sensitivity
        }

        val totalX = dx * sensitivity + remainderX
        val totalY = dy * sensitivity + remainderY
        val scaledX = totalX / 100
        val scaledY = totalY / 100
        remainderX = totalX - scaledX * 100
        remainderY = totalY - scaledY * 100
        return scaledX to scaledY
    }

    @Synchronized
    fun resetX() {
        remainderX = 0
    }

    @Synchronized
    fun resetY() {
        remainderY = 0
    }

    @Synchronized
    fun reset() {
        remainderX = 0
        remainderY = 0
        lastSensitivityPercent = 100
    }
}
