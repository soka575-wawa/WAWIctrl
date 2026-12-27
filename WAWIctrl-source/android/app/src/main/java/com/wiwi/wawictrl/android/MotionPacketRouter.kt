package com.wiwi.wawictrl.android

/** Delivers validated motion packets to the active UI/input owner without owning UDP. */
internal object MotionPacketRouter {
    fun interface Listener {
        fun onMotionPacket(packet: MotionPacket)
    }

    @Volatile
    private var listener: Listener? = null

    fun register(value: Listener) {
        listener = value
    }

    fun unregister(value: Listener) {
        if (listener === value) listener = null
    }

    fun packet(packet: MotionPacket) {
        val target = listener ?: return
        try {
            target.onMotionPacket(packet)
        } catch (error: Exception) {
            ControllerDiagnostics.recordEvent(
                "Motion input handler failed: " + error.javaClass.simpleName + ": " + error.message
            )
        }
    }
}
