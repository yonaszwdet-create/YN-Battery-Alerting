package com.yn.batteryalerting.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock

/**
 * Alarms that wake the phone for repeat alerts. A Handler timer would pause while
 * the CPU sleeps, so it cannot be used for this.
 */
class AlarmScheduler(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    val canScheduleExact: Boolean
        get() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** [at] is on the elapsedRealtime clock. */
    fun scheduleRepeat(at: Long) {
        val intent = pending(REPEAT)
        if (canScheduleExact) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent)
                return
            } catch (e: SecurityException) {
                // Permission revoked between the check and the call: fall through.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent)
    }

    /** A cheap, inexact check that catches level changes and restarts a killed service. */
    fun scheduleWatchdog() {
        alarms.setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            pending(WATCHDOG),
        )
    }

    fun cancelRepeat() = alarms.cancel(pending(REPEAT))

    fun cancelAll() {
        cancelRepeat()
        alarms.cancel(pending(WATCHDOG))
    }

    private fun pending(code: Int): PendingIntent = PendingIntent.getBroadcast(
        context, code, Intent(context, AlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val REPEAT = 1
        const val WATCHDOG = 2
    }
}
