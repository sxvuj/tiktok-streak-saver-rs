package com.sxvuj.streaksaver.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.sxvuj.streaksaver.data.DebugLog
import com.sxvuj.streaksaver.data.StreakRepo
import com.sxvuj.streaksaver.receiver.AlarmReceiver
import com.sxvuj.streaksaver.ui.MainActivity

/**
 * Arms and cancels the one system alarm that starts the next streak run, and remembers when it is
 * due so the UI can show a real "next run" and the app can re-arm after a reboot or an update.
 */
object Scheduler {
    private const val RESTART_DELAY_MS = 90_000L
    private const val FIRST_RUN_DELAY_MS = 60_000L
    private const val DEFAULT_DELAY_MS = 23L * 60L * 60L * 1000L
    private const val HOUR_MS = 60L * 60L * 1000L

    /** A slot closer than this is treated as already gone, like the fixed-time rule in the core. */
    private const val MIN_LEAD_MS = 60_000L

    /** An hourly retry that would land this close to the normal slot is dropped; the slot runs instead. */
    private const val RETRY_MERGE_MS = 10L * 60L * 1000L

    private const val PREFS = "schedule"
    private const val KEY_SLOT = "slot_ms"

    /**
     * The normal run slot, kept apart from the alarm itself. An hourly retry moves the alarm but
     * not the slot, and the next interval run is counted from the slot instead of from whenever a
     * run happened to finish, so the schedule no longer slides later every day.
     */
    private fun slotMs(context: Context): Long =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_SLOT, 0L)

    private fun setSlotMs(context: Context, value: Long) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong(KEY_SLOT, value).apply()
    }

    /**
     * Next interval slot after [now]: [slot] plus as many whole intervals as needed. Without a
     * previous slot it is one interval from now.
     */
    internal fun nextIntervalSlot(slot: Long, intervalMs: Long, now: Long): Long {
        if (intervalMs <= 0L) return now + DEFAULT_DELAY_MS
        if (slot <= 0L) return now + intervalMs
        if (slot > now + MIN_LEAD_MS) return slot
        val missed = (now + MIN_LEAD_MS - slot) / intervalMs + 1
        return slot + missed * intervalMs
    }

    /**
     * When the next normal (non-retry) run is due, in epoch milliseconds, without arming anything.
     * A run needs this to decide which chats it may skip: a chat is only safe to skip when the
     * message it already has lasts until this time.
     */
    fun nextRegularRunMs(context: Context): Long = nextNormalSlot(context, System.currentTimeMillis())

    /** When the next normal (non-retry) run is due, without arming anything. */
    private fun nextNormalSlot(context: Context, now: Long): Long {
        val repo = StreakRepo(context)
        val settings = repo.settings()
        // The core's own time, not our `now` plus its delay: our clock reading is a few milliseconds
        // older than the core's, so adding them landed just before the minute and 03:30 read 3:29.
        if (settings.useFixedTime) return repo.normalRunAtMs() ?: (now + DEFAULT_DELAY_MS)
        val intervalMs = settings.intervalHours.coerceIn(1, 23) * HOUR_MS
        return nextIntervalSlot(slotMs(context), intervalMs, now)
    }

    private fun alarmIntent(context: Context, flags: Int): PendingIntent? {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_STREAK_ALARM
        }
        return PendingIntent.getBroadcast(context, 0, intent, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    /** True when the armed alarm is an hourly retry that comes before the normal slot. */
    fun isRetryArmed(context: Context, nextRunMs: Long): Boolean =
        nextRunMs > 0L && nextRunMs < slotMs(context) - 1_000L

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return am.canScheduleExactAlarms()
    }

    /** Arms the alarm for [triggerAtMs] and stores that time as the next run. */
    fun armAt(context: Context, triggerAtMs: Long) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = alarmIntent(app, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        var kind = "inexact"
        try {
            if (canScheduleExact(app)) {
                // An alarm clock is the alarm that phone makers' battery savers delay least
                // (upstream v2.3.0). Android shows it as an upcoming alarm.
                val show = PendingIntent.getActivity(
                    app,
                    1,
                    Intent(app, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                try {
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMs, show), pi)
                    kind = "alarm clock"
                } catch (e: RuntimeException) {
                    DebugLog.w("Scheduler", "Alarm clock refused (${e.message}), using an exact alarm")
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
                    kind = "exact"
                }
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        } catch (e: SecurityException) {
            // Exact alarm access was revoked between the check and the call.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            kind = "inexact"
        }
        StreakRepo(app).setNextRun(triggerAtMs)
        DebugLog.i("Scheduler", "Next run armed for ${java.util.Date(triggerAtMs)} ($kind alarm)")
    }

    /** Cancels the alarm and forgets the stored next run. */
    fun cancel(context: Context) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmIntent(app, PendingIntent.FLAG_UPDATE_CURRENT)?.let { pi ->
            am.cancel(pi)
            pi.cancel()
        }
        StreakRepo(app).setNextRun(0L)
        setSlotMs(app, 0L)
        DebugLog.i("Scheduler", "Schedule cancelled")
    }

    /**
     * Arms the next normal run (interval or fixed local time). Interval runs keep their rhythm:
     * the next slot is the previous slot plus the interval, not "now" plus the interval.
     * Returns the trigger time.
     */
    fun armFromSettings(context: Context): Long {
        val at = nextNormalSlot(context, System.currentTimeMillis())
        setSlotMs(context, at)
        armAt(context, at)
        return at
    }

    /**
     * The schedule settings changed: start the rhythm again from now (or from the new fixed time)
     * instead of from the old slot.
     */
    fun rearmAfterSettingsChange(context: Context): Long {
        setSlotMs(context, 0L)
        return armFromSettings(context)
    }

    /**
     * Arms an hourly retry in [delayMs] without giving up the normal slot. When the retry would
     * come at about the same time as the normal run, or after it, only the normal run is armed
     * (it retries every chat that still needs a message anyway). Returns the trigger time.
     */
    fun armRetry(context: Context, delayMs: Long): Long {
        val now = System.currentTimeMillis()
        val slot = nextNormalSlot(context, now)
        setSlotMs(context, slot)
        val retryAt = now + delayMs
        val at = if (retryAt < slot - RETRY_MERGE_MS) retryAt else slot
        armAt(context, at)
        return at
    }

    /**
     * First run after automation is switched on. A fixed daily time waits for its slot; an interval
     * schedule starts in a minute, because the streak should not wait a whole interval for its first
     * message (chats that were messaged recently are skipped by the run itself).
     */
    fun armFirstRun(context: Context): Long {
        setSlotMs(context, 0L)
        if (StreakRepo(context).settings().useFixedTime) return armFromSettings(context)
        val at = System.currentTimeMillis() + FIRST_RUN_DELAY_MS
        setSlotMs(context, at)
        armAt(context, at)
        return at
    }

    /**
     * Brings the alarm back after a reboot, an app update or opening the app: keeps the stored time
     * when it is still ahead, runs soon when it was missed and starts fresh when there is none.
     * [recompute] is for a time-zone change, which only moves a fixed local time.
     */
    fun restore(context: Context, recompute: Boolean = false) {
        val repo = StreakRepo(context)
        val settings = repo.settings()
        if (!settings.scheduled) return
        val stored = repo.nextRunMs()
        val now = System.currentTimeMillis()
        when {
            stored <= 0L -> armFirstRun(context)
            recompute && settings.useFixedTime -> rearmAfterSettingsChange(context)
            stored > now -> armAt(context, stored)
            else -> {
                // The slot was missed (phone off, app force-stopped). The catch-up run becomes the
                // new slot, so the next regular run is a full interval after it.
                val at = now + RESTART_DELAY_MS
                setSlotMs(context, at)
                armAt(context, at)
            }
        }
    }
}
