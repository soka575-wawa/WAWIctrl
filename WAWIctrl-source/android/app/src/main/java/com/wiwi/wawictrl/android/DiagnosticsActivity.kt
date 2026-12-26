package com.wiwi.wawictrl.android

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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


        inputsValue.text = listOf(
            "Circle Pad X: ${snapshot.circleX}",
            "Circle Pad Y: ${snapshot.circleY}",
            "Buttons: 0x${snapshot.buttons.toString(16).uppercase(Locale.ROOT)}",
            "${t("Pantalla táctil", "Touchscreen")}: ${if (snapshot.touching) t("activa", "active") else t("inactiva", "inactive")}",
            "Touch X: ${if (snapshot.touching) snapshot.touchX else "—"}",
            "Touch Y: ${if (snapshot.touching) snapshot.touchY else "—"}"
        ).joinToString("\n")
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
        val now = android.os.SystemClock.elapsedRealtime()
        val snapshot = ControllerDiagnostics.snapshot(now)
        val (shizukuAvailable, shizukuPermission) = getShizukuState()
        val (imeEnabled, imeSelected) = getKeyboardState()
        val virtualDevice = findVirtualGamepad()
        val appInfo = try {
            packageManager.getPackageInfo(packageName, 0)
        } catch (_: Exception) {
            null
        }
        val appVersion = appInfo?.versionName ?: "unknown"
        val appVersionCode = appInfo?.let {
            if (Build.VERSION.SDK_INT >= 28) it.longVersionCode.toString()
            else it.versionCode.toString()
        } ?: "unknown"
        val packet = snapshot.lastControllerPacket
        val loss = String.format(Locale.US, "%.1f", snapshot.estimatedLossPercent)
        val invalidReasons = snapshot.invalidPacketReasons.toSortedMap()
            .entries.joinToString(", ") { "${it.key}=${it.value}" }.ifEmpty { "none" }
        val virtualDeviceSummary = virtualDevice?.let { device ->
            val axes = device.motionRanges.joinToString("; ") { range ->
                "axis=${range.axis} min=${String.format(Locale.US, "%.2f", range.min)} " +
                    "max=${String.format(Locale.US, "%.2f", range.max)} " +
                    "flat=${String.format(Locale.US, "%.2f", range.flat)} " +
                    "fuzz=${String.format(Locale.US, "%.2f", range.fuzz)} " +
                    "resolution=${String.format(Locale.US, "%.2f", range.resolution)}"
            }.ifEmpty { "none" }
            "name=${device.name}; vendor=${device.vendorId}; product=${device.productId}; " +
                "sources=0x${device.sources.toString(16)}; motionRanges=${axes}"
        } ?: "not found"
        val protocolVersions = "v1=${snapshot.protocolV1Packets}, " +
            "v2=${snapshot.protocolV2Packets}, v4=${snapshot.protocolV4Packets}, " +
            "v5=${snapshot.protocolV5Packets}"
        val report = listOf(
            "WAWIctrl diagnostics",
            "App version: ${appVersion}",
            "App version code: ${appVersionCode}",
            "Android manufacturer: ${Build.MANUFACTURER}",
            "Android brand/model/device: ${Build.BRAND} / ${Build.MODEL} / ${Build.DEVICE}",
            "Android release: ${Build.VERSION.RELEASE}",
            "Android API: ${Build.VERSION.SDK_INT}",
            "Android build display: ${Build.DISPLAY}",
            "Supported ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}",
            "Locale: ${Locale.getDefault().toLanguageTag()}",
            "Process ID: ${snapshot.processId}",
            "Process uptime ms: ${snapshot.processUptimeMs}",
            "Foreground service running: ${snapshot.serviceRunning}",
            "Foreground service uptime ms: ${snapshot.serviceUptimeMs ?: "n/a"}",
            "Receiver listening: ${snapshot.receiverListening}",
            "Receiver error: ${snapshot.receiverError ?: "none"}",
            "3DS connected (valid packet within 1800 ms): ${snapshot.connected}",
            "UDP port: ${snapshot.receiverPort}",
            "Receiver uptime ms: ${snapshot.receiverUptimeMs ?: "n/a"}",
            "Socket binds/reopenings/retries: ${snapshot.socketBindCount}/${snapshot.socketReopenCount}/${snapshot.socketRetryCount}",
            "Last socket error: ${snapshot.lastSocketError ?: "none"}",
            "Last socket error age ms: ${snapshot.lastSocketErrorAgeMs ?: "n/a"}",
            "UDP datagrams received: ${snapshot.receivedDatagrams}",
            "Valid accepted packets: ${snapshot.validPackets}",
            "Invalid packets: ${snapshot.invalidPackets}",
            "Invalid packet reasons: ${invalidReasons}",
            "Stale packets: ${snapshot.stalePackets}",
            "Duplicate/out-of-order packets: ${snapshot.duplicatePackets}/${snapshot.outOfOrderPackets}",
            "Estimated lost sequence numbers: ${snapshot.estimatedLostPackets} (${loss}%)",
            "Loss note: estimated from forward 16-bit sequence gaps, not measured at Wi-Fi/RF level.",
            "Protocol packet counts: ${protocolVersions}",
            "Packets per second (rolling 1s): ${snapshot.packetsPerSecond}",
            "Average packet interval ms: ${snapshot.averageIntervalMs} (${snapshot.intervalSampleCount} samples)",
            "Interval jitter ms (mean absolute deviation): ${snapshot.jitterMs}",
            "Last accepted packet age ms: ${snapshot.lastPacketAgeMs ?: "n/a"}",
            "Controller state changes/maintenance packets: ${snapshot.stateChanges}/${snapshot.maintenancePackets}",
            "ACK packets sent: ${snapshot.ackSentPackets}",
            "ACK send errors: ${snapshot.ackSendErrors}",
            "Last ACK send error: ${snapshot.lastAckError ?: "none"}",
            "Last Wi-Fi event: ${snapshot.lastNetworkEvent ?: "none"}",
            "Shizuku available: ${shizukuAvailable}",
            "Shizuku permission: ${shizukuPermission ?: "unknown"}",
            "Control mode: ${snapshot.controlMode}",
            "HID backend: ${snapshot.hidBackend}",
            "HID status: ${snapshot.hidStatus}",
            "Android recognizes WAWIctrl virtual gamepad: ${virtualDevice != null}",
            "Virtual gamepad details: ${virtualDeviceSummary}",
            "Keyboard IME enabled: ${imeEnabled}",
            "Keyboard IME selected: ${imeSelected}",
            "InputConnection available: ${KeyboardInputBridge.inputConnectionAvailable}",
            "Protocol version (last accepted): ${packet?.protocolVersion ?: "n/a"}",
            "Last sequence: ${snapshot.lastSequence ?: "n/a"}",
            "Circle Pad: ${packet?.let { "${it.circleX},${it.circleY}" } ?: "n/a"}",
            "Right stick: ${packet?.let { "${it.rightStickX},${it.rightStickY}" } ?: "n/a"}",
            "New 3DS inputs enabled: ${packet?.new3dsInputsEnabled ?: "n/a"}",
            "New 3DS C-stick: ${packet?.let { "${it.new3dsCStickX},${it.new3dsCStickY}" } ?: "n/a"}",
            "New 3DS ZL/ZR: ${packet?.let { "${it.new3dsZlPressed}/${it.new3dsZrPressed}" } ?: "n/a"}",
            "Physical/touchscreen inputs enabled: ${packet?.let { "${it.physicalEnabled}/${it.touchscreenEnabled}" } ?: "n/a"}",
            "L2/R2 values: ${packet?.let { "${it.leftTriggerValue}/${it.rightTriggerValue}" } ?: "n/a"}",
            "L2/R2 digital modes: ${packet?.let { "${it.leftTriggerDigitalMode}/${it.rightTriggerDigitalMode}" } ?: "n/a"}",
            "L2/R2 pressed: ${packet?.let { "${it.leftTriggerPressed}/${it.rightTriggerPressed}" } ?: "n/a"}",
            "Buttons mask: ${packet?.let { "0x${it.buttons.toString(16)}" } ?: "n/a"}",
            "Touch active: ${packet?.touching ?: "n/a"}",
            "Touch coordinates: ${packet?.let { if (it.touching) "${it.touchX},${it.touchY}" else "inactive" } ?: "n/a"}",
            "Touchpad contact: ${packet?.touchpadContact ?: "n/a"}",
            "Mouse delta: ${packet?.let { "${it.mouseDx},${it.mouseDy}" } ?: "n/a"}",
            "Mouse left/right click: ${packet?.let { "${it.mouseLeftClick}/${it.mouseRightClick}" } ?: "n/a"}",
            "Recent events:",
            *snapshot.recentEvents.toTypedArray(),
            "RTT: unavailable; the current 3DCA acknowledgement has no measured round-trip time field.",
            "Privacy: sender IP, sender UDP port, MAC address, Wi-Fi network name and device descriptor are omitted."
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
