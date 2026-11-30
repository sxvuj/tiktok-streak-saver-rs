package com.sxvuj.streaksaver.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sxvuj.streaksaver.data.DebugLog
import com.sxvuj.streaksaver.data.StreakRepo
import com.sxvuj.streaksaver.service.StreakService

/** Runs the streak early, once a day, when the battery is low and the user asked for that. */
class BatteryLowReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BATTERY_LOW) return
        try {
            val app = context.applicationContext
            val due = StreakRepo(app).shouldRunOnBatteryLow()
            DebugLog.i("BatteryLowReceiver", if (due) "Battery low, starting an early run" else "Battery low, no early run needed")
            if (due) StreakService.start(app)
        } catch (e: Exception) {
            DebugLog.e("BatteryLowReceiver", "Could not start the early run", e)
        }
    }
}
