package io.github.hiraking.nodoff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerMachineTest {

    // --- TileTapped ---

    @Test fun tapWhileIdleStartsDefaultDuration() {
        val t = TimerMachine.reduce(TimerState.Idle, TimerEvent.TileTapped(now = 1_000L, durationMin = 30))
        assertEquals(TimerState.Running(1_000L + 1_800_000L), t.state)
        assertEquals(
            listOf(
                Effect.CancelFadeAlarm, Effect.ScheduleFadeAlarm(1_801_000L - 15_000L),
                Effect.ShowCountdown(1_801_000L), Effect.RefreshTile,
            ),
            t.effects,
        )
    }

    @Test fun tapWhileRunningCancels() {
        val t = TimerMachine.reduce(TimerState.Running(endAt = 5_000_000L), TimerEvent.TileTapped(now = 2_000_000L, durationMin = 30))
        assertEquals(TimerState.Idle, t.state)
        assertEquals(listOf(Effect.CancelFadeAlarm, Effect.ClearCountdown, Effect.RefreshTile), t.effects)
    }

    @Test fun tapWhileFadingCancelsAndRestoresVolumeFirst() {
        val t = TimerMachine.reduce(TimerState.Fading(endAt = 100_000L), TimerEvent.TileTapped(now = 90_000L, durationMin = 30))
        assertEquals(TimerState.Idle, t.state)
        assertEquals(
            listOf(
                Effect.StopFade, Effect.RestoreVolumeNow,
                Effect.CancelFadeAlarm, Effect.ClearCountdown, Effect.RefreshTile,
            ),
            t.effects,
        )
    }

    // --- ExtendRequested ---

    // --- StartRequested ---

    @Test fun startWhileIdleRuns() {
        val t = TimerMachine.reduce(TimerState.Idle, TimerEvent.StartRequested(now = 1_000L, durationMin = 15))
        assertEquals(TimerState.Running(901_000L), t.state)
        assertEquals(
            listOf(
                Effect.CancelFadeAlarm, Effect.ScheduleFadeAlarm(901_000L - 15_000L),
                Effect.ShowCountdown(901_000L), Effect.RefreshTile,
            ),
            t.effects,
        )
    }

    @Test fun startWhileRunningRestartsFromNow() {
        val t = TimerMachine.reduce(TimerState.Running(5_000_000L), TimerEvent.StartRequested(now = 2_000_000L, durationMin = 15))
        assertEquals(TimerState.Running(2_900_000L), t.state)
    }

    @Test fun startWhileFadingStopsFadeAndRestarts() {
        val t = TimerMachine.reduce(TimerState.Fading(100_000L), TimerEvent.StartRequested(now = 90_000L, durationMin = 15))
        assertEquals(TimerState.Running(990_000L), t.state)
        assertEquals(listOf(Effect.StopFade, Effect.RestoreVolumeNow), t.effects.take(2))
    }

    @Test fun extendRequestedAddsMinutes() {
        val t = TimerMachine.reduce(TimerState.Running(1_000_000L), TimerEvent.ExtendRequested(20))
        assertEquals(TimerState.Running(2_200_000L), t.state)
    }

    @Test fun extendRequestedWhileFadingRuns() {
        val t = TimerMachine.reduce(TimerState.Fading(100_000L), TimerEvent.ExtendRequested(10))
        assertEquals(TimerState.Running(700_000L), t.state)
        assertEquals(listOf(Effect.StopFade, Effect.RestoreVolumeNow), t.effects.take(2))
    }

    @Test fun extendRequestedWhileIdleCleansUp() {
        val t = TimerMachine.reduce(TimerState.Idle, TimerEvent.ExtendRequested(10))
        assertEquals(TimerState.Idle, t.state)
        assertEquals(listOf(Effect.ClearCountdown, Effect.RefreshTile), t.effects)
    }

    @Test fun extendWhileRunningAddsTenMinutes() {
        val t = TimerMachine.reduce(TimerState.Running(endAt = 100_000L), TimerEvent.ExtendRequested(10))
        assertEquals(TimerState.Running(700_000L), t.state)
        assertEquals(
            listOf(
                Effect.CancelFadeAlarm, Effect.ScheduleFadeAlarm(700_000L - 15_000L),
                Effect.ShowCountdown(700_000L), Effect.RefreshTile,
            ),
            t.effects,
        )
    }

    @Test fun extendWhileFadingRestoresVolumeAndAddsTenMinutes() {
        val t = TimerMachine.reduce(TimerState.Fading(endAt = 100_000L), TimerEvent.ExtendRequested(10))
        assertEquals(TimerState.Running(700_000L), t.state)
        assertEquals(listOf(Effect.StopFade, Effect.RestoreVolumeNow), t.effects.take(2))
        assertEquals(
            listOf(
                Effect.StopFade, Effect.RestoreVolumeNow,
                Effect.CancelFadeAlarm, Effect.ScheduleFadeAlarm(700_000L - 15_000L),
                Effect.ShowCountdown(700_000L), Effect.RefreshTile,
            ),
            t.effects,
        )
    }

    // --- CancelPressed ---

    @Test fun cancelWhileRunningGoesIdle() {
        val t = TimerMachine.reduce(TimerState.Running(endAt = 100_000L), TimerEvent.CancelPressed)
        assertEquals(TimerState.Idle, t.state)
        assertEquals(listOf(Effect.CancelFadeAlarm, Effect.ClearCountdown, Effect.RefreshTile), t.effects)
    }

    @Test fun cancelWhileFadingRestoresVolume() {
        val t = TimerMachine.reduce(TimerState.Fading(endAt = 100_000L), TimerEvent.CancelPressed)
        assertEquals(TimerState.Idle, t.state)
        assertTrue(Effect.StopFade in t.effects)
        assertTrue(Effect.RestoreVolumeNow in t.effects)
        assertEquals(
            listOf(
                Effect.StopFade, Effect.RestoreVolumeNow,
                Effect.CancelFadeAlarm, Effect.ClearCountdown, Effect.RefreshTile,
            ),
            t.effects,
        )
    }

    // --- FadeAlarmFired / FadeEnded ---

    @Test fun fadeAlarmWhileRunningStartsFade() {
        val t = TimerMachine.reduce(TimerState.Running(endAt = 100_000L), TimerEvent.FadeAlarmFired)
        assertEquals(TimerState.Fading(100_000L), t.state)
        assertEquals(listOf(Effect.StartFade), t.effects)
    }

    @Test fun fadeEndedGoesIdleAndClearsNotification() {
        val t = TimerMachine.reduce(TimerState.Fading(endAt = 100_000L), TimerEvent.FadeEnded)
        assertEquals(TimerState.Idle, t.state)
        assertEquals(listOf(Effect.ClearCountdown, Effect.RefreshTile), t.effects)
    }

    @Test fun staleEventsWhileIdleOnlyCleanUp() {
        val events = listOf(
            TimerEvent.ExtendRequested(10), TimerEvent.CancelPressed,
            TimerEvent.FadeAlarmFired, TimerEvent.FadeEnded,
        )
        for (e in events) {
            val t = TimerMachine.reduce(TimerState.Idle, e)
            assertEquals("state after $e", TimerState.Idle, t.state)
            assertEquals("effects after $e", listOf(Effect.ClearCountdown, Effect.RefreshTile), t.effects)
        }
    }

    // --- 表にない組み合わせ：二重に届いた・遅れて届いたイベントは無視する ---

    @Test fun duplicateFadeAlarmWhileFadingIsIgnored() {
        val t = TimerMachine.reduce(TimerState.Fading(endAt = 100_000L), TimerEvent.FadeAlarmFired)
        assertEquals(TimerState.Fading(100_000L), t.state)
        assertEquals(emptyList<Effect>(), t.effects)
    }

    @Test fun lateFadeEndedWhileRunningIsIgnored() {
        val t = TimerMachine.reduce(TimerState.Running(endAt = 100_000L), TimerEvent.FadeEnded)
        assertEquals(TimerState.Running(100_000L), t.state)
        assertEquals(emptyList<Effect>(), t.effects)
    }
}
