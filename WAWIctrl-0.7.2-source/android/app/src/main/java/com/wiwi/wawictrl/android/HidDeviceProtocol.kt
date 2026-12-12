package com.wiwi.wawictrl.android

/**
 * Shared wire format for the Android HID shell command. Both Shizuku backends
 * must register exactly the same descriptor and send exactly the same reports.
 */
internal object HidDeviceProtocol {
    private val descriptor = intArrayOf(
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x05,       // Usage (Game Pad)
        0xA1, 0x01,       // Collection (Application)
        0x05, 0x09,       // Usage Page (Button)
        0x09, 0x01,       // Usage (Button 1: Android A)
        0x09, 0x02,       // Usage (Button 2: Android B)
        0x09, 0x04,       // Usage (Button 4: Android X)
        0x09, 0x05,       // Usage (Button 5: Android Y)
        0x09, 0x07,       // Usage (Button 7: Android L1)
        0x09, 0x08,       // Usage (Button 8: Android R1)
        0x09, 0x0B,       // Usage (Button 11: Select)
        0x09, 0x0C,       // Usage (Button 12: Start)
        0x15, 0x00,       // Logical Minimum (0)
        0x25, 0x01,       // Logical Maximum (1)
        0x75, 0x01,       // Report Size (1)
        0x95, 0x08,       // Report Count (8)
        0x81, 0x02,       // Input (Data, Variable, Absolute)
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x39,       // Usage (Hat Switch)
        0x15, 0x00,       // Logical Minimum (0)
        0x25, 0x07,       // Logical Maximum (7)
        0x35, 0x00,       // Physical Minimum (0)
        0x46, 0x3B, 0x01, // Physical Maximum (315)
        0x65, 0x14,       // Unit (Degrees)
        0x75, 0x04,       // Report Size (4)
        0x95, 0x01,       // Report Count (1)
        0x81, 0x42,       // Input (Data, Variable, Absolute, Null State)
        0x75, 0x04,       // Report Size (4)
        0x95, 0x01,       // Report Count (1)
        0x81, 0x03,       // Input (Constant)
        0x09, 0x30,       // Usage (X)
        0x09, 0x31,       // Usage (Y)
        0x15, 0x81,       // Logical Minimum (-127)
        0x25, 0x7F,       // Logical Maximum (127)
        0x75, 0x08,       // Report Size (8)
        0x95, 0x02,       // Report Count (2)
        0x81, 0x02,       // Input (Data, Variable, Absolute)
        0xC0              // End Collection
    )

    fun registrationCommand(): String {
        val descriptorJson = descriptor.joinToString(",") { "0x${it.toString(16)}" }
        return """{"id":1,"command":"register","name":"WAWIctrl Gamepad","vid":0x18d1,"pid":0x3d01,"bus":"bluetooth","descriptor":[$descriptorJson]}"""
    }

    fun reportCommand(report: ByteArray): String {
        require(report.size == 4) { "El informe HID debe medir 4 bytes." }
        val values = report.joinToString(",") { (it.toInt() and 0xFF).toString() }
        return """{"id":1,"command":"report","report":[$values]}"""
    }
}
