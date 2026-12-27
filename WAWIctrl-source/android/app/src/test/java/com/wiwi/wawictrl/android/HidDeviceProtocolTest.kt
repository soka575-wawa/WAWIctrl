package com.wiwi.wawictrl.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HidDeviceProtocolTest {
    @Test
    fun registrationContainsOnlyGamepadAndMouseDevices() {
        val gamepad = HidDeviceProtocol.registrationCommand()
        assertTrue(gamepad.startsWith("{\"id\":1,\"command\":\"register\""))
        assertTrue(gamepad.contains("WAWIctrl Gamepad"))
        assertTrue(gamepad.contains("0x18d1"))
        assertTrue(gamepad.contains("0x3d01"))
        assertTrue(gamepad.contains("0x9,0xe"))
        assertTrue(gamepad.contains("0x9,0xf"))
        assertTrue(gamepad.contains("0xa,0xc5,0x0"))
        assertTrue(gamepad.contains("0xa,0xc4,0x0"))
        assertEquals(10, HidDeviceProtocol.REPORT_SIZE)

        val mouse = HidDeviceProtocol.mouseRegistrationCommand()
        assertTrue(mouse.contains("WAWIctrl Mouse"))
        assertTrue(mouse.contains("\"id\":2"))
    }

    @Test
    fun buttonUsageOrderMatchesTheThirteenReportBits() {
        val command = HidDeviceProtocol.registrationCommand()
        val descriptorText = command.substringAfter("\"descriptor\":[", missingDelimiterValue = "")
            .substringBefore("]")
        val bytes = Regex("0x([0-9a-f]+)")
            .findAll(descriptorText)
            .map { it.groupValues[1].toInt(16) }
            .toList()
        val buttonPage = bytes.windowed(2).indexOfFirst { it == listOf(0x05, 0x09) }
        assertTrue(buttonPage >= 0)
        val buttonUsageEnd = bytes.indices.drop(buttonPage + 2)
            .first { index -> index + 1 < bytes.size && bytes[index] == 0x15 && bytes[index + 1] == 0x00 }
        val usages = bytes.subList(buttonPage + 2, buttonUsageEnd)
            .chunked(2)
            .filter { it.size == 2 && it[0] == 0x09 }
            .map { it[1] }

        assertEquals(
            listOf(1, 2, 4, 5, 7, 8, 11, 12, 14, 15, 9, 10, 13),
            usages
        )
    }

    @Test
    fun reportCommandRoutesGamepadAndMouseAndSerializesUnsignedBytes() {
        val gamepad = byteArrayOf(1, 0, -1, -128, 127, -2, 1, 2, 3, -1)
        assertEquals(
            """{"id":1,"command":"report","report":[1,0,255,128,127,254,1,2,3,255]}""",
            HidDeviceProtocol.reportCommand(gamepad)
        )
        assertTrue(HidDeviceProtocol.reportCommand(byteArrayOf(0, 1, 2))
            .startsWith("{\"id\":2,\"command\":\"report\""))
    }

    @Test
    fun reportCommandRejectsUnknownGamepadIdAndIncorrectLength() {
        try {
            HidDeviceProtocol.reportCommand(ByteArray(10))
            throw AssertionError("Expected unknown gamepad report ID.")
        } catch (expected: IllegalArgumentException) {
            assertEquals("ID de informe de mando no reconocido.", expected.message)
        }
        try {
            HidDeviceProtocol.reportCommand(byteArrayOf(0, 8, 0, 0))
            throw AssertionError("Expected unsupported report size.")
        } catch (expected: IllegalArgumentException) {
            assertEquals("Longitud de informe HID no reconocida: 4.", expected.message)
        }
    }
}
