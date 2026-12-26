package com.wiwi.wawictrl.android

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/** Wire format shared with the Nintendo 3DS discovery client and desktop receiver. */
internal object ReceiverDiscoveryProtocol {
    const val REQUEST_SIZE = 14
    const val RESPONSE_SIZE = 48
    const val PLATFORM_ANDROID = 1

    private val requestMagic = byteArrayOf(
        '3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'D'.code.toByte()
    )
    private val responseMagic = byteArrayOf(
        '3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'R'.code.toByte()
    )

    fun decodeRequest(data: ByteArray, length: Int): ByteArray? {
        if (length != REQUEST_SIZE || data.size < REQUEST_SIZE) return null
        if (!data.copyOfRange(0, 4).contentEquals(requestMagic)) return null
        if (data[4].toInt() != 1 || data[5].toInt() != 0) return null
        return data.copyOfRange(6, 14)
    }

    fun encodeResponse(nonce: ByteArray, port: Int, name: String = "WAWIctrl Android"): ByteArray {
        require(nonce.size == 8) { "Discovery nonce must contain exactly 8 bytes" }
        require(port in 1024..65535) { "Discovery port must be between 1024 and 65535" }
        val encodedName = name.toByteArray(StandardCharsets.US_ASCII)
        val nameBytes = encodedName.copyOf(minOf(31, encodedName.size))
        return ByteBuffer.allocate(RESPONSE_SIZE).order(ByteOrder.BIG_ENDIAN)
            .put(responseMagic)
            .put(1.toByte())
            .put(PLATFORM_ANDROID.toByte())
            .putShort(port.toShort())
            .put(nonce)
            .put(nameBytes)
            .put(ByteArray(32 - nameBytes.size))
            .array()
    }
}
