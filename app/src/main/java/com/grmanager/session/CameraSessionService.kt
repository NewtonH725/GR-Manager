package com.grmanager.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.grmanager.MainActivity

class CameraSessionService : Service() {

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                onCancelRequested?.invoke()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                val current = intent.getIntExtra(EXTRA_CURRENT, 0)
                val total = intent.getIntExtra(EXTRA_TOTAL, 0)
                val speed = intent.getStringExtra(EXTRA_SPEED).orEmpty()
                val notification = buildNotification(current, total, speed)
                startForeground(NOTIFICATION_ID, notification)
            }
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                startForeground(NOTIFICATION_ID, buildNotification(0, 0, ""))
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Trasferimento GR Manager",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(current: Int, total: Int, speed: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, CameraSessionService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val text = if (total > 0) {
            val speedPart = if (speed.isNotBlank()) " • $speed" else ""
            "Foto $current / $total$speedPart"
        } else {
            "Connessione attiva con Ricoh GR"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("GR Manager")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setProgress(total.coerceAtLeast(1), current, total == 0)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Annulla", cancelIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "gr_transfer_channel"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_UPDATE = "com.grmanager.action.UPDATE_TRANSFER"
        const val ACTION_CANCEL = "com.grmanager.action.CANCEL_TRANSFER"
        const val ACTION_STOP = "com.grmanager.action.STOP_TRANSFER"
        const val EXTRA_CURRENT = "extra_current"
        const val EXTRA_TOTAL = "extra_total"
        const val EXTRA_SPEED = "extra_speed"

        @Volatile
        var onCancelRequested: (() -> Unit)? = null

        fun updateProgress(context: Context, current: Int, total: Int, speed: String) {
            val intent = Intent(context, CameraSessionService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_CURRENT, current)
                putExtra(EXTRA_TOTAL, total)
                putExtra(EXTRA_SPEED, speed)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, CameraSessionService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
