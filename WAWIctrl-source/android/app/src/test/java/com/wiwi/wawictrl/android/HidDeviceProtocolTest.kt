package com.wiwi.wawictrl.android

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HidDeviceProtocolTest {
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
        assertTrue(sensors.contains("""{"id":1,"data":[1,1,1,1,1,0,16,0,0,0,0,0,255,127,1,128]}"""))
        assertTrue(sensors.contains("""{"id":2,"data":[2,1,1,1,1,0,16,0,0,0,0,0,255,127,1,128]}"""))
        assertArrayEquals(byteArrayOf(1, 1, 1, 1, 1, 0, 16, 0, 0, 0, 0, 0, 255, 127, 1, 128), HidDeviceProtocol.sensorFeatureReport(1))
        assertArrayEquals(byteArrayOf(2, 1, 1, 1, 1, 0, 16, 0, 0, 0, 0, 0, 255, 127, 1, 128), HidDeviceProtocol.sensorFeatureReport(2))
        assertEquals(HidDeviceProtocol.SENSOR_FEATURE_REPORT_SIZE, HidDeviceProtocol.sensorFeatureReport(1).size)
        assertTrue(sensors.contains("0xa,0x16,0x3")) // Reporting State property.
        assertTrue(sensors.contains("0xa,0x19,0x3")) // Power State property.
        assertTrue(sensors.contains("0xa,0x1,0x2")) // Sensor State property.
        assertTrue(sensors.contains("0xa,0x3,0x3")) // Sensor Status property.
        assertTrue(sensors.contains("0xa,0x52,0x14")) // Accelerometer change sensitivity.
        assertTrue(sensors.contains("0xa,0x56,0x14")) // Gyrometer change sensitivity.
        assertTrue(sensors.contains("0xa,0x52,0x24")) // Accelerometer maximum.
        assertTrue(sensors.contains("0xa,0x56,0x34")) // Gyrometer minimum.
        assertTrue(sensors.contains("0x25,0x5")) // Six defined sensor event selectors.
        assertTrue(sensors.contains("0x81,0x0")) // State and event are data input fields.
        assertTrue(sensors.contains("0xa,0x53,0x4")) // Accelerometer X.
        assertTrue(sensors.contains("0xa,0x57,0x4")) // Gyrometer X.

        val mouse = HidDeviceProtocol.mouseRegistrationCommand()
        assertTrue(mouse.contains("WAWIctrl Mouse"))
        assertTrue(mouse.contains("\"id\":2"))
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
