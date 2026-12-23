package com.wiwi.wawictrl.android

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.InputDevice
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** Live diagnostics for network reception and Android input backends. */
class DiagnosticsActivity : Activity() {
    companion object {
        const val EXTRA_LANGUAGE = "diagnostics_language"
        const val EXTRA_THEME = "diagnostics_theme"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var language = "es"
    private var backgroundColor = Color.rgb(11, 13, 18)
    private var cardColor = Color.rgb(21, 27, 39)
    private var mutedColor = Color.rgb(147, 157, 177)
    private var accentColor = Color.rgb(155, 140, 255)
    private var activeColor = Color.rgb(49, 190, 139)

    private lateinit var connectionValue: TextView
    private lateinit var networkValue: TextView
    private lateinit var shizukuValue: TextView
    private lateinit var gamepadValue: TextView
    private lateinit var keyboardValue: TextView
    private lateinit var inputsValue: TextView
    private lateinit var motionSensorsValue: TextView
    private val motionSensorProbeRunning = AtomicBoolean(false)
    @Volatile private var motionSensorSnapshot: MotionSensorHubProbe.Snapshot? = null
    private var lastMotionSensorProbeAtMs = 0L

    private val refreshTask = object : Runnable {
        override fun run() {
            refreshDiagnostics()
            handler.postDelayed(this, 500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        language = intent.getStringExtra(EXTRA_LANGUAGE)?.takeIf { it == "en" } ?: "es"
        applyPalette(intent.getIntExtra(EXTRA_THEME, 0))
        buildScreen()
        refreshDiagnostics()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refreshTask)
        handler.post(refreshTask)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshTask)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(refreshTask)
        super.onDestroy()
    }

    private fun applyPalette(index: Int) {
        val palettes = listOf(
            intArrayOf(Color.rgb(11, 13, 18), Color.rgb(21, 27, 39), Color.rgb(147, 157, 177), Color.rgb(155, 140, 255), Color.rgb(49, 190, 139)),
            intArrayOf(Color.rgb(9, 15, 24), Color.rgb(19, 31, 47), Color.rgb(145, 166, 190), Color.rgb(75, 166, 255), Color.rgb(49, 190, 139)),
            intArrayOf(Color.rgb(9, 17, 14), Color.rgb(20, 34, 28), Color.rgb(151, 175, 163), Color.rgb(67, 197, 145), Color.rgb(55, 207, 148)),
            intArrayOf(Color.rgb(20, 16, 10), Color.rgb(39, 32, 21), Color.rgb(183, 169, 143), Color.rgb(239, 181, 68), Color.rgb(83, 202, 151)),
            intArrayOf(Color.rgb(20, 11, 19), Color.rgb(39, 23, 37), Color.rgb(181, 157, 177), Color.rgb(231, 123, 194), Color.rgb(55, 199, 147))
        )
        val palette = palettes[index.coerceIn(palettes.indices)]
        backgroundColor = palette[0]
        cardColor = palette[1]
        mutedColor = palette[2]
        accentColor = palette[3]
        activeColor = palette[4]
    }

    private fun buildScreen() {
        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        window.decorView.setBackgroundColor(backgroundColor)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(28))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        setContentView(scroll)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val backButton = Button(this).apply {
            text = t("← VOLVER", "← BACK")
            setTextColor(Color.WHITE)
            setBackground(background(accentColor, 12))
            setOnClickListener { finish() }
        }
        header.addView(backButton, params(bottom = 12))
        header.addView(label(t("DIAGNÓSTICO DEL MANDO", "CONTROLLER DIAGNOSTICS"), 20f, Color.WHITE, true))
        header.addView(label(
            t("Estado en tiempo real de la red y de los métodos de entrada.", "Live status of the network and Android input backends."),
            12f, mutedColor, false
        ).apply { setPadding(0, dp(5), 0, dp(14)) })
        content.addView(header)

        connectionValue = valueText()
        addCard(content, t("CONEXIÓN 3DS–ANDROID", "3DS–ANDROID CONNECTION"), connectionValue)

        networkValue = valueText().apply { typeface = Typeface.MONOSPACE }
        addCard(content, t("RED Y RECEPCIÓN", "NETWORK AND RECEPTION"), networkValue)

        shizukuValue = valueText()
        addCard(content, "SHIZUKU", shizukuValue)

        gamepadValue = valueText()
        addCard(content, t("MANDO VIRTUAL HID", "VIRTUAL HID GAMEPAD"), gamepadValue)

        keyboardValue = valueText()
        addCard(content, t("MODO TECLADO", "KEYBOARD MODE"), keyboardValue)

        motionSensorsValue = valueText().apply { typeface = Typeface.MONOSPACE }
        addCard(content, t("SENSORES DE MOVIMIENTO ANDROID", "ANDROID MOTION SENSORS"), motionSensorsValue)

        inputsValue = valueText().apply { typeface = Typeface.MONOSPACE }
        addCard(content, t("ÚLTIMAS ENTRADAS RECIBIDAS", "LATEST INPUT VALUES"), inputsValue)

        content.addView(label(
            t("La latencia RTT no está disponible en 3DCP v1: la 3DS debe medir el tiempo del ACK y comunicarlo en una futura versión del protocolo.",
                "RTT latency is unavailable in 3DCP v1: the 3DS must measure ACK round-trip time and report it in a future protocol version."),
            11f, mutedColor, false
        ).apply { setPadding(dp(3), dp(4), dp(3), dp(12)) })

        val copyButton = Button(this).apply {
            text = t("COPIAR INFORME DE DIAGNÓSTICO", "COPY DIAGNOSTIC REPORT")
            setTextColor(Color.WHITE)
            setBackground(background(accentColor, 14))
            setOnClickListener { copyReport() }
        }
        content.addView(copyButton, params(bottom = 8))

        val closeButton = Button(this).apply {
            text = t("CERRAR", "CLOSE")
            setTextColor(Color.WHITE)
            setBackground(background(cardColor, 14))
            setOnClickListener { finish() }
        }
        content.addView(closeButton)
    }

    private fun refreshDiagnostics() {
        val now = android.os.SystemClock.elapsedRealtime()
        refreshMotionSensorHubProbe(now)
        val snapshot = ControllerDiagnostics.snapshot(now)

        val connectionText = when {
            !snapshot.serviceRunning -> t("Servicio UDP detenido", "UDP service stopped")
            !snapshot.receiverListening && snapshot.receiverError != null ->
                t("Error de receptor: ", "Receiver error: ") + snapshot.receiverError
            snapshot.connected -> t("● 3DS conectado · recibiendo datos", "● 3DS connected · receiving data")
            snapshot.receiverListening -> t("Receptor activo · esperando paquetes de la 3DS", "Receiver active · waiting for 3DS packets")
            else -> t("Servicio activo · recuperando el socket UDP", "Service active · recovering UDP socket")
        }
        connectionValue.text = connectionText
        connectionValue.setTextColor(if (snapshot.connected) activeColor else Color.WHITE)

        val ageText = snapshot.lastPacketAgeMs?.let { "${it} ms" } ?: "—"
        val loss = String.format(Locale.US, "%.1f", snapshot.estimatedLossPercent)
        val socketErrorAge = snapshot.lastSocketErrorAgeMs?.let { "$it ms" } ?: "—"
        val serviceAge = snapshot.serviceUptimeMs?.let { "${it / 1_000}s" } ?: "—"
        val receiverAge = snapshot.receiverUptimeMs?.let { "${it / 1_000}s" } ?: "—"
        networkValue.text = listOf(
            "${t("Puerto UDP", "UDP port")}: ${snapshot.receiverPort}",
            "${t("Servicio en primer plano", "Foreground service")}: ${if (snapshot.serviceRunning) "activo" else "detenido"}",
            "${t("Tiempo servicio / receptor", "Service / receiver uptime")}: $serviceAge / $receiverAge",
            "${t("Proceso Android", "Android process")}: PID ${snapshot.processId} · ${snapshot.processUptimeMs / 1_000}s",
            "${t("Sockets enlazados / reaperturas", "Socket binds / reopenings")}: ${snapshot.socketBindCount} / ${snapshot.socketReopenCount}",
            "${t("Reintentos de socket", "Socket retries")}: ${snapshot.socketRetryCount}",
            "${t("Último error de socket", "Last socket error")}: ${snapshot.lastSocketError ?: "—"}",
            "${t("Antigüedad del error", "Error age")}: $socketErrorAge",
            "${t("Último error al enviar ACK", "Last ACK send error")}: ${snapshot.lastAckError ?: "—"}",
            "${t("Último evento Wi-Fi", "Last Wi-Fi event")}: ${snapshot.lastNetworkEvent ?: "—"}",
            "${t("Paquetes válidos", "Valid packets")}: ${snapshot.validPackets}",
            "${t("Cambios de estado", "State changes")}: ${snapshot.stateChanges}",
            "${t("Mantenimientos", "Keepalive packets")}: ${snapshot.maintenancePackets}",
            "${t("Paquetes inválidos", "Invalid packets")}: ${snapshot.invalidPackets}",
            "${t("Paquetes antiguos", "Stale packets")}: ${snapshot.stalePackets}",
            "${t("Pérdida estimada", "Estimated loss")}: ${snapshot.estimatedLostPackets} ($loss%)",
            "${t("Frecuencia", "Rate")}: ${snapshot.packetsPerSecond} ${t("paquetes/s", "packets/s")}",
            "${t("Intervalo medio", "Average interval")}: ${snapshot.averageIntervalMs} ms",
            "${t("Variación (jitter)", "Variation (jitter)")}: ${snapshot.jitterMs} ms",
            "${t("Último paquete", "Last packet")}: $ageText",
            "${t("Última secuencia", "Last sequence")}: ${snapshot.lastSequence ?: "—"}",
            "${t("Eventos recientes", "Recent events")}:",
            *snapshot.recentEvents.takeLast(8).toTypedArray()
        ).joinToString("\n")

        val (shizukuAvailable, shizukuPermission) = getShizukuState()
        shizukuValue.text = listOf(
            "${t("Servicio", "Service")}: ${if (shizukuAvailable) t("conectado", "connected") else t("no disponible", "unavailable")}",
            "${t("Permiso de WAWIctrl", "WAWIctrl permission")}: ${when (shizukuPermission) {
                true -> t("concedido", "granted")
                false -> t("denegado", "not granted")
                null -> t("no comprobable", "not checked")
            }}"
        ).joinToString("\n")

        val virtualDevice = findVirtualGamepad()
        gamepadValue.text = listOf(
            "${t("Modo seleccionado", "Selected mode")}: ${modeName(snapshot.controlMode)}",
            "${t("Backend activo", "Active backend")}: ${snapshot.hidBackend}",
            "${t("Estado del backend", "Backend status")}: ${snapshot.hidStatus}",
            "${t("Android reconoce el mando", "Android detects gamepad")}: ${if (virtualDevice != null) t("sí", "yes") else t("no", "no")}",
            if (virtualDevice != null) "InputDevice ID: ${virtualDevice.id}" else t("No se encontró WAWIctrl Gamepad.", "WAWIctrl Gamepad was not found.")
        ).joinToString("\n")

        val (imeEnabled, imeSelected) = getKeyboardState()
        keyboardValue.text = listOf(
            "${t("Método habilitado", "Input method enabled")}: ${yesNo(imeEnabled)}",
            "${t("Método seleccionado", "Input method selected")}: ${yesNo(imeSelected)}",
            "${t("InputConnection disponible", "InputConnection available")}: ${yesNo(KeyboardInputBridge.inputConnectionAvailable)}",
            t("La app de destino debe aceptar eventos de un método de entrada.", "The target app must accept input-method events.")
        ).joinToString("\n")

        updateMotionSensorStatus()

        inputsValue.text = listOf(
            "Circle Pad X: ${snapshot.circleX}",
            "Circle Pad Y: ${snapshot.circleY}",
            "Buttons: 0x${snapshot.buttons.toString(16).uppercase(Locale.ROOT)}",
            "${t("Pantalla táctil", "Touchscreen")}: ${if (snapshot.touching) t("activa", "active") else t("inactiva", "inactive")}",
            "Touch X: ${if (snapshot.touching) snapshot.touchX else "—"}",
            "Touch Y: ${if (snapshot.touching) snapshot.touchY else "—"}"
        ).joinToString("\n")
    }

    private fun findPublishedWawiMotionSensors(): List<Sensor> {
        val manager = getSystemService(SENSOR_SERVICE) as SensorManager
        return manager.getSensorList(Sensor.TYPE_ALL).filter { sensor ->
            sensor.name.contains("WAWIctrl Motion Sensors", ignoreCase = true) &&
                (sensor.type == Sensor.TYPE_ACCELEROMETER || sensor.type == Sensor.TYPE_GYROSCOPE)
        }
    }

    private fun updateMotionSensorStatus() {
        val published = try { findPublishedWawiMotionSensors() } catch (_: Exception) { emptyList() }
        val accelerometer = published.firstOrNull { it.type == Sensor.TYPE_ACCELEROMETER }
        val gyroscope = published.firstOrNull { it.type == Sensor.TYPE_GYROSCOPE }
        val kernel = motionSensorSnapshot?.let {
            MotionSensorHubProbe.format(it, language == "en").replace("\n", " · ")
        } ?: t("sin comprobar", "not checked")
        val lines = mutableListOf(
            "${t("SensorManager reconoce el acelerómetro", "SensorManager sees accelerometer")}: ${yesNo(accelerometer != null)}",
            "${t("SensorManager reconoce el giroscopio", "SensorManager sees gyroscope")}: ${yesNo(gyroscope != null)}"
        )
        published.forEach { sensor ->
            val kind = if (sensor.type == Sensor.TYPE_ACCELEROMETER) "ACCELEROMETER" else "GYROSCOPE"
            lines += "$kind · ${sensor.vendor} · max ${sensor.maximumRange} · resolution ${sensor.resolution}"
        }
        if (published.isEmpty()) {
            lines += t(
                "Android no ha publicado los sensores HID de WAWIctrl en SensorManager.",
                "Android has not published WAWIctrl HID sensors through SensorManager."
            )
        }
        lines += "${t("Diagnóstico adicional del kernel", "Additional kernel diagnostics")}: $kernel"
        lines += t(
            "Los nodos IIO no bastan: la ROM debe incluir el dynamic HID sensor HAL y permitirle acceder al dispositivo HID.",
            "IIO nodes are not enough: the ROM must include the dynamic HID sensor HAL and grant it access to the HID device."
        )
        motionSensorsValue.text = lines.joinToString("\n")
        motionSensorsValue.setTextColor(
            if (accelerometer != null && gyroscope != null) activeColor else mutedColor
        )
    }

    private fun refreshMotionSensorHubProbe(nowMs: Long) {
        if (nowMs - lastMotionSensorProbeAtMs < 2_000L) return
        if (!motionSensorProbeRunning.compareAndSet(false, true)) return
        lastMotionSensorProbeAtMs = nowMs
        Thread({
            val result = try {
                MotionSensorHubProbe.inspect()
            } catch (_: Exception) {
                MotionSensorHubProbe.Snapshot(
                    platformDirectoryReadable = false,
                    accelerometerHubNode = false,
                    gyrometerHubNode = false,
                    iioDirectoryReadable = false,
                    accelerometerIioDriver = false,
                    gyrometerIioDriver = false
                )
            }
            runOnUiThread {
                motionSensorProbeRunning.set(false)
                if (!isFinishing && !isDestroyed) {
                    motionSensorSnapshot = result
                    updateMotionSensorStatus()
                }
            }
        }, "WAWIctrl-SensorHubProbe").apply {
            isDaemon = true
            start()
        }
    }

    private fun getShizukuState(): Pair<Boolean, Boolean?> {
        val available = try { Shizuku.pingBinder() } catch (_: Exception) { false }
        if (!available) return false to null
        val permitted = try {
            Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            null
        }
        return true to permitted
    }

    private fun getKeyboardState(): Pair<Boolean, Boolean> {
        val component = ComponentName(this, ControllerKeyboardService::class.java)
        val manager = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = manager.enabledInputMethodList.any {
            it.packageName == packageName && it.serviceName == component.className
        }
        val selected = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ==
            component.flattenToString()
        return enabled to selected
    }

    private fun findVirtualGamepad(): InputDevice? {
        val manager = getSystemService(INPUT_SERVICE) as InputManager
        return manager.inputDeviceIds.asSequence()
            .mapNotNull { InputDevice.getDevice(it) }
            .firstOrNull { it.name == "WAWIctrl Gamepad" }
    }

    @Suppress("DEPRECATION")
    private fun copyReport() {
        val snapshot = ControllerDiagnostics.snapshot(android.os.SystemClock.elapsedRealtime())
        val (shizukuAvailable, shizukuPermission) = getShizukuState()
        val (imeEnabled, imeSelected) = getKeyboardState()
        val virtualDevice = findVirtualGamepad()
        val publishedMotionSensors = try { findPublishedWawiMotionSensors() } catch (_: Exception) { emptyList() }
        val hasPublishedAccelerometer = publishedMotionSensors.any { it.type == Sensor.TYPE_ACCELEROMETER }
        val hasPublishedGyroscope = publishedMotionSensors.any { it.type == Sensor.TYPE_GYROSCOPE }
        val loss = String.format(Locale.US, "%.1f", snapshot.estimatedLossPercent)
        val appVersion = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"
        } catch (_: Exception) {
            "unknown"
        }
        val report = listOf(
            "WAWIctrl diagnostics",
            "App version: $appVersion",
            "Android API: ${Build.VERSION.SDK_INT}",
            "Process ID: ${snapshot.processId}",
            "Process uptime ms: ${snapshot.processUptimeMs}",
            "Foreground service running: ${snapshot.serviceRunning}",
            "Foreground service uptime ms: ${snapshot.serviceUptimeMs ?: "n/a"}",
            "Receiver listening: ${snapshot.receiverListening}",
            "Receiver error: ${snapshot.receiverError ?: "none"}",
            "3DS connected: ${snapshot.connected}",
            "UDP port: ${snapshot.receiverPort}",
            "Receiver uptime ms: ${snapshot.receiverUptimeMs ?: "n/a"}",
            "Socket binds: ${snapshot.socketBindCount}",
            "Socket reopenings: ${snapshot.socketReopenCount}",
            "Socket retries: ${snapshot.socketRetryCount}",
            "Last socket error: ${snapshot.lastSocketError ?: "none"}",
            "Last socket error age ms: ${snapshot.lastSocketErrorAgeMs ?: "n/a"}",
            "Last ACK send error: ${snapshot.lastAckError ?: "none"}",
            "Last Wi-Fi event: ${snapshot.lastNetworkEvent ?: "none"}",
            "Valid packets: ${snapshot.validPackets}",
            "Controller state changes: ${snapshot.stateChanges}",
            "Keepalive packets: ${snapshot.maintenancePackets}",
            "Invalid packets: ${snapshot.invalidPackets}",
            "Stale packets: ${snapshot.stalePackets}",
            "Estimated lost packets: ${snapshot.estimatedLostPackets} ($loss%)",
            "Packets per second: ${snapshot.packetsPerSecond}",
            "Average interval ms: ${snapshot.averageIntervalMs}",
            "Jitter ms: ${snapshot.jitterMs}",
            "Shizuku available: $shizukuAvailable",
            "Shizuku permission: ${shizukuPermission ?: "unknown"}",
            "Control mode: ${snapshot.controlMode}",
            "HID backend: ${snapshot.hidBackend}",
            "HID status: ${snapshot.hidStatus}",
            "Android recognizes virtual gamepad: ${virtualDevice != null}",
            "Android Sensors HAL publishes WAWIctrl accelerometer: $hasPublishedAccelerometer",
            "Android Sensors HAL publishes WAWIctrl gyroscope: $hasPublishedGyroscope",
            "Kernel motion sensor hub: ${motionSensorSnapshot?.let { MotionSensorHubProbe.format(it, true).replace("\n", " | ") } ?: "not checked"}",
            "Kernel accelerometer hub node: ${motionSensorSnapshot?.accelerometerHubNode ?: "unknown"}",
            "Kernel gyrometer hub node: ${motionSensorSnapshot?.gyrometerHubNode ?: "unknown"}",
            "IIO accelerometer driver: ${motionSensorSnapshot?.accelerometerIioDriver ?: "unknown"}",
            "IIO gyrometer driver: ${motionSensorSnapshot?.gyrometerIioDriver ?: "unknown"}",
            "Keyboard IME enabled: $imeEnabled",
            "Keyboard IME selected: $imeSelected",
            "InputConnection available: ${KeyboardInputBridge.inputConnectionAvailable}",
            "Circle Pad: ${snapshot.circleX},${snapshot.circleY}",
            "Buttons: 0x${snapshot.buttons.toString(16)}",
            "Touch active: ${snapshot.touching}",
            "Recent events:",
            *snapshot.recentEvents.toTypedArray(),
            "RTT: unavailable (requires a protocol update)"
        ).joinToString("\n")

        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("WAWIctrl diagnostics", report))
        Toast.makeText(this, t("Informe copiado. No incluye IP ni dirección MAC.", "Report copied. It contains no IP or MAC address."), Toast.LENGTH_LONG).show()
    }

    private fun modeName(mode: String): String = when (mode) {
        "KEYBOARD" -> t("Teclado", "Keyboard")
        else -> "Gamepad"
    }

    private fun yesNo(value: Boolean): String = if (value) t("sí", "yes") else t("no", "no")
    private fun t(es: String, en: String): String = if (language == "en") en else es

    private fun addCard(parent: LinearLayout, title: String, body: TextView) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(14))
            background = background(cardColor, 16)
        }
        container.addView(label(title, 11f, accentColor, true))
        body.setPadding(0, dp(8), 0, 0)
        container.addView(body)
        parent.addView(container, params(bottom = 10))
    }

    private fun valueText() = TextView(this).apply {
        textSize = 13f
        setTextColor(Color.WHITE)
        setLineSpacing(dp(3).toFloat(), 1f)
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun background(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun params(bottom: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply {
        bottomMargin = dp(bottom)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
