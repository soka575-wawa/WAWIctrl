package com.wiwi.wawictrl.android

import android.os.SystemClock
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException

/** Single-owner UDP receiver with sequence filtering and a bounded stop path. */
class UdpReceiver(
    private val port: Int,
    private val onListening: () -> Unit,
    private val onPacket: (String, ControllerPacket) -> Unit,
    private val onInvalidPacket: (String, Int) -> Unit,
    private val onStalePacket: (String, Int) -> Unit,
    private val onError: (String) -> Unit
) {
    private val lifecycleLock = Any()

    @Volatile
    private var running = false

    @Volatile
    private var socket: DatagramSocket? = null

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

    private fun receiveLoop() {
        var localSocket: DatagramSocket? = null
        // Include the UDP source port: a restarted 3DS process normally gets a new
        // ephemeral port, which lets us recognize its fresh sequence immediately.
        val sequenceTracker = UdpSequenceTracker()
        try {
            localSocket = DatagramSocket(null)
            localSocket.reuseAddress = false
            localSocket.bind(InetSocketAddress("0.0.0.0", port))
            localSocket.soTimeout = 500
            socket = localSocket
            ControllerDiagnostics.receiverListening(port)
            onListening()

            val buffer = ByteArray(64)
            while (running) {
                val datagram = DatagramPacket(buffer, buffer.size)
                try {
                    localSocket.receive(datagram)
                    if (!running) break
                    val source = datagram.address?.hostAddress ?: "desconocida"
                    val decoded = ControllerPacket.decode(datagram.data, datagram.length)
                    if (decoded == null) {
                        ControllerDiagnostics.recordInvalidPacket()
                        onInvalidPacket(source, datagram.length)
                        continue
                    }

                    val now = SystemClock.elapsedRealtime()
                    val senderEndpoint = "${source}:${datagram.port}"
                    // The endpoint identifies a sender session. If a device reuses the same
                    // endpoint, the idle timeout still permits recovery after a restart.
                    if (!sequenceTracker.accept(senderEndpoint, decoded.sequence, now)) {
                        ControllerDiagnostics.recordStalePacket()
                        onStalePacket(source, decoded.sequence)
                        continue
                    }

                    ControllerDiagnostics.recordAcceptedPacket(senderEndpoint, decoded, now)

                    // Responde al puerto de origen del 3DS para que este pueda
                    // distinguir un receptor Android activo de un simple sendto exitoso.
                    try {
                        val ack = ControllerPacket.encodeAck(decoded.sequence)
                        val response = DatagramPacket(
                            ack, ack.size, datagram.address, datagram.port
                        )
                        localSocket.send(response)
                    } catch (_: Exception) {
                        // La entrada sigue siendo valida; el 3DS mostrara espera
                        // si no recibe la confirmacion.
                    }

                    onPacket(source, decoded)
                } catch (_: SocketTimeoutException) {
                    // Periodic wake-up lets stop() terminate promptly.
                } catch (e: SocketException) {
                    if (running) {
                        val message = "Error del socket: ${e.message ?: "desconocido"}"
                        ControllerDiagnostics.receiverFailed(message)
                        onError(message)
                    }
                    break
                }
            }
        } catch (e: Exception) {
            if (running) {
                val message = "No se pudo abrir UDP $port: ${e.message ?: e.javaClass.simpleName}"
                ControllerDiagnostics.receiverFailed(message)
                onError(message)
            }
        } finally {
            running = false
            try { localSocket?.close() } catch (_: Exception) { }
            socket = null
            synchronized(lifecycleLock) {
                if (worker === Thread.currentThread()) worker = null
            }
        }
    }

    fun stop() {
        ControllerDiagnostics.receiverStopped()
        val thread: Thread?
        synchronized(lifecycleLock) {
            running = false
            try { socket?.close() } catch (_: Exception) { }
            socket = null
            thread = worker
        }
        if (thread != null && thread !== Thread.currentThread()) {
            try { thread.join(350L) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        }
    }

    fun isRunning(): Boolean = running
}
