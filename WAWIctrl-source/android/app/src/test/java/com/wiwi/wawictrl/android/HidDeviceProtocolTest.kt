package com.wiwi.wawictrl.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HidDeviceProtocolTest {
    @Test
    fun registrationCommandDeclaresTheExpandedAndroidGamepadUsages() {
        val command = HidDeviceProtocol.registrationCommand()

        assertTrue(command.startsWith("""{"id":1,"command":"register"""))
        assertTrue(command.contains("WAWIctrl Gamepad"))
        assertTrue(command.contains("0x18d1"))
        assertTrue(command.contains("0x3d01"))
        assertTrue(command.contains("0x5,0x1"))
        assertTrue(command.contains("0x9,0xe")) // L3
        assertTrue(command.contains("0x9,0xf")) // R3
        assertTrue(command.contains("0x9,0x32")) // Right stick X (Z)
        assertTrue(command.contains("0x9,0x35")) // Right stick Y (Rz)
        assertTrue(command.contains("0x5,0x2")) // Simulation Controls page
        assertTrue(command.contains("0xa,0xc5,0x0")) // Left trigger
        assertTrue(command.contains("0xa,0xc4,0x0")) // Right trigger
        assertTrue(command.contains("0x9,0x33")) // Gyro X (Rx)
        assertTrue(command.contains("0x9,0x34")) // Gyro Y (Ry)
        assertTrue(command.contains("0x9,0x36")) // Gyro Z (Slider), not duplicated Z/Rz
        assertTrue(command.contains("0x9,0x37")) // Accelerometer X (Dial)
        assertTrue(command.contains("0x9,0x38")) // Accelerometer Y (Wheel)
        assertTrue(command.contains("0x9,0x40")) // Accelerometer Z (Vx)
        assertTrue(command.contains("0x95,0x6")) // Six motion axes
        val mouse = HidDeviceProtocol.mouseRegistrationCommand()
        assertTrue(mouse.contains("WAWIctrl Mouse"))
        assertTrue(mouse.contains("\"id\":2"))
    }

    @Test
    fun reportCommandSerializesExtendedReportsAsUnsignedValues() {
        assertEquals(
            """{"id":1,"command":"report","report":[0,255,128,127,254,1,2,3,255,0,0,0,0,0,0,0,0,0,0,0,0]}""",
            HidDeviceProtocol.reportCommand(ByteArray(21).also {
                it[0] = 0; it[1] = -1; it[2] = -128; it[3] = 127; it[4] = -2
                it[5] = 1; it[6] = 2; it[7] = 3; it[8] = -1
            })
        )
    }

    @Test
    fun reportCommandRejectsIncorrectReportLength() {
        try {
            HidDeviceProtocol.reportCommand(byteArrayOf(0, 8, 0, 0))
            throw AssertionError("Expected a nine-byte report check.")
        } catch (expected: IllegalArgumentException) {
            assertEquals("Longitud de informe HID no reconocida: 4.", expected.message)
        }
    }
}
