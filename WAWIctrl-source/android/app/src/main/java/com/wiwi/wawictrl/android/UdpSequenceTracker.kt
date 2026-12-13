package com.wiwi.wawictrl.android

/**
 * Filters duplicate and out-of-order 16-bit packet sequences.
 *
 * A sender endpoint (source IP + UDP port) represents one sender session. The
 * idle timeout is a fallback for devices that restart and reuse the same port.
 */
internal class UdpSequenceTracker(
    private val idleResetMs: Long = 1_800L
) {
    private var previousSender: String? = null
    private var previousSequence: Int? = null
    private var previousAcceptedAtMs: Long? = null

    init {
        require(idleResetMs > 0L) { "idleResetMs must be positive." }
    }

    fun accept(sender: String, sequence: Int, nowMs: Long): Boolean {
        require(sender.isNotBlank()) { "sender must not be blank." }
        require(sequence in 0..0xFFFF) { "sequence must be an unsigned 16-bit value." }
        require(nowMs >= 0L) { "nowMs must be non-negative." }

        val lastAcceptedAt = previousAcceptedAtMs
        val isNewSession = sender != previousSender ||
            lastAcceptedAt == null ||
            nowMs - lastAcceptedAt > idleResetMs

        if (isNewSession) {
            previousSender = sender
            previousSequence = null
        }

        val lastSequence = previousSequence
        if (lastSequence != null) {
            val delta = (sequence - lastSequence + 65_536) % 65_536
            // Zero is a duplicate; the upper half of the sequence space is old data.
            if (delta == 0 || delta >= 32_768) return false
        }

        previousSequence = sequence
        previousAcceptedAtMs = nowMs
        return true
    }
}
