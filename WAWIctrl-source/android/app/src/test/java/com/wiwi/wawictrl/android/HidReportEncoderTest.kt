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
    fun mapsHomeGuideButtonToTheThirteenthHidButton() {
        val v2 = packet(1L shl 18).copy(protocolVersion = 2)
        val report = HidReportEncoder.encode(v2)
        assertEquals(0x10, report[1].toInt() and 0xFF)
    }

    @Test
    fun rightStickUsesItsOwnDeadzoneAndSensitivity() {
        val v2 = packet(0L, circleX = 100, circleY = 100).copy(
            protocolVersion = 2,
            rightStickX = 100,
            rightStickY = 100
        )
        val settings = ControllerTuningStore.Settings(
            deadzonePercent = 0,
            sensitivityPercent = 100,
            rightDeadzonePercent = 0,
            rightSensitivityPercent = 150
        )
        val report = HidReportEncoder.encode(v2, settings)
        assertEquals(81, report[3].toInt()) // Circle Pad uses 100% sensitivity.
        assertEquals(-81, report[4].toInt())
        assertEquals(122, report[5].toInt()) // Right stick has independent tuning.
        assertEquals(-122, report[6].toInt())
    }

    @Test
    fun mapsL3AndR3ToTheSecondButtonByte() {
        val report = HidReportEncoder.encodeExtended(
            packet(0L),
            extended = ExtendedControllerControls(leftStickClick = true, rightStickClick = true)
        )
        assertEquals(0x03, report[1].toInt() and 0xFF)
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
            assertEquals(expectedHat, report[2].toInt() and 0xFF)
        }
    }

    @Test
    fun cancelsOpposingHorizontalDirectionsWithoutReversingThem() {
        val horizontalConflict = (1L shl 10) or (1L shl 11)
        assertEquals(8, HidReportEncoder.encode(packet(horizontalConflict))[2].toInt() and 0xFF)

        val upWithHorizontalConflict = horizontalConflict or (1L shl 8)
        assertEquals(0, HidReportEncoder.encode(packet(upWithHorizontalConflict))[2].toInt() and 0xFF)
    }

    @Test
    fun neutralGamepadReportHasAllButtonsReleasedCenteredSticksNeutralHatAndTriggers() {
        assertArrayEquals(
            byteArrayOf(0, 0, 8, 0, 0, 0, 0, 0, 0),
            HidReportEncoder.neutral()
        )
    }

    @Test
    fun leftStickAxesAreClampedAndVerticalAxisIsInverted() {
        val report = HidReportEncoder.encode(packet(0L, circleX = 999, circleY = 999))
        assertEquals(127, report[3].toInt())
        assertEquals(-127, report[4].toInt())
    }

    @Test
    fun rightStickAxesAreClampedAndVerticalAxisIsInverted() {
        val report = HidReportEncoder.encodeExtended(
            packet(0L),
            extended = ExtendedControllerControls(rightStickX = 999, rightStickY = 999)
        )
        assertEquals(127, report[5].toInt())
        assertEquals(-127, report[6].toInt())
    }

    @Test
    fun triggersAreClampedToUnsignedByteRange() {
        val report = HidReportEncoder.encodeExtended(
            packet(0L),
            extended = ExtendedControllerControls(leftTrigger = -10, rightTrigger = 300)
        )
        assertEquals(0, report[7].toInt() and 0xFF)
        assertEquals(255, report[8].toInt() and 0xFF)
    }


    @Test
    fun floatingControlsExtendThe3dsPacketIntoTheNineByteReport() {
        VirtualControlsState.reset()
        try {
            VirtualControlsState.setLeftStickClick(true)
            VirtualControlsState.setRightStickClick(true)
            VirtualControlsState.setRightStick(156, -156)
            VirtualControlsState.setLeftTriggerTouch(255)
            VirtualControlsState.setRightTriggerTouch(128)

            val report = HidReportEncoder.encode(
                packet(1L),
                ControllerTuningStore.Settings(deadzonePercent = 0, sensitivityPercent = 100)
            )

            assertEquals(1, report[0].toInt() and 0xFF) // Original 3DS A button remains intact.
            assertEquals(0x03, report[1].toInt() and 0x03) // L3 + R3.
            assertEquals(127, report[5].toInt()) // Right stick X.
            assertEquals(127, report[6].toInt()) // Right stick Y with HID inversion.
            assertEquals(255, report[7].toInt() and 0xFF) // L2 pressed.
            assertEquals(128, report[8].toInt() and 0xFF) // R2 value.
        } finally {
            VirtualControlsState.reset()
        }
    }


    @Test
    fun v2PacketMapsRightStickVirtualClicksAndAnalogTriggers() {
        val v2 = packet(0L).copy(
            protocolVersion = 2,
            buttons = (1L shl 12) or (1L shl 13),
            rightStickX = 156,
            rightStickY = -156,
            leftTriggerValue = 192,
            rightTriggerValue = 64
        )

        val report = HidReportEncoder.encodeExtended(
            v2,
            ExtendedControllerControls(),
            ControllerTuningStore.Settings(deadzonePercent = 0, sensitivityPercent = 100)
        )

        assertEquals(0x03, report[1].toInt() and 0x03) // L3 + R3
        assertEquals(127, report[5].toInt()) // Right stick X
        assertEquals(127, report[6].toInt()) // Right stick Y after inversion
        assertEquals(192, report[7].toInt() and 0xFF)
        assertEquals(64, report[8].toInt() and 0xFF)
    }

    @Test
    fun v3MotionValuesUseTheStandardSeparateSensorReport() {
        val motion = packet(0L).copy(protocolVersion = 3, gyroActive = true, accelActive = true,
            gyroX = 0x1234, gyroY = -2, gyroZ = 300, accelX = -400, accelY = 500, accelZ = -600)
        val gamepadReport = HidReportEncoder.encode(motion)
        val sensorReport = HidReportEncoder.encodeSensors(motion)

        assertEquals(9, gamepadReport.size)
        assertEquals(12, sensorReport.size)
        // Sensor descriptor order: accelerometer XYZ, then gyrometer XYZ.
        assertEquals(0x70, sensorReport[0].toInt() and 0xFF) // -400
        assertEquals(0xFE, sensorReport[1].toInt() and 0xFF)
        assertEquals(0xF4, sensorReport[2].toInt() and 0xFF) // 500
        assertEquals(0x01, sensorReport[3].toInt() and 0xFF)
        assertEquals(0x34, sensorReport[6].toInt() and 0xFF) // 0x1234
        assertEquals(0x12, sensorReport[7].toInt() and 0xFF)
        assertEquals(0xFE, sensorReport[8].toInt() and 0xFF) // -2
        assertEquals(0xFF, sensorReport[9].toInt() and 0xFF)
    }

    @Test
    fun disabledMotionSourcesAreNeutralInSensorReport() {
        val motion = packet(0L).copy(protocolVersion = 3, gyroActive = false, accelActive = false,
            gyroX = 1000, accelZ = 2000)
        assertArrayEquals(HidReportEncoder.neutralSensors(), HidReportEncoder.encodeSensors(motion))
    }

    @Test
    fun sensorHidCommandUsesTheThirdDeviceId() {
        val command = HidDeviceProtocol.reportCommand(ByteArray(HidDeviceProtocol.SENSOR_REPORT_SIZE))
        assertEquals(true, command.contains("\"id\":3"))
        val registration = HidDeviceProtocol.sensorRegistrationCommand()
        assertEquals(true, registration.contains("0x73"))
        assertEquals(true, registration.contains("0x76"))
        assertEquals(true, registration.contains("feature_reports"))
        assertEquals(true, registration.contains("[2,1,16,0,2,1,16,0]"))
        val reply = """{"id":3,"command":"send_set_report_reply","success":"true"}"""
        assertEquals(reply, HidDeviceProtocol.setReportReplyCommand())
        assertEquals(
            reply,
            HidDeviceProtocol.setReportReplyForOutputEvent("""{"eventId":13,"deviceId":3}""")
        )
        assertEquals(
            null,
            HidDeviceProtocol.setReportReplyForOutputEvent("""{"eventId":6,"deviceId":3}""")
        )
        assertEquals(
            null,
            HidDeviceProtocol.setReportReplyForOutputEvent("""{"eventId":13,"deviceId":1}""")
        )
    }
    @Test
    fun v2DigitalTriggersUseButtonsAndKeepAnalogAxesNeutral() {
        val v2 = packet(0L).copy(
            protocolVersion = 2,
            leftTriggerValue = 255,
            rightTriggerValue = 200,
            leftTriggerDigitalMode = true,
            rightTriggerDigitalMode = true,
            leftTriggerPressed = true,
            rightTriggerPressed = false
        )

        val report = HidReportEncoder.encodeExtended(
            v2,
            ExtendedControllerControls()
        )

        assertEquals(0x04, report[1].toInt() and 0x0C) // L2 only
        assertEquals(0, report[7].toInt() and 0xFF)
        assertEquals(0, report[8].toInt() and 0xFF)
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
