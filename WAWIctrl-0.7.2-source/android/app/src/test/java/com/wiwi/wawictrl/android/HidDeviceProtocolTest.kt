package com.wiwi.wawictrl.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HidDeviceProtocolTest {
    @Test
    fun registrationCommandKeepsTheExistingVirtualGamepadIdentityAndDescriptor() {
        val command = HidDeviceProtocol.registrationCommand()

        assertTrue(command.startsWith("""{"id":1,"command":"register""""))
        assertTrue(command.contains("WAWIctrl Gamepad"))
        assertTrue(command.contains("0x18d1"))
        assertTrue(command.contains("0x3d01"))
        assertTrue(command.contains("0x05,0x1"))
    }

    @Test
    fun reportCommandSerializesUnsignedFourByteReports() {
        assertEquals(
            """{"id":1,"command":"report","report":[0,255,128,127]}""",
            HidDeviceProtocol.reportCommand(byteArrayOf(0, -1, -128, 127))
        )
    }

    @Test
    fun reportCommandRejectsIncorrectReportLength() {
        try {
            HidDeviceProtocol.reportCommand(byteArrayOf(0, 8, 0))
            throw AssertionError("Expected a four-byte report check.")
        } catch (expected: IllegalArgumentException) {
            assertEquals("El informe HID debe medir 4 bytes.", expected.message)
        }
    }
}
