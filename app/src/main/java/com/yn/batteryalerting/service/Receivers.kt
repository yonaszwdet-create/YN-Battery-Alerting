package com.yn.batteryalerting.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.yn.batteryalerting.BatteryApp

/** Restarts monitoring after a reboot or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val app = context.applicationContext as BatteryApp
        if (app.settingsRepository.settings.value.enabled) BatteryMonitorService.start(context)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as BatteryApp
        if (!app.settingsRepository.settings.value.enabled) return
        // Keeps the CPU awake until the service has handled the alarm.
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ynbattery:alarm")
            .acquire(10_000L)
        BatteryMonitorService.start(context)
    }
}
