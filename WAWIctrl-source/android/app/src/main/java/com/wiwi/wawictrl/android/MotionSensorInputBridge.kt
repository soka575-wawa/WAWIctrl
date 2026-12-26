package com.wiwi.wawictrl.android

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicLong
import java.util.Locale

/** Non-blocking bridge from the UDP worker to Android input-device and global sensor paths. */
internal object MotionSensorInputBridge {
    private val queue = ArrayBlockingQueue<MotionPacket>(64)
    private val sentPackets = AtomicLong(0)
    private val droppedPackets = AtomicLong(0)
    private val globalSentPackets = AtomicLong(0)
    private val globalFailedPackets = AtomicLong(0)
    private val androidAccelEvents = AtomicLong(0)
    private val androidGyroEvents = AtomicLong(0)
    @Volatile private var lastAndroidAccel = "—"
    @Volatile private var lastAndroidGyro = "—"
    @Volatile private var inputDeviceScanSummary = "sin escaneo"

    @Volatile private var active = false
    @Volatile private var androidDeviceReady = false
    @Volatile private var sender: ((MotionPacket) -> Unit)? = null
    @Volatile private var globalSender: ((MotionPacket) -> Unit)? = null
    @Volatile private var globalStatus = "inyección global apagada"
    @Volatile private var worker: Thread? = null
    @Volatile private var spanishStatus = "Sensores virtuales desconectados"
    @Volatile private var englishStatus = "Virtual sensors disconnected"

    @Synchronized
    fun attachUserService(remote: IHidUserService, result: String) {
        attach("Shizuku UserService: $result") { packet ->
            remote.sendMotionSamples(
                packet.sequence, packet.flags, packet.accelRawPerG, packet.gyroRawPerDpsX1000,
                LongArray(packet.samples.size) { packet.samples[it].timestampUs },
                IntArray(packet.samples.size) { packet.samples[it].sensorType },
                IntArray(packet.samples.size) { packet.samples[it].x },
                IntArray(packet.samples.size) { packet.samples[it].y },
                IntArray(packet.samples.size) { packet.samples[it].z }
            )
        }
    }

    @Synchronized
    fun attachRemoteProcess(remote: ShizukuRemoteProcessHidController, result: String) {
        attach("Shizuku RemoteProcess: $result") { packet ->
            remote.sendMotionSamples(
                packet.sequence, packet.flags, packet.accelRawPerG, packet.gyroRawPerDpsX1000,
                LongArray(packet.samples.size) { packet.samples[it].timestampUs },
                IntArray(packet.samples.size) { packet.samples[it].sensorType },
                IntArray(packet.samples.size) { packet.samples[it].x },
                IntArray(packet.samples.size) { packet.samples[it].y },
                IntArray(packet.samples.size) { packet.samples[it].z }
            )
        }
    }

    @Synchronized
    fun enableGlobalInjection(remote: IHidUserService) {
        globalSender = { packet ->
            remote.sendGlobalMotionSamples(
                packet.sequence, packet.flags, packet.accelRawPerG, packet.gyroRawPerDpsX1000,
                LongArray(packet.samples.size) { packet.samples[it].timestampUs },
                IntArray(packet.samples.size) { packet.samples[it].sensorType },
                IntArray(packet.samples.size) { packet.samples[it].x },
                IntArray(packet.samples.size) { packet.samples[it].y },
                IntArray(packet.samples.size) { packet.samples[it].z }
            )
        }
        globalSentPackets.set(0)
        globalFailedPackets.set(0)
        globalStatus = "inyección global ACTIVA (reemplaza temporalmente sensores físicos)"
    }

    @Synchronized
    fun disableGlobalInjection(status: String = "inyección global apagada") {
        globalSender = null
        globalStatus = status
    }

    @Synchronized
    private fun attach(backend: String, send: (MotionPacket) -> Unit) {
        detachWorker()
        queue.clear()
        sentPackets.set(0)
        droppedPackets.set(0)
        sender = send
        active = true
        androidDeviceReady = false
        spanishStatus = "uinput registrado; esperando detección de Android"
        englishStatus = "uinput registered; waiting for Android enumeration"
        worker = Thread({
            while (active) {
                try {
                    val packet = queue.take()
                    if (!active) continue

                    if (androidDeviceReady) {
                        val currentSender = sender
                        if (currentSender != null) {
                            try {
                                currentSender(packet)
                                sentPackets.incrementAndGet()
                            } catch (error: Exception) {
                                setError("No se pudieron enviar muestras al InputDevice: ${error.message ?: error.javaClass.simpleName}")
                                active = false
                            }
                        }
                    }

                    val currentGlobalSender = globalSender
                    if (active && currentGlobalSender != null) {
                        try {
                            currentGlobalSender(packet)
                            globalSentPackets.incrementAndGet()
                        } catch (error: Exception) {
                            globalFailedPackets.incrementAndGet()
                            disableGlobalInjection(
                                "inyección global DETENIDA: ${error.message ?: error.javaClass.simpleName}"
                            )
                        }
                    }
                } catch (_: InterruptedException) {
                    if (!active) break
                }
            }
        }, "WAWIctrl-Motion-Input").apply {
            isDaemon = true
            start()
        }
        spanishStatus = "Backend activo ($backend); esperando el dispositivo de sensores"
        englishStatus = "Backend active ($backend); waiting for sensor device"
    }

    @Synchronized
    fun updateAndroidDevice(
        present: Boolean, hasAccelerometer: Boolean, hasGyroscope: Boolean, supported: Boolean = true
    ) {
        androidDeviceReady = present && hasAccelerometer && hasGyroscope
        when {
            !supported -> {
                spanishStatus = "Sensores por InputDevice requieren Android 12+"
                englishStatus = "InputDevice sensors require Android 12+"
            }
            !present && active -> {
                spanishStatus = "Esperando dispositivo uinput en Android"
                englishStatus = "Waiting for Android uinput device"
            }
            !present -> {
                spanishStatus = "Dispositivo de sensores no detectado"
                englishStatus = "Sensor device not detected"
            }
            !hasAccelerometer && !hasGyroscope -> {
                spanishStatus = "Android detecta uinput, pero no mapea sensores"
                englishStatus = "Android sees uinput, but exposes no mapped sensors"
            }
            hasAccelerometer && hasGyroscope -> {
                spanishStatus = "Android expone acelerometro + giroscopio"
                englishStatus = "Android exposes accelerometer + gyroscope"
            }
            hasAccelerometer -> {
                spanishStatus = "Android expone solo acelerometro"
                englishStatus = "Android exposes accelerometer only"
            }
            else -> {
                spanishStatus = "Android expone solo giroscopio"
                englishStatus = "Android exposes gyroscope only"
            }
        }
    }

    fun recordAndroidSensorEvent(sensorType: Int, values: FloatArray, timestampNs: Long) {
        val formatted = values.take(3).joinToString(prefix = "[", postfix = "]") { "%.2f".format(Locale.US, it) }
        when (sensorType) {
            android.hardware.Sensor.TYPE_ACCELEROMETER -> {
                lastAndroidAccel = formatted
                androidAccelEvents.incrementAndGet()
            }
            android.hardware.Sensor.TYPE_GYROSCOPE -> {
                lastAndroidGyro = formatted
                androidGyroEvents.incrementAndGet()
            }
        }
    }

    fun publish(packet: MotionPacket) {
        if (!active || (!androidDeviceReady && globalSender == null)) return
        if (!queue.offer(packet)) {
            queue.poll()
            if (queue.offer(packet)) droppedPackets.incrementAndGet()
        }
    }

    @Synchronized
    fun setInputDeviceScanSummary(summary: String) {
        inputDeviceScanSummary = summary.take(180)
    }

    @Synchronized
    fun setError(message: String) {
        androidDeviceReady = false
        spanishStatus = "Error de sensores virtuales: $message"
        englishStatus = "Virtual sensor error: $message"
    }

    @Synchronized
    fun detach() {
        active = false
        androidDeviceReady = false
        sender = null
        globalSender = null
        globalStatus = "inyección global apagada"
        queue.clear()
        detachWorker()
        spanishStatus = "Sensores virtuales desconectados"
        englishStatus = "Virtual sensors disconnected"
    }

    fun status(english: Boolean): String {
        val base = if (english) englishStatus else spanishStatus
        val androidValues = if (english) {
            "Android callbacks A:${androidAccelEvents.get()} G:${androidGyroEvents.get()} · last A:$lastAndroidAccel G:$lastAndroidGyro"
        } else {
            "Callbacks Android A:${androidAccelEvents.get()} G:${androidGyroEvents.get()} · ult A:$lastAndroidAccel G:$lastAndroidGyro"
        }
        return "$base · TX ${sentPackets.get()} / drops ${droppedPackets.get()} · Global TX ${globalSentPackets.get()} / errors ${globalFailedPackets.get()} · $globalStatus · $androidValues · devices:$inputDeviceScanSummary"
    }

    private fun detachWorker() {
        active = false
        worker?.interrupt()
        worker = null
    }
}
