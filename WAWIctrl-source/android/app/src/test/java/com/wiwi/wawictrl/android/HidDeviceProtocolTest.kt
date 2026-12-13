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
    }

    @Test
    fun reportCommandSerializesNineByteReportsAsUnsignedValues() {
        assertEquals(
            """{"id":1,"command":"report","report":[0,255,128,127,254,1,2,3,255]}""",
            HidDeviceProtocol.reportCommand(byteArrayOf(0, -1, -128, 127, -2, 1, 2, 3, -1))
        )
    }

    @Test
    fun reportCommandRejectsIncorrectReportLength() {
        try {
            HidDeviceProtocol.reportCommand(byteArrayOf(0, 8, 0, 0))
            throw AssertionError("Expected a nine-byte report check.")
        } catch (expected: IllegalArgumentException) {
            assertEquals("El informe HID debe medir 9 bytes.", expected.message)
        }
    }
}
