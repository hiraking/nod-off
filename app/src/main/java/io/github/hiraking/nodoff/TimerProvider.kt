package io.github.hiraking.nodoff

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import io.github.hiraking.nodoff.core.RestorePolicy
import io.github.hiraking.nodoff.core.TimerEvent
import io.github.hiraking.nodoff.core.TimerProtocol
import io.github.hiraking.nodoff.core.TimerReply
import io.github.hiraking.nodoff.platform.MediaPauser
import io.github.hiraking.nodoff.platform.NodOffStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * ほかのアプリ（beck）からタイマーを操作する入口。ContentProvider.call で受ける。
 * 呼べるのは同じ署名のアプリだけ。確かめは call の中でする（マニフェストの権限は使わない）。
 */
class TimerProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: throw IllegalStateException("no context")
        // 呼び出し元の確かめは、binder のスレッドの上で、メインスレッドに移る前にする。
        // 移ったあとの getCallingUid() は自分の uid を返し、何でも通してしまう
        val callingUid = Binder.getCallingUid()
        if (ctx.packageManager.checkSignatures(callingUid, Process.myUid()) != PackageManager.SIGNATURE_MATCH) {
            throw SecurityException("signature mismatch: uid=$callingUid")
        }

        val known = method in KNOWN_METHODS
        // 型が違う値は getInt が 0 を返す。範囲の外になるので bad_args になる
        val rawMinutes = if (extras != null && extras.containsKey(TimerProtocol.KEY_MINUTES)) {
            extras.getInt(TimerProtocol.KEY_MINUTES)
        } else null
        val usesMinutes = method == TimerProtocol.METHOD_START || method == TimerProtocol.METHOD_EXTEND

        // TimerController・NodOffStore・FadeService.running・MediaPauser は、
        // フェードのループと同じメインスレッドで触る（nod-off はそれを前提にしている）。
        // bad_args の返事の状態もここで読む
        return onMain {
            val listenerAccess = MediaPauser(ctx).hasListenerAccess()
            val minutes = when (method) {
                TimerProtocol.METHOD_START -> TimerProtocol.readMinutes(rawMinutes, NodOffStore(ctx).defaultDurationMin)
                TimerProtocol.METHOD_EXTEND -> TimerProtocol.readMinutes(rawMinutes, TimerActionReceiver.EXTEND_MINUTES)
                // cancel・status は minutes を使わない
                else -> null
            }
            if (!known || (usesMinutes && minutes == null)) {
                return@onMain toBundle(
                    TimerProtocol.badArgs(TimerController.currentState(ctx), SystemClock.elapsedRealtime(), listenerAccess),
                )
            }

            val (before, after) = when (method) {
                TimerProtocol.METHOD_START -> {
                    // タイルの onClick と同じ。下げたままの音量があれば、先に戻す
                    if (!FadeService.running) TimerController.dispatchRestore(ctx, RestorePolicy.Trigger.APP_USED)
                    TimerController.dispatchReporting(ctx, TimerEvent.StartRequested(SystemClock.elapsedRealtime(), minutes!!))
                }
                TimerProtocol.METHOD_EXTEND -> TimerController.dispatchReporting(ctx, TimerEvent.ExtendRequested(minutes!!))
                TimerProtocol.METHOD_CANCEL -> TimerController.dispatchReporting(ctx, TimerEvent.CancelPressed)
                else -> TimerController.currentState(ctx).let { it to it }
            }
            toBundle(TimerProtocol.reply(method, before, after, SystemClock.elapsedRealtime(), minutes, listenerAccess))
        }
    }

    /** メインスレッドで [block] を実行して結果を待つ。3 秒で戻らなければ IllegalStateException */
    private fun onMain(block: () -> Bundle): Bundle {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val latch = CountDownLatch(1)
        var result: Bundle? = null
        var error: Throwable? = null
        // 待ちきれて呼び出し側が失敗を返したあとに、遅れて実行されて効いてしまわないようにする
        val abandoned = AtomicBoolean(false)
        Handler(Looper.getMainLooper()).post {
            if (abandoned.get()) {
                latch.countDown()
                return@post
            }
            try {
                result = block()
            } catch (t: Throwable) {
                error = t
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(3, TimeUnit.SECONDS)) {
            abandoned.set(true)
            throw IllegalStateException("main thread did not respond in 3s")
        }
        error?.let { throw it }
        return result ?: throw IllegalStateException("no result")
    }

    private fun toBundle(r: TimerReply): Bundle = Bundle().apply {
        putInt(TimerProtocol.KEY_VERSION, TimerProtocol.VERSION)
        putBoolean(TimerProtocol.KEY_OK, r.ok)
        putString(TimerProtocol.KEY_RESULT, r.result)
        putString(TimerProtocol.KEY_STATE, r.state)
        r.remainingMs?.let { putLong(TimerProtocol.KEY_REMAINING_MS, it) }
        r.minutes?.let { putInt(TimerProtocol.KEY_MINUTES, it) }
        putBoolean(TimerProtocol.KEY_LISTENER_ACCESS, r.listenerAccess)
    }

    // call 以外は使わない
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun getType(uri: Uri): String? = null

    private companion object {
        val KNOWN_METHODS = setOf(
            TimerProtocol.METHOD_START, TimerProtocol.METHOD_EXTEND,
            TimerProtocol.METHOD_CANCEL, TimerProtocol.METHOD_STATUS,
        )
    }
}
