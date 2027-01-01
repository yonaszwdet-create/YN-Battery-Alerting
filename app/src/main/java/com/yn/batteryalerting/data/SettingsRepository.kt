package com.yn.batteryalerting.data

import android.content.Context
import android.content.SharedPreferences
import com.yn.batteryalerting.domain.AlertLevel
import com.yn.batteryalerting.domain.AlertSettings
import com.yn.batteryalerting.domain.AlertState
import com.yn.batteryalerting.domain.Thresholds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Single source of truth for settings. Must be used from the main thread. */
class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val statePrefs: SharedPreferences =
        context.getSharedPreferences("alert_state", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AlertSettings> = _settings.asStateFlow()

    fun update(change: (AlertSettings) -> AlertSettings) {
        val s = change(_settings.value)
        prefs.edit()
            .putBoolean("enabled", s.enabled)
            .putInt("low", s.thresholds.low)
            .putInt("strong", s.thresholds.strong)
            .putInt("repeat", s.thresholds.repeat)
            .putInt("critical", s.thresholds.critical)
            .putInt("emergency", s.thresholds.emergency)
            .putInt("repeatMinutes", s.repeatMinutes)
            .putInt("emergencyRepeatMinutes", s.emergencyRepeatMinutes)
            .putFloat("speechRate", s.speechRate)
            .putFloat("pitch", s.pitch)
            .putFloat("volume", s.volume)
            .putBoolean("useAlarmStream", s.useAlarmStream)
            .putBoolean("chime", s.chime)
            .putBoolean("vibrate", s.vibrate)
            .apply {
                AlertLevel.entries.forEach { putString("message_${it.name}", s.customMessages[it]) }
            }
            .apply()
        _settings.value = s
    }

    var alertState: AlertState
        get() = AlertState(
            severity = statePrefs.getString("severity", null)
                ?.let { name -> AlertLevel.entries.firstOrNull { it.name == name } },
            alertedAt = statePrefs.getLong("alertedAt", 0L),
        )
        set(value) {
            statePrefs.edit()
                .putString("severity", value.severity?.name)
                .putLong("alertedAt", value.alertedAt)
                .apply()
        }

    private fun load(): AlertSettings {
        val d = AlertSettings()
        val t = Thresholds(
            prefs.getInt("low", d.thresholds.low),
            prefs.getInt("strong", d.thresholds.strong),
            prefs.getInt("repeat", d.thresholds.repeat),
            prefs.getInt("critical", d.thresholds.critical),
            prefs.getInt("emergency", d.thresholds.emergency),
        )
        return AlertSettings(
            enabled = prefs.getBoolean("enabled", d.enabled),
            thresholds = if (t.isValid) t else d.thresholds,
            repeatMinutes = prefs.getInt("repeatMinutes", d.repeatMinutes).coerceIn(1, 60),
            emergencyRepeatMinutes = prefs
                .getInt("emergencyRepeatMinutes", d.emergencyRepeatMinutes).coerceIn(1, 10),
            speechRate = prefs.getFloat("speechRate", d.speechRate),
            pitch = prefs.getFloat("pitch", d.pitch),
            volume = prefs.getFloat("volume", d.volume),
            useAlarmStream = prefs.getBoolean("useAlarmStream", d.useAlarmStream),
            chime = prefs.getBoolean("chime", d.chime),
            vibrate = prefs.getBoolean("vibrate", d.vibrate),
            customMessages = AlertLevel.entries.mapNotNull { level ->
                prefs.getString("message_${level.name}", null)?.let { level to it }
            }.toMap(),
        )
    }
}
