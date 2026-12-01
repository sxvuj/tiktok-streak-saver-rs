package com.sxvuj.streaksaver.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log
import android.webkit.WebView
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * The app's own log, behind Settings > Diagnostics > Live log.
 *
 * Every line goes to logcat as before, into an in-memory ring buffer the live log screen reads,
 * and into `files/logs/app.log` so a background run that happened while the app was closed can
 * still be sent in a bug report later. Crashes are written to `files/logs/crash.log` before the
 * process dies.
 *
 * Nothing secret is ever logged here: no cookies, no session tokens. Chat names do appear, which is
 * why the report says so at the top.
 */
object DebugLog {
    enum class Level(val letter: Char, val priority: Int) {
        V('V', Log.VERBOSE),
        D('D', Log.DEBUG),
        I('I', Log.INFO),
        W('W', Log.WARN),
        E('E', Log.ERROR),
    }

    /** One log line. [clock] is the local time of day, [text] the full formatted line. */
    class Line(
        val id: Long,
        val timeMs: Long,
        val clock: String,
        val level: Level,
        val tag: String,
        val message: String,
    ) {
        val text: String get() = "$clock ${level.letter}/$tag: $message"
    }

    private const val MAX_LINES = 1500
    private const val MAX_FILE_BYTES = 512L * 1024L
    private const val MAX_CRASH_BYTES = 64L * 1024L
    private const val LOGCAT_LINES = "1500"

    private val buffer = ArrayDeque<Line>(MAX_LINES)
    private val counter = AtomicLong(0)

    /** Bumped on every change, so a screen can poll cheaply and only copy when something is new. */
    @Volatile
    var version: Long = 0
        private set

    @Volatile
    private var dir: File? = null

    private val writer = Executors.newSingleThreadExecutor { task ->
        Thread(task, "DebugLog").apply { isDaemon = true }
    }

    private val clockFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    }

    /** Called once from [com.sxvuj.streaksaver.StreakSaverApp]. Safe to call again. */
    fun init(context: Context) {
        if (dir != null) return
        dir = File(context.filesDir, "logs").apply { mkdirs() }
        installCrashHandler()
        i("App", "Process started (${appVersion(context)}, Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT})")
    }

    fun v(tag: String, message: String) = add(Level.V, tag, message, null)
    fun d(tag: String, message: String) = add(Level.D, tag, message, null)
    fun i(tag: String, message: String) = add(Level.I, tag, message, null)
    fun w(tag: String, message: String, error: Throwable? = null) = add(Level.W, tag, message, error)
    fun e(tag: String, message: String, error: Throwable? = null) = add(Level.E, tag, message, error)

    /** A copy of the lines kept in memory for this process, oldest first. */
    fun snapshot(): List<Line> = synchronized(buffer) { buffer.toList() }

    /** Empties the live log and the log files (crash reports included). */
    fun clear() {
        synchronized(buffer) { buffer.clear() }
        version++
        val d = dir ?: return
        writer.execute {
            File(d, "app.log").delete()
            File(d, "app.log.1").delete()
            File(d, "crash.log").delete()
        }
    }

    private fun add(level: Level, tag: String, message: String, error: Throwable?) {
        val full = if (error != null) "$message\n${Log.getStackTraceString(error)}" else message
        try {
            Log.println(level.priority, tag, full)
        } catch (e: RuntimeException) {
            // Plain JVM (unit tests): there is no logcat.
        }
        val now = System.currentTimeMillis()
        val line = Line(
            id = counter.incrementAndGet(),
            timeMs = now,
            clock = clockFormat.get()!!.format(Date(now)),
            level = level,
            tag = tag,
            message = full,
        )
        synchronized(buffer) {
            if (buffer.size >= MAX_LINES) buffer.removeFirst()
            buffer.addLast(line)
        }
        version++
        persist(line)
    }

    private fun persist(line: Line) {
        val d = dir ?: return
        writer.execute {
            try {
                val file = File(d, "app.log")
                if (file.length() > MAX_FILE_BYTES) {
                    val old = File(d, "app.log.1")
                    old.delete()
                    file.renameTo(old)
                }
                FileWriter(file, true).use {
                    it.write(line.text)
                    it.write("\n")
                }
            } catch (e: Exception) {
                // Logging must never break the app.
            }
        }
    }

    /** Waits (briefly) until every queued line is on disk. */
    private fun flush() {
        try {
            writer.submit {}.get(2, TimeUnit.SECONDS)
        } catch (e: Exception) {
            // Best effort.
        }
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val d = dir
                if (d != null) {
                    val file = File(d, "crash.log")
                    if (file.length() > MAX_CRASH_BYTES) file.delete()
                    FileWriter(file, true).use {
                        it.write("=== Crash at ${clockFormat.get()!!.format(Date())} on thread '${thread.name}'\n")
                        it.write(Log.getStackTraceString(error))
                        it.write("\n")
                    }
                }
                Log.e("Crash", "Uncaught exception on ${thread.name}", error)
            } catch (t: Throwable) {
                // Never hide the original crash.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    // --- Bug report ------------------------------------------------------------------------------

    /**
     * Writes a plain-text bug report to the cache folder and returns it, or null if it could not be
     * written. [appState] is a summary of the app's settings that the caller builds. Blocking: call
     * it off the main thread.
     */
    fun writeReport(context: Context, appState: String): File? = try {
        flush()
        val folder = File(context.cacheDir, "reports").apply { mkdirs() }
        folder.listFiles()?.forEach { it.delete() } // only the newest report is kept
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(folder, "streak-saver-log-$stamp.txt")
        val logs = dir
        file.bufferedWriter().use { out ->
            out.appendLine("Streak Saver RS bug report")
            out.appendLine("Created: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())}")
            out.appendLine("Privacy: this file can contain the names of the chats you message. It never contains your TikTok login, cookies or messages from other people.")
            section(out, "Device")
            out.appendLine(deviceInfo(context))
            section(out, "App state")
            out.appendLine(appState)
            section(out, "Crashes")
            val crashes = logs?.let { File(it, "crash.log") }
            out.appendLine(if (crashes != null && crashes.exists()) crashes.readText() else "(none recorded)")
            section(out, "App log (oldest first, includes earlier sessions and background runs)")
            var anyLog = false
            for (name in listOf("app.log.1", "app.log")) {
                val f = logs?.let { File(it, name) } ?: continue
                if (f.exists()) {
                    anyLog = true
                    f.bufferedReader().use { reader -> reader.copyTo(out) }
                }
            }
            if (!anyLog) out.appendLine("(empty)")
            section(out, "Android logcat for this process")
            out.appendLine(logcat())
        }
        i("DebugLog", "Bug report written (${file.length() / 1024} KB)")
        file
    } catch (e: Exception) {
        e("DebugLog", "Could not write the bug report", e)
        null
    }

    private fun section(out: Appendable, title: String) {
        out.appendLine()
        out.appendLine("===== $title =====")
    }

    fun appVersion(context: Context): String = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "v${info.versionName} (${PackageInfoCompat.getLongVersionCode(info)})"
    } catch (e: Exception) {
        "unknown version"
    }

    /** Device and build facts that matter for a bug report. */
    fun deviceInfo(context: Context): String {
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val webView = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                WebView.getCurrentWebViewPackage()?.let { "${it.packageName} ${it.versionName}" }
            } catch (e: Exception) {
                null
            }
        } else {
            null
        }
        val metrics = context.resources.displayMetrics
        return buildString {
            appendLine("App: ${appVersion(context)}${if (debuggable) " debug build" else ""}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), build ${Build.DISPLAY}")
            appendLine("Fingerprint: ${Build.FINGERPRINT}")
            appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("WebView: ${webView ?: "unknown"}")
            appendLine("Screen: ${metrics.widthPixels}x${metrics.heightPixels} px, density ${metrics.density}, font scale ${context.resources.configuration.fontScale}")
            appendLine("Locale: ${Locale.getDefault()}, time zone ${TimeZone.getDefault().id}")
            append("Memory: ${Runtime.getRuntime().maxMemory() / (1024 * 1024)} MB heap limit")
        }
    }

    /** This process's own logcat. Apps may always read their own log lines. */
    private fun logcat(): String = try {
        val process = ProcessBuilder(
            "logcat", "-d", "-v", "threadtime", "-t", LOGCAT_LINES, "--pid=${android.os.Process.myPid()}",
        ).redirectErrorStream(true).start()
        // "-d" dumps and exits, so reading to the end also waits for the process.
        val text = process.inputStream.bufferedReader().use { it.readText() }
        process.destroy()
        text.ifBlank { "(empty)" }
    } catch (e: Exception) {
        "(logcat unavailable: ${e.message})"
    }
}
