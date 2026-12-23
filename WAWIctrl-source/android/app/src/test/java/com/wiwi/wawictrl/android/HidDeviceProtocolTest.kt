package com.wiwi.wawictrl.android

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HidDeviceProtocolTest {
    /**
     * Parses the short HID items used by our descriptor and returns report bit
     * counts keyed by (report ID, main item type): Input=1, Output=2, Feature=3.
     */
    private fun sensorDescriptorReportBits(registration: String): Map<Pair<Int, Int>, Int> {
        val descriptorText = Regex("\\\"descriptor\\\"\\s*:\\s*\\[([^]]+)]")
            .find(registration)?.groupValues?.get(1)
            ?: error("Sensor descriptor array is missing from the registration command.")
        val bytes = descriptorText.split(',')
            .map { it.trim().removePrefix("0x").toInt(16) }

        val reportBits = mutableMapOf<Pair<Int, Int>, Int>()
        val globalStack = mutableListOf<Triple<Int, Int, Int>>()
        var reportSize = 0
        var reportCount = 0
        var reportId = 0
        var cursor = 0

        while (cursor < bytes.size) {
            val prefix = bytes[cursor++]
            if (prefix == 0xFE) {
                error("Long HID items are not expected in the sensor descriptor.")
            }
            val encodedSize = prefix and 0x03
            val itemSize = if (encodedSize == 3) 4 else encodedSize
            val itemType = (prefix ushr 2) and 0x03
            val itemTag = (prefix ushr 4) and 0x0F
            require(cursor + itemSize <= bytes.size) { "Truncated HID descriptor item." }

            var value = 0
            repeat(itemSize) { index ->
                value = value or (bytes[cursor++ ] shl (index * 8))
            }

            if (itemType == 1) {
                when (itemTag) {
                    7 -> reportSize = value
                    8 -> reportId = value
                    9 -> reportCount = value
                    10 -> globalStack.add(Triple(reportSize, reportCount, reportId))
                    11 -> {
                        val previous = globalStack.removeAt(globalStack.lastIndex)
                        reportSize = previous.first
                        reportCount = previous.second
                        reportId = previous.third
                    }
                }
            } else if (itemType == 0) {
                val reportType = when (itemTag) {
                    8 -> 1 // Input
                    9 -> 2 // Output
                    11 -> 3 // Feature
                    else -> 0
                }
                if (reportType != 0) {
                    val key = reportId to reportType
                    reportBits[key] = (reportBits[key] ?: 0) + reportSize * reportCount
                }
            }
        }
        return reportBits
    }

    @Test
    fun registrationSeparatesGamepadAndStandardMotionSensorHub() {
        val gamepad = HidDeviceProtocol.registrationCommand()

        assertTrue(gamepad.startsWith("{\"id\":1,\"command\":\"register\""))
        assertTrue(gamepad.contains("WAWIctrl Gamepad"))
        assertTrue(gamepad.contains("0x18d1"))
        assertTrue(gamepad.contains("0x3d01"))
        assertTrue(gamepad.contains("0x5,0x1")) // Generic Desktop
        assertTrue(gamepad.contains("0x85,0x1")) // Gamepad report ID
        assertTrue(gamepad.contains("0x9,0xe")) // L3
        assertTrue(gamepad.contains("0x9,0xf")) // R3
        assertTrue(gamepad.contains("0x9,0x32")) // Right stick X (Z)
        assertTrue(gamepad.contains("0x9,0x35")) // Right stick Y (Rz)
        assertTrue(gamepad.contains("0x5,0x2")) // Simulation Controls
        assertTrue(gamepad.contains("0xa,0xc5,0x0")) // Left trigger
        assertTrue(gamepad.contains("0xa,0xc4,0x0")) // Right trigger
        assertEquals(false, gamepad.contains("0x9,0x33")) // Sensors are not disguised as gamepad axes.
        assertEquals(10, HidDeviceProtocol.REPORT_SIZE)

        val sensors = HidDeviceProtocol.sensorRegistrationCommand()
        assertTrue(sensors.contains("WAWIctrl Motion Sensors"))
        assertTrue(sensors.contains("\"id\":3"))
        assertTrue(sensors.contains("0x5,0x20,0x9,0x1,0xa1,0x1")) // Sensor Collection Application
        assertTrue(sensors.contains("0x9,0x73")) // Accelerometer 3D
        assertTrue(sensors.contains("0x9,0x76")) // Gyrometer 3D
        assertTrue(sensors.contains("0x85,0x1")) // Accelerometer report ID
        assertTrue(sensors.contains("0x85,0x2")) // Gyrometer report ID
        assertTrue(sensors.contains("feature_reports"))
        assertTrue(sensors.contains("""{"id":1,"data":[1,1,1,1,0,0,0,0,16,0,0,0,0,0]}"""))
        assertTrue(sensors.contains("""{"id":2,"data":[2,1,1,1,0,0,0,0,16,0,0,0,0,0]}"""))
        assertArrayEquals(byteArrayOf(1, 1, 1, 1, 0, 0, 0, 0, 16, 0, 0, 0, 0, 0), HidDeviceProtocol.sensorFeatureReport(1))
        assertArrayEquals(byteArrayOf(2, 1, 1, 1, 0, 0, 0, 0, 16, 0, 0, 0, 0, 0), HidDeviceProtocol.sensorFeatureReport(2))
        assertEquals(HidDeviceProtocol.SENSOR_FEATURE_REPORT_SIZE, HidDeviceProtocol.sensorFeatureReport(1).size)
        assertTrue(sensors.contains("0xa,0x16,0x3")) // Reporting State feature.
        assertTrue(sensors.contains("0xa,0x19,0x3")) // Power State feature.
        assertTrue(sensors.contains("0xa,0x1,0x2,0x15,0x0,0x25,0x6")) // Sensor State is an Input selector array, not a Feature.
        assertTrue(sensors.contains("0xa,0x3,0x3")) // 32-bit Sensor Status feature.
        assertTrue(sensors.contains("0xa,0xe,0x3")) // Report Interval feature.
        assertTrue(sensors.contains("0xa,0xf,0x3")) // Change Sensitivity Absolute feature.
        assertEquals(2, Regex("0x66,0x1,0x10,0x55,0xd,0xb1,0x2").findAll(sensors).count()) // Interval in ms.
        assertTrue(sensors.contains("0x65,0x0,0x55,0xd")) // Acceleration in milli-g, Unit=0.
        assertTrue(sensors.contains("0x65,0x0,0x55,0xf")) // Angular velocity in deci-deg/s, Unit=0.
        assertTrue(sensors.contains("0x15,0x0,0x25,0x2")) // Connection selectors 0..2.
        assertTrue(sensors.contains("0x15,0x0,0x25,0x5")) // Reporting and power selectors 0..5.
        assertTrue(sensors.contains("0x15,0x0,0x25,0x6")) // Sensor State selectors 0..6.
        assertTrue(sensors.contains("0x15,0x0,0x25,0x10")) // Sensor Event selectors 0..16.
        assertTrue(sensors.contains("0xa,0x53,0x4")) // Accelerometer X.
        assertTrue(sensors.contains("0xa,0x57,0x4")) // Gyrometer X.

        val mouse = HidDeviceProtocol.mouseRegistrationCommand()
        assertTrue(mouse.contains("WAWIctrl Mouse"))
        assertTrue(mouse.contains("\"id\":2"))
    }

    @Test
    fun sensorDescriptorReportSizesMatchTheEncodedReports() {
        val registration = HidDeviceProtocol.sensorRegistrationCommand()
        val reportBits = sensorDescriptorReportBits(registration)

        // The Report ID is added as one byte to each of these payload bit counts.
        assertEquals(64, reportBits[1 to 1])   // Accelerometer: 8 data bytes.
        assertEquals(104, reportBits[1 to 3]) // Accelerometer: 13 feature bytes.
        assertEquals(64, reportBits[2 to 1])   // Gyrometer: 8 data bytes.
        assertEquals(104, reportBits[2 to 3]) // Gyrometer: 13 feature bytes.
        assertEquals(setOf(1 to 1, 1 to 3, 2 to 1, 2 to 3), reportBits.keys)

        assertEquals(9, HidDeviceProtocol.SENSOR_REPORT_SIZE)
        assertEquals(14, HidDeviceProtocol.SENSOR_FEATURE_REPORT_SIZE)
        assertEquals(HidDeviceProtocol.SENSOR_REPORT_SIZE, 1 + reportBits[1 to 1]!! / 8)
        assertEquals(HidDeviceProtocol.SENSOR_FEATURE_REPORT_SIZE, 1 + reportBits[1 to 3]!! / 8)
    }

    @Test
    fun reportCommandRoutesEachHidReportAndSerializesUnsignedValues() {
        val gamepadReport = byteArrayOf(1, 0, -1, -128, 127, -2, 1, 2, 3, -1)
        assertEquals(
            """{"id":1,"command":"report","report":[1,0,255,128,127,254,1,2,3,255]}""",
            HidDeviceProtocol.reportCommand(gamepadReport)
        )
        assertTrue(HidDeviceProtocol.reportCommand(byteArrayOf(1, 0, 0, 0, 0, 0, 0, 0, 0)).startsWith("{\"id\":3,\"command\":\"report\""))
        assertTrue(HidDeviceProtocol.reportCommand(ByteArray(3)).startsWith("{\"id\":2,\"command\":\"report\""))
    }

    @Test
    fun reportCommandRoutesBothSensorReportIdsAndRejectsUnknownIds() {
        val gyroReport = byteArrayOf(2, 1, 3, 0, 0, 0, 0, 0, 0)
        assertTrue(HidDeviceProtocol.reportCommand(gyroReport).startsWith("{\"id\":3"))

        try {
            HidDeviceProtocol.reportCommand(byteArrayOf(0, 1, 3, 0, 0, 0, 0, 0, 0))
            throw AssertionError("Expected an unknown sensor report ID check.")
        } catch (expected: IllegalArgumentException) {
            assertEquals("ID de informe de sensor no reconocido.", expected.message)
        }
    }

    @Test
    fun reportCommandRejectsIncorrectReportLength() {
        try {
            HidDeviceProtocol.reportCommand(byteArrayOf(0, 8, 0, 0))
            throw AssertionError("Expected an unsupported report size check.")
        } catch (expected: IllegalArgumentException) {
            assertEquals("Longitud de informe HID no reconocida: 4.", expected.message)
        }
    }
}
