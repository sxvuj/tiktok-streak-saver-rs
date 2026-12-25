package com.sxvuj.streaksaver.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sxvuj.streaksaver.data.DebugLog
import com.sxvuj.streaksaver.data.DemoMode
import com.sxvuj.streaksaver.data.Reply
import com.sxvuj.streaksaver.data.RunOutcome
import com.sxvuj.streaksaver.data.RunWording
import com.sxvuj.streaksaver.data.StreakRepo
import com.sxvuj.streaksaver.data.Step
import com.sxvuj.streaksaver.rust.RustCore

/**
 * Foreground service that sends the streak messages.
 *
 * All planning, retries, per-chat counters, the three-strikes auto-disable and the history entry
 * live in the Rust `RunSession`; this class only hosts a headless WebView, injects the scripts the
 * core hands out, reports what the page answered and keeps the next alarm armed.
 *
 * Every path ends in [finishRun] or [abort], so the next run is always scheduled and the history
 * always shows what happened, including runs that never got to send anything.
 */
class StreakService : Service() {

    companion object {
        private const val TAG = "StreakService"
        const val ACTION_STOP_SERVICE = "STOP_SERVICE"
        const val EXTRA_TARGET_FRIEND_IDS = "target_friend_ids"
        const val EXTRA_MANUAL = "manual"
        private const val MESSAGES_URL = "https://www.tiktok.com/messages?lang=en"
        private const val PAGE_TIMEOUT_MS = 60_000L

        /** TikTok sends some accounts here instead of [MESSAGES_URL] (upstream issue #35). */
        private const val BUSINESS_INBOX_PATH = "tiktok.com/business-suite/messages"

        /** How the page script starts its error when it cannot read the Business Suite inbox. */
        private const val BUSINESS_INBOX_ERROR = "Business Suite inbox"
        /** How the page script starts its error when no opened chat shows a header it knows. */
        private const val HEADER_ERROR = "Could not read the chat header"
        private const val HEADER_MESSAGE =
            "Could not read TikTok's chat page, which may have changed. No chat was switched off. " +
                "Send today's streaks in the TikTok app and share a bug report."

        private const val BUSINESS_INBOX_MESSAGE =
            "TikTok opened the Business Suite inbox, which this app cannot read yet. " +
                "In the TikTok app open Inbox, tap the three dots, choose Switch inbox type, then Personal."

        /**
         * The page script reports progress (every chat it opens, every scroll) through
         * `StreakApp.logFor`. An attempt only times out after this long without any progress, so a
         * friend far down a long chat list is not cut off while the script is still scanning.
         */
        private const val SILENCE_TIMEOUT_MS = 45_000L

        /**
         * Hard limit for one attempt at one chat, even while the script keeps reporting progress.
         * The script now opens every chat in the list when a friend's nickname changed, which on a
         * long list and a slow phone can take several minutes.
         */
        private const val ATTEMPT_LIMIT_MS = 10L * 60L * 1000L

        /** Pause between chats (and before a retry), as in the original app, so TikTok settles. */
        private const val BETWEEN_CHATS_MS = 3_000L

        /**
         * Time TikTok stays open after the last message of a run. "Sent" is reported about a second
         * after send is pressed, and closing the page right then can cut the upload off.
         */
        private const val SEND_SETTLE_MS = 15_000L

        private const val RUN_DEADLINE_MS = 40L * 60L * 1000L

        /** Starts a run. [manual] runs report "nothing to send"; scheduled runs stay quiet about it. */
        fun start(context: Context, targetIds: List<String> = emptyList(), manual: Boolean = false) {
            val intent = Intent(context, StreakService::class.java).putExtra(EXTRA_MANUAL, manual)
            if (targetIds.isNotEmpty()) intent.putExtra(EXTRA_TARGET_FRIEND_IDS, targetIds.joinToString(","))
            ContextCompat.startForegroundService(context, intent)
        }

        /** Asks a running service to stop after the chat it is on. Harmless when nothing runs. */
        fun requestStop(context: Context) {
            context.startService(Intent(context, StreakService::class.java).setAction(ACTION_STOP_SERVICE))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var repo: StreakRepo
    private var wakeLock: PowerManager.WakeLock? = null
    private var webView: WebView? = null

    private var runActive = false
    private var sessionOpen = false
    private var manual = false
    private var userStopped = false
    private var pageHandled = false
    private var generation = 0
    private var pendingStep: Step.Inject? = null
    private var awaiting: Step.Inject? = null
    private var firstPageLoaded = false

    /**
     * Token of the script that is allowed to report right now. Every injection gets a new one and
     * the page script stops itself as soon as `window.__streakToken` no longer matches it, so a
     * script that timed out can never type into the next chat or answer for it.
     */
    private var activeToken: String? = null
    private var tokenCounter = 0
    private var sendPressed = false
    private var injectedOnBusinessInbox = false

    private val silenceWatchdog = Runnable { onAttemptTimeout("Timed out waiting for TikTok") }
    private val attemptLimit = Runnable { onAttemptTimeout("TikTok took too long to find this chat") }
    private val pageWatchdog = Runnable {
        if (!runActive || pageHandled) return@Runnable
        if (firstPageLoaded) {
            finishRun(note = "TikTok stopped loading.")
        } else {
            abort("TikTok did not load in time.", retryReason = "send_error")
        }
    }
    private val deadline = Runnable {
        if (runActive) finishRun(note = "Stopped after 40 minutes.")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifications.ensureChannels(this)

        if (intent?.action == ACTION_STOP_SERVICE) {
            if (runActive) {
                userStopped = true
                RunStatus.state.value = RunStatus.state.value.copy(stopping = true)
                finishRun(note = "Stopped by you.")
            } else {
                stopSelf()
            }
            return START_NOT_STICKY
        }

        // startForegroundService() demands startForeground() right away, even if a run is already going.
        try {
            ServiceCompat.startForeground(
                this,
                Notifications.ID_RUN,
                Notifications.runProgress(this, "Getting ready…"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } catch (e: Exception) {
            DebugLog.e(TAG, "Android refused to start the foreground service", e)
            repo = StreakRepo(this)
            repo.recordSkippedRun("Android would not let the app run in the background.")
            Notifications.status(this, "Streak run skipped", "Android would not start the background run. Open the app and tap Run now.")
            if (repo.settings().scheduled) Scheduler.armFromSettings(this)
            stopSelf()
            return START_NOT_STICKY
        }

        if (runActive) {
            DebugLog.w(TAG, "A run is already going, ignoring the new start")
            return START_NOT_STICKY
        }

        repo = StreakRepo(this)
        manual = intent?.getBooleanExtra(EXTRA_MANUAL, false) ?: false
        beginRun(intent?.getStringExtra(EXTRA_TARGET_FRIEND_IDS).orEmpty())
        return START_NOT_STICKY
    }

    // --- Run lifecycle -------------------------------------------------------------------------

    private fun beginRun(targetedCsv: String) {
        runActive = true
        sessionOpen = false
        userStopped = false
        pageHandled = false
        firstPageLoaded = false
        pendingStep = null
        awaiting = null
        activeToken = null
        injectedOnBusinessInbox = false
        generation++
        RunStatus.state.value = RunStatus.State(running = true, current = "Getting ready…")
        DebugLog.i(TAG, "Run started (${if (manual) "manual" else "scheduled"}${if (targetedCsv.isNotBlank()) ", retry of ${targetedCsv.split(',').size} chats" else ""})")
        acquireWakeLock()
        main.postDelayed(deadline, RUN_DEADLINE_MS)

        if (!hasNetwork()) {
            abort("No internet connection.", retryReason = "no_network")
            return
        }

        val cookies = CookieManager.getInstance().getCookie("https://www.tiktok.com").orEmpty()
        // Demo mode (debug builds only) has no TikTok cookie; the CI check of a run with nothing due
        // goes through here.
        if (!DemoMode.on(this) && !RustCore.hasValidSessionCookie(cookies)) {
            repo.updateSession(valid = false)
            abort("TikTok login expired. Open the app and log in again.", retryReason = null)
            return
        }

        // The run skips a chat only when the message it already has lasts until the next regular
        // run, so the engine needs to know when that is. The log line shows it in a bug report.
        val nextRegular = Scheduler.nextRegularRunMs(this)
        DebugLog.i(TAG, "Next regular run is at $nextRegular")
        val reply = Reply.parse(RustCore.runStartJson(filesDir.absolutePath, targetedCsv, nextRegular))
        val data = reply.obj
        if (!reply.ok || data == null) {
            abort("Could not start the run: ${reply.error}", retryReason = "send_error")
            return
        }
        sessionOpen = true

        when (val step = Step.from(data)) {
            is Step.Done -> {
                DebugLog.i(TAG, "Nothing is due: every enabled chat was messaged recently")
                finishRun()
            }
            is Step.Inject -> {
                DebugLog.i(TAG, "${step.total} chats planned for this run")
                pendingStep = step
                openMessagesPage()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openMessagesPage() {
        val viewport = Reply.parse(RustCore.computeViewportJson(resources.displayMetrics.density)).obj
        val widthPx = viewport?.optInt("width_px", 1920) ?: 1920
        val heightPx = viewport?.optInt("height_px", 1080) ?: 1080
        val gen = generation
        DebugLog.d(TAG, "Opening TikTok messages in a ${widthPx}x${heightPx} headless WebView")

        val view = WebView(applicationContext)
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.userAgentString = RustCore.resolveUserAgent("")
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        view.addJavascriptInterface(Bridge(gen), "StreakApp")
        view.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, widthPx, heightPx)
        view.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                if (!runActive || gen != generation) return
                val address = url.orEmpty()
                if (pageHandled) {
                    // TikTok can move an inbox that already loaded over to Business Suite, which
                    // drops the script. Start it again there, unless send was already pressed.
                    val step = awaiting
                    if (step != null && activeToken != null && !sendPressed &&
                        !injectedOnBusinessInbox && isBusinessInbox(address)
                    ) {
                        DebugLog.i(TAG, "TikTok moved to the Business Suite inbox")
                        inject(step)
                    }
                    return
                }
                DebugLog.d(TAG, "Page finished: ${address.substringBefore('?')}")
                when {
                    address.contains("/login") -> {
                        repo.updateSession(valid = false)
                        val message = "TikTok login expired. Open the app and log in again."
                        // Mid-run (a reload after a failed chat) the chats sent so far are kept.
                        if (firstPageLoaded) finishRun(note = message) else abort(message, retryReason = null)
                    }
                    address.contains("tiktok.com/messages") || isBusinessInbox(address) -> {
                        pageHandled = true
                        firstPageLoaded = true
                        main.removeCallbacks(pageWatchdog)
                        val step = pendingStep
                        pendingStep = null
                        step?.let { inject(it) }
                    }
                }
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (!runActive || pageHandled || gen != generation) return
                if (request?.isForMainFrame == true) {
                    val message = "TikTok could not be loaded (${error?.description ?: "network error"})."
                    DebugLog.w(TAG, message)
                    if (firstPageLoaded) finishRun(note = message) else abort(message, retryReason = "send_error")
                }
            }
        }
        webView = view
        main.postDelayed(pageWatchdog, PAGE_TIMEOUT_MS)
        view.loadUrl(MESSAGES_URL)
    }

    private fun inject(step: Step.Inject) {
        if (!runActive) return
        val token = "g${generation}_${++tokenCounter}"
        activeToken = token
        awaiting = step
        sendPressed = false
        if (isBusinessInbox(webView?.url.orEmpty())) injectedOnBusinessInbox = true
        RunStatus.state.value = RunStatus.State(running = true, index = step.index, total = step.total, current = step.target)
        DebugLog.i(TAG, "[${step.index}/${step.total}] Messaging ${step.target}")
        Notifications.updateRunProgress(this, "${step.index}/${step.total} · ${step.target}", step.index - 1, step.total)
        // The token is set in the same evaluation as the script, so the script reads its own token.
        webView?.evaluateJavascript("window.__streakToken='$token';\n${step.script}", null)
        main.removeCallbacks(silenceWatchdog)
        main.removeCallbacks(attemptLimit)
        main.postDelayed(silenceWatchdog, SILENCE_TIMEOUT_MS)
        main.postDelayed(attemptLimit, ATTEMPT_LIMIT_MS)
    }

    /** Tells the page script of the current attempt to stop and forgets its token. */
    private fun cancelActiveScript() {
        activeToken = null
        main.removeCallbacks(silenceWatchdog)
        main.removeCallbacks(attemptLimit)
        webView?.evaluateJavascript("window.__streakToken=null;", null)
    }

    /**
     * The script is about to press send. From here a timeout must not count as a failure and
     * trigger a retry, because the message may already be on its way; only the silence watchdog
     * stays armed (the script keeps reporting while it checks the result).
     */
    private fun onSending(token: String) {
        if (!runActive || token != activeToken) return
        DebugLog.d(TAG, "Pressing send")
        sendPressed = true
        main.removeCallbacks(attemptLimit)
    }

    private fun onProgress(token: String) {
        if (!runActive || token != activeToken) return
        main.removeCallbacks(silenceWatchdog)
        main.postDelayed(silenceWatchdog, SILENCE_TIMEOUT_MS)
    }

    private fun onAttemptTimeout(error: String) {
        val step = awaiting ?: return
        if (!runActive || activeToken == null) return
        DebugLog.w(TAG, "${step.target}: $error")
        cancelActiveScript()
        handleCallback(step.target, success = false, error = error)
    }

    private fun onScriptResult(token: String, user: String, success: Boolean, error: String) {
        if (!runActive || token != activeToken) {
            DebugLog.d(TAG, "Ignoring a result from an old script ($user)")
            return
        }
        cancelActiveScript()
        // The inbox itself is unreadable: end the run without counting it against any chat.
        if (!success && error.startsWith(BUSINESS_INBOX_ERROR)) {
            abort(BUSINESS_INBOX_MESSAGE, retryReason = null)
            return
        }
        // Every other chat would fail the same way. Retried, in case TikTok puts the page back.
        if (!success && error.startsWith(HEADER_ERROR)) {
            DebugLog.w(TAG, "Failed for $user: $error")
            abort(HEADER_MESSAGE, retryReason = "send_error")
            return
        }
        if (success) DebugLog.i(TAG, "Sent to $user") else DebugLog.w(TAG, "Failed for $user: $error")
        handleCallback(user, success, error)
    }

    private fun handleCallback(user: String, success: Boolean, error: String) {
        if (!runActive || !sessionOpen) return
        awaiting = null
        val reply = Reply.parse(RustCore.runCallbackJson(user, success, error))
        val data = reply.obj
        if (!reply.ok || data == null) {
            DebugLog.w(TAG, "Run state lost: ${reply.error}")
            finishRun()
            return
        }
        when (val step = Step.from(data)) {
            is Step.Inject -> {
                // After a failure the chat list may be scrolled to the bottom or stuck on the wrong
                // chat. A fresh page puts every chat back in view for the next attempt.
                val reload = !success
                val gen = generation
                main.postDelayed({
                    if (!runActive || gen != generation) return@postDelayed
                    if (reload) reloadThenInject(step) else inject(step)
                }, BETWEEN_CHATS_MS)
            }
            is Step.Done -> if (success) {
                DebugLog.d(TAG, "Keeping TikTok open while the last message uploads")
                val gen = generation
                main.postDelayed({ if (gen == generation) finishRun() }, SEND_SETTLE_MS)
            } else {
                finishRun()
            }
        }
    }

    private fun reloadThenInject(step: Step.Inject) {
        val view = webView ?: return inject(step)
        DebugLog.d(TAG, "Reloading TikTok before the next chat")
        pendingStep = step
        pageHandled = false
        injectedOnBusinessInbox = false
        main.removeCallbacks(pageWatchdog)
        main.postDelayed(pageWatchdog, PAGE_TIMEOUT_MS)
        view.loadUrl(MESSAGES_URL)
    }

    /** Ends the run normally: saves history, plans the next run, tells the user, shuts down. */
    private fun finishRun(note: String? = null) {
        if (!runActive) return
        val outcome: RunOutcome? = if (sessionOpen) {
            sessionOpen = false
            // A run cut short (time limit, stop, TikTok not loading) lists the chats it did not get
            // to in the history, instead of leaving them out as if they were never due.
            val inFlight = awaiting != null
            awaiting = null
            runCatching { RustCore.runSkipRemaining(note ?: "run ended", inFlight) }
            Reply.parse(RustCore.runFinishJson()).obj?.let { RunOutcome.from(it) }
        } else {
            null
        }

        var retryNote = ""
        if (repo.settings().scheduled) {
            val failed = outcome?.failed ?: 0
            if (failed > 0 && !userStopped) {
                val delay = repo.retryDelayMs("send_error")
                if (delay != null) {
                    val at = Scheduler.armRetry(this, delay)
                    retryNote = " Retrying failed chats at ${clock(at)}."
                } else {
                    Scheduler.armFromSettings(this)
                }
            } else {
                if (outcome != null && outcome.total > 0 && failed == 0) repo.recordCleanRun()
                Scheduler.armFromSettings(this)
            }
        }

        val text = when {
            outcome == null -> note ?: "Run ended."
            outcome.total == 0 -> note ?: nothingToSendText()
            else -> buildString {
                append("Sent ${outcome.sent} of ${outcome.total}")
                if (outcome.failed > 0) append(" · ${outcome.failed} failed")
                if (outcome.autoDisabled > 0) append(" · ${outcome.autoDisabled} turned off after repeated errors")
                append('.')
                if (note != null) append(' ').append(note)
                append(retryNote)
            }
        }
        val quiet = outcome != null && outcome.total == 0 && !manual && note == null
        DebugLog.i(TAG, "Run finished: $text")
        if (!quiet) Notifications.status(this, "Streak Saver", text)
        cleanup()
    }

    /** Says when the chats without a message today go out, in the same terms as the Today screen. */
    private fun nothingToSendText(): String = RunWording(
        dash = repo.dashboard(Scheduler.nextRegularRunMs(this)),
        scheduled = repo.settings().scheduled,
        nowMs = System.currentTimeMillis(),
        clock = ::clock,
        date = { android.text.format.DateFormat.getMediumDateFormat(this).format(java.util.Date(it)) },
    ).nothingToSend()

    /** Ends a run that could not send anything: records why, schedules a retry if sensible. */
    private fun abort(message: String, retryReason: String?) {
        if (!runActive) return
        if (sessionOpen) {
            sessionOpen = false
            runCatching { RustCore.runFinishJson() }
        }
        repo.recordSkippedRun(message)
        DebugLog.w(TAG, "Run skipped: $message")

        var tail = ""
        if (retryReason != null && repo.settings().scheduled) {
            val delay = repo.retryDelayMs(retryReason)
            if (delay != null) {
                val at = Scheduler.armRetry(this, delay)
                tail = " Trying again at ${clock(at)}."
            } else {
                Scheduler.armFromSettings(this)
                tail = " Next try at the usual time."
            }
        } else if (repo.settings().scheduled) {
            // Nothing an hourly retry would fix, but the alarm that started this run is used up.
            Scheduler.armFromSettings(this)
        }
        Notifications.status(this, "Streak run skipped", message + tail)
        cleanup()
    }

    private fun cleanup(stopService: Boolean = true) {
        main.removeCallbacks(silenceWatchdog)
        main.removeCallbacks(attemptLimit)
        main.removeCallbacks(pageWatchdog)
        activeToken = null
        main.removeCallbacks(deadline)
        generation++
        webView?.let { view ->
            view.stopLoading()
            view.removeJavascriptInterface("StreakApp")
            view.destroy()
        }
        webView = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        runActive = false
        RunStatus.state.value = RunStatus.State()
        if (stopService) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        if (runActive) {
            DebugLog.w(TAG, "Android stopped the service in the middle of a run")
            // The system took the service away mid-run. Counters were saved after every chat; keep the
            // history entry and make sure the next run is still armed.
            if (sessionOpen) {
                sessionOpen = false
                runCatching { RustCore.runFinishJson() }
            }
            runCatching { if (repo.settings().scheduled) Scheduler.armFromSettings(this) }
            cleanup(stopService = false)
        }
        super.onDestroy()
    }

    // --- Helpers -------------------------------------------------------------------------------

    private inner class Bridge(private val gen: Int) {
        @JavascriptInterface
        fun log(msg: String) {
            DebugLog.d("StreakJS", msg)
        }

        /** A log line from the script holding [token]; also counts as progress for the watchdog. */
        @JavascriptInterface
        fun logFor(token: String, msg: String) {
            DebugLog.d("StreakJS", msg)
            main.post { if (gen == generation) onProgress(token) }
        }

        /** The script holding [token] is pressing send. */
        @JavascriptInterface
        fun sending(token: String) {
            main.post { if (gen == generation) onSending(token) }
        }

        /** The final answer of the script holding [token]. Answers from older scripts are dropped. */
        @JavascriptInterface
        fun result(token: String, userName: String, success: Boolean, errorMessage: String) {
            main.post {
                if (gen == generation) onScriptResult(token, userName, success, errorMessage)
            }
        }

        /**
         * The callback of the v2.2.0 script, which has no token. Every script this app injects now
         * answers through [result]; anything still calling this is a stale script and is ignored,
         * because acting on it is what used to fail the following chats.
         */
        @JavascriptInterface
        fun onMessageSent(userName: String, success: Boolean, errorMessage: String) {
            DebugLog.w(TAG, "Ignoring a callback without a token ($userName)")
        }
    }

    private fun isBusinessInbox(url: String): Boolean = url.substringBefore('?').contains(BUSINESS_INBOX_PATH)

    private fun clock(epochMs: Long): String =
        android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(epochMs))

    private fun hasNetwork(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StreakSaver::Run").apply {
            setReferenceCounted(false)
            acquire(RUN_DEADLINE_MS + 60_000L)
        }
    }
}
