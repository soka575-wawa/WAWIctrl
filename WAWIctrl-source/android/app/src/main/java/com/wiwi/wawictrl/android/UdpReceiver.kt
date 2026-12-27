package com.wiwi.wawictrl.android

import android.os.SystemClock
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException

private fun invalidDatagramReason(data: ByteArray, length: Int): String {
    if (length < 5) return "too_short"
    if (data[0] != '3'.code.toByte() || data[1] != 'D'.code.toByte() ||
        data[2] != 'C'.code.toByte() || data[3] != 'P'.code.toByte()
    ) return "bad_magic"

    val version = data[4].toInt() and 0xFF
    val expectedLength = when (version) {
        1 -> ControllerPacket.SIZE_V1
        2 -> ControllerPacket.SIZE_V2
        4 -> ControllerPacket.SIZE_V4
        5 -> ControllerPacket.SIZE_V5
        else -> return "unsupported_version_$version"
    }
    return if (length == expectedLength) "invalid_packet" else "wrong_size_v$version"
}

/** UDP worker owned by ControllerStatusService; it retries socket failures while running. */
internal class UdpReceiver(
    private val port: Int,
    private val onListening: () -> Unit,
    private val onPacket: (String, ControllerPacket) -> Unit,
    private val onInvalidPacket: (String, Int) -> Unit,
    private val onStalePacket: (String, Int) -> Unit,
    private val onError: (String) -> Unit,
    private val onMotionPacket: (String, MotionPacket) -> Unit = { _, _ -> }
) {
    private val lifecycleLock = Any()

    @Volatile
    private var running = false

    @Volatile
    private var socket: DatagramSocket? = null

    @Volatile
    private var socketRestartRequested = false

    private var worker: Thread? = null

    fun start() {
        synchronized(lifecycleLock) {
            if (running || worker?.isAlive == true) return
            ControllerDiagnostics.receiverStarted(port)
            running = true
            worker = Thread({ receiveLoop() }, "3DS-UDP-Receiver").apply {
                isDaemon = true
                start()
            }
        }
    }

    private fun monotonicNowMs(): Long = try {
        SystemClock.elapsedRealtime()
    } catch (_: RuntimeException) {
        // Android framework clock methods are stubs in local JVM unit tests.
        System.nanoTime() / 1_000_000L
    }

    private fun receiveLoop() {
        val sequenceTracker = UdpSequenceTracker()
        val motionSequenceTracker = UdpSequenceTracker()
        var retryAttempt = 0
        try {
            while (running) {
                var localSocket: DatagramSocket? = null
                try {
                    localSocket = DatagramSocket(null)
                    localSocket.reuseAddress = false
                    localSocket.soTimeout = 1_500
                    localSocket.bind(InetSocketAddress("0.0.0.0", port))
                    socket = localSocket
                    ControllerDiagnostics.receiverListening(port)
                    onListening()
                    retryAttempt = 0

                    val buffer = ByteArray(65_535)
                    while (running && !localSocket.isClosed) {
                        val datagram = DatagramPacket(buffer, buffer.size)
                        try {
                            localSocket.receive(datagram)
                        } catch (_: SocketTimeoutException) {
                            continue
                        }

                        if (!running) break
                        val source = datagram.address?.hostAddress ?: "desconocida"
                        val discoveryNonce = ReceiverDiscoveryProtocol.decodeRequest(datagram.data, datagram.length)
                        if (discoveryNonce != null) {
                            try {
                                val response = ReceiverDiscoveryProtocol.encodeResponse(discoveryNonce, port)
                                localSocket.send(DatagramPacket(response, response.size, datagram.address, datagram.port))
                            } catch (error: Exception) {
                                ControllerDiagnostics.recordEvent(
                                    "Receiver discovery reply failed: ${error.javaClass.simpleName}"
                                )
                            }
                            continue
                        }

                        ControllerDiagnostics.recordDatagramReceived()
                        if (datagram.length >= 4 &&
                            datagram.data[0] == '3'.code.toByte() &&
                            datagram.data[1] == 'D'.code.toByte() &&
                            datagram.data[2] == 'M'.code.toByte() &&
                            datagram.data[3] == 'S'.code.toByte()
                        ) {
                            val motion = MotionPacket.decode(datagram.data, datagram.length)
                            if (motion == null) {
                                ControllerDiagnostics.recordInvalidPacket("invalid_3dms")
                                onInvalidPacket(source, datagram.length)
                                continue
                            }
                            val senderEndpoint = source + ":" + datagram.port
                            if (!motionSequenceTracker.accept(
                                    senderEndpoint, motion.sequence, monotonicNowMs()
                                )
                            ) {
                                ControllerDiagnostics.recordEvent(
                                    "IMU datagram duplicated/out of order (seq=" + motion.sequence + ")"
                                )
                                continue
                            }
                            try {
                                onMotionPacket(source, motion)
                            } catch (error: Exception) {
                                ControllerDiagnostics.recordEvent(
                                    "IMU processing failed: " + error.javaClass.simpleName + ": " + error.message
                                )
                            }
                            continue
                        }

                        val decoded = ControllerPacket.decode(datagram.data, datagram.length)
                        if (decoded == null) {
                            ControllerDiagnostics.recordInvalidPacket(
                                invalidDatagramReason(datagram.data, datagram.length)
                            )
                            onInvalidPacket(source, datagram.length)
                            continue
                        }

                        val now = monotonicNowMs()
                        val senderEndpoint = "${source}:${datagram.port}"
                        if (!sequenceTracker.accept(senderEndpoint, decoded.sequence, now)) {
                            ControllerDiagnostics.recordStalePacket(senderEndpoint, decoded.sequence)
                            onStalePacket(source, decoded.sequence)
                            continue
                        }

                        ControllerDiagnostics.recordAcceptedPacket(senderEndpoint, decoded, now)

                        // ACK delivery is diagnostic too; packet acceptance is kept separate.
                        try {
                            val ack = ControllerPacket.encodeAck(decoded.sequence)
                            val response = DatagramPacket(ack, ack.size, datagram.address, datagram.port)
                            localSocket.send(response)
                            ControllerDiagnostics.recordAckSendSuccess()
                        } catch (error: Exception) {
                            ControllerDiagnostics.recordAckSendError(
                                "${error.javaClass.simpleName}: ${error.message ?: "desconocido"}"
                            )
                        }

                        onPacket(source, decoded)
                    }
                } catch (error: Exception) {
                    if (running) {
                        if (socketRestartRequested) {
                            socketRestartRequested = false
                            ControllerDiagnostics.recordEvent("Socket UDP cerrado intencionalmente para recuperacion de red")
                        } else {
                            val message = "UDP $port · ${error.javaClass.simpleName}: ${error.message ?: "sin detalle"}"
                            ControllerDiagnostics.receiverFailed(message)
                            onError(message)
                        }
                    }
                } finally {
                    if (socket === localSocket) socket = null
                    try { localSocket?.close() } catch (_: Exception) { }
                }

                if (running) {
                    retryAttempt = (retryAttempt + 1).coerceAtMost(6)
                    val delayMs = minOf(15_000L, 500L * (1L shl (retryAttempt - 1)))
                    ControllerDiagnostics.receiverRetryScheduled(delayMs)
                    try {
                        Thread.sleep(delayMs)
                    } catch (_: InterruptedException) {
                        if (!running) break
                        Thread.currentThread().interrupt()
                    }
                }
            }
        } finally {
            running = false
            synchronized(lifecycleLock) {
                if (worker === Thread.currentThread()) worker = null
            }
        }
    }

    /** Forces the receive loop to close and recreate its socket after a Wi-Fi transition. */
    fun restartSocket(reason: String) {
        ControllerDiagnostics.recordNetworkEvent(reason)
        val activeSocket = socket
        if (activeSocket != null) {
            socketRestartRequested = true
            try { activeSocket.close() } catch (_: Exception) { }
        }
    }

    fun stop() {
        synchronized(lifecycleLock) {
            running = false
            try { socket?.close() } catch (_: Exception) { }
            socket = null
        }
        ControllerDiagnostics.receiverStopped()
        val thread = worker
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(1_000L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    fun isRunning(): Boolean = running && worker?.isAlive == true
}
