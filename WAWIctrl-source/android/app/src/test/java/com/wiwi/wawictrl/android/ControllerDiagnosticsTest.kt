package com.wiwi.wawictrl.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ControllerDiagnosticsTest {
    @Before
    fun resetDiagnostics() {
        ControllerDiagnostics.resetForTest()
    }

    private fun packet(sequence: Int, x: Int = 0, y: Int = 0) = ControllerPacket(
        sequence = sequence,
        buttons = 0L,
        circleX = x,
        circleY = y,
        touching = false,
        touchX = 0,
        touchY = 0
    )

    @Test
    fun countsAcceptedPacketsAndEstimatesForwardSequenceGaps() {
        ControllerDiagnostics.receiverStarted(4950)
        ControllerDiagnostics.recordAcceptedPacket("192.168.1.2:40000", packet(65_534), 100)
        ControllerDiagnostics.recordAcceptedPacket("192.168.1.2:40000", packet(65_535), 116)
        ControllerDiagnostics.recordAcceptedPacket("192.168.1.2:40000", packet(1), 148)

        val snapshot = ControllerDiagnostics.snapshot(160)
        assertEquals(3L, snapshot.validPackets)
        assertEquals(1L, snapshot.estimatedLostPackets)
        assertEquals(25.0, snapshot.estimatedLossPercent, 0.001)
        assertEquals(1, snapshot.lastSequence)
    }

    @Test
    fun doesNotCountNewSenderOrIdleRestartAsPacketLoss() {
        ControllerDiagnostics.receiverStarted(4950)
        ControllerDiagnostics.recordAcceptedPacket("192.168.1.2:40000", packet(900), 100)
        ControllerDiagnostics.recordAcceptedPacket("192.168.1.3:40000", packet(5), 120)
        ControllerDiagnostics.recordAcceptedPacket("192.168.1.3:40000", packet(2), 2_000)

        val snapshot = ControllerDiagnostics.snapshot(2_000)
        assertEquals(0L, snapshot.estimatedLostPackets)
        assertEquals(3L, snapshot.validPackets)
    }

    @Test
    fun calculatesAverageIntervalAndJitterFromRecentPackets() {
        ControllerDiagnostics.receiverStarted(4950)
        ControllerDiagnostics.recordAcceptedPacket("sender:40000", packet(1), 100)
        ControllerDiagnostics.recordAcceptedPacket("sender:40000", packet(2), 120)
        ControllerDiagnostics.recordAcceptedPacket("sender:40000", packet(3), 160)

        val snapshot = ControllerDiagnostics.snapshot(160)
        assertEquals(30L, snapshot.averageIntervalMs)
        assertEquals(10L, snapshot.jitterMs)
    }

    @Test
    fun detectsConnectionTimeoutAndTracksInvalidAndStalePackets() {
        ControllerDiagnostics.receiverStarted(4950)
        ControllerDiagnostics.receiverListening(4950)
        ControllerDiagnostics.recordAcceptedPacket("sender:40000", packet(1, 42, -17), 100)
        ControllerDiagnostics.recordInvalidPacket()
        ControllerDiagnostics.recordStalePacket()

        val connected = ControllerDiagnostics.snapshot(1_000)
        assertTrue(connected.connected)
        assertEquals(42, connected.circleX)
        assertEquals(-17, connected.circleY)
        assertEquals(1L, connected.invalidPackets)
        assertEquals(1L, connected.stalePackets)

        val disconnected = ControllerDiagnostics.snapshot(1_901)
        assertFalse(disconnected.connected)
    }

    @Test
    fun separatesControllerStateChangesFromKeepalivePackets() {
        ControllerDiagnostics.receiverStarted(4950)
        ControllerDiagnostics.recordAcceptedPacket("sender:40000", packet(1), 100)
        ControllerDiagnostics.recordAcceptedPacket("sender:40000", packet(2), 350)
        ControllerDiagnostics.recordAcceptedPacket("sender:40000", packet(3, x = 25), 600)

        val snapshot = ControllerDiagnostics.snapshot(650)
        assertEquals(3L, snapshot.validPackets)
        assertEquals(2L, snapshot.stateChanges)
        assertEquals(1L, snapshot.maintenancePackets)
    }

    @Test
    fun preservesReceiverErrorUntilReceiverIsExplicitlyStopped() {
        ControllerDiagnostics.receiverStarted(4950)
        ControllerDiagnostics.receiverFailed("No se pudo abrir UDP 4950: Address already in use")

        val failed = ControllerDiagnostics.snapshot(1_000)
        assertFalse(failed.receiverListening)
        assertEquals("No se pudo abrir UDP 4950: Address already in use", failed.receiverError)

        ControllerDiagnostics.receiverStopped()
        val stopped = ControllerDiagnostics.snapshot(1_000)
        assertEquals(null, stopped.receiverError)
    }

    @Test
    fun preservesSocketErrorsAndCountsReopensAfterRecovery() {
        ControllerDiagnostics.serviceStarted(4950, "test")
        ControllerDiagnostics.receiverStarted(4950)
        ControllerDiagnostics.receiverListening(4950)
        ControllerDiagnostics.receiverFailed("UDP 4950 · SocketException: Network is down")
        ControllerDiagnostics.receiverRetryScheduled(1_000)
        ControllerDiagnostics.receiverListening(4950)

        val snapshot = ControllerDiagnostics.snapshot(1_000)
        assertTrue(snapshot.serviceRunning)
        assertTrue(snapshot.receiverListening)
        assertEquals(2L, snapshot.socketBindCount)
        assertEquals(1L, snapshot.socketReopenCount)
        assertEquals(1L, snapshot.socketRetryCount)
        assertEquals("UDP 4950 · SocketException: Network is down", snapshot.lastSocketError)
        assertTrue(snapshot.recentEvents.isNotEmpty())
    }

    @Test
    fun computesPacketsPerSecondUsingRollingOneSecondWindow() {
        ControllerDiagnostics.receiverStarted(4950)
        for (sequence in 0 until 60) {
            ControllerDiagnostics.recordAcceptedPacket("sender:40000", packet(sequence), 1_000L + sequence * 16L)
        }

        val snapshot = ControllerDiagnostics.snapshot(1_960)
        assertTrue(snapshot.packetsPerSecond in 60..61)
    }
}
