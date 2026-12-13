package com.wiwi.wawictrl.android

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class HidReportEncoderTest {
    @Test
    fun mapsNintendoButtonsToAndroidStandardHidUsages() {
        val cases = listOf(
            (1L shl 0) to 0x01, // A -> Button 1
            (1L shl 1) to 0x02, // B -> Button 2
            (1L shl 2) to 0x04, // X -> Button 4
            (1L shl 3) to 0x08, // Y -> Button 5
            (1L shl 4) to 0x10, // L -> Button 7
            (1L shl 5) to 0x20, // R -> Button 8
            (1L shl 7) to 0x40, // 3DS Select -> Button 11
            (1L shl 6) to 0x80  // 3DS Start -> Button 12
        )

        for ((rawButton, expectedReportBits) in cases) {
            val report = HidReportEncoder.encode(packet(rawButton))
            assertEquals(expectedReportBits, report[0].toInt() and 0xFF)
        }
    }

    @Test
    fun mapsDpadClockwiseFromUpAndUsesEightAsNull() {
        val cases = listOf(
            (1L shl 8) to 0,                                  // Up
            ((1L shl 8) or (1L shl 11)) to 1,                // Up + Right
            (1L shl 11) to 2,                               // Right
            ((1L shl 9) or (1L shl 11)) to 3,               // Down + Right
            (1L shl 9) to 4,                                // Down
            ((1L shl 9) or (1L shl 10)) to 5,               // Down + Left
            (1L shl 10) to 6,                               // Left
            ((1L shl 8) or (1L shl 10)) to 7,               // Up + Left
            0L to 8                                         // Neutral/null state
        )

        for ((buttons, expectedHat) in cases) {
            val report = HidReportEncoder.encode(packet(buttons))
            assertEquals(expectedHat, report[1].toInt() and 0xFF)
        }
    }

    @Test
    fun cancelsOpposingHorizontalDirectionsWithoutReversingThem() {
        val horizontalConflict = (1L shl 10) or (1L shl 11)
        assertEquals(8, HidReportEncoder.encode(packet(horizontalConflict))[1].toInt() and 0xFF)

        val upWithHorizontalConflict = horizontalConflict or (1L shl 8)
        assertEquals(0, HidReportEncoder.encode(packet(upWithHorizontalConflict))[1].toInt() and 0xFF)
    }

    @Test
    fun neutralReportHasNoButtonsNullHatAndCenteredAxes() {
        assertArrayEquals(byteArrayOf(0, 8, 0, 0), HidReportEncoder.neutral())
    }

    @Test
    fun circlePadAxesAreClampedAndVerticalAxisIsInverted() {
        val report = HidReportEncoder.encode(packet(0L, circleX = 999, circleY = 999))
        assertEquals(127, report[2].toInt())
        assertEquals(-127, report[3].toInt())
    }

    private fun packet(buttons: Long, circleX: Int = 0, circleY: Int = 0) = ControllerPacket(
        sequence = 0,
        buttons = buttons,
        circleX = circleX,
        circleY = circleY,
        touching = false,
        touchX = 0,
        touchY = 0
    )
}
