package com.wiwi.wawictrl.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder

/** Sticky foreground service that owns the UDP socket independently of MainActivity. */
class ControllerStatusService : Service() {
    companion object {
        const val ACTION_START = "com.wiwi.wawictrl.android.action.START_STATUS"
        const val ACTION_UPDATE = "com.wiwi.wawictrl.android.action.UPDATE_STATUS"
        const val ACTION_STOP = "com.wiwi.wawictrl.android.action.STOP_STATUS"
        const val EXTRA_MODE = "control_mode"
        const val EXTRA_LANGUAGE = "ui_language"
        const val EXTRA_PORT = "udp_port"
        private const val CHANNEL_ID = "3ds_controller_active"
        private const val NOTIFICATION_ID = 4950
        private const val PREFS_NAME = "udp_service_state"
    }

    private var currentMode = "GAMEPAD"
    private var currentLanguage = "es"
    private var currentPort = 4950
    private var activeReceiverPort = -1
    private var foregroundStarted = false
    private var receiver: UdpReceiver? = null
    private var connectivityManager: ConnectivityManager? = null
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        val preferences = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        currentMode = preferences.getString(EXTRA_MODE, "GAMEPAD") ?: "GAMEPAD"
        currentLanguage = preferences.getString(EXTRA_LANGUAGE, "es") ?: "es"
        currentPort = preferences.getInt(EXTRA_PORT, 4950).coerceIn(1024, 65535)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val restartedBySystem = intent == null
        if (intent != null) {
            currentMode = intent.getStringExtra(EXTRA_MODE)?.takeIf { it == "GAMEPAD" || it == "KEYBOARD" } ?: currentMode
            currentLanguage = intent.getStringExtra(EXTRA_LANGUAGE)?.takeIf { it == "en" || it == "es" } ?: currentLanguage
            currentPort = intent.getIntExtra(EXTRA_PORT, currentPort).coerceIn(1024, 65535)
        }
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val wasForegroundStarted = foregroundStarted
        saveServiceState()
        createNotificationChannel()
        ensureForeground()
        if (!wasForegroundStarted || restartedBySystem) {
            ControllerDiagnostics.serviceStarted(
                currentPort,
                if (restartedBySystem) "reinicio del proceso por Android" else "solicitud de la actividad"
            )
        } else {
            ControllerDiagnostics.recordEvent("Configuracion del servicio actualizada")
        }
        if (restartedBySystem && !ControllerPacketRouter.hasListener()) {
            ControllerDiagnostics.recordEvent(
                "Servicio restaurado por Android; esperando a la interfaz antes de abrir UDP y reactivar entradas"
            )
        } else {
            startReceiverIfNeeded(currentPort)
        }
        registerWifiCallback()
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification())

        // Android may recreate this service with a null Intent after process reclamation.
        // The saved port/mode/language allow the UDP listener to be restored in that case.
        return START_STICKY
    }

    private fun ensureForeground() {
        if (foregroundStarted) return
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foregroundStarted = true
    }

    private fun saveServiceState() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putString(EXTRA_MODE, currentMode)
            .putString(EXTRA_LANGUAGE, currentLanguage)
            .putInt(EXTRA_PORT, currentPort)
            .apply()
    }

    private fun startReceiverIfNeeded(port: Int) {
        val existing = receiver
        if (existing?.isRunning() == true && activeReceiverPort == port) {
            ControllerPacketRouter.receiverListening(port)
            return
        }
        existing?.stop()
        currentPort = port
        activeReceiverPort = port
        val serviceReceiver = UdpReceiver(
            port = port,
            onListening = { ControllerPacketRouter.receiverListening(port) },
            onPacket = { source, packet -> ControllerPacketRouter.packet(source, packet) },
            onMotionPacket = { _, motion -> MotionSensorBroadcaster.publish(this, motion) },
            onInvalidPacket = { source, length -> ControllerPacketRouter.invalidPacket(source, length) },
            onStalePacket = { source, sequence -> ControllerPacketRouter.stalePacket(source, sequence) },
            onError = { message -> ControllerPacketRouter.receiverError(message) }
        )
        receiver = serviceReceiver
        serviceReceiver.start()
        ControllerDiagnostics.recordEvent("Servicio UDP gestionando el socket del puerto $port")
    }

    private fun registerWifiCallback() {
        if (wifiCallback != null) return
        val manager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                ControllerDiagnostics.recordNetworkEvent("Transporte Wi-Fi disponible; se solicita reabrir UDP")
                receiver?.restartSocket("Nueva conexión Wi-Fi detectada; recreando socket UDP")
            }

            override fun onLost(network: Network) {
                ControllerDiagnostics.recordNetworkEvent("Transporte Wi-Fi perdido; UDP entrará en reintento")
                receiver?.restartSocket("Se perdió Wi-Fi; esperando la reconexión")
            }

            override fun onUnavailable() {
                ControllerDiagnostics.recordNetworkEvent("Android informó que Wi-Fi no está disponible")
            }
        }
        try {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            manager.registerNetworkCallback(request, callback)
            connectivityManager = manager
            wifiCallback = callback
        } catch (error: Exception) {
            ControllerDiagnostics.recordNetworkEvent(
                "No se pudo observar el estado Wi-Fi: ${error.javaClass.simpleName}: ${error.message}"
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        unregisterWifiCallback()
        receiver?.stop()
        receiver = null
        activeReceiverPort = -1
        ControllerDiagnostics.serviceStopped()
        if (foregroundStarted) {
            if (Build.VERSION.SDK_INT >= 24) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        foregroundStarted = false
        super.onDestroy()
    }

    private fun unregisterWifiCallback() {
        val manager = connectivityManager
        val callback = wifiCallback
        if (manager != null && callback != null) {
            try { manager.unregisterNetworkCallback(callback) } catch (_: Exception) { }
        }
        wifiCallback = null
        connectivityManager = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                if (currentLanguage == "en") "WAWIctrl for Android · Active service" else "WAWIctrl for Android · Servicio activo",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = if (currentLanguage == "en") {
                    "Keeps the Nintendo WAWIctrl UDP receiver running in the background."
                } else {
                    "Mantiene el receptor UDP de WAWIctrl para Nintendo activo en segundo plano."
                }
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openApp = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            4950,
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val modeText = if (currentLanguage == "en") {
            if (currentMode == "KEYBOARD") "Keyboard mode" else "Gamepad mode"
        } else {
            if (currentMode == "KEYBOARD") "Modo teclado" else "Modo Gamepad"
        }
        val stateText = if (currentLanguage == "en") {
            "UDP receiver · port $currentPort · $modeText"
        } else {
            "Receptor UDP · puerto $currentPort · $modeText"
        }
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(if (currentLanguage == "en") "WAWIctrl for Android · Active service" else "WAWIctrl for Android · Servicio activo")
            .setContentText(stateText)
            .setContentIntent(pendingIntent)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }
}
