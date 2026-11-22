package io.github.hiraking.nodoff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimerProtocolTest {

    @Test fun startReportsStartedWithRemaining() {
        val r = TimerProtocol.reply(
            "start", TimerState.Idle, TimerState.Running(1_000L + 900_000L),
            now = 1_000L, minutes = 15, listenerAccess = true,
        )
        assertEquals(true, r.ok)
        assertEquals("started", r.result)
        assertEquals("running", r.state)
        assertEquals(900_000L, r.remainingMs)
        assertEquals(15, r.minutes)
    }

    @Test fun extendWhileIdleIsNotRunning() {
        val r = TimerProtocol.reply("extend", TimerState.Idle, TimerState.Idle, now = 1_000L, minutes = 10, listenerAccess = false)
        assertEquals(true, r.ok)
        assertEquals("not_running", r.result)
        assertEquals("idle", r.state)
        assertNull(r.remainingMs)
        assertNull(r.minutes)
    }

    @Test fun extendWhileRunningIsExtended() {
        val r = TimerProtocol.reply("extend", TimerState.Running(50_000L), TimerState.Running(650_000L), now = 1_000L, minutes = 10, listenerAccess = false)
        assertEquals(true, r.ok)
        assertEquals("extended", r.result)
        assertEquals("running", r.state)
        assertEquals(649_000L, r.remainingMs)
        assertNull(r.minutes)
    }

    @Test fun badArgsKeepsStateAndIsNotOk() {
        val r = TimerProtocol.badArgs(TimerState.Running(11_000L), now = 1_000L, listenerAccess = true)
        assertEquals(false, r.ok)
        assertEquals("bad_args", r.result)
        assertEquals("running", r.state)
        assertEquals(10_000L, r.remainingMs)
        assertNull(r.minutes)
    }

    @Test fun cancelWhileIdleIsNotRunning() {
        val r = TimerProtocol.reply("cancel", TimerState.Idle, TimerState.Idle, now = 1_000L, minutes = null, listenerAccess = false)
        assertEquals("not_running", r.result)
    }

    @Test fun cancelWhileRunningIsCancelled() {
        val r = TimerProtocol.reply("cancel", TimerState.Running(50_000L), TimerState.Idle, now = 1_000L, minutes = null, listenerAccess = false)
        assertEquals("cancelled", r.result)
        assertEquals("idle", r.state)
    }

    @Test fun statusWhileFading() {
        val r = TimerProtocol.reply("status", TimerState.Fading(10_000L), TimerState.Fading(10_000L), now = 5_000L, minutes = null, listenerAccess = true)
        assertEquals("status", r.result)
        assertEquals("fading", r.state)
        assertEquals(5_000L, r.remainingMs)
    }

    @Test fun readMinutesDefaultsAndRange() {
        assertEquals(30, TimerProtocol.readMinutes(null, 30))
        assertEquals(180, TimerProtocol.readMinutes(180, 30))
        assertNull(TimerProtocol.readMinutes(0, 30))
        assertNull(TimerProtocol.readMinutes(181, 30))
    }
}
