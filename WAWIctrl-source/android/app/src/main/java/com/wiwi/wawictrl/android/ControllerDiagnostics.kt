package com.wiwi.wawictrl.android

import android.os.Process
import android.os.SystemClock
import java.util.ArrayDeque
import kotlin.math.abs

/**
 * Thread-safe in-memory diagnostics shared by the foreground UDP service and the UI.
 * No sender IP address, MAC address, or network identifier is exported.
 */
internal object ControllerDiagnostics {
    data class MotionSnapshot(
        val packets: Long,
        val samples: Long,
        val packetsPerSecond: Int,
        val lastPacketAgeMs: Long?,
        val sequence: Int?,
        val accelEnabled: Boolean,
        val gyroEnabled: Boolean,
        val accelCalibrated: Boolean,
        val gyroCalibrated: Boolean,
        val accelScaleRawPerG: Int,
        val gyroScaleRawPerDpsX1000: Int,
        val latestAccel: MotionSample?,
        val latestGyro: MotionSample?,
        val broadcastPackets: Long,
        val broadcastErrors: Long
    )

    data class Snapshot(
        val receiverListening: Boolean,
        val receiverPort: Int,
        val receiverError: String?,
        val validPackets: Long,
        val stateChanges: Long,
        val maintenancePackets: Long,
        val receivedDatagrams: Long,
        val ackSentPackets: Long,
        val ackSendErrors: Long,
        val invalidPackets: Long,
        val invalidPacketReasons: Map<String, Long>,
        val stalePackets: Long,
        val duplicatePackets: Long,
        val outOfOrderPackets: Long,
        val estimatedLostPackets: Long,
        val estimatedLossPercent: Double,
        val packetsPerSecond: Int,
        val averageIntervalMs: Long,
        val jitterMs: Long,
        val lastPacketAgeMs: Long?,
        val connected: Boolean,
        val lastSequence: Int?,
        val protocolV1Packets: Long,
        val protocolV2Packets: Long,
        val protocolV4Packets: Long,
        val protocolV5Packets: Long,
        val intervalSampleCount: Int,
        val circleX: Int,
        val circleY: Int,
        val buttons: Long,
        val touching: Boolean,
        val touchX: Int,
        val touchY: Int,
        val controlMode: String,
        val hidBackend: String,
        val hidStatus: String,
        val hidRecognized: Boolean,
        val serviceRunning: Boolean,
        val serviceUptimeMs: Long?,
        val receiverUptimeMs: Long?,
        val processUptimeMs: Long,
        val processId: Int,
        val socketBindCount: Long,
        val socketReopenCount: Long,
        val socketRetryCount: Long,
        val lastSocketError: String?,
        val lastSocketErrorAgeMs: Long?,
        val lastAckError: String?,
        val lastNetworkEvent: String?,
        val recentEvents: List<String>,
        val lastControllerPacket: ControllerPacket?
    )

    /**
     * Android uses elapsedRealtime; JVM unit tests fall back to the JVM monotonic clock.
     */
    private fun elapsedRealtimeMs(): Long = try {
        SystemClock.elapsedRealtime()
    } catch (_: RuntimeException) {
        System.nanoTime() / 1_000_000L
    }

    private fun currentProcessId(): Int = try {
        Process.myPid()
    } catch (_: RuntimeException) {
        -1
    }

    private const val CONNECTION_TIMEOUT_MS = 1_800L
    private const val RATE_WINDOW_MS = 1_000L
    private const val MAX_INTERVAL_SAMPLES = 64
    private const val MAX_EVENTS = 12

    private val lock = Any()
    private val processStartedAtMs = elapsedRealtimeMs()
    private val packetTimes = ArrayDeque<Long>()
    private val intervalSamples = ArrayDeque<Long>()
    private val motionPacketTimes = ArrayDeque<Long>()
    private val eventHistory = ArrayDeque<String>()

    private var receiverListening = false
    private var receiverPort = 4950
    private var lastReceiverError: String? = null
    private var receiverStartedAtMs = 0L
    private var serviceRunning = false
    private var serviceStartedAtMs = 0L
    private var receivedDatagrams = 0L
    private var ackSentPackets = 0L
    private var ackSendErrors = 0L
    private val invalidPacketReasons = linkedMapOf<String, Long>()
    private var duplicatePackets = 0L
    private var outOfOrderPackets = 0L
    private var staleOtherPackets = 0L
    private var protocolV1Packets = 0L
    private var protocolV2Packets = 0L
    private var protocolV4Packets = 0L
    private var protocolV5Packets = 0L
    private var validPackets = 0L
    private var stateChanges = 0L
    private var maintenancePackets = 0L
    private var previousControlPacket: ControllerPacket? = null
    private var invalidPackets = 0L
    private var stalePackets = 0L
    private var estimatedLostPackets = 0L
    private var lastPacketAtMs = 0L
    private var previousSequence: Int? = null
    private var previousSender: String? = null
    private var lastSequence: Int? = null
    private var circleX = 0
    private var circleY = 0
    private var buttons = 0L
    private var touching = false
    private var touchX = 0
    private var touchY = 0
    private var controlMode = "GAMEPAD"
    private var hidBackend = "No activo"
    private var hidStatus = "SHIZUKU: sin conectar"
    private var hidRecognized = false
    private var socketBindCount = 0L
    private var socketReopenCount = 0L
    private var socketRetryCount = 0L
    private var lastSocketError: String? = null
    private var lastSocketErrorAtMs = 0L
    private var lastAckError: String? = null
    private var lastNetworkEvent: String? = null
    private var motionPackets = 0L
    private var motionSamples = 0L
    private var motionLastPacketAtMs = 0L
    private var motionSequence: Int? = null
    private var motionFlags = 0
    private var motionAccelScaleRawPerG = 0
    private var motionGyroScaleRawPerDpsX1000 = 0
    private var motionLatestAccel: MotionSample? = null
    private var motionLatestGyro: MotionSample? = null
    private var motionBroadcastPackets = 0L
    private var motionBroadcastErrors = 0L

    private fun resetMotionLocked() {
        motionPacketTimes.clear()
        motionPackets = 0L
        motionSamples = 0L
        motionLastPacketAtMs = 0L
        motionSequence = null
        motionFlags = 0
        motionAccelScaleRawPerG = 0
        motionGyroScaleRawPerDpsX1000 = 0
        motionLatestAccel = null
        motionLatestGyro = null
        motionBroadcastPackets = 0L
        motionBroadcastErrors = 0L
    }

    private fun addEventLocked(message: String) {
        val seconds = ((elapsedRealtimeMs() - processStartedAtMs) / 1_000L).coerceAtLeast(0L)
        eventHistory.addLast("+${seconds}s ${message.take(180)}")
        while (eventHistory.size > MAX_EVENTS) eventHistory.removeFirst()
    }

    fun recordEvent(message: String) = synchronized(lock) {
        addEventLocked(message)
    }

    fun serviceStarted(port: Int, reason: String) = synchronized(lock) {
        serviceRunning = true
        serviceStartedAtMs = elapsedRealtimeMs()
        receiverPort = port
        addEventLocked("Servicio en primer plano iniciado: puerto UDP $port ($reason)")
    }

    fun serviceStopped() = synchronized(lock) {
        serviceRunning = false
        receiverListening = false
        addEventLocked("Servicio en primer plano detenido")
    }

    fun receiverStarted(port: Int) = synchronized(lock) {
        receiverListening = false
        receiverPort = port
        receiverStartedAtMs = elapsedRealtimeMs()
        lastReceiverError = null
        lastPacketAtMs = 0L
        previousSequence = null
        previousSender = null
        previousControlPacket = null
        lastSequence = null
        circleX = 0
        circleY = 0
        buttons = 0L
        touching = false
        touchX = 0
        touchY = 0
        packetTimes.clear()
        intervalSamples.clear()
        resetMotionLocked()
        addEventLocked("Receptor UDP iniciado en el puerto $port")
    }

    fun receiverListening(port: Int) = synchronized(lock) {
        receiverListening = true
        receiverPort = port
        lastReceiverError = null
        socketBindCount++
        if (socketBindCount > 1L) socketReopenCount++
        addEventLocked("Socket UDP enlazado en 0.0.0.0:$port")
    }

    fun receiverStopped() = synchronized(lock) {
        receiverListening = false
        lastReceiverError = null
        addEventLocked("Receptor UDP detenido")
    }

    fun receiverFailed(message: String) = synchronized(lock) {
        receiverListening = false
        lastReceiverError = message.take(240)
        lastSocketError = message.take(240)
        lastSocketErrorAtMs = elapsedRealtimeMs()
        addEventLocked("Error de socket: $message")
    }

    fun receiverRetryScheduled(delayMs: Long) = synchronized(lock) {
        socketRetryCount++
        addEventLocked("Reintento de socket UDP programado en ${delayMs} ms")
    }

    fun recordNetworkEvent(message: String) = synchronized(lock) {
        lastNetworkEvent = message.take(180)
        addEventLocked("Red: $message")
    }

    fun recordAckSendError(message: String) = synchronized(lock) {
        ackSendErrors++
        lastAckError = message.take(180)
        addEventLocked("Error enviando ACK UDP: $message")
    }

    fun recordAcceptedPacket(sender: String, packet: ControllerPacket, nowMs: Long) = synchronized(lock) {
        val previousAt = lastPacketAtMs
        val isNewSession = previousAt == 0L ||
            sender != previousSender ||
            nowMs - previousAt > CONNECTION_TIMEOUT_MS

        if (isNewSession) {
            previousSequence = null
            previousControlPacket = null
            intervalSamples.clear()
        } else {
            val previous = previousSequence
            if (previous != null) {
                val delta = (packet.sequence - previous + 65_536) % 65_536
                if (delta in 2..32_767) estimatedLostPackets += (delta - 1).toLong()
            }
            val interval = (nowMs - previousAt).coerceAtLeast(0L)
            intervalSamples.addLast(interval)
            while (intervalSamples.size > MAX_INTERVAL_SAMPLES) intervalSamples.removeFirst()
        }

        val previousControls = previousControlPacket
        if (previousControls == null || !packet.hasSameControllerState(previousControls)) {
            stateChanges++
        } else {
            maintenancePackets++
        }
        previousControlPacket = packet

        previousSender = sender
        previousSequence = packet.sequence
        lastSequence = packet.sequence
        lastPacketAtMs = nowMs
        when (packet.protocolVersion) {
            1 -> protocolV1Packets++
            2 -> protocolV2Packets++
            4 -> protocolV4Packets++
            5 -> protocolV5Packets++
        }
        validPackets++
        circleX = packet.circleX
        circleY = packet.circleY
        buttons = packet.buttons
        touching = packet.touching
        touchX = packet.touchX
        touchY = packet.touchY

        packetTimes.addLast(nowMs)
        trimPacketTimes(nowMs)
    }

    fun recordMotionPacket(packet: MotionPacket, nowMs: Long = elapsedRealtimeMs()) = synchronized(lock) {
        motionPackets++
        motionSamples += packet.samples.size.toLong()
        motionLastPacketAtMs = nowMs
        motionSequence = packet.sequence
        motionFlags = packet.flags
        motionAccelScaleRawPerG = packet.accelRawPerG
        motionGyroScaleRawPerDpsX1000 = packet.gyroRawPerDpsX1000
        packet.samples.forEach { sample ->
            when (sample.sensorType) {
                MOTION_SENSOR_ACCEL -> motionLatestAccel = sample
                MOTION_SENSOR_GYRO -> motionLatestGyro = sample
            }
        }
        motionPacketTimes.addLast(nowMs)
        trimMotionPacketTimes(nowMs)
    }

    /** Counts a successful sendBroadcast call, not confirmed delivery to another app. */
    fun recordMotionBroadcast(success: Boolean) = synchronized(lock) {
        if (success) motionBroadcastPackets++ else motionBroadcastErrors++
    }

    fun motionSnapshot(nowMs: Long = elapsedRealtimeMs()): MotionSnapshot = synchronized(lock) {
        trimMotionPacketTimes(nowMs)
        val age = if (motionLastPacketAtMs == 0L) null
            else (nowMs - motionLastPacketAtMs).coerceAtLeast(0L)
        MotionSnapshot(
            packets = motionPackets,
            samples = motionSamples,
            packetsPerSecond = motionPacketTimes.size,
            lastPacketAgeMs = age,
            sequence = motionSequence,
            accelEnabled = (motionFlags and MOTION_FLAG_ACCEL_ENABLED) != 0,
            gyroEnabled = (motionFlags and MOTION_FLAG_GYRO_ENABLED) != 0,
            accelCalibrated = (motionFlags and MOTION_FLAG_ACCEL_CALIBRATED) != 0,
            gyroCalibrated = (motionFlags and MOTION_FLAG_GYRO_CALIBRATED) != 0,
            accelScaleRawPerG = motionAccelScaleRawPerG,
            gyroScaleRawPerDpsX1000 = motionGyroScaleRawPerDpsX1000,
            latestAccel = motionLatestAccel,
            latestGyro = motionLatestGyro,
            broadcastPackets = motionBroadcastPackets,
            broadcastErrors = motionBroadcastErrors
        )
    }

    private fun trimMotionPacketTimes(nowMs: Long) {
        while (motionPacketTimes.isNotEmpty() && nowMs - motionPacketTimes.first() > RATE_WINDOW_MS) {
            motionPacketTimes.removeFirst()
        }
    }

    fun recordDatagramReceived() = synchronized(lock) {
        receivedDatagrams++
    }

    fun recordAckSendSuccess() = synchronized(lock) {
        ackSentPackets++
    }

    fun recordInvalidPacket(reason: String) = synchronized(lock) {
        invalidPackets++
        val key = reason.take(80)
        invalidPacketReasons[key] = (invalidPacketReasons[key] ?: 0L) + 1L
        addEventLocked("Datagrama invalido: $key")
    }

    fun recordStalePacket(sender: String, sequence: Int) = synchronized(lock) {
        stalePackets++
        val previous = previousSequence
        if (sender == previousSender && previous != null) {
            val delta = (sequence - previous + 65_536) % 65_536
            when {
                delta == 0 -> duplicatePackets++
                delta >= 32_768 -> outOfOrderPackets++
                else -> staleOtherPackets++
            }
        } else {
            staleOtherPackets++
        }
    }

    fun setControlMode(mode: String) = synchronized(lock) {
        controlMode = if (mode == "KEYBOARD") "KEYBOARD" else "GAMEPAD"
    }

    fun setHidBackend(backend: String) = synchronized(lock) {
        hidBackend = backend.take(80)
    }

    fun setHidStatus(status: String) = synchronized(lock) {
        hidStatus = status.take(240)
    }

    fun setHidRecognized(recognized: Boolean) = synchronized(lock) {
        hidRecognized = recognized
    }

    fun snapshot(nowMs: Long): Snapshot = synchronized(lock) {
        trimPacketTimes(nowMs)
        val intervals = intervalSamples.toList()
        val average = if (intervals.isEmpty()) 0L else intervals.sum() / intervals.size
        val jitter = if (intervals.size < 2) {
            0L
        } else {
            (intervals.sumOf { abs(it - average) } / intervals.size).coerceAtLeast(0L)
        }
        val age = if (lastPacketAtMs == 0L) null else (nowMs - lastPacketAtMs).coerceAtLeast(0L)
        val connected = receiverListening && age != null && age <= CONNECTION_TIMEOUT_MS
        val denominator = validPackets + estimatedLostPackets
        val lossPercent = if (denominator == 0L) 0.0
            else estimatedLostPackets.toDouble() * 100.0 / denominator.toDouble()

        Snapshot(
            receiverListening = receiverListening,
            receiverPort = receiverPort,
            receiverError = lastReceiverError,
            validPackets = validPackets,
            stateChanges = stateChanges,
            maintenancePackets = maintenancePackets,
            receivedDatagrams = receivedDatagrams,
            ackSentPackets = ackSentPackets,
            ackSendErrors = ackSendErrors,
            invalidPackets = invalidPackets,
            invalidPacketReasons = invalidPacketReasons.toMap(),
            stalePackets = stalePackets,
            duplicatePackets = duplicatePackets,
            outOfOrderPackets = outOfOrderPackets,
            estimatedLostPackets = estimatedLostPackets,
            estimatedLossPercent = lossPercent,
            packetsPerSecond = packetTimes.size,
            averageIntervalMs = average,
            jitterMs = jitter,
            lastPacketAgeMs = age,
            connected = connected,
            lastSequence = lastSequence,
            protocolV1Packets = protocolV1Packets,
            protocolV2Packets = protocolV2Packets,
            protocolV4Packets = protocolV4Packets,
            protocolV5Packets = protocolV5Packets,
            intervalSampleCount = intervalSamples.size,
            circleX = circleX,
            circleY = circleY,
            buttons = buttons,
            touching = touching,
            touchX = touchX,
            touchY = touchY,
            controlMode = controlMode,
            hidBackend = hidBackend,
            hidStatus = hidStatus,
            hidRecognized = hidRecognized,
            serviceRunning = serviceRunning,
            serviceUptimeMs = if (serviceRunning) (nowMs - serviceStartedAtMs).coerceAtLeast(0L) else null,
            receiverUptimeMs = if (receiverStartedAtMs > 0L) (nowMs - receiverStartedAtMs).coerceAtLeast(0L) else null,
            processUptimeMs = (nowMs - processStartedAtMs).coerceAtLeast(0L),
            processId = currentProcessId(),
            socketBindCount = socketBindCount,
            socketReopenCount = socketReopenCount,
            socketRetryCount = socketRetryCount,
            lastSocketError = lastSocketError,
            lastSocketErrorAgeMs = if (lastSocketErrorAtMs > 0L) (nowMs - lastSocketErrorAtMs).coerceAtLeast(0L) else null,
            lastAckError = lastAckError,
            lastNetworkEvent = lastNetworkEvent,
            recentEvents = eventHistory.toList(),
            lastControllerPacket = previousControlPacket
        )
    }

    private fun trimPacketTimes(nowMs: Long) {
        while (packetTimes.isNotEmpty() && nowMs - packetTimes.first() > RATE_WINDOW_MS) {
            packetTimes.removeFirst()
        }
    }

    /** Resets diagnostics only for deterministic unit tests. */
    internal fun resetForTest() = synchronized(lock) {
        packetTimes.clear()
        intervalSamples.clear()
        eventHistory.clear()
        receiverListening = false
        receiverPort = 4950
        lastReceiverError = null
        receiverStartedAtMs = 0L
        serviceRunning = false
        serviceStartedAtMs = 0L
        validPackets = 0L
        stateChanges = 0L
        maintenancePackets = 0L
        previousControlPacket = null
        receivedDatagrams = 0L
        ackSentPackets = 0L
        ackSendErrors = 0L
        invalidPackets = 0L
        invalidPacketReasons.clear()
        stalePackets = 0L
        duplicatePackets = 0L
        outOfOrderPackets = 0L
        staleOtherPackets = 0L
        protocolV1Packets = 0L
        protocolV2Packets = 0L
        protocolV4Packets = 0L
        protocolV5Packets = 0L
        estimatedLostPackets = 0L
        lastPacketAtMs = 0L
        previousSequence = null
        previousSender = null
        lastSequence = null
        circleX = 0
        circleY = 0
        buttons = 0L
        touching = false
        touchX = 0
        touchY = 0
        controlMode = "GAMEPAD"
        hidBackend = "No activo"
        hidStatus = "SHIZUKU: sin conectar"
        hidRecognized = false
        socketBindCount = 0L
        socketReopenCount = 0L
        socketRetryCount = 0L
        lastSocketError = null
        lastSocketErrorAtMs = 0L
        lastAckError = null
        lastNetworkEvent = null
        resetMotionLocked()
    }
}
