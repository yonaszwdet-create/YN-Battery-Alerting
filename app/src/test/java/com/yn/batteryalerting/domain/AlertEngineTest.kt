package com.yn.batteryalerting.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertEngineTest {
    private val settings = AlertSettings()
    private val minute = 60_000L

    private fun decide(percent: Int, state: AlertState, now: Long, charging: Boolean = false) =
        AlertEngine.decide(percent, charging, settings, state, now)

    @Test
    fun `thresholds map to the most severe level`() {
        val t = Thresholds()
        assertEquals(null, t.levelFor(31))
        assertEquals(AlertLevel.LOW, t.levelFor(30))
        assertEquals(AlertLevel.STRONG, t.levelFor(20))
        assertEquals(AlertLevel.REPEAT, t.levelFor(15))
        assertEquals(AlertLevel.CRITICAL, t.levelFor(10))
        assertEquals(AlertLevel.EMERGENCY, t.levelFor(3))
    }

    @Test
    fun `crossing several thresholds gives a single alert`() {
        val first = decide(8, AlertState(), minute) as Decision.Speak
        assertEquals(AlertLevel.CRITICAL, first.level)
        assertEquals(Decision.Wait(6 * minute), decide(8, first.newState, minute + 1))
    }

    @Test
    fun `repeats every interval until charging`() {
        var state = AlertState()
        for (now in listOf(minute, 6 * minute, 11 * minute)) {
            val spoken = decide(25, state, now) as Decision.Speak
            state = spoken.newState
        }
        assertEquals(Decision.Stop, decide(25, state, 16 * minute, charging = true))
    }

    @Test
    fun `emergency level repeats every minute`() {
        val first = decide(5, AlertState(), minute) as Decision.Speak
        assertEquals(Decision.Wait(2 * minute), decide(4, first.newState, minute + 1))
        assertTrue(decide(3, first.newState, 2 * minute) is Decision.Speak)
    }

    @Test
    fun `a more severe level is announced at once`() {
        val low = decide(30, AlertState(), minute) as Decision.Speak
        val strong = decide(20, low.newState, 2 * minute) as Decision.Speak
        assertEquals(AlertLevel.STRONG, strong.level)
    }

    @Test
    fun `level jitter does not repeat early`() {
        val first = decide(10, AlertState(), minute) as Decision.Speak
        assertTrue(decide(11, first.newState, 2 * minute) is Decision.Wait)
        assertTrue(decide(10, first.newState, 3 * minute) is Decision.Wait)
    }

    @Test
    fun `alerts again after a reboot`() {
        val state = AlertState(AlertLevel.LOW, 500 * minute)
        assertTrue(decide(25, state, minute) is Decision.Speak)
    }

    @Test
    fun `disabled alerts stop`() {
        val off = settings.copy(enabled = false)
        assertEquals(Decision.Stop, AlertEngine.decide(5, false, off, AlertState(), minute))
    }

    @Test
    fun `quiet above all thresholds`() {
        assertEquals(Decision.Quiet, decide(80, AlertState(), minute))
    }

    @Test
    fun `thresholds stay in order when edited`() {
        val edited = Thresholds().with(AlertLevel.STRONG, 90).with(AlertLevel.EMERGENCY, -4)
        assertEquals(29, edited.strong)
        assertEquals(1, edited.emergency)
        assertTrue(edited.isValid)
    }

    @Test
    fun `custom message replaces the default`() {
        assertEquals("Charge me, 12 left", AlertEngine.message(AlertLevel.LOW, 12, "Charge me, {percent} left"))
        assertEquals(AlertEngine.message(AlertLevel.LOW, 12), AlertEngine.message(AlertLevel.LOW, 12, "  "))
    }

    @Test
    fun `message speaks the percentage`() {
        assertTrue(AlertEngine.message(AlertLevel.LOW, 30).contains("30 percent"))
    }
}
