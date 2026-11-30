package com.sxvuj.streaksaver

import android.app.Application
import com.sxvuj.streaksaver.data.DebugLog

/** Starts the app log before anything else runs, so even a crash at startup is recorded. */
class StreakSaverApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DebugLog.init(this)
    }
}
