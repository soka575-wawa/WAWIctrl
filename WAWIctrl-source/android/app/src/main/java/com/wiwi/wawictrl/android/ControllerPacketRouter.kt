package com.wiwi.wawictrl.android

/** Routes UDP events to the currently attached screen without making it own the socket. */
object ControllerPacketRouter {
    interface Listener {
        fun onReceiverListening(port: Int)
        fun onControllerPacket(source: String, packet: ControllerPacket)
        fun onInvalidPacket(source: String, length: Int)
        fun onStalePacket(source: String, sequence: Int)
        fun onReceiverError(message: String)
    }

    @Volatile
    private var listener: Listener? = null

    fun register(newListener: Listener) {
        listener = newListener
    }

    fun unregister(oldListener: Listener) {
        if (listener === oldListener) listener = null
    }

    fun hasListener(): Boolean = listener != null

    fun receiverListening(port: Int) = safely("listener") { it.onReceiverListening(port) }
    fun packet(source: String, packet: ControllerPacket) = safely("packet") { it.onControllerPacket(source, packet) }
    fun invalidPacket(source: String, length: Int) = safely("invalid-packet") { it.onInvalidPacket(source, length) }
    fun stalePacket(source: String, sequence: Int) = safely("stale-packet") { it.onStalePacket(source, sequence) }
    fun receiverError(message: String) = safely("receiver-error") { it.onReceiverError(message) }

    private inline fun safely(event: String, action: (Listener) -> Unit) {
        val target = listener ?: return
        try {
            action(target)
        } catch (error: Exception) {
            ControllerDiagnostics.recordEvent("Error en manejador de actividad ($event): ${error.javaClass.simpleName}: ${error.message}")
        }
    }
}
