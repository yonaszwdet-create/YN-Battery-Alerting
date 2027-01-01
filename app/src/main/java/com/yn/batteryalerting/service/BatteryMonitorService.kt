package com.yn.batteryalerting.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yn.batteryalerting.BatteryApp
import com.yn.batteryalerting.data.BatteryReader
import com.yn.batteryalerting.data.BatterySnapshot
import com.yn.batteryalerting.domain.AlertEngine
import com.yn.batteryalerting.domain.AlertState
import com.yn.batteryalerting.domain.Decision
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Foreground service that watches the battery and raises the alerts. */
class BatteryMonitorService : Service() {
    private val scope = MainScope()
    private val app get() = application as BatteryApp
    private lateinit var alarms: AlarmScheduler
    private var shown: Pair<Int, Boolean>? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            BatteryReader.parse(intent)?.let(::evaluate)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        alarms = AlarmScheduler(this)
        ContextCompat.registerReceiver(
            this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch {
            app.settingsRepository.settings.drop(1).collect {
                BatteryReader.read(this@BatteryMonitorService)?.let(::evaluate)
                if (!it.enabled) shutDown()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val battery = BatteryReader.read(this)
        try {
            ServiceCompat.startForeground(
                this,
                Notifications.MONITOR_ID,
                Notifications.monitor(this, battery),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        } catch (e: Exception) {
            Log.e(TAG, "Could not enter the foreground", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!app.settingsRepository.settings.value.enabled) {
            shutDown()
            return START_NOT_STICKY
        }
        alarms.scheduleWatchdog()
        battery?.let(::evaluate)
        return START_STICKY
    }

    private fun evaluate(battery: BatterySnapshot) {
        val repository = app.settingsRepository
        val settings = repository.settings.value
        val state = repository.alertState
        val now = SystemClock.elapsedRealtime()

        if (settings.enabled && shown != battery.percent to battery.charging) {
            shown = battery.percent to battery.charging
            Notifications.updateMonitor(this, battery)
        }

        when (val decision = AlertEngine.decide(battery.percent, battery.charging, settings, state, now)) {
            Decision.Stop -> {
                alarms.cancelRepeat()
                Notifications.cancelAlert(this)
                if (state.severity != null) {
                    app.speaker.stop()
                    repository.alertState = AlertState()
                }
            }
            Decision.Quiet -> {
                alarms.cancelRepeat()
                Notifications.cancelAlert(this)
            }
            is Decision.Speak -> {
                repository.alertState = decision.newState
                val message = AlertEngine.message(
                    decision.level, battery.percent, settings.customMessages[decision.level],
                )
                Notifications.showAlert(this, message)
                app.speaker.speak(message, settings)
                alarms.scheduleRepeat(now + settings.repeatMillis(decision.level))
            }
            is Decision.Wait -> alarms.scheduleRepeat(decision.nextAt)
        }
    }

    private fun shutDown() {
        alarms.cancelAll()
        app.speaker.stop()
        app.settingsRepository.alertState = AlertState()
        Notifications.cancelAlert(this)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        unregisterReceiver(batteryReceiver)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BatteryMonitor"

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(
                    context, Intent(context, BatteryMonitorService::class.java),
                )
            } catch (e: Exception) {
                // Android 12+ can refuse background starts; the next alarm or app launch retries.
                Log.e(TAG, "Could not start monitoring", e)
                AlarmScheduler(context).scheduleWatchdog()
            }
        }
    }
}
