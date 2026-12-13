package com.wiwi.wawictrl.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** Foreground service used only to keep the active receiver visible in a persistent notification. */
class ControllerStatusService : Service() {
    companion object {
        const val ACTION_START = "com.wiwi.wawictrl.android.action.START_STATUS"
        const val ACTION_UPDATE = "com.wiwi.wawictrl.android.action.UPDATE_STATUS"
        const val EXTRA_MODE = "control_mode"
        const val EXTRA_LANGUAGE = "ui_language"
        private const val CHANNEL_ID = "3ds_controller_active"
        private const val NOTIFICATION_ID = 4950
    }

    private var currentMode = "GAMEPAD"
    private var currentLanguage = "es"
    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        currentMode = intent?.getStringExtra(EXTRA_MODE) ?: currentMode
        currentLanguage = intent?.getStringExtra(EXTRA_LANGUAGE)?.takeIf { it == "en" || it == "es" } ?: currentLanguage
        createNotificationChannel()
        if (!foregroundStarted) {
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
        } else {
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, buildNotification())
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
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

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                if (currentLanguage == "en") "WAWIctrl for Android · Active service" else "WAWIctrl for Android · Servicio activo",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = if (currentLanguage == "en") "Shows that the Nintendo WAWIctrl receiver is running." else "Indica que el receptor de la Nintendo 3DS esta funcionando."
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
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(if (currentLanguage == "en") "WAWIctrl for Android · Active service" else "WAWIctrl for Android · Servicio activo")
            .setContentText(if (currentLanguage == "en") "UDP receiver active · $modeText" else "Receptor UDP activo · $modeText")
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
