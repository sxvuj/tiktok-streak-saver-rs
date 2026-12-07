package com.sxvuj.streaksaver.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sxvuj.streaksaver.data.Chat
import com.sxvuj.streaksaver.data.Dashboard
import com.sxvuj.streaksaver.data.DebugLog
import com.sxvuj.streaksaver.data.DemoMode
import com.sxvuj.streaksaver.data.HistoryStats
import com.sxvuj.streaksaver.data.ImportResult
import com.sxvuj.streaksaver.data.RandomMessages
import com.sxvuj.streaksaver.data.RunEntry
import com.sxvuj.streaksaver.data.SavedMessages
import com.sxvuj.streaksaver.data.Session
import com.sxvuj.streaksaver.data.Settings
import com.sxvuj.streaksaver.data.StreakRepo
import com.sxvuj.streaksaver.data.UpdateChecker
import com.sxvuj.streaksaver.data.UpdateInfo
import com.sxvuj.streaksaver.rust.RustCore
import com.sxvuj.streaksaver.service.RunStatus
import com.sxvuj.streaksaver.service.Scheduler
import com.sxvuj.streaksaver.service.StreakService
import com.sxvuj.streaksaver.ui.theme.Accent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Everything the screens show, loaded from the Rust core in one go. */
data class UiData(
    val loaded: Boolean = false,
    val settings: Settings = Settings(),
    val randomMessages: RandomMessages = RandomMessages(),
    val chats: List<Chat> = emptyList(),
    val dashboard: Dashboard = Dashboard(),
    val history: List<RunEntry> = emptyList(),
    val stats: HistoryStats = HistoryStats(),
    val session: Session = Session(),
    val update: UpdateInfo? = null,
    val updateChecking: Boolean = false,
    val ignoringBatteryOptimizations: Boolean = true,
    val exactAlarmsAllowed: Boolean = true,
    val notificationsAllowed: Boolean = true,
)

/** Holds the screen state and turns user actions into calls on the Rust core. */
class AppModel(application: Application) : AndroidViewModel(application) {
    private val app: Application = application
    private val repo = StreakRepo(app)
    private var refreshJob: Job? = null

    /**
     * Writes go through one lock so quick taps (a switch flipped twice, the interval stepper) are
     * stored in order instead of racing each other on the IO pool.
     */
    private val writeLock = Mutex()

    /**
     * Writes that already changed [ui] optimistically but are not on disk yet. A refresh that
     * finishes in between would show the old value for a moment, so it is dropped; the refresh after
     * the last write brings the screen in line with what is stored.
     */
    private var pendingWrites = 0

    var ui by mutableStateOf(UiData())
        private set

    val run = RunStatus.state

    // Appearance is a phone-only UI choice, so it lives in SharedPreferences, not in the Rust core.
    private val uiPrefs = app.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)

    /** Wallpaper-based Material You colors (Android 12+). Off keeps the built-in blue palette. */
    var dynamicColor by mutableStateOf(uiPrefs.getBoolean(KEY_DYNAMIC_COLOR, false))
        private set

    fun updateDynamicColor(on: Boolean) {
        dynamicColor = on
        uiPrefs.edit().putBoolean(KEY_DYNAMIC_COLOR, on).apply()
        DebugLog.i(TAG, "Dynamic color ${if (on) "on" else "off"}")
    }

    /** The basic color picked on the Colors screen. Used when wallpaper colors are off. */
    var accent by mutableStateOf(Accent.fromKey(uiPrefs.getString(KEY_ACCENT, null)))
        private set

    fun updateAccent(value: Accent) {
        accent = value
        uiPrefs.edit().putString(KEY_ACCENT, value.key).apply()
        DebugLog.i(TAG, "Accent color ${value.label}")
    }

    private val messageFlow = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** One-off messages for a snackbar. */
    val messages: SharedFlow<String> = messageFlow.asSharedFlow()

    val versionName: String = try {
        app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "1.0.0"
    } catch (e: Exception) {
        "1.0.0"
    }

    init {
        viewModelScope.launch {
            var wasRunning = false
            var lastIndex = -1
            RunStatus.state.collect { state ->
                if ((wasRunning && !state.running) || (state.running && state.index != lastIndex)) refresh()
                wasRunning = state.running
                lastIndex = state.index
            }
        }
        refresh()
        checkUpdate(silent = true)
    }

    private fun say(text: String) {
        messageFlow.tryEmit(text)
    }

    /** Shows a snackbar from outside the model (the log sharing helpers). */
    fun showMessage(text: String) = say(text)

    /** Runs a storage write under [writeLock] on the IO pool. */
    private suspend fun <T> io(block: () -> T): T = writeLock.withLock { withContext(Dispatchers.IO) { block() } }

    /**
     * Applies [optimistic] to the screen at once, stores the change with [write] and refreshes. The
     * screen answers the tap immediately instead of waiting for the disk round trip.
     */
    private fun writeOptimistic(optimistic: (UiData) -> UiData, write: () -> Unit) {
        ui = optimistic(ui)
        pendingWrites++
        viewModelScope.launch {
            try {
                io(write)
            } catch (e: Exception) {
                DebugLog.e(TAG, "Could not save a change", e)
                say("Could not save the change")
            } finally {
                pendingWrites--
            }
            refresh()
        }
    }

    // --- Loading ---------------------------------------------------------------------------------

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val cookieOk = hasSessionCookie()
            val data = withContext(Dispatchers.IO) { load(cookieOk) }
            if (pendingWrites > 0) return@launch
            ui = data.copy(update = ui.update, updateChecking = ui.updateChecking)
        }
    }

    private fun hasSessionCookie(): Boolean = if (DemoMode.on(app)) true else try {
        RustCore.hasValidSessionCookie(CookieManager.getInstance().getCookie("https://www.tiktok.com").orEmpty())
    } catch (e: Exception) {
        true // no WebView on this device: do not claim the user was logged out
    }

    private fun load(cookieOk: Boolean): UiData {
        var session = repo.session()
        if (session.valid && !cookieOk) {
            repo.updateSession(valid = false)
            session = repo.session()
        }

        var settings = repo.settings()
        if (settings.scheduled && session.valid && !RunStatus.state.value.running) {
            val next = settings.nextRunMs ?: 0L
            if (next <= 0L || next < System.currentTimeMillis() - OVERDUE_MS) {
                // The alarm was lost (force stop, never armed, old version): arm it again.
                Scheduler.restore(app)
                settings = repo.settings()
            }
        }

        val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        return UiData(
            loaded = true,
            settings = settings,
            randomMessages = repo.randomMessages(),
            chats = repo.friends(),
            dashboard = repo.dashboard(Scheduler.nextRegularRunMs(app)),
            history = repo.history(),
            stats = repo.historyStats(),
            session = session,
            ignoringBatteryOptimizations = power.isIgnoringBatteryOptimizations(app.packageName),
            exactAlarmsAllowed = Scheduler.canScheduleExact(app),
            notificationsAllowed = NotificationManagerCompat.from(app).areNotificationsEnabled(),
        )
    }

    // --- Running ---------------------------------------------------------------------------------

    fun runNow(ids: List<String> = emptyList()) {
        if (RunStatus.state.value.running) return
        DebugLog.i(TAG, "Run now tapped${if (ids.isNotEmpty()) " (retry ${ids.size} failed chats)" else ""}")
        if (!ui.session.valid) {
            say("Log in to TikTok first (Settings tab).")
            return
        }
        if (ui.chats.none { it.enabled }) {
            say("Turn on at least one friend or group first.")
            return
        }
        try {
            StreakService.start(app, ids, manual = true)
        } catch (e: Exception) {
            DebugLog.e(TAG, "Could not start the run", e)
            say("Android would not start the run: ${e.message ?: "unknown reason"}")
        }
    }

    fun stopRun() {
        DebugLog.i(TAG, "Stop tapped")
        StreakService.requestStop(app)
    }

    // --- Friends and groups ----------------------------------------------------------------------

    private fun idleOrSay(): Boolean {
        if (RunStatus.state.value.running) {
            say("A run is in progress. Try again when it finishes.")
            return false
        }
        return true
    }

    fun addChat(name: String, displayName: String, isGroup: Boolean) {
        if (!idleOrSay()) return
        viewModelScope.launch {
            val reply = io { repo.addChat(name.trim(), displayName.trim(), isGroup) }
            say(if (reply.ok) "Added ${name.trim()}" else reply.error)
            refresh()
        }
    }

    fun editChat(id: String, name: String, displayName: String) {
        if (!idleOrSay()) return
        viewModelScope.launch {
            val reply = io { repo.editChat(id, name.trim(), displayName.trim()) }
            if (!reply.ok) say(reply.error)
            refresh()
        }
    }

    fun deleteChat(id: String) {
        if (!idleOrSay()) return
        viewModelScope.launch {
            val reply = io { repo.deleteChat(id) }
            say(if (reply.ok) "Removed" else reply.error)
            refresh()
        }
    }

    fun setChatEnabled(id: String, enabled: Boolean) {
        if (!idleOrSay()) return
        writeOptimistic(
            optimistic = { data -> data.copy(chats = data.chats.map { if (it.id == id) it.copy(enabled = enabled) else it }) },
        ) {
            val reply = repo.setChatEnabled(id, enabled)
            if (!reply.ok) say(reply.error)
        }
    }

    fun setAllEnabled(isGroup: Boolean, enabled: Boolean) {
        if (!idleOrSay()) return
        viewModelScope.launch {
            val changed = io { repo.setAllEnabled(isGroup, enabled) }
            val noun = if (isGroup) "groups" else "friends"
            say(if (changed == 0) "All $noun were already ${if (enabled) "on" else "off"}" else "${if (enabled) "Turned on" else "Turned off"} $changed $noun")
            refresh()
        }
    }

    fun clearChats() {
        if (!idleOrSay()) return
        viewModelScope.launch {
            val ok = io { repo.clearChats() }
            say(if (ok) "Removed all friends and groups" else "Could not clear the list")
            refresh()
        }
    }

    fun importFrom(uri: Uri) {
        if (!idleOrSay()) return
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                } catch (e: Exception) {
                    null
                }
            }
            if (text == null) {
                say("Could not read that file")
                return@launch
            }
            val reply = io { repo.importChats(text) }
            DebugLog.i(TAG, "Import finished: ok=${reply.ok}${if (reply.ok) "" else ", ${reply.error}"}")
            val report = reply.obj?.let { ImportResult.from(it) }
            say(
                when {
                    !reply.ok || report == null -> "Import failed: ${reply.error}"
                    report.added == 0 && report.duplicates == 0 -> "Nothing to import. Is this a friends list exported from Streak Saver?"
                    else -> "Imported ${report.added}" +
                        (if (report.duplicates > 0) " · ${report.duplicates} already in your list" else "") +
                        (if (report.invalid > 0) " · ${report.invalid} unreadable" else "")
                }
            )
            refresh()
        }
    }

    fun exportChatsTo(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { writeText(uri, repo.exportChats()) }
            say(if (ok) "Exported ${ui.chats.size} chats" else "Could not write the file")
        }
    }

    // --- History ---------------------------------------------------------------------------------

    fun clearHistory() {
        viewModelScope.launch {
            val ok = io { repo.clearHistory() }
            say(if (ok) "History cleared" else "Could not clear history")
            refresh()
        }
    }

    fun exportHistoryTo(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { writeText(uri, repo.exportHistory()) }
            say(if (ok) "Log exported" else "Could not write the file")
        }
    }

    private fun writeText(uri: Uri, text: String?): Boolean {
        if (text == null) return false
        return try {
            val stream = app.contentResolver.openOutputStream(uri, "wt") ?: return false
            stream.bufferedWriter().use { it.write(text) }
            true
        } catch (e: Exception) {
            false
        }
    }

    // --- Settings --------------------------------------------------------------------------------

    private fun change(
        rearm: Boolean = false,
        optimistic: (Settings) -> Settings = { it },
        edit: (JSONObject) -> Unit,
    ) {
        val sessionValid = ui.session.valid
        writeOptimistic(optimistic = { it.copy(settings = optimistic(it.settings)) }) {
            repo.updateSettings(edit)
            if (rearm && repo.settings().scheduled && sessionValid) Scheduler.rearmAfterSettingsChange(app)
        }
    }

    fun saveMessage(text: String) = change { it.put("message_text", text) }

    /**
     * Stores the edited random-message pool. [onDone] gets the list the core actually kept (trimmed,
     * de-duplicated, capped) so the editor can show exactly what is saved.
     */
    fun saveRandomMessages(messages: List<String>, onDone: (List<String>) -> Unit = {}) {
        viewModelScope.launch {
            val reply = io { repo.saveRandomMessages(messages) }
            val saved = reply.obj?.let { SavedMessages.from(it) }
            if (!reply.ok || saved == null) {
                say("Could not save the messages: ${reply.error.ifBlank { "unknown error" }}")
                return@launch
            }
            say(
                when {
                    saved.messages.isEmpty() -> "Saved. The list is empty, so your single message is used."
                    saved.dropped > 0 -> "Saved ${saved.messages.size} messages. Left out ${saved.dropped} (empty, too long or repeated)."
                    else -> "Saved ${saved.messages.size} messages"
                },
            )
            onDone(saved.messages)
            refresh()
        }
    }

    /** Puts the built-in phrases back. [onDone] gets them. */
    fun resetRandomMessages(onDone: (List<String>) -> Unit = {}) {
        viewModelScope.launch {
            val restored = io {
                if (repo.resetRandomMessages()) repo.randomMessages() else null
            }
            if (restored == null) {
                say("Could not restore the built-in messages")
                return@launch
            }
            say("Back to the ${restored.messages.size} built-in messages")
            onDone(restored.messages)
            refresh()
        }
    }

    fun setRandomize(on: Boolean) = change(optimistic = { it.copy(randomize = on) }) {
        it.put("randomize_normal_messages", on)
    }

    fun setSkipUnreachable(on: Boolean) = change(optimistic = { it.copy(skipUnreachable = on) }) {
        it.put("skip_unreachable_users", on)
    }

    fun setPriority(value: String) {
        val normalized = RustCore.normalizeChatPriority(value)
        change(optimistic = { it.copy(chatPriority = normalized) }) { it.put("chat_priority", normalized) }
    }

    fun setBatteryLow(on: Boolean) = change(optimistic = { it.copy(sendOnBatteryLow = on) }) {
        it.put("send_on_battery_low", on)
    }

    fun setUseFixedTime(on: Boolean) = change(rearm = true, optimistic = { it.copy(useFixedTime = on) }) {
        it.put("use_fixed_time", on)
    }

    fun setFixedTime(hour: Int, minute: Int) {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        DebugLog.i(TAG, "Fixed time set to ${formatClock(h, m)}")
        change(rearm = true, optimistic = { it.copy(fixedHour = h, fixedMinute = m) }) {
            it.put("fixed_time_hour", h)
            it.put("fixed_time_minute", m)
        }
    }

    fun setInterval(hours: Int) {
        val clamped = hours.coerceIn(1, 23)
        change(rearm = true, optimistic = { it.copy(intervalHours = clamped) }) { it.put("interval_hours", clamped) }
    }

    fun setScheduled(on: Boolean) {
        DebugLog.i(TAG, "Background automation ${if (on) "on" else "off"}")
        val sessionValid = ui.session.valid
        writeOptimistic(optimistic = { it.copy(settings = it.settings.copy(scheduled = on)) }) {
            repo.updateSettings { it.put("is_scheduled", on) }
            if (!on) {
                Scheduler.cancel(app)
            } else if (sessionValid) {
                Scheduler.armFirstRun(app)
            }
        }
        if (on && !sessionValid) say("Automation is on. It starts as soon as you log in to TikTok.")
    }

    // --- Session ---------------------------------------------------------------------------------

    fun onLoginResult(loggedIn: Boolean) {
        DebugLog.i(TAG, if (loggedIn) "TikTok login finished" else "TikTok login cancelled")
        if (!loggedIn) return
        viewModelScope.launch {
            io {
                repo.updateSession(valid = true)
                Scheduler.restore(app)
            }
            say("Logged in to TikTok")
            refresh()
        }
    }

    /** Checks for the TikTok session cookie in this app's WebView. It cannot prove the server still accepts it. */
    fun verifySession() {
        viewModelScope.launch {
            val cookieOk = hasSessionCookie()
            DebugLog.i(TAG, "Verify: session cookie ${if (cookieOk) "found" else "missing"}")
            io { repo.updateSession(cookieOk) }
            say(if (cookieOk) "TikTok session cookie found" else "Not logged in to TikTok")
            refresh()
        }
    }

    fun setDisplayName(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val valid = ui.session.valid
            io { repo.updateSession(valid, clean) }
            refresh()
        }
    }

    fun logout() {
        DebugLog.i(TAG, "Logging out of TikTok")
        viewModelScope.launch {
            try {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            } catch (e: Exception) {
                // No WebView to clear.
            }
            io {
                repo.updateSession(valid = false)
                Scheduler.cancel(app)
            }
            say("Logged out. Automation resumes after you log in again.")
            refresh()
        }
    }

    // --- Updates ---------------------------------------------------------------------------------

    fun checkUpdate(silent: Boolean = false) {
        // A second tap while a check is running would only fire another request and another snackbar.
        if (ui.updateChecking) return
        viewModelScope.launch {
            ui = ui.copy(updateChecking = true)
            val result = withContext(Dispatchers.IO) { UpdateChecker.check(versionName) }
            ui = ui.copy(updateChecking = false)
            result.onSuccess { info ->
                DebugLog.i(TAG, "Update check: latest ${info.latestVersion}, ${if (info.available) "update available" else "up to date"}")
                ui = ui.copy(update = info)
                if (!silent) say(if (info.available) "Version ${info.latestVersion} is available" else "You have the latest version")
            }
            result.onFailure {
                DebugLog.w(TAG, "Update check failed: ${it.message}")
                if (!silent) say("Could not check for updates: ${it.message ?: "no connection"}")
            }
        }
    }

    // --- Diagnostics -----------------------------------------------------------------------------

    /** A summary of settings and status for a bug report. Contains no login data. */
    fun diagnostics(): String {
        val s = ui.settings
        val run = RunStatus.state.value
        return buildString {
            appendLine("Session: ${if (ui.session.valid) "logged in" else "logged out"}")
            appendLine("Chats: ${ui.chats.count { !it.isGroup }} friends, ${ui.chats.count { it.isGroup }} groups, ${ui.chats.count { it.enabled }} turned on")
            appendLine("Automation: ${if (s.scheduled) "on" else "off"}, " + if (s.useFixedTime) "daily at ${formatClock(s.fixedHour, s.fixedMinute)}" else "every ${s.intervalHours} h")
            appendLine("Next run: ${s.nextRunMs?.takeIf { it > 0 }?.let { java.util.Date(it).toString() } ?: "none"}")
            appendLine("Last run failed: ${s.lastRunFailed}${s.failureReason?.let { " ($it)" } ?: ""}")
            appendLine("Messages: ${if (s.randomize) "random, ${ui.randomMessages.messages.size} in list" else "single"}, chat order ${s.chatPriority}, skip missing ${s.skipUnreachable}")
            appendLine("Battery low run: ${s.sendOnBatteryLow}")
            appendLine("Battery optimization ignored: ${ui.ignoringBatteryOptimizations}, exact alarms: ${ui.exactAlarmsAllowed}, notifications: ${ui.notificationsAllowed}")
            appendLine("History: ${ui.stats.totalRuns} runs, ${ui.stats.sent} sent, ${ui.stats.failed} failed")
            appendLine("Run now: ${if (run.running) "running ${run.index}/${run.total}" else "idle"}")
            append("Dynamic color: $dynamicColor, accent: ${accent.label}")
        }
    }

    private companion object {
        const val TAG = "UI"
        const val KEY_ACCENT = "accent"
        const val OVERDUE_MS = 5L * 60L * 1000L
        const val UI_PREFS = "ui_prefs"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
    }
}
