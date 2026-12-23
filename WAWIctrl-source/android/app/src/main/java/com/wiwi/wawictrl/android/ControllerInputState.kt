package com.wiwi.wawictrl.android

/**
 * Source-independent gamepad state consumed by the virtual HID encoder.
 * v1 uses the Android floating controls for extended inputs.
 * v2 carries the extended controls directly from the 3DS.
 */
internal data class ControllerInputState(
    val buttonMask: Int = 0,
    val hat: Int = 8,
    val leftStickX: Int = 0,
    val leftStickY: Int = 0,
    val rightStickX: Int = 0,
    val rightStickY: Int = 0,
    val leftTrigger: Int = 0,
    val rightTrigger: Int = 0,
    val gyroX: Int = 0,
    val gyroY: Int = 0,
    val gyroZ: Int = 0,
    val accelX: Int = 0,
    val accelY: Int = 0,
    val accelZ: Int = 0
) {
    companion object {
        fun fromPacket(
            packet: ControllerPacket,
            extended: ExtendedControllerControls = ExtendedControllerControls()
        ): ControllerInputState {
            val rawButtons = packet.buttons
            val isV2 = packet.protocolVersion >= 2

            var buttons = (rawButtons and 0x3FL).toInt()

            if (bit(rawButtons, 7)) buttons = buttons or (1 shl 6) // Select
            if (bit(rawButtons, 6)) buttons = buttons or (1 shl 7) // Start

            // v2 assigns bits 12 and 13 to the physical virtual L3/R3 states.
            if (bit(rawButtons, 12) || extended.leftStickClick) {
                buttons = buttons or (1 shl 8)
            }
            if (bit(rawButtons, 13) || extended.rightStickClick) {
                buttons = buttons or (1 shl 9)
            }
            // Protocol bit 18 is the controller's Guide/Home button.
            if (bit(rawButtons, 18)) buttons = buttons or (1 shl 12)

            val leftDigitalMode = if (isV2) {
                packet.leftTriggerDigitalMode
            } else {
                extended.leftTriggerMode == VirtualTriggerMode.DIGITAL
            }
            val rightDigitalMode = if (isV2) {
                packet.rightTriggerDigitalMode
            } else {
                extended.rightTriggerMode == VirtualTriggerMode.DIGITAL
            }

            val leftPressed = if (isV2) {
                packet.leftTriggerPressed
            } else {
                extended.leftTriggerPressed
            }
            val rightPressed = if (isV2) {
                packet.rightTriggerPressed
            } else {
                extended.rightTriggerPressed
            }

            if (leftDigitalMode && leftPressed) buttons = buttons or (1 shl 10)
            if (rightDigitalMode && rightPressed) buttons = buttons or (1 shl 11)

            val up = bit(rawButtons, 8) && !bit(rawButtons, 9)
            val down = bit(rawButtons, 9) && !bit(rawButtons, 8)
            val left = bit(rawButtons, 10) && !bit(rawButtons, 11)
            val right = bit(rawButtons, 11) && !bit(rawButtons, 10)

            val hat = when {
                up && right -> 1
                down && right -> 3
                down && left -> 5
                up && left -> 7
                up -> 0
                right -> 2
                down -> 4
                left -> 6
                else -> 8
            }

            return ControllerInputState(
                buttonMask = buttons,
                hat = hat,
                leftStickX = packet.circleX,
                leftStickY = packet.circleY,
                rightStickX = if (isV2) packet.rightStickX else extended.rightStickX,
                rightStickY = if (isV2) packet.rightStickY else extended.rightStickY,
                leftTrigger = when {
                    leftDigitalMode -> 0
                    isV2 -> packet.leftTriggerValue
                    else -> extended.leftTrigger
                },
                rightTrigger = when {
                    rightDigitalMode -> 0
                    isV2 -> packet.rightTriggerValue
                    else -> extended.rightTrigger
                },
                gyroX = if (packet.gyroActive) packet.gyroX else 0,
                gyroY = if (packet.gyroActive) packet.gyroY else 0,
                gyroZ = if (packet.gyroActive) packet.gyroZ else 0,
                accelX = if (packet.accelActive) packet.accelX else 0,
                accelY = if (packet.accelActive) packet.accelY else 0,
                accelZ = if (packet.accelActive) packet.accelZ else 0,
                gyroX = if (packet.gyroActive) packet.gyroX else 0,
                gyroY = if (packet.gyroActive) packet.gyroY else 0,
                gyroZ = if (packet.gyroActive) packet.gyroZ else 0,
                accelX = if (packet.accelActive) packet.accelX else 0,
                accelY = if (packet.accelActive) packet.accelY else 0,
                accelZ = if (packet.accelActive) packet.accelZ else 0
            )
        }

        private fun bit(value: Long, index: Int): Boolean =
            (value and (1L shl index)) != 0L
    }
}

/** Additional controls supplied by touch or other input sources. */
internal data class ExtendedControllerControls(
    val leftStickClick: Boolean = false,
    val rightStickClick: Boolean = false,
    val rightStickX: Int = 0,
    val rightStickY: Int = 0,
    val leftTrigger: Int = 0,
    val rightTrigger: Int = 0,
    val leftTriggerMode: VirtualTriggerMode = VirtualTriggerMode.ANALOG,
    val rightTriggerMode: VirtualTriggerMode = VirtualTriggerMode.ANALOG,
    val leftTriggerPressed: Boolean = false,
    val rightTriggerPressed: Boolean = false
)

enum class VirtualTriggerMode {
    ANALOG,
    DIGITAL
}
