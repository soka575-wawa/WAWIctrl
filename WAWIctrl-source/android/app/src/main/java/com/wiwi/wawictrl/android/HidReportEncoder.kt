package com.wiwi.wawictrl.android

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Encodes the Android-compatible gamepad and dedicated HID sensor reports. */
object HidReportEncoder {
    /** Backwards-compatible adapter for the existing 3DCP v1 packet source. */
    fun encode(
        packet: ControllerPacket,
        tuning: ControllerTuningStore.Settings = ControllerTuningStore.current
    ): ByteArray = encodeState(ControllerInputState.fromPacket(packet, VirtualControlsState.snapshot()), tuning)

    internal fun encodeExtended(
        packet: ControllerPacket,
        extended: ExtendedControllerControls,
        tuning: ControllerTuningStore.Settings = ControllerTuningStore.current
    ): ByteArray = encodeState(ControllerInputState.fromPacket(packet, extended), tuning)

    internal fun encodeState(
        input: ControllerInputState,
        tuning: ControllerTuningStore.Settings = ControllerTuningStore.current
    ): ByteArray {
        val buttons = input.buttonMask and BUTTON_MASK
        val hat = input.hat.takeIf { it in 0..8 } ?: 8
        val report = ByteBuffer.allocate(HidDeviceProtocol.REPORT_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        report.put(1.toByte()) // Gamepad report ID.
        report.put(byteArrayOf(
            buttons.toByte(),
            (buttons ushr 8).toByte(),
            hat.toByte(),
            axis(input.leftStickX, invert = false, tuning.deadzonePercent, tuning.sensitivityPercent),
            axis(input.leftStickY, invert = true, tuning.deadzonePercent, tuning.sensitivityPercent),
            axis(input.rightStickX, invert = false, tuning.rightDeadzonePercent, tuning.rightSensitivityPercent),
            axis(input.rightStickY, invert = true, tuning.rightDeadzonePercent, tuning.rightSensitivityPercent),
            input.leftTrigger.coerceIn(0, 255).toByte(),
            input.rightTrigger.coerceIn(0, 255).toByte()
        ))
        return report.array()
    }

    /**
     * Standard HID Sensor Hub reports. Each sensor has its own report ID and
     * Physical collection. Payload: report ID, Ready state, Data Updated event,
     * then three signed 16-bit little-endian axes.
     */
    fun encodeSensors(packet: ControllerPacket): List<ByteArray> {
        val accel = if (packet.accelActive) {
            intArrayOf(packet.accelX, packet.accelY, packet.accelZ)
        } else intArrayOf(0, 0, 0)
        val gyro = if (packet.gyroActive) {
            intArrayOf(packet.gyroX, packet.gyroY, packet.gyroZ)
        } else intArrayOf(0, 0, 0)
        return listOf(
            encodeSensorReport(reportId = 1, values = accel, available = packet.accelActive),
            encodeSensorReport(reportId = 2, values = gyro, available = packet.gyroActive)
        )
    }

    /** Mark both sources unavailable when the virtual sensor hub is stopping. */
    fun neutralSensors(): List<ByteArray> = listOf(
        encodeSensorReport(reportId = 1, values = intArrayOf(0, 0, 0), available = false),
        encodeSensorReport(reportId = 2, values = intArrayOf(0, 0, 0), available = false)
    )

    private fun encodeSensorReport(
        reportId: Int,
        values: IntArray,
        available: Boolean
    ): ByteArray {
        val report = ByteBuffer.allocate(HidDeviceProtocol.SENSOR_REPORT_SIZE)
            .order(ByteOrder.LITTLE_ENDIAN)
        report.put(reportId.toByte())
        report.put(if (available) 2.toByte() else 3.toByte()) // Ready / Not Available.
        report.put(if (available) 4.toByte() else 2.toByte()) // Data Updated / State Changed.
        values.forEach { report.putShort(it.coerceIn(-32768, 32767).toShort()) }
        return report.array()
    }

    fun neutral(): ByteArray = encodeState(ControllerInputState())

    private fun axis(value: Int, invert: Boolean, deadzonePercent: Int, sensitivityPercent: Int): Byte {
        val normalized = value.coerceIn(-156, 156) / 156f
        val deadzone = deadzonePercent.coerceIn(0, 50) / 100f
        val magnitude = abs(normalized)
        val adjusted = if (magnitude <= deadzone) {
            0f
        } else {
            sign(normalized) * ((magnitude - deadzone) / (1f - deadzone))
        }
        val sensitivity = sensitivityPercent.coerceIn(50, 150) / 100f
        var scaled = (adjusted * sensitivity).coerceIn(-1f, 1f)
        if (invert) scaled = -scaled
        return (scaled * 127f).roundToInt().toByte()
    }

    // Existing controls, digital L2/R2, and the Guide/Home button in bit 12.
    private const val BUTTON_MASK = 0x1FFF
}
