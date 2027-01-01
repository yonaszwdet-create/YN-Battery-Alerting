package com.yn.batteryalerting.domain

/** Alert levels, ordered from least to most severe. */
enum class AlertLevel { LOW, STRONG, REPEAT, CRITICAL, EMERGENCY }

/** Battery percentages at which each level starts. Always strictly descending. */
data class Thresholds(
    val low: Int = 30,
    val strong: Int = 20,
    val repeat: Int = 15,
    val critical: Int = 10,
    val emergency: Int = 5,
) {
    fun of(level: AlertLevel): Int = when (level) {
        AlertLevel.LOW -> low
        AlertLevel.STRONG -> strong
        AlertLevel.REPEAT -> repeat
        AlertLevel.CRITICAL -> critical
        AlertLevel.EMERGENCY -> emergency
    }

    val isValid: Boolean
        get() {
            val values = AlertLevel.entries.map { of(it) }
            return values.all { it in 1..99 } && values.zipWithNext().all { (a, b) -> a > b }
        }

    /** Changes one threshold, keeping it between its neighbours. */
    fun with(level: AlertLevel, value: Int): Thresholds {
        val max = AlertLevel.entries.getOrNull(level.ordinal - 1)?.let { of(it) - 1 } ?: 99
        val min = AlertLevel.entries.getOrNull(level.ordinal + 1)?.let { of(it) + 1 } ?: 1
        val v = value.coerceIn(min, max)
        return when (level) {
            AlertLevel.LOW -> copy(low = v)
            AlertLevel.STRONG -> copy(strong = v)
            AlertLevel.REPEAT -> copy(repeat = v)
            AlertLevel.CRITICAL -> copy(critical = v)
            AlertLevel.EMERGENCY -> copy(emergency = v)
        }
    }

    /** The most severe level that applies, or null when the battery is above all thresholds. */
    fun levelFor(percent: Int): AlertLevel? = AlertLevel.entries.lastOrNull { percent <= of(it) }
}

data class AlertSettings(
    val enabled: Boolean = true,
    val thresholds: Thresholds = Thresholds(),
    val repeatMinutes: Int = 5,
    /** Faster repeat once the emergency level is reached. */
    val emergencyRepeatMinutes: Int = 1,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val volume: Float = 1.0f,
    /** Uses the alarm volume, so alerts are heard when the phone is on silent. */
    val useAlarmStream: Boolean = true,
    val chime: Boolean = true,
    val vibrate: Boolean = true,
    /** The user's own wording per level. Levels not listed use the default message. */
    val customMessages: Map<AlertLevel, String> = emptyMap(),
) {
    /** Time between alerts at [level]. The emergency level never repeats slower than the others. */
    fun repeatMillis(level: AlertLevel): Long {
        val normal = repeatMinutes.coerceIn(1, 60)
        val minutes =
            if (level == AlertLevel.EMERGENCY) emergencyRepeatMinutes.coerceIn(1, normal) else normal
        return minutes * 60_000L
    }
}
