package com.wiwi.wawictrl.android

import java.io.File

/**
 * Best-effort probe of the Linux HID Sensor Hub and its IIO sensor drivers.
 *
 * This deliberately does not use InputManager: HID Sensor Hub sensors are
 * normally exposed through MFD/IIO, not as Android gamepad InputDevices.
 * A detected kernel node does not guarantee that the manufacturer's Android
 * Sensors HAL publishes that sensor to SensorManager.
 */
internal object MotionSensorHubProbe {
    data class Snapshot(
        val platformDirectoryReadable: Boolean,
        val accelerometerHubNode: Boolean,
        val gyrometerHubNode: Boolean,
        val iioDirectoryReadable: Boolean,
        val accelerometerIioDriver: Boolean,
        val gyrometerIioDriver: Boolean
    ) {
        val bothHubNodesPresent: Boolean
            get() = accelerometerHubNode && gyrometerHubNode

        val anyHubNodePresent: Boolean
            get() = accelerometerHubNode || gyrometerHubNode
    }

    fun inspect(
        platformDevices: File = File("/sys/bus/platform/devices"),
        iioDevices: File = File("/sys/bus/iio/devices")
    ): Snapshot {
        val platformEntries = platformDevices.listFiles()
        val platformNames = platformEntries?.map { it.name }.orEmpty()
        val iioEntries = iioDevices.listFiles()
        val iioNames = iioEntries.orEmpty()
            .asSequence()
            .filter { it.name.startsWith("iio:device") }
            .mapNotNull { device ->
                try {
                    File(device, "name").takeIf { it.isFile && it.canRead() }
                        ?.readText()?.trim()?.lowercase()
                } catch (_: Exception) {
                    null
                }
            }
            .toSet()

        return Snapshot(
            platformDirectoryReadable = platformEntries != null,
            accelerometerHubNode = platformNames.any {
                it.startsWith("HID-SENSOR-200073", ignoreCase = true)
            },
            gyrometerHubNode = platformNames.any {
                it.startsWith("HID-SENSOR-200076", ignoreCase = true)
            },
            iioDirectoryReadable = iioEntries != null,
            accelerometerIioDriver = "accel_3d" in iioNames,
            gyrometerIioDriver = "gyro_3d" in iioNames
        )
    }

    fun format(snapshot: Snapshot, english: Boolean): String {
        val platformStatus = when {
            !snapshot.platformDirectoryReadable ->
                if (english) "Kernel HID nodes: unavailable (sysfs is not readable)"
                else "Nodos HID del kernel: no consultables (sysfs no es legible)"
            snapshot.bothHubNodesPresent ->
                if (english) "Kernel HID nodes: accelerometer + gyrometer detected"
                else "Nodos HID del kernel: acelerómetro + giroscopio detectados"
            snapshot.accelerometerHubNode ->
                if (english) "Kernel HID nodes: accelerometer only; gyrometer missing"
                else "Nodos HID del kernel: solo acelerómetro; falta giroscopio"
            snapshot.gyrometerHubNode ->
                if (english) "Kernel HID nodes: gyrometer only; accelerometer missing"
                else "Nodos HID del kernel: solo giroscopio; falta acelerómetro"
            else ->
                if (english) "Kernel HID nodes: not detected (HID Sensor Hub driver may be unavailable)"
                else "Nodos HID del kernel: no detectados (puede faltar el driver HID Sensor Hub)"
        }

        val iioStatus = when {
            !snapshot.iioDirectoryReadable ->
                if (english) "IIO processing drivers: unavailable"
                else "Drivers de procesamiento IIO: no consultables"
            else -> {
                val accel = if (snapshot.accelerometerIioDriver) "yes" else "no"
                val gyro = if (snapshot.gyrometerIioDriver) "yes" else "no"
                if (english) "IIO drivers: accel_3d=$accel · gyro_3d=$gyro"
                else "Drivers IIO: accel_3d=$accel · gyro_3d=$gyro"
            }
        }

        val limitation = if (english) {
            "Kernel detection does not guarantee SensorManager/HAL exposure."
        } else {
            "La detección del kernel no garantiza que SensorManager/HAL los publique."
        }
        return listOf(platformStatus, iioStatus, limitation).joinToString("\n")
    }
}
