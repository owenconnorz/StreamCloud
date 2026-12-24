package com.liskovsoft.youtubeapi.chat

import com.liskovsoft.mediaserviceinterfaces.data.ChatItem
import com.liskovsoft.sharedutils.mylogger.Log
import com.liskovsoft.youtubeapi.chat.gen.LiveChatResult
import com.liskovsoft.youtubeapi.chat.gen.getActions
import com.liskovsoft.youtubeapi.chat.gen.getContinuation
import com.liskovsoft.youtubeapi.chat.gen.getViewers
import com.liskovsoft.youtubeapi.chat.impl.ChatItemImpl
import com.liskovsoft.googlecommon.common.helpers.RetrofitHelper
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.nio.channels.ClosedByInterruptException
import kotlin.math.max
import kotlin.math.min

internal object LiveChatServiceInt {
    private val TAG = LiveChatServiceInt::class.simpleName
    private val mApi = RetrofitHelper.create(LiveChatApi::class.java)
    // Pause between two chat sessions after one ended normally (continuation ran out)
    internal const val RECONNECT_DELAY_MS = 5_000L // fix too frequent request
    // Upper bound for one sleep slice, so a stop signal that can't interrupt the thread is still
    // noticed within half a second.
    private const val SLEEP_SLICE_MS = 500L
    // The web client says 10 s, as YouTube's page is also told of new messages by push. We only poll.
    private const val MAX_POLL_MS = 2_500

    fun openLiveChat(chatKey: String, onChatItem: OnChatItem) {
        openLiveChat(chatKey, onChatItem, StopSignal { false })
    }

    /**
     * NEWTUBE(chat-backoff): polls until [stopSignal] fires (the Rx subscriber was disposed) or the
     * thread is interrupted. It used to spin: RetrofitHelper wraps every non-Connect IOException
     * (UnknownHost, SocketTimeout, InterruptedIO) in IllegalStateException, so the typed catches
     * never matched and the catch-all reconnected with zero delay - offline, a busy loop for as long
     * as the chat stayed open, and after dispose too (the interrupted read came back wrapped as well).
     * Errors now back off 1 s -> 30 s, reset by the first poll that yields a continuation.
     */
    fun openLiveChat(chatKey: String, onChatItem: OnChatItem, stopSignal: StopSignal, allMessages: Boolean = true) {
        val backoff = LiveChatBackoff()

        runReconnectLoop(stopSignal, backoff, Sleeper { delayMs, signal -> sleepUnlessStopped(delayMs, signal) }) {
            openLiveChatInt(chatKey, onChatItem, stopSignal, backoff, allMessages)
        }
    }

    /**
     * The reconnect policy, separated from the network so it can be unit tested.
     * [session] runs one chat session and returns how many polls yielded a continuation.
     */
    internal fun runReconnectLoop(stopSignal: StopSignal, backoff: LiveChatBackoff, sleeper: Sleeper, session: () -> Int) {
        // It's common to stream to be interrupted multiple times
        while (true) {
            if (stopSignal.isStopped()) {
                logNetPath("chat-stop reason=disposed")
                return
            }

            val delayMs: Long = try {
                val goodPolls = session()
                // Session over (continuation ran out). A session that never got a continuation
                // (no connection, chat gone) backs off like an error, never below the old 5 s.
                if (goodPolls > 0) RECONNECT_DELAY_MS else max(RECONNECT_DELAY_MS, backoff.nextDelayMs())
            } catch (e: NullPointerException) {
                Log.e(TAG, "Oops. Stopping. Got NPE.")
                e.printStackTrace()
                logNetPath("chat-stop reason=npe")
                return
            } catch (e: Throwable) {
                if (stopSignal.isStopped()) {
                    logNetPath("chat-stop reason=disposed")
                    return
                }

                if (Thread.currentThread().isInterrupted || isStopSignal(e)) {
                    Log.e(TAG, "Oops. Stopping. Listening thread interrupted.")
                    logNetPath("chat-stop reason=interrupted cause=${describe(e)}")
                    return
                }

                // Continue to listen whichever is happening.
                // Android 4.4: StackOverflowError sometimes (is it recoverable?)
                Log.e(TAG, e.message)
                val retryMs = backoff.nextDelayMs()
                logNetPath("chat-retry in=${retryMs}ms cause=${describe(e)}")
                retryMs
            }

            if (!sleeper.sleep(delayMs, stopSignal)) {
                logNetPath("chat-stop reason=" + if (stopSignal.isStopped()) "disposed" else "interrupted")
                return
            }
        }
    }

    /**
     * True when [error] means "this thread is being torn down" rather than "the network hiccuped".
     * Walks the cause chain because RetrofitHelper wraps IOExceptions in IllegalStateException.
     * SocketTimeoutException extends InterruptedIOException, and OkHttp's call timeout is a plain
     * InterruptedIOException("timeout") - both are network conditions, so both are retried.
     */
    internal fun isStopSignal(error: Throwable?): Boolean {
        var e = error
        var depth = 0

        while (e != null && depth++ < 10) {
            when {
                e is InterruptedException -> return true
                e is ClosedByInterruptException -> return true
                e is SocketTimeoutException -> return false
                e is InterruptedIOException -> return e.message != "timeout"
            }
            if (e.cause === e) {
                break
            }
            e = e.cause
        }

        return false
    }

    private fun openLiveChatInt(chatKey: String, onChatItem: OnChatItem, stopSignal: StopSignal, backoff: LiveChatBackoff,
                                allMessages: Boolean): Int {
        // Every message, or Top chat's pick (later continuations keep the chosen view).
        val viewKey = if (allMessages) LiveChatApiParams.allMessages(chatKey) else chatKey
        // The web client has everything, but is asked signed out: a members-only chat falls back to
        // the TV one. A stream that refuses the All view (400, or no continuation) used to be
        // retried forever: last comes the Top chat key YouTube gave us.
        val sources = listOf(true to viewKey, false to viewKey, false to chatKey).distinct()
        var web = true
        var continuationKey: String? = viewKey
        var timeoutMs: Int?
        var goodPolls = 0

        while (true) {
            if (continuationKey.isNullOrEmpty() || stopSignal.isStopped()) {
                break
            }

            val chatResult = if (goodPolls == 0) {
                var result: LiveChatResult? = null
                for ((index, source) in sources.withIndex()) {
                    if (stopSignal.isStopped()) return goodPolls
                    web = source.first
                    result = if (index == sources.lastIndex) getLiveChatResult(source.second, web)
                        else runCatching { getLiveChatResult(source.second, web) }.getOrNull()
                    if (!result?.getContinuation()?.continuation.isNullOrEmpty()) break
                    logNetPath("chat-rejected web=$web all=${source.second != chatKey}")
                }
                result
            } else getLiveChatResult(continuationKey, web)
            val continuation = chatResult?.getContinuation()
            continuationKey = continuation?.continuation
            timeoutMs = continuation?.timeoutMs?.let { min(it, MAX_POLL_MS) }

            if (!continuationKey.isNullOrEmpty()) {
                goodPolls++
                if (backoff.onSuccess()) {
                    logNetPath("chat-recovered backoff reset")
                }
            }

            val actions = chatResult?.getActions()
            // Deletes, placeholders and the like have no renderer we know and came out as blank rows.
            actions?.forEach { it?.let { ChatItemImpl(it).takeIf { item -> item.id != null }?.let(onChatItem::onChatItem) } }

            if (timeoutMs != null && !sleepUnlessStopped(timeoutMs.toLong(), stopSignal)) {
                break
            }
        }

        return goodPolls
    }

    private fun getLiveChatResult(chatKey: String, web: Boolean): LiveChatResult? {
        if (web) { // never with the TV sign-in: the web client refuses its token
            return RetrofitHelper.get(mApi.getLiveChat(LiveChatApiParams.getLiveChatQueryWeb(chatKey)), false)
        }
        return RetrofitHelper.get(mApi.getLiveChat(LiveChatApiParams.getLiveChatQuery(chatKey)))
    }

    /** "29K", or null when YouTube doesn't say. */
    fun getViewers(videoId: String): String? =
        RetrofitHelper.get(mApi.getUpdatedMetadata(LiveChatApiParams.getViewersQuery(videoId)), false)?.getViewers()

    /**
     * Sleeps in short slices so a disposal is honoured even when the thread isn't interrupted.
     * @return false if the stop signal fired or the thread was interrupted
     */
    private fun sleepUnlessStopped(delayMs: Long, stopSignal: StopSignal): Boolean {
        var remainingMs = delayMs

        try {
            while (remainingMs > 0) {
                if (stopSignal.isStopped()) {
                    return false
                }
                val sliceMs = min(remainingMs, SLEEP_SLICE_MS)
                Thread.sleep(sliceMs)
                remainingMs -= sliceMs
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt() // keep the flag for the outer loop
            return false
        }

        return !stopSignal.isStopped()
    }

    private fun describe(e: Throwable): String {
        var root: Throwable = e
        var depth = 0
        while (root.cause != null && root.cause !== root && depth++ < 10) {
            root = root.cause!!
        }
        return root.javaClass.simpleName
    }

    private fun logNetPath(message: String) {
        android.util.Log.d("NetPath", message)
    }

    interface OnChatItem {
        fun onChatItem(chatItem: ChatItem)
    }

    fun interface StopSignal {
        fun isStopped(): Boolean
    }

    internal fun interface Sleeper {
        /** @return false to end the loop (stopped or interrupted) */
        fun sleep(delayMs: Long, stopSignal: StopSignal): Boolean
    }
}

/**
 * NEWTUBE(chat-backoff): exponential reconnect delay for the live-chat poll, 1 s doubling to 30 s,
 * back to 1 s after a poll that yields a continuation.
 */
internal class LiveChatBackoff(private val initialMs: Long = INITIAL_MS, private val maxMs: Long = MAX_MS) {
    private var nextMs = initialMs

    fun nextDelayMs(): Long {
        val delayMs = nextMs
        nextMs = min(nextMs * 2, maxMs)
        return delayMs
    }

    /** @return true if the delay had grown (i.e. this success ends a failure streak) */
    fun onSuccess(): Boolean {
        val wasBackingOff = nextMs != initialMs
        nextMs = initialMs
        return wasBackingOff
    }

    companion object {
        const val INITIAL_MS = 1_000L
        const val MAX_MS = 30_000L
    }
}
