package com.sxvuj.streaksaver.data

import java.util.Calendar

/**
 * What the Today screen and the run notification say about chats that have had no message today.
 *
 * "No message today" and "due now" are different things: after midnight and before the daily run,
 * yesterday's message still counts until that run. The numbers come from the core rule that decides
 * what a run sends (see [Dashboard.waiting]), so the screen and the notification cannot disagree.
 *
 * [clock] formats a time of day and [date] a day, both from epoch milliseconds.
 */
class RunWording(
    private val dash: Dashboard,
    private val scheduled: Boolean,
    private val nowMs: Long,
    private val clock: (Long) -> String,
    private val date: (Long) -> String,
) {
    /** The run that waiting chats go out in, while it is still ahead. */
    private val nextSend: Long? = dash.waitingRunMs?.takeIf { it > nowMs && dash.waitingRunCount > 0 }

    /** The line under the gauge on Today. */
    fun headline(loggedIn: Boolean): String {
        val remaining = dash.remainingToday
        val count = dash.waitingRunCount
        val at = nextSend
        return when {
            dash.enabledTargets == 0 -> "No chats turned on"
            remaining == 0 -> "Everyone is covered today"
            // Logged out, or at least one of them can go out right now.
            !loggedIn || at == null || remaining > dash.waiting -> "$remaining still to message"
            scheduled -> "$count ${goes(count)} out at ${moment(at)}"
            else -> "$count can be sent after ${moment(at)}"
        }
    }

    /** A second line under [headline] that says why, or null when the headline says enough. */
    fun detail(loggedIn: Boolean): String? {
        val at = nextSend ?: return null
        if (!loggedIn || dash.remainingToday == 0) return null
        val count = dash.waitingRunCount
        val ready = dash.remainingToday - dash.waiting
        val lines = mutableListOf<String>()
        if (ready > 0) {
            val later = if (scheduled) "${goes(count)} out at" else "can be sent after"
            lines += "$ready can be sent now, $count $later ${moment(at)}."
        } else if (dash.dueNow == 0) {
            lines += "The last message still counts until then, so Run now has nothing to send yet."
        }
        if (dash.waiting > count) lines += "The other ${dash.waiting - count} follow later."
        if (!scheduled) lines += "Automation is off, so nothing is sent by itself."
        return lines.joinToString(" ").ifEmpty { null }
    }

    /** The notification after a run that found nothing to send. */
    fun nothingToSend(): String {
        if (dash.enabledTargets == 0) return "Nothing to send, no chats are turned on."
        val at = nextSend ?: return "Nothing to send, everyone is up to date."
        val count = dash.waitingRunCount
        if (!scheduled) {
            return "Nothing to send now. $count can be sent after ${moment(at)}. Automation is off, so nothing is sent by itself."
        }
        val who = when (count) {
            1 -> "1 chat is"
            dash.enabledTargets -> "All $count are"
            else -> "$count are"
        }
        val run = when {
            isSameDay(at, nowMs) -> "the ${clock(at)} run"
            isSameDay(at, tomorrow()) -> "tomorrow's ${clock(at)} run"
            else -> "the run at ${moment(at)}"
        }
        return "Nothing to send now. $who due at $run."
    }

    private fun goes(count: Int): String = if (count == 1) "goes" else "go"

    /** "3:30 AM", "3:30 AM tomorrow", or with the day for anything else. */
    private fun moment(ms: Long): String = when {
        isSameDay(ms, nowMs) -> clock(ms)
        isSameDay(ms, tomorrow()) -> "${clock(ms)} tomorrow"
        else -> "${clock(ms)} on ${date(ms)}"
    }

    private fun tomorrow(): Long = Calendar.getInstance().apply {
        timeInMillis = nowMs
        add(Calendar.DAY_OF_YEAR, 1)
    }.timeInMillis

    private fun isSameDay(a: Long, b: Long): Boolean {
        val first = Calendar.getInstance().apply { timeInMillis = a }
        val second = Calendar.getInstance().apply { timeInMillis = b }
        return first.get(Calendar.YEAR) == second.get(Calendar.YEAR) &&
            first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR)
    }
}
