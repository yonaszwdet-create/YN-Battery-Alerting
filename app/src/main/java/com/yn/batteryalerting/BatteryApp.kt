package com.yn.batteryalerting

import android.app.Application
import com.yn.batteryalerting.data.SettingsRepository
import com.yn.batteryalerting.service.Notifications
import com.yn.batteryalerting.service.Speaker

class BatteryApp : Application() {
    val settingsRepository by lazy { SettingsRepository(this) }
    val speaker by lazy { Speaker(this) }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
    }
}
