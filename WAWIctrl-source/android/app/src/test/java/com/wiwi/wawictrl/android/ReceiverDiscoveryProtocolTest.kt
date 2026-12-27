package com.wiwi.wawictrl.android

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Test

class ReceiverDiscoveryProtocolTest {
    @Test
    fun decodesOnlyValidVersionOneDiscoveryRequests() {
        val nonce = byteArrayOf(0x01, 0x23, 0x45, 0x67, 0x11, 0x22, 0x33, 0x44)
        val request = byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'D'.code.toByte(),
            1, 0) + nonce
        assertArrayEquals(nonce, ReceiverDiscoveryProtocol.decodeRequest(request, request.size))
        assertNull(ReceiverDiscoveryProtocol.decodeRequest(request, request.size - 1))
        assertNull(ReceiverDiscoveryProtocol.decodeRequest(request.copyOf().also { it[4] = 2 }, request.size))
        assertNull(ReceiverDiscoveryProtocol.decodeRequest(request.copyOf().also { it[5] = 1 }, request.size))
    }

    @Test
    fun encodesFixedSizeResponseWithPortNonceAndName() {
        val nonce = byteArrayOf(0x01, 0x23, 0x45, 0x67, 0x11, 0x22, 0x33, 0x44)
        val response = ReceiverDiscoveryProtocol.encodeResponse(nonce, 4950)
        assertEquals(ReceiverDiscoveryProtocol.RESPONSE_SIZE, response.size)
        assertArrayEquals(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'R'.code.toByte()),
            response.copyOfRange(0, 4))
        assertEquals(1, response[4].toInt())
        assertEquals(ReceiverDiscoveryProtocol.PLATFORM_ANDROID, response[5].toInt())
        assertEquals(4950, ByteBuffer.wrap(response, 6, 2).order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xFFFF)
        assertArrayEquals(nonce, response.copyOfRange(8, 16))
        assertEquals("WAWIctrl Android", response.copyOfRange(16, 48).takeWhile { it.toInt() != 0 }
            .toByteArray().toString(Charsets.US_ASCII))
    }
    @Test
    fun udpReceiverAnswersUnicastDiscoveryOnLoopback() {
        val reservation = DatagramSocket(0)
        val port = reservation.localPort
        reservation.close()

        val listening = CountDownLatch(1)
        val errors = mutableListOf<String>()
        val receiver = UdpReceiver(
            port,
            { listening.countDown() },
            { _, _ -> },
            { _, _ -> },
            { _, _ -> },
            { error -> synchronized(errors) { errors.add(error) } }
        )

        try {
            receiver.start()
            assertTrue("Android UDP receiver did not bind", listening.await(2, TimeUnit.SECONDS))

            val nonce = byteArrayOf(0x01, 0x23, 0x45, 0x67, 0x11, 0x22, 0x33, 0x44)
            val request = byteArrayOf(
                '3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'D'.code.toByte(),
                1, 0
            ) + nonce

            DatagramSocket().use { sender ->
                sender.soTimeout = 2_000
                sender.send(
                    DatagramPacket(
                        request, request.size, InetAddress.getByName("127.0.0.1"), port
                    )
                )
                val buffer = ByteArray(64)
                val datagram = DatagramPacket(buffer, buffer.size)
                sender.receive(datagram)

                val response = datagram.data.copyOfRange(0, datagram.length)
                assertEquals(ReceiverDiscoveryProtocol.RESPONSE_SIZE, response.size)
                assertArrayEquals(byteArrayOf(
                    '3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'R'.code.toByte()
                ), response.copyOfRange(0, 4))
                assertEquals(1, response[4].toInt())
                assertEquals(ReceiverDiscoveryProtocol.PLATFORM_ANDROID, response[5].toInt())
                assertEquals(port, ByteBuffer.wrap(response, 6, 2)
                    .order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xFFFF)
                assertArrayEquals(nonce, response.copyOfRange(8, 16))
                assertEquals(port, datagram.port)
            }
            assertTrue("Android receiver reported an error: $errors", errors.isEmpty())
        } finally {
            receiver.stop()
        }
    }

}
