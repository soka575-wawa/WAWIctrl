package com.wiwi.wawictrl.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UdpSequenceTrackerTest {
    @Test
    fun acceptsFirstPacketAndIncreasingSequences() {
        val tracker = UdpSequenceTracker()
        assertTrue(tracker.accept("192.168.1.20:40000", 10, 100))
        assertTrue(tracker.accept("192.168.1.20:40000", 11, 116))
        assertTrue(tracker.accept("192.168.1.20:40000", 12, 132))
    }

    @Test
    fun rejectsDuplicatesAndOutOfOrderPacketsWithoutAdvancingState() {
        val tracker = UdpSequenceTracker()
        assertTrue(tracker.accept("sender:40000", 100, 100))
        assertFalse(tracker.accept("sender:40000", 100, 110))
        assertFalse(tracker.accept("sender:40000", 99, 120))
        assertTrue(tracker.accept("sender:40000", 101, 130))
    }

    @Test
    fun acceptsNaturalUnsignedSequenceWraparound() {
        val tracker = UdpSequenceTracker()
        assertTrue(tracker.accept("sender:40000", 65_534, 100))
        assertTrue(tracker.accept("sender:40000", 65_535, 116))
        assertTrue(tracker.accept("sender:40000", 0, 132))
        assertTrue(tracker.accept("sender:40000", 1, 148))
    }

    @Test
    fun treatsChangedUdpSourcePortAsANewSenderSession() {
        val tracker = UdpSequenceTracker()
        assertTrue(tracker.accept("192.168.1.20:40000", 25_000, 100))
        // Same 3DS IP, new ephemeral UDP port after restarting the homebrew.
        assertTrue(tracker.accept("192.168.1.20:41000", 0, 120))
        assertTrue(tracker.accept("192.168.1.20:41000", 1, 136))
    }

    @Test
    fun resetsSameEndpointAfterIdleTimeout() {
        val tracker = UdpSequenceTracker(idleResetMs = 1_800)
        assertTrue(tracker.accept("sender:40000", 30_000, 100))
        assertTrue(tracker.accept("sender:40000", 0, 1_901))
    }

    @Test
    fun rejectedPacketsDoNotExtendTheIdleTimeout() {
        val tracker = UdpSequenceTracker(idleResetMs = 1_800)
        assertTrue(tracker.accept("sender:40000", 30_000, 100))
        assertFalse(tracker.accept("sender:40000", 2, 1_500))
        // More than 1.8 seconds after the last accepted packet, not the rejected one.
        assertTrue(tracker.accept("sender:40000", 0, 1_901))
    }
}
