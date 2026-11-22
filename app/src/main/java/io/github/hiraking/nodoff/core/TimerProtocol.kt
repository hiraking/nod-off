package io.github.hiraking.nodoff.core

/*
 * 外のアプリ（beck）から ContentProvider.call で操作するときの取り決め。Android に依存しない部分。
 * 値は beck 側と一致させる。変えるときは VERSION を上げる。
 */

/** 返事の中身。Bundle への詰め替えは TimerProvider がする。 */
data class TimerReply(
    val ok: Boolean,
    val result: String,
    val state: String,
    val remainingMs: Long?,
    val minutes: Int?,
    val listenerAccess: Boolean,
)

object TimerProtocol {
    const val AUTHORITY = "io.github.hiraking.nodoff.timer"
    const val VERSION = 1

    const val METHOD_START = "start"
    const val METHOD_EXTEND = "extend"
    const val METHOD_CANCEL = "cancel"
    const val METHOD_STATUS = "status"

    const val KEY_MINUTES = "minutes"
    const val KEY_VERSION = "version"
    const val KEY_OK = "ok"
    const val KEY_RESULT = "result"
    const val KEY_STATE = "state"
    const val KEY_REMAINING_MS = "remaining_ms"
    const val KEY_LISTENER_ACCESS = "listener_access"

    const val RESULT_STARTED = "started"
    const val RESULT_EXTENDED = "extended"
    const val RESULT_CANCELLED = "cancelled"
    const val RESULT_STATUS = "status"
    const val RESULT_NOT_RUNNING = "not_running"
    const val RESULT_BAD_ARGS = "bad_args"

    const val STATE_IDLE = "idle"
    const val STATE_RUNNING = "running"
    const val STATE_FADING = "fading"

    /** 分の指定の範囲（Config.CUSTOM_DURATION_RANGE_MIN と同じ） */
    private val MINUTES_RANGE = Config.CUSTOM_DURATION_RANGE_MIN

    /** [raw] が null なら [default]。範囲（1..180）の外なら null（bad_args） */
    fun readMinutes(raw: Int?, default: Int): Int? {
        val m = raw ?: default
        return if (m in MINUTES_RANGE) m else null
    }

    /**
     * 操作の前後の状態から返事を組み立てる。method は検証済み（start／extend／cancel／status）。
     * 延長とキャンセルは、前が Idle なら何も起きていないので not_running（ok は true）。
     */
    fun reply(
        method: String,
        before: TimerState,
        after: TimerState,
        now: Long,
        minutes: Int?,
        listenerAccess: Boolean,
    ): TimerReply {
        val result = when (method) {
            METHOD_START -> RESULT_STARTED
            METHOD_EXTEND -> if (before == TimerState.Idle) RESULT_NOT_RUNNING else RESULT_EXTENDED
            METHOD_CANCEL -> if (before == TimerState.Idle) RESULT_NOT_RUNNING else RESULT_CANCELLED
            else -> RESULT_STATUS
        }
        return stateReply(ok = true, result = result, state = after, now = now,
            // minutes を返すのは start だけ（使った分）
            minutes = if (method == METHOD_START) minutes else null, listenerAccess = listenerAccess)
    }

    /** 引数が不正なときの返事。状態は status と同じに埋める */
    fun badArgs(state: TimerState, now: Long, listenerAccess: Boolean): TimerReply =
        stateReply(ok = false, result = RESULT_BAD_ARGS, state = state, now = now, minutes = null, listenerAccess = listenerAccess)

    private fun stateReply(
        ok: Boolean, result: String, state: TimerState, now: Long, minutes: Int?, listenerAccess: Boolean,
    ): TimerReply = when (state) {
        TimerState.Idle -> TimerReply(ok, result, STATE_IDLE, null, minutes, listenerAccess)
        is TimerState.Running -> TimerReply(ok, result, STATE_RUNNING, (state.endAt - now).coerceAtLeast(0L), minutes, listenerAccess)
        is TimerState.Fading -> TimerReply(ok, result, STATE_FADING, (state.endAt - now).coerceAtLeast(0L), minutes, listenerAccess)
    }
}
