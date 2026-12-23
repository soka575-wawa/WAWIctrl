package com.wiwi.wawictrl.android

/**
 * Shared wire format for the Android HID shell command. Both Shizuku backends
 * must register exactly the same descriptor and send exactly the same reports.
 */
internal object HidDeviceProtocol {
    const val REPORT_SIZE = 9
    const val MOUSE_REPORT_SIZE = 3
    const val SENSOR_REPORT_SIZE = 12

    private val descriptor = intArrayOf(
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x05,       // Usage (Game Pad)
        0xA1, 0x01,       // Collection (Application)

        // Existing ten buttons keep their original report-bit positions.
        0x05, 0x09,       // Usage Page (Button)
        0x09, 0x01,       // Usage (Button 1: A)
        0x09, 0x02,       // Usage (Button 2: B)
        0x09, 0x04,       // Usage (Button 4: X)
        0x09, 0x05,       // Usage (Button 5: Y)
        0x09, 0x07,       // Usage (Button 7: L1)
        0x09, 0x08,       // Usage (Button 8: R1)
        0x09, 0x0B,       // Usage (Button 11: Select)
        0x09, 0x0C,       // Usage (Button 12: Start)
        0x09, 0x0E,       // Usage (Button 14: L3 / left stick click)
        0x09, 0x0F,       // Usage (Button 15: R3 / right stick click)
        // Append lower-trigger usages at report bits 10 and 11.
        // Linux HID gamepad mapping resolves Button 9/10 to BTN_TL2/BTN_TR2;
        // Android exposes these as KEYCODE_BUTTON_L2 / KEYCODE_BUTTON_R2.
        0x09, 0x09,       // Usage (Button 9: digital L2)
        0x09, 0x0A,       // Usage (Button 10: digital R2)
        // Guide/Home is Button 13 and occupies report bit 12.
        0x09, 0x0D,       // Usage (Button 13: Guide / Home)
        0x15, 0x00,       // Logical Minimum (0)
        0x25, 0x01,       // Logical Maximum (1)
        0x75, 0x01,       // Report Size (1)
        0x95, 0x0D,       // Report Count (13 buttons)
        0x81, 0x02,       // Input (Data, Variable, Absolute)
        0x75, 0x01,       // Report Size (1)
        0x95, 0x03,       // Report Count (3 padding bits)
        0x81, 0x03,       // Input (Constant)

        // Eight-way hat switch, with 8 as the centered/null state.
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

        // Left stick: X/Y. Right stick: Z/Rz, as mapped by Android.
        0x09, 0x30,       // Usage (X)
        0x09, 0x31,       // Usage (Y)
        0x09, 0x32,       // Usage (Z)
        0x09, 0x35,       // Usage (Rz)
        0x15, 0x81,       // Logical Minimum (-127)
        0x25, 0x7F,       // Logical Maximum (127)
        0x75, 0x08,       // Report Size (8)
        0x95, 0x04,       // Report Count (4 axes)
        0x81, 0x02,       // Input (Data, Variable, Absolute)

        // Analog triggers: Android CDD maps these usages to AXIS_LTRIGGER/RTRIGGER.
        0x05, 0x02,             // Usage Page (Simulation Controls)
        0x0A, 0xC5, 0x00,       // Usage (Left Trigger)
        0x0A, 0xC4, 0x00,       // Usage (Right Trigger)
        0x15, 0x00,             // Logical Minimum (0)
        0x26, 0xFF, 0x00,       // Logical Maximum (255)
        0x75, 0x08,             // Report Size (8)
        0x95, 0x02,             // Report Count (2 triggers)
        0x81, 0x02,             // Input (Data, Variable, Absolute)
        0xC0                    // End Collection
    )

    fun registrationCommand(): String {
        val descriptorJson = descriptor.joinToString(",") { "0x${it.toString(16)}" }
        return """{"id":1,"command":"register","name":"WAWIctrl Gamepad","vid":0x18d1,"pid":0x3d01,"bus":"bluetooth","descriptor":[$descriptorJson]}"""
    }

    private val mouseDescriptor = intArrayOf(
        0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, // Mouse application
        0x09, 0x01, 0xA1, 0x00,             // Pointer physical collection
        0x05, 0x09, 0x19, 0x01, 0x29, 0x02, // Buttons 1-2
        0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x02,
        0x81, 0x02, 0x75, 0x01, 0x95, 0x06, 0x81, 0x03,
        0x05, 0x01, 0x09, 0x30, 0x09, 0x31, // Relative X/Y
        0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x02,
        0x81, 0x06, 0xC0, 0xC0
    )

    fun mouseRegistrationCommand(): String {
        val descriptorJson = mouseDescriptor.joinToString(",") { "0x${it.toString(16)}" }
        return """{"id":2,"command":"register","name":"WAWIctrl Mouse","vid":0x18d1,"pid":0x3d02,"bus":"bluetooth","descriptor":[$descriptorJson]}"""
    }


    /*
     * Standard HID Sensor Usage Page (0x20). Each Physical collection is
     * independently recognized as a 3D accelerometer or gyrometer.
     */
    private val sensorDescriptor = intArrayOf(
        0x05, 0x20, 0x09, 0x01, 0xA1, 0x01, // Sensor Collection Application
        0x09, 0x73, 0xA1, 0x00,             // Motion: Accelerometer 3D Physical
        0x05, 0x20,
        0x16, 0x00, 0x80,                   // Logical Minimum (-32768)
        0x26, 0xFF, 0x7F,                   // Logical Maximum (32767)
        0x75, 0x10, 0x95, 0x01,             // 16-bit data fields
        0x0A, 0x53, 0x04, 0x81, 0x02,       // Acceleration Axis X
        0x0A, 0x54, 0x04, 0x81, 0x02,       // Acceleration Axis Y
        0x0A, 0x55, 0x04, 0x81, 0x02,       // Acceleration Axis Z
        // Feature report: reporting state, power state and interval (ms).
        0x0A, 0x16, 0x03, 0x15, 0x01, 0x25, 0x05, 0x75, 0x08, 0x95, 0x01, 0xB1, 0x02,
        0x0A, 0x19, 0x03, 0x15, 0x01, 0x25, 0x05, 0x75, 0x08, 0x95, 0x01, 0xB1, 0x02,
        0x0A, 0x0E, 0x03, 0x15, 0x01, 0x26, 0xE8, 0x03, 0x75, 0x10, 0x95, 0x01, 0xB1, 0x02,
        0xC0,
        0x09, 0x76, 0xA1, 0x00,             // Motion: Gyrometer 3D Physical
        0x05, 0x20,
        0x16, 0x00, 0x80,
        0x26, 0xFF, 0x7F,
        0x75, 0x10, 0x95, 0x01,
        0x0A, 0x57, 0x04, 0x81, 0x02,       // Angular Velocity X
        0x0A, 0x58, 0x04, 0x81, 0x02,       // Angular Velocity Y
        0x0A, 0x59, 0x04, 0x81, 0x02,       // Angular Velocity Z
        0x0A, 0x16, 0x03, 0x15, 0x01, 0x25, 0x05, 0x75, 0x08, 0x95, 0x01, 0xB1, 0x02,
        0x0A, 0x19, 0x03, 0x15, 0x01, 0x25, 0x05, 0x75, 0x08, 0x95, 0x01, 0xB1, 0x02,
        0x0A, 0x0E, 0x03, 0x15, 0x01, 0x26, 0xE8, 0x03, 0x75, 0x10, 0x95, 0x01, 0xB1, 0x02,
        0xC0,
        0xC0                                  // End Sensor Collection Application
    )

    fun sensorRegistrationCommand(): String {
        val descriptorJson = sensorDescriptor.joinToString(",") { "0x${it.toString(16)}" }
        return """{"id":3,"command":"register","name":"WAWIctrl Motion Sensors","vid":0x18d1,"pid":0x3d03,"bus":"bluetooth","descriptor":[${descriptorJson}],"feature_reports":[{"id":0,"data":[2,1,16,0,2,1,16,0]}]}"""
    }

    fun setReportReplyCommand(success: Boolean = true): String =
        """{"id":3,"command":"send_set_report_reply","success":"$success"}"""

    fun setReportReplyForOutputEvent(message: String): String? {
        fun intField(name: String): Int? {
            val match = Regex("\\\"$name\\\"\\s*:\\s*(-?\\d+)").find(message) ?: return null
            return match.groupValues[1].toIntOrNull()
        }
        return if (intField("eventId") == 13 && intField("deviceId") == 3) {
            setReportReplyCommand()
        } else {
            null
        }
    }

    fun reportCommand(report: ByteArray): String {
        val deviceId = when (report.size) {
            REPORT_SIZE -> 1
            MOUSE_REPORT_SIZE -> 2
            SENSOR_REPORT_SIZE -> 3
            else -> throw IllegalArgumentException("Longitud de informe HID no reconocida: ${report.size}.")
        }
        val values = report.joinToString(",") { (it.toInt() and 0xFF).toString() }
        return """{"id":$deviceId,"command":"report","report":[$values]}"""
    }
}
