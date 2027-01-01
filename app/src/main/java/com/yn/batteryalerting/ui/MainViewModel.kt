package com.yn.batteryalerting.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yn.batteryalerting.BatteryApp
import com.yn.batteryalerting.data.BatteryReader
import com.yn.batteryalerting.data.BatterySnapshot
import com.yn.batteryalerting.domain.AlertEngine
import com.yn.batteryalerting.domain.AlertLevel
import com.yn.batteryalerting.domain.AlertSettings
import com.yn.batteryalerting.service.BatteryMonitorService
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BatteryApp

    val settings: StateFlow<AlertSettings> = app.settingsRepository.settings

    val battery: StateFlow<BatterySnapshot?> = BatteryReader.updates(application)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun update(change: (AlertSettings) -> AlertSettings) = app.settingsRepository.update(change)

    fun setEnabled(enabled: Boolean) {
        update { it.copy(enabled = enabled) }
        if (enabled) ensureMonitoring()
    }

    fun ensureMonitoring() {
        if (settings.value.enabled) BatteryMonitorService.start(app)
    }

    fun testVoice() {
        val current = settings.value
        val percent = battery.value?.percent ?: current.thresholds.low
        val level = current.thresholds.levelFor(percent) ?: AlertLevel.LOW
        app.speaker.speak(
            AlertEngine.message(level, percent, current.customMessages[level]), current,
        )
    }

    /** Speaks a message that is still being edited. */
    fun previewMessage(level: AlertLevel, text: String) {
        val current = settings.value
        val percent = current.thresholds.of(level)
        app.speaker.speak(AlertEngine.message(level, percent, text), current)
    }

    fun saveMessage(level: AlertLevel, text: String) = update {
        val clean = text.trim()
        val isDefault = clean.isEmpty() || clean == AlertEngine.defaultTemplate(level)
        it.copy(
            customMessages =
                if (isDefault) it.customMessages - level else it.customMessages + (level to clean),
        )
    }
}
