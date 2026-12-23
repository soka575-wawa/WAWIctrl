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
            assertEquals(expectedReportBits, report[1].toInt() and 0xFF)
        }
    }

    @Test
    fun mapsHomeGuideButtonToTheThirteenthHidButton() {
        val v2 = packet(1L shl 18).copy(protocolVersion = 2)
        val report = HidReportEncoder.encode(v2)
        assertEquals(0x10, report[2].toInt() and 0xFF)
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
        assertEquals(81, report[4].toInt()) // Circle Pad uses 100% sensitivity.
        assertEquals(-81, report[5].toInt())
        assertEquals(122, report[6].toInt()) // Right stick has independent tuning.
        assertEquals(-122, report[7].toInt())
    }

    @Test
    fun mapsL3AndR3ToTheSecondButtonByte() {
        val report = HidReportEncoder.encodeExtended(
            packet(0L),
            extended = ExtendedControllerControls(leftStickClick = true, rightStickClick = true)
        )
        assertEquals(0x03, report[2].toInt() and 0xFF)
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
            assertEquals(expectedHat, report[3].toInt() and 0xFF)
        }
    }

    @Test
    fun cancelsOpposingHorizontalDirectionsWithoutReversingThem() {
        val horizontalConflict = (1L shl 10) or (1L shl 11)
        assertEquals(8, HidReportEncoder.encode(packet(horizontalConflict))[3].toInt() and 0xFF)

        val upWithHorizontalConflict = horizontalConflict or (1L shl 8)
        assertEquals(0, HidReportEncoder.encode(packet(upWithHorizontalConflict))[3].toInt() and 0xFF)
    }

    @Test
    fun neutralGamepadReportHasAllButtonsReleasedCenteredSticksNeutralHatAndTriggers() {
        assertArrayEquals(
            byteArrayOf(1, 0, 0, 8, 0, 0, 0, 0, 0, 0),
            HidReportEncoder.neutral()
        )
    }

    @Test
    fun leftStickAxesAreClampedAndVerticalAxisIsInverted() {
        val report = HidReportEncoder.encode(packet(0L, circleX = 999, circleY = 999))
        assertEquals(127, report[4].toInt())
        assertEquals(-127, report[5].toInt())
    }

    @Test
    fun rightStickAxesAreClampedAndVerticalAxisIsInverted() {
        val report = HidReportEncoder.encodeExtended(
            packet(0L),
            extended = ExtendedControllerControls(rightStickX = 999, rightStickY = 999)
        )
        assertEquals(127, report[6].toInt())
        assertEquals(-127, report[7].toInt())
    }

    @Test
    fun triggersAreClampedToUnsignedByteRange() {
        val report = HidReportEncoder.encodeExtended(
            packet(0L),
            extended = ExtendedControllerControls(leftTrigger = -10, rightTrigger = 300)
        )
        assertEquals(0, report[8].toInt() and 0xFF)
        assertEquals(255, report[9].toInt() and 0xFF)
    }


    @Test
    fun floatingControlsExtendThe3dsPacketIntoTheTenByteReport() {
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

            assertEquals(1, report[1].toInt() and 0xFF) // Original 3DS A button remains intact.
            assertEquals(0x03, report[2].toInt() and 0x03) // L3 + R3.
            assertEquals(127, report[6].toInt()) // Right stick X.
            assertEquals(127, report[7].toInt()) // Right stick Y with HID inversion.
            assertEquals(255, report[8].toInt() and 0xFF) // L2 pressed.
            assertEquals(128, report[9].toInt() and 0xFF) // R2 value.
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

        assertEquals(0x03, report[2].toInt() and 0x03) // L3 + R3
        assertEquals(127, report[6].toInt()) // Right stick X
        assertEquals(127, report[7].toInt()) // Right stick Y after inversion
        assertEquals(192, report[8].toInt() and 0xFF)
        assertEquals(64, report[9].toInt() and 0xFF)
    }

    @Test
    fun v3MotionValuesUseTwoStandardSensorReports() {
        val motion = packet(0L).copy(protocolVersion = 3, gyroActive = true, accelActive = true,
            gyroX = 2, gyroY = -1, gyroZ = 3, accelX = -400, accelY = 500, accelZ = -600)
        val gamepadReport = HidReportEncoder.encode(motion)
        val sensorReports = HidReportEncoder.encodeSensors(motion)
        val accel = sensorReports[0]
        val gyro = sensorReports[1]
        fun axis(report: ByteArray, offset: Int): Int =
            ((report[offset].toInt() and 0xFF) or
                ((report[offset + 1].toInt() and 0xFF) shl 8)).toShort().toInt()

        assertEquals(10, gamepadReport.size)
        assertEquals(1, gamepadReport[0].toInt() and 0xFF)
        assertEquals(2, sensorReports.size)
        assertEquals(9, accel.size)
        assertEquals(9, gyro.size)
        assertEquals(1, accel[0].toInt() and 0xFF)
        assertEquals(1, accel[1].toInt() and 0xFF) // Ready selector index.
        assertEquals(3, accel[2].toInt() and 0xFF) // Data Updated selector index.
        assertEquals(-781, axis(accel, 3)) // -400 raw -> milli-g.
        assertEquals(977, axis(accel, 5)) // 500 raw -> milli-g.
        assertEquals(-1172, axis(accel, 7)) // -600 raw -> milli-g.
        assertEquals(2, gyro[0].toInt() and 0xFF)
        assertEquals(1, gyro[1].toInt() and 0xFF)
        assertEquals(3, gyro[2].toInt() and 0xFF)
        assertEquals(1, axis(gyro, 3)) // 2 raw -> ~1.39 deci-deg/s.
        assertEquals(-1, axis(gyro, 5)) // -1 raw -> ~-0.70 deci-deg/s.
        assertEquals(2, axis(gyro, 7)) // 3 raw -> ~2.09 deci-deg/s.
    }

    @Test
    fun sensorAxesRespectTheDescriptorSignedSixteenBitLogicalRange() {
        val motion = packet(0L).copy(
            protocolVersion = 3,
            accelActive = true,
            gyroActive = true,
            accelX = -32768,
            accelY = 32767,
            accelZ = -32768,
            gyroX = 32767,
            gyroY = -32768,
            gyroZ = 32767
        )
        val reports = HidReportEncoder.encodeSensors(motion)

        fun axis(report: ByteArray, offset: Int): Int =
            ((report[offset].toInt() and 0xFF) or
                ((report[offset + 1].toInt() and 0xFF) shl 8)).toShort().toInt()

        assertEquals(-32767, axis(reports[0], 3))
        assertEquals(32767, axis(reports[0], 5))
        assertEquals(-32767, axis(reports[0], 7))
        assertEquals(22794, axis(reports[1], 3)) // Gyroscope values are scaled to deci-deg/s.
        assertEquals(-22795, axis(reports[1], 5))
        assertEquals(22794, axis(reports[1], 7))
    }

    @Test
    fun disabledMotionSourcesAreNotAdvertisedAsValidZeroReadings() {
        val motion = packet(0L).copy(protocolVersion = 3, gyroActive = false, accelActive = false,
            gyroX = 1000, accelZ = 2000)
        val actual = HidReportEncoder.encodeSensors(motion)
        val neutral = HidReportEncoder.neutralSensors()
        assertEquals(2, actual.size)
        for (report in actual) {
            assertEquals(2, report[1].toInt() and 0xFF) // Not Available selector index.
            assertEquals(1, report[2].toInt() and 0xFF) // State Changed selector index.
        }
        assertArrayEquals(neutral[0], actual[0])
        assertArrayEquals(neutral[1], actual[1])
    }

    @Test
    fun accelerometerAndGyrometerEnableFlagsAreIndependent() {
        val accelOnly = packet(0L).copy(
            protocolVersion = 3, accelActive = true, gyroActive = false,
            accelX = 120, gyroX = 900
        )
        val gyroOnly = packet(0L).copy(
            protocolVersion = 3, accelActive = false, gyroActive = true,
            accelX = 120, gyroX = 900
        )

        val accelReport = HidReportEncoder.encodeSensors(accelOnly)
        val gyroReport = HidReportEncoder.encodeSensors(gyroOnly)
        fun axisX(report: ByteArray): Int =
            ((report[3].toInt() and 0xFF) or ((report[4].toInt() and 0xFF) shl 8)).toShort().toInt()
        assertEquals(234, axisX(accelReport[0]))
        assertEquals(0, axisX(accelReport[1]))
        assertEquals(0, axisX(gyroReport[0]))
        assertEquals(626, axisX(gyroReport[1]))
        assertEquals(1, accelReport[0][1].toInt() and 0xFF) // Accelerometer Ready.
        assertEquals(3, accelReport[0][2].toInt() and 0xFF) // Accelerometer Data Updated.
        assertEquals(2, accelReport[1][1].toInt() and 0xFF) // Gyrometer Not Available.
        assertEquals(1, accelReport[1][2].toInt() and 0xFF) // Gyrometer State Changed.
        assertEquals(2, gyroReport[0][1].toInt() and 0xFF) // Accelerometer Not Available.
        assertEquals(1, gyroReport[0][2].toInt() and 0xFF) // Accelerometer State Changed.
        assertEquals(1, gyroReport[1][1].toInt() and 0xFF) // Gyrometer Ready.
        assertEquals(3, gyroReport[1][2].toInt() and 0xFF) // Gyrometer Data Updated.
    }

    @Test
    fun sensorHidCommandUsesTheThirdDeviceId() {
        val command = HidDeviceProtocol.reportCommand(byteArrayOf(1, 0, 0, 0, 0, 0, 0, 0, 0))
        assertEquals(true, command.contains("\"id\":3"))
        val registration = HidDeviceProtocol.sensorRegistrationCommand()
        assertEquals(true, registration.contains("0x73"))
        assertEquals(true, registration.contains("0x76"))
        assertEquals(true, registration.contains("feature_reports"))
        assertEquals(true, registration.contains("""{"id":1,"data":[1,1,1,1,0,0,0,0,16,0,0,0,0,0]}"""))
        assertEquals(true, registration.contains("""{"id":2,"data":[2,1,1,1,0,0,0,0,16,0,0,0,0,0]}"""))
        assertEquals(HidDeviceProtocol.SENSOR_FEATURE_REPORT_SIZE, HidDeviceProtocol.sensorFeatureReport(2).size)
        assertEquals(14, HidDeviceProtocol.sensorFeatureReport(1).size)
        val successReply = """{"id":3,"command":"send_set_report_reply","success":"true"}"""
        val failureReply = """{"id":3,"command":"send_set_report_reply","success":"false"}"""
        assertEquals(successReply, HidDeviceProtocol.setReportReplyCommand())
        // UHID_SET_REPORT payload excludes the Report ID and both cache entries must track it.
        val event = """{"eventId":13,"deviceId":3,"reportType":0,"reportData":[1,1,1,0,0,0,0,16,0,0,0,0,0]}"""
        val commands = HidDeviceProtocol.setReportCommandsForOutputEvent(event)!!
        assertEquals(3, commands.size)
        assertEquals("""{"id":3,"command":"set_get_report_response","report":[1,1,1,1,0,0,0,0,16,0,0,0,0,0]}""", commands[0])
        assertEquals("""{"id":3,"command":"set_get_report_response","report":[2,1,1,1,0,0,0,0,16,0,0,0,0,0]}""", commands[1])
        assertEquals(successReply, commands[2])
        assertEquals(
            listOf(failureReply),
            HidDeviceProtocol.setReportCommandsForOutputEvent(
                """{"eventId":13,"deviceId":3,"reportType":0,"reportData":[1,1,1,0,0,0,0,8,0,0,0,0,0]}"""
            )
        )
        assertEquals(
            listOf(failureReply),
            HidDeviceProtocol.setReportCommandsForOutputEvent(
                """{"eventId":13,"deviceId":3,"reportType":1,"reportData":[1,1,1,0,0,0,0,16,0,0,0,0,0]}"""
            )
        )
        assertEquals(
            null,
            HidDeviceProtocol.setReportCommandsForOutputEvent("""{"eventId":6,"deviceId":3}""")
        )
        assertEquals(
            null,
            HidDeviceProtocol.setReportCommandsForOutputEvent(
                """{"eventId":13,"deviceId":1,"reportType":0,"reportData":[1,1,1,0,0,0,0,16,0,0,0,0,0]}"""
            )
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

        assertEquals(0x04, report[2].toInt() and 0x0C) // L2 only
        assertEquals(0, report[8].toInt() and 0xFF)
        assertEquals(0, report[9].toInt() and 0xFF)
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
