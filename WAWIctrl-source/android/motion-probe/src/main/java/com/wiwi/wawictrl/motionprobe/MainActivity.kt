package com.wiwi.wawictrl.motionprobe

import android.app.Activity
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.InputDevice
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/**
 * Standalone cross-package probe for Android sensors attached to external InputDevices.
 * It deliberately has no dependency on WAWIctrl, Shizuku, or privileged permissions.
 */
class MainActivity : Activity() {
    private lateinit var inputManager: InputManager
    private lateinit var globalSensorManager: SensorManager
    private lateinit var sensorThread: HandlerThread
    private lateinit var sensorHandler: Handler
    private lateinit var output: TextView

    private var devices: List<InputDevice> = emptyList()
    private var selectedDevice: InputDevice? = null
    private var selectedSensorManager: SensorManager? = null
    private var selectedSensors: List<Sensor> = emptyList()

    @Volatile private var globalAccel = "sin muestras"
    @Volatile private var globalGyro = "sin muestras"
    @Volatile private var deviceAccel = "sin muestras"
    @Volatile private var deviceGyro = "sin muestras"
    @Volatile private var globalAccelCount = 0L
    @Volatile private var globalGyroCount = 0L
    @Volatile private var deviceAccelCount = 0L
    @Volatile private var deviceGyroCount = 0L
    @Volatile private var lastRenderMs = 0L

    private val globalListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> {
                    globalAccel = formatEvent(event)
                    globalAccelCount++
                }
                Sensor.TYPE_GYROSCOPE -> {
                    globalGyro = formatEvent(event)
                    globalGyroCount++
                }
            }
            renderThrottled()
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val deviceListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> {
                    deviceAccel = formatEvent(event)
                    deviceAccelCount++
                }
                Sensor.TYPE_GYROSCOPE -> {
                    deviceGyro = formatEvent(event)
                    deviceGyroCount++
                }
            }
            renderThrottled()
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val inputListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refreshDevices()
        override fun onInputDeviceRemoved(deviceId: Int) = refreshDevices()
        override fun onInputDeviceChanged(deviceId: Int) = refreshDevices()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inputManager = getSystemService(INPUT_SERVICE) as InputManager
        globalSensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        sensorThread = HandlerThread("WAWIctrl-Motion-Probe").apply { start() }
        sensorHandler = Handler(sensorThread.looper)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        inputManager.registerInputDeviceListener(inputListener, Handler(mainLooper))
        startGlobalMonitoring()
        refreshDevices()
    }

    override fun onPause() {
        inputManager.unregisterInputDeviceListener(inputListener)
        globalSensorManager.unregisterListener(globalListener)
        selectedSensorManager?.unregisterListener(deviceListener)
        selectedSensorManager = null
        selectedDevice = null
        selectedSensors = emptyList()
        super.onPause()
    }

    override fun onDestroy() {
        sensorThread.quitSafely()
        super.onDestroy()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 16)
            setBackgroundColor(0xFF10151D.toInt())
        }
        val title = TextView(this).apply {
            text = "WAWIctrl Motion Probe"
            textSize = 22f
            setTextColor(0xFFFFFFFF.toInt())
        }
        root.addView(title)

        val explanation = TextView(this).apply {
            text = "Prueba independiente: esta APK no usa el codigo ni el proceso de WAWIctrl y no necesita Shizuku. Mantén abierto el receptor experimental y conecta la 3DS."
            textSize = 13f
            setTextColor(0xFFB8C3D1.toInt())
            setPadding(0, 10, 0, 14)
        }
        root.addView(explanation)

        val refresh = Button(this).apply {
            text = "ACTUALIZAR DISPOSITIVOS"
            setOnClickListener { refreshDevices() }
        }
        root.addView(refresh)

        output = TextView(this).apply {
            textSize = 12f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(0xFFE7EDF5.toInt())
            setPadding(0, 12, 0, 20)
            text = "Buscando dispositivos..."
        }
        val scroll = ScrollView(this).apply {
            addView(output)
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun startGlobalMonitoring() {
        listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE).forEach { type ->
            val sensor = globalSensorManager.getDefaultSensor(type)
            if (sensor != null) {
                globalSensorManager.registerListener(
                    globalListener, sensor, SensorManager.SENSOR_DELAY_GAME, sensorHandler
                )
            }
        }
    }

    @Synchronized
    private fun refreshDevices() {
        devices = InputDevice.getDeviceIds()
            .asSequence()
            .mapNotNull { id -> InputDevice.getDevice(id) }
            .toList()
            .sortedBy { it.name.lowercase(Locale.ROOT) }

        val target = devices.firstOrNull {
            it.name.equals("WAWIctrl Motion Sensors", ignoreCase = true)
        } ?: devices.firstOrNull {
            it.name.contains("WAWIctrl", ignoreCase = true) ||
                (it.vendorId == 0x054c && it.productId == 0x05c4)
        }

        if (target?.id != selectedDevice?.id) {
            selectedSensorManager?.unregisterListener(deviceListener)
            selectedDevice = target
            selectedSensorManager = null
            selectedSensors = emptyList()
            deviceAccel = "sin muestras"
            deviceGyro = "sin muestras"
            deviceAccelCount = 0
            deviceGyroCount = 0

            if (target != null && Build.VERSION.SDK_INT >= 31) {
                val manager = target.sensorManager
                val available = manager.getSensorList(Sensor.TYPE_ALL)
                selectedSensorManager = manager
                selectedSensors = available
                available.filter {
                    it.type == Sensor.TYPE_ACCELEROMETER || it.type == Sensor.TYPE_GYROSCOPE
                }.forEach { sensor ->
                    manager.registerListener(
                        deviceListener, sensor, SensorManager.SENSOR_DELAY_GAME, sensorHandler
                    )
                }
            }
        } else if (target != null && selectedSensorManager == null && Build.VERSION.SDK_INT >= 31) {
            val manager = target.sensorManager
            selectedSensorManager = manager
            selectedSensors = manager.getSensorList(Sensor.TYPE_ALL)
            selectedSensors.filter {
                it.type == Sensor.TYPE_ACCELEROMETER || it.type == Sensor.TYPE_GYROSCOPE
            }.forEach { sensor ->
                manager.registerListener(
                    deviceListener, sensor, SensorManager.SENSOR_DELAY_GAME, sensorHandler
                )
            }
        }
        render()
    }

    @Synchronized
    private fun renderThrottled() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRenderMs < 100) return
        lastRenderMs = now
        runOnUiThread { render() }
    }

    @Synchronized
    private fun render() {
        if (!::output.isInitialized) return
        val text = StringBuilder()
        text.appendLine("GLOBAL SENSOR MANAGER (sensores del telefono)")
        val globalSensors = globalSensorManager.getSensorList(Sensor.TYPE_ALL)
            .filter { it.type == Sensor.TYPE_ACCELEROMETER || it.type == Sensor.TYPE_GYROSCOPE }
        if (globalSensors.isEmpty()) {
            text.appendLine("  No hay acelerometro/giroscopio global.")
        } else {
            globalSensors.forEach { text.appendLine("  " + describeSensor(it)) }
        }
        text.appendLine("  A callbacks: " + globalAccelCount + " · " + globalAccel)
        text.appendLine("  G callbacks: " + globalGyroCount + " · " + globalGyro)
        text.appendLine()

        text.appendLine("INPUT DEVICES DEL SISTEMA")
        if (devices.isEmpty()) {
            text.appendLine("  ninguno")
        } else {
            devices.forEach { device ->
                text.appendLine(
                    "  id=" + device.id + " " + device.name +
                        " VID:PID=" + device.vendorId.toString(16) + ":" +
                        device.productId.toString(16) +
                        " sources=0x" + device.sources.toString(16) +
                        " sensorSource=" + device.supportsSource(InputDevice.SOURCE_SENSOR)
                )
            }
        }
        text.appendLine()

        text.appendLine("SENSORES DEL INPUTDEVICE SELECCIONADO (API 31+)")
        val activeDevice = selectedDevice
        if (activeDevice == null) {
            text.appendLine("  No se encontro WAWIctrl Motion Sensors.")
            text.appendLine("  Comprueba que el dispositivo uinput sigue conectado.")
        } else {
            text.appendLine("  " + activeDevice.name + " (ID " + activeDevice.id + ")")
            if (selectedSensors.isEmpty()) {
                text.appendLine("  Android no devuelve sensores para este InputDevice.")
            } else {
                selectedSensors.forEach { text.appendLine("  " + describeSensor(it)) }
            }
            text.appendLine("  A callbacks: " + deviceAccelCount + " · " + deviceAccel)
            text.appendLine("  G callbacks: " + deviceGyroCount + " · " + deviceGyro)
        }
        text.appendLine()
        text.appendLine("COMO INTERPRETARLO")
        text.appendLine("  Si aumentan los callbacks A/G del InputDevice y los valores cambian al mover la 3DS, otra APK puede leer los sensores del mando sin Shizuku.")
        text.appendLine("  Los sensores GLOBALes son independientes: no se sustituyen por los del mando.")
        text.appendLine("  Un juego que solo consulta el SensorManager global no recibira el movimiento de la 3DS.")
        output.text = text.toString()
    }

    private fun describeSensor(sensor: Sensor): String {
        val kind = when (sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> "ACCELEROMETER"
            Sensor.TYPE_GYROSCOPE -> "GYROSCOPE"
            else -> "type=" + sensor.type
        }
        return kind + " name=" + sensor.name +
            " vendor=" + sensor.vendor +
            " maxRange=" + String.format(Locale.US, "%.3f", sensor.maximumRange) +
            " resolution=" + String.format(Locale.US, "%.5f", sensor.resolution) +
            " minDelayUs=" + sensor.minDelay +
            " maxDelayUs=" + sensor.maxDelay
    }

    private fun formatEvent(event: SensorEvent): String {
        val values = event.values.take(3).joinToString(prefix = "[", postfix = "]") {
            String.format(Locale.US, "%.3f", it)
        }
        return values + " ts=" + event.timestamp
    }
}
