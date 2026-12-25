package com.wiwi.wawictrl.android

import java.io.BufferedWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.TreeMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/** AOSP uinput sensor device mapped by Android's standard DualShock 4 key layout. */
internal object MotionUinputEncoder {
    const val DEVICE_ID = 3
    const val DEVICE_NAME = "WAWIctrl Motion Sensors"
    const val ACCEL_COUNTS_PER_G = 8192
    const val GYRO_COUNTS_PER_DPS = 1024
    const val ACCEL_LIMIT = 16_384
    const val GYRO_LIMIT = 2_097_152

    fun registrationCommand(): String = """
        {
          "id": $DEVICE_ID,
          "command": "register",
          "name": "$DEVICE_NAME",
          "vid": 0x054c,
          "pid": 0x05c4,
          "bus": "usb",
          "configuration": [
            {"type": "UI_SET_EVBIT", "data": ["EV_ABS", "EV_MSC"]},
            {"type": "UI_SET_ABSBIT", "data": ["ABS_X", "ABS_Y", "ABS_Z", "ABS_RX", "ABS_RY", "ABS_RZ"]},
            {"type": "UI_SET_MSCBIT", "data": ["MSC_TIMESTAMP"]},
            {"type": "UI_SET_PROPBIT", "data": ["INPUT_PROP_ACCELEROMETER"]}
          ],
          "abs_info": [
            {"code": "ABS_X",  "info": {"value": 0, "minimum": -$ACCEL_LIMIT, "maximum": $ACCEL_LIMIT, "fuzz": 0, "flat": 0, "resolution": $ACCEL_COUNTS_PER_G}},
            {"code": "ABS_Y",  "info": {"value": 0, "minimum": -$ACCEL_LIMIT, "maximum": $ACCEL_LIMIT, "fuzz": 0, "flat": 0, "resolution": $ACCEL_COUNTS_PER_G}},
            {"code": "ABS_Z",  "info": {"value": 0, "minimum": -$ACCEL_LIMIT, "maximum": $ACCEL_LIMIT, "fuzz": 0, "flat": 0, "resolution": $ACCEL_COUNTS_PER_G}},
            {"code": "ABS_RX", "info": {"value": 0, "minimum": -$GYRO_LIMIT, "maximum": $GYRO_LIMIT, "fuzz": 0, "flat": 0, "resolution": $GYRO_COUNTS_PER_DPS}},
            {"code": "ABS_RY", "info": {"value": 0, "minimum": -$GYRO_LIMIT, "maximum": $GYRO_LIMIT, "fuzz": 0, "flat": 0, "resolution": $GYRO_COUNTS_PER_DPS}},
            {"code": "ABS_RZ", "info": {"value": 0, "minimum": -$GYRO_LIMIT, "maximum": $GYRO_LIMIT, "fuzz": 0, "flat": 0, "resolution": $GYRO_COUNTS_PER_DPS}}
          ]
        }
    """.trimIndent()

    fun registrationSyncCommand(syncToken: String): String =
        """{"id":$DEVICE_ID,"command":"sync","syncToken":"$syncToken"}"""

    fun accelerometerCount(raw: Int, rawPerG: Int): Int {
        require(rawPerG > 0)
        return (raw.toDouble() * ACCEL_COUNTS_PER_G / rawPerG)
            .roundToInt().coerceIn(-ACCEL_LIMIT, ACCEL_LIMIT)
    }

    fun gyroscopeCount(raw: Int, rawPerDpsX1000: Int): Int {
        require(rawPerDpsX1000 > 0)
        return (raw.toDouble() * 1000.0 * GYRO_COUNTS_PER_DPS / rawPerDpsX1000)
            .roundToInt().coerceIn(-GYRO_LIMIT, GYRO_LIMIT)
    }
}

internal class MotionUinputSyncAckDetector(private val syncToken: String) {
    private val marker = "\"syncToken\":\"$syncToken\""
    private var trailing = ""

    @Synchronized
    fun append(chunk: String): Boolean {
        val combined = trailing + chunk
        val matched = combined.contains(marker)
        trailing = if (combined.length > marker.length - 1) {
            combined.takeLast(marker.length - 1)
        } else {
            combined
        }
        return matched
    }
}

internal class MotionUinputFrameEncoder {
    private var hasAccelerometer = false
    private var hasGyroscope = false
    private var accelX = 0
    private var accelY = 0
    private var accelZ = 0
    private var gyroX = 0
    private var gyroY = 0
    private var gyroZ = 0

    fun encode(packet: MotionPacket): String? {
        val requiredFlags = MOTION_FLAG_ACCEL_ENABLED or MOTION_FLAG_GYRO_ENABLED or
            MOTION_FLAG_ACCEL_CALIBRATED or MOTION_FLAG_GYRO_CALIBRATED
        if ((packet.flags and requiredFlags) != requiredFlags ||
            packet.accelRawPerG <= 0 || packet.gyroRawPerDpsX1000 <= 0
        ) {
            hasAccelerometer = false
            hasGyroscope = false
            return null
        }

        val samplesByTimestamp = TreeMap<Long, MutableList<MotionSample>>()
        packet.samples.forEach { sample ->
            samplesByTimestamp.getOrPut(sample.timestampUs) { mutableListOf() }.add(sample)
        }
        val events = ArrayList<Int>(samplesByTimestamp.size * 24)
        samplesByTimestamp.forEach { (timestampUs, samples) ->
            samples.forEach { sample ->
                when (sample.sensorType) {
                    MOTION_SENSOR_ACCEL -> {
                        accelX = MotionUinputEncoder.accelerometerCount(sample.x, packet.accelRawPerG)
                        accelY = MotionUinputEncoder.accelerometerCount(sample.y, packet.accelRawPerG)
                        accelZ = MotionUinputEncoder.accelerometerCount(sample.z, packet.accelRawPerG)
                        hasAccelerometer = true
                    }
                    MOTION_SENSOR_GYRO -> {
                        gyroX = MotionUinputEncoder.gyroscopeCount(sample.x, packet.gyroRawPerDpsX1000)
                        gyroY = MotionUinputEncoder.gyroscopeCount(sample.y, packet.gyroRawPerDpsX1000)
                        gyroZ = MotionUinputEncoder.gyroscopeCount(sample.z, packet.gyroRawPerDpsX1000)
                        hasGyroscope = true
                    }
                }
            }
            if (hasAccelerometer && hasGyroscope) {
                addAbsEvent(events, 0, accelX)
                addAbsEvent(events, 1, accelY)
                addAbsEvent(events, 2, accelZ)
                addAbsEvent(events, 3, gyroX)
                addAbsEvent(events, 4, gyroY)
                addAbsEvent(events, 5, gyroZ)
                events.add(4) // EV_MSC
                events.add(5) // MSC_TIMESTAMP
                events.add((timestampUs and 0xFFFF_FFFFL).toInt())
                events.add(0) // EV_SYN
                events.add(0) // SYN_REPORT
                events.add(0)
            }
        }
        if (events.isEmpty()) return null
        return """{"id":${MotionUinputEncoder.DEVICE_ID},"command":"inject","events":[${events.joinToString(",")}]}"""
    }

    private fun addAbsEvent(events: MutableList<Int>, axis: Int, value: Int) {
        events.add(3) // EV_ABS
        events.add(axis) // ABS_X .. ABS_RZ
        events.add(value)
    }
}

/** Process wrapper shared by the Shizuku UserService and RemoteProcess backends. */
internal class MotionUinputDevice(
    private val processFactory: () -> Process,
    private val processIsAlive: (Process) -> Boolean,
    private val processWaitFor: (Process, Long, TimeUnit) -> Boolean,
    private val processDestroy: (Process) -> Unit
) {
    @Volatile private var process: Process? = null
    @Volatile private var writer: BufferedWriter? = null
    private val lastOutput = AtomicReference("")
    private val registrationSyncToken = "wawi-motion-${System.nanoTime()}"
    private val registrationAck = CountDownLatch(1)
    private val syncAckDetector = MotionUinputSyncAckDetector(registrationSyncToken)
    private val encoder = MotionUinputFrameEncoder()

    @Synchronized
    fun startDevice(): String {
        val existing = process
        if (existing != null && processIsAlive(existing) && writer != null) {
            return "El dispositivo de sensores uinput ya está iniciado."
        }
        val created = try {
            processFactory()
        } catch (error: Exception) {
            throw IllegalStateException(
                "No se pudo iniciar /system/bin/uinput: ${error.message ?: error.javaClass.simpleName}",
                error
            )
        }
        process = created
        lastOutput.set("")
        startOutputReader(created.inputStream, "WAWIctrl-Uinput-Stdout")
        startOutputReader(created.errorStream, "WAWIctrl-Uinput-Stderr")
        val output = BufferedWriter(OutputStreamWriter(created.outputStream, StandardCharsets.UTF_8))
        writer = output
        try {
            synchronized(output) {
                output.write(MotionUinputEncoder.registrationCommand())
                output.newLine()
                output.write(MotionUinputEncoder.registrationSyncCommand(registrationSyncToken))
                output.newLine()
                output.flush()
            }

            // /system/bin/uinput creates devices on its own HandlerThread. The process
            // can stay alive even if that thread fails while opening/configuring uinput.
            // A sync reply is emitted only after the registration command was processed.
            if (!registrationAck.await(3, TimeUnit.SECONDS)) {
                val detail = lastOutput.get().ifBlank {
                    if (processIsAlive(created)) "el proceso sigue vivo, pero no confirmó el registro"
                    else "el proceso terminó antes de confirmar el registro"
                }
                stopDevice()
                throw IllegalStateException("uinput no confirmó el registro del dispositivo: $detail")
            }
            if (!processIsAlive(created)) {
                val detail = lastOutput.get().ifBlank { "el proceso terminó después del registro" }
                stopDevice()
                throw IllegalStateException("uinput terminó después de confirmar el registro: $detail")
            }
        } catch (error: Exception) {
            stopDevice()
            if (error is IllegalStateException) throw error
            throw IllegalStateException(
                "No se pudo registrar el dispositivo de sensores virtual: ${error.message ?: error.javaClass.simpleName}",
                error
            )
        }
        return "Dispositivo uinput de acelerómetro/giroscopio registrado; esperando que Android lo enumere."
    }

    @Synchronized
    fun sendSamples(
        sequence: Int, flags: Int, accelRawPerG: Int, gyroRawPerDpsX1000: Int,
        timestampsUs: LongArray, sensorTypes: IntArray, x: IntArray, y: IntArray, z: IntArray
    ) {
        val size = timestampsUs.size
        require(size in 1..MotionPacket.MAX_SAMPLES) { "Cantidad de muestras IMU no válida: $size." }
        require(sensorTypes.size == size && x.size == size && y.size == size && z.size == size) {
            "Los arrays de muestras IMU tienen longitudes diferentes."
        }
        val samples = ArrayList<MotionSample>(size)
        repeat(size) { index ->
            samples += MotionSample(timestampsUs[index], sensorTypes[index], x[index], y[index], z[index])
        }
        val packet = MotionPacket(sequence, flags, accelRawPerG, gyroRawPerDpsX1000, samples)
        val command = encoder.encode(packet) ?: return
        val currentProcess = process
        val output = writer
        if (currentProcess == null || !processIsAlive(currentProcess) || output == null) {
            throw IllegalStateException("El proceso uinput de sensores no está activo.")
        }
        synchronized(output) {
            output.write(command)
            output.newLine()
            output.flush()
        }
    }

    @Synchronized
    fun stopDevice() {
        val output = writer
        val currentProcess = process
        writer = null
        process = null
        try {
            if (output != null) synchronized(output) { output.close() }
        } catch (_: Exception) {
        }
        if (currentProcess != null) {
            try {
                if (!processWaitFor(currentProcess, 1500, TimeUnit.MILLISECONDS)) {
                    processDestroy(currentProcess)
                    processWaitFor(currentProcess, 500, TimeUnit.MILLISECONDS)
                }
            } catch (_: Exception) {
                try { processDestroy(currentProcess) } catch (_: Exception) {}
            }
        }
    }

    private fun startOutputReader(stream: InputStream, threadName: String) {
        Thread({
            try {
                InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
                    val buffer = CharArray(512)
                    val tail = StringBuilder()
                    while (true) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        val chunk = String(buffer, 0, count)
                        tail.append(chunk)
                        if (tail.length > 2048) tail.delete(0, tail.length - 2048)
                        lastOutput.set(tail.toString().takeLast(300))
                        if (syncAckDetector.append(chunk)) {
                            registrationAck.countDown()
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }, threadName).apply {
            isDaemon = true
            start()
        }
    }
}
