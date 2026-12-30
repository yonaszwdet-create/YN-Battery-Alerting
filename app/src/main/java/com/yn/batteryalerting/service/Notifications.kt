package com.yn.batteryalerting.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.yn.batteryalerting.R
import com.yn.batteryalerting.data.BatterySnapshot
import com.yn.batteryalerting.ui.MainActivity

object Notifications {
    const val MONITOR_ID = 1
    private const val ALERT_ID = 2
    private const val MONITOR_CHANNEL = "monitor"
    private const val ALERT_CHANNEL = "alerts"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(MONITOR_CHANNEL, "Battery monitoring", NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(ALERT_CHANNEL, "Low battery alerts", NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    // The app speaks and vibrates itself.
                    setSound(null, null)
                    enableVibration(false)
                },
        )
    }

    fun monitor(context: Context, battery: BatterySnapshot?): Notification {
        val text = battery?.let {
            "Battery ${it.percent}% · ${if (it.charging) "Charging" else "Discharging"}"
        } ?: "Monitoring battery"
        return NotificationCompat.Builder(context, MONITOR_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_battery)
            .setContentTitle("YN Battery Alerting is active")
            .setContentText(text)
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    @SuppressLint("MissingPermission")
    fun updateMonitor(context: Context, battery: BatterySnapshot?) {
        if (allowed(context)) {
            NotificationManagerCompat.from(context).notify(MONITOR_ID, monitor(context, battery))
        }
    }

    @SuppressLint("MissingPermission")
    fun showAlert(context: Context, message: String) {
        if (!allowed(context)) return
        val notification = NotificationCompat.Builder(context, ALERT_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_battery)
            .setContentTitle("Low battery")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openApp(context))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(ALERT_ID, notification)
    }

    fun cancelAlert(context: Context) = NotificationManagerCompat.from(context).cancel(ALERT_ID)

    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
