package com.yn.batteryalerting.domain

/** What has been announced since the last charge. */
data class AlertState(val severity: AlertLevel? = null, val alertedAt: Long = 0L)

sealed interface Decision {
    /** Alerts are off or the phone is charging: stop everything and forget the history. */
    data object Stop : Decision

    /** Battery is above every threshold. */
    data object Quiet : Decision

    data class Speak(val level: AlertLevel, val newState: AlertState) : Decision

    data class Wait(val nextAt: Long) : Decision
}

/**
 * Pure alert rules. Only the most severe applicable level is announced, so crossing
 * several thresholds at once never produces duplicate alerts. A more severe level is
 * announced at once; otherwise the alert repeats after the configured interval.
 */
object AlertEngine {
    fun decide(
        percent: Int,
        charging: Boolean,
        settings: AlertSettings,
        state: AlertState,
        now: Long,
    ): Decision {
        if (!settings.enabled || charging) return Decision.Stop
        val level = settings.thresholds.levelFor(percent) ?: return Decision.Quiet
        val previous = state.severity
        val interval = settings.repeatMillis(level)
        val due = previous == null ||
            level > previous ||
            now < state.alertedAt || // the monotonic clock restarted (reboot)
            now - state.alertedAt >= interval
        if (!due) return Decision.Wait(state.alertedAt + interval)
        val severity = if (previous != null && previous > level) previous else level
        return Decision.Speak(level, AlertState(severity, now))
    }

    /** Marks where the battery percentage goes in a message. */
    const val PERCENT = "{percent}"
    const val MAX_MESSAGE_LENGTH = 200

    fun defaultTemplate(level: AlertLevel): String = when (level) {
        AlertLevel.LOW ->
            "Battery is low. Current battery level is {percent} percent. Please charge your phone."
        AlertLevel.STRONG ->
            "Strong low battery warning. Your battery is at {percent} percent. Please connect your charger soon."
        AlertLevel.REPEAT ->
            "Battery warning. Your battery is still low at {percent} percent. Please charge your phone now."
        AlertLevel.CRITICAL ->
            "Critical battery warning. Your battery is at {percent} percent. Connect your charger immediately."
        AlertLevel.EMERGENCY ->
            "Emergency battery warning. Your battery is at {percent} percent. Your phone is about to shut down. Connect your charger now."
    }

    fun message(level: AlertLevel, percent: Int, custom: String? = null): String =
        (custom?.takeIf { it.isNotBlank() } ?: defaultTemplate(level)).replace(PERCENT, percent.toString())
}
