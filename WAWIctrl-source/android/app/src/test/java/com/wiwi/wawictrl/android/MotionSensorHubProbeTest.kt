package com.wiwi.wawictrl.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class MotionSensorHubProbeTest {
    @Test
    fun detectsBothKernelSensorNodesSeparatelyFromIioDrivers() {
        val root = Files.createTempDirectory("wawictrl-sensor-probe").toFile()
        try {
            val platform = File(root, "platform").apply { mkdir() }
            val iio = File(root, "iio").apply { mkdir() }
            File(platform, "HID-SENSOR-200073.9.auto").mkdir()
            File(platform, "HID-SENSOR-200076.10.auto").mkdir()
            val accel = File(iio, "iio:device0").apply { mkdir() }
            val gyro = File(iio, "iio:device1").apply { mkdir() }
            File(accel, "name").writeText("accel_3d\n")
            File(gyro, "name").writeText("gyro_3d\n")

            val result = MotionSensorHubProbe.inspect(platform, iio)

            assertTrue(result.platformDirectoryReadable)
            assertTrue(result.accelerometerHubNode)
            assertTrue(result.gyrometerHubNode)
            assertTrue(result.bothHubNodesPresent)
            assertTrue(result.iioDirectoryReadable)
            assertTrue(result.accelerometerIioDriver)
            assertTrue(result.gyrometerIioDriver)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun reportsPartialKernelRegistrationWithoutClaimingBothSensorsWork() {
        val root = Files.createTempDirectory("wawictrl-sensor-partial").toFile()
        try {
            val platform = File(root, "platform").apply { mkdir() }
            val iio = File(root, "iio").apply { mkdir() }
            File(platform, "HID-SENSOR-200073.9.auto").mkdir()

            val result = MotionSensorHubProbe.inspect(platform, iio)

            assertTrue(result.platformDirectoryReadable)
            assertTrue(result.accelerometerHubNode)
            assertFalse(result.gyrometerHubNode)
            assertFalse(result.bothHubNodesPresent)
            assertTrue(result.iioDirectoryReadable)
            assertFalse(result.accelerometerIioDriver)
            assertFalse(result.gyrometerIioDriver)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun distinguishesUnreadableSysfsFromAReadableKernelWithoutSensorNodes() {
        val root = Files.createTempDirectory("wawictrl-sensor-unavailable").toFile()
        try {
            val platform = File(root, "missing-platform")
            val iio = File(root, "missing-iio")

            val result = MotionSensorHubProbe.inspect(platform, iio)

            assertFalse(result.platformDirectoryReadable)
            assertFalse(result.accelerometerHubNode)
            assertFalse(result.gyrometerHubNode)
            assertFalse(result.iioDirectoryReadable)
        } finally {
            root.deleteRecursively()
        }
    }
}
