package com.wiwi.wawictrl.android

import org.junit.Assert.assertEquals
import org.junit.Test

class RelativeMotionScalerTest {
    @Test
    fun preservesSubpixelMotionAtLowSensitivity() {
        val scaler = RelativeMotionScaler()
        assertEquals(0 to 0, scaler.scale(1, -1, 50))
        assertEquals(1 to -1, scaler.scale(1, -1, 50))
        assertEquals(1 to -1, scaler.scale(2, -2, 50))
    }

    @Test
    fun scalesBothAxesAndClampsSensitivity() {
        val scaler = RelativeMotionScaler()
        assertEquals(14 to -18, scaler.scale(7, -9, 200))
        assertEquals(28 to 36, scaler.scale(7, 9, 400))
        assertEquals(28 to 36, scaler.scale(7, 9, 500))
    }

    @Test
    fun discardsOldFractionWhenSensitivityChanges() {
        val scaler = RelativeMotionScaler()
        assertEquals(0 to 0, scaler.scale(1, 1, 50))
        assertEquals(0 to 0, scaler.scale(1, 1, 25))
        assertEquals(1 to 1, scaler.scale(3, 3, 25))
    }
}
