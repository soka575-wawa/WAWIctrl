package com.wiwi.wawictrl.android

import java.util.ArrayDeque
import kotlin.math.abs

/**
 * Thread-safe in-memory diagnostics shared by the receiver and the diagnostics screen.
 * Packet statistics are kept for the current app process; IP addresses are never included
 * in the exported report.
 */
internal object ControllerDiagnostics {
    data class Snapshot(
        val receiverListening: Boolean,
        val receiverPort: Int,
        val receiverError: String?,
        val validPackets: Long,
        val stateChanges: Long,
        val maintenancePackets: Long,
        val invalidPackets: Long,
        val stalePackets: Long,
        val estimatedLostPackets: Long,
        val estimatedLossPercent: Double,
        val packetsPerSecond: Int,
        val averageIntervalMs: Long,
        val jitterMs: Long,
        val lastPacketAgeMs: Long?,
        val connected: Boolean,
        val lastSequence: Int?,
        val circleX: Int,
        val circleY: Int,
        val buttons: Long,
        val touching: Boolean,
        val touchX: Int,
        val touchY: Int,
        val controlMode: String,
        val hidBackend: String,
        val hidStatus: String,
        val hidRecognized: Boolean
    )

    private const val CONNECTION_TIMEOUT_MS = 1_800L
    private const val RATE_WINDOW_MS = 1_000L
    private const val MAX_INTERVAL_SAMPLES = 64

    private val lock = Any()
    private val packetTimes = ArrayDeque<Long>()
    private val intervalSamples = ArrayDeque<Long>()

    private var receiverListening = false
    private var receiverPort = 4950
    private var lastReceiverError: String? = null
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

    fun receiverStarted(port: Int) = synchronized(lock) {
        receiverListening = true
        receiverPort = port
        lastReceiverError = null
        lastPacketAtMs = 0L
        previousSequence = null
        previousSender = null
        previousControlPacket = null
        lastSequence = null
        packetTimes.clear()
        intervalSamples.clear()
    }

    fun receiverListening(port: Int) = synchronized(lock) {
        receiverListening = true
        receiverPort = port
        lastReceiverError = null
    }

    fun receiverStopped() = synchronized(lock) {
        receiverListening = false
        lastReceiverError = null
    }

    fun receiverFailed(message: String) = synchronized(lock) {
        receiverListening = false
        lastReceiverError = message.take(240)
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
                // Only count forward gaps. Duplicates and old packets are filtered earlier.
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

    fun recordInvalidPacket() = synchronized(lock) {
        invalidPackets++
    }

    fun recordStalePacket() = synchronized(lock) {
        stalePackets++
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
            invalidPackets = invalidPackets,
            stalePackets = stalePackets,
            estimatedLostPackets = estimatedLostPackets,
            estimatedLossPercent = lossPercent,
            packetsPerSecond = packetTimes.size,
            averageIntervalMs = average,
            jitterMs = jitter,
            lastPacketAgeMs = age,
            connected = connected,
            lastSequence = lastSequence,
            circleX = circleX,
            circleY = circleY,
            buttons = buttons,
            touching = touching,
            touchX = touchX,
            touchY = touchY,
            controlMode = controlMode,
            hidBackend = hidBackend,
            hidStatus = hidStatus,
            hidRecognized = hidRecognized
        )
    }

    private fun trimPacketTimes(nowMs: Long) {
        while (packetTimes.isNotEmpty() && nowMs - packetTimes.first() > RATE_WINDOW_MS) {
            packetTimes.removeFirst()
        }
    }

    /** Resets only in-memory diagnostics; used by deterministic unit tests. */
    internal fun resetForTest() = synchronized(lock) {
        packetTimes.clear()
        intervalSamples.clear()
        receiverListening = false
        receiverPort = 4950
        lastReceiverError = null
        validPackets = 0L
        stateChanges = 0L
        maintenancePackets = 0L
        previousControlPacket = null
        invalidPackets = 0L
        stalePackets = 0L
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
    }
}
