package com.wiwi.wawictrl.android

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Decodifica el protocolo 3DCP v1 enviado por el homebrew de Nintendo 3DS. */
data class ControllerPacket(
    val sequence: Int,
    val buttons: Long,
    val circleX: Int,
    val circleY: Int,
    val touching: Boolean,
    val touchX: Int,
    val touchY: Int
) {
    companion object {
        const val SIZE = 20
        private val MAGIC = byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte())

        /** ACK 3DCA v1: confirma la recepcion de un paquete 3DCP. */
        fun encodeAck(sequence: Int): ByteArray {
            return ByteBuffer.allocate(8)
                .order(ByteOrder.BIG_ENDIAN)
                .put(byteArrayOf('3'.code.toByte(), 'D'.code.toByte(), 'C'.code.toByte(), 'A'.code.toByte()))
                .put(1.toByte())
                .put(0.toByte())
                .putShort(sequence.toShort())
                .array()
        }

        fun decode(data: ByteArray, length: Int): ControllerPacket? {
            if (length != SIZE) return null
            val input = ByteBuffer.wrap(data, 0, length).order(ByteOrder.BIG_ENDIAN)
            for (expected in MAGIC) {
                if (input.get() != expected) return null
            }
            val version = input.get().toInt() and 0xFF
            if (version != 1) return null
            val flags = input.get().toInt() and 0xFF
            val sequence = input.short.toInt() and 0xFFFF
            val buttons = input.int.toLong() and 0xFFFF_FFFFL
            val circleX = input.short.toInt()
            val circleY = input.short.toInt()
            val touchX = input.short.toInt() and 0xFFFF
            val touchY = input.short.toInt() and 0xFFFF
            return ControllerPacket(
                sequence = sequence,
                buttons = buttons,
                circleX = circleX,
                circleY = circleY,
                touching = (flags and 1) != 0,
                touchX = touchX,
                touchY = touchY
            )
        }
    }
}
