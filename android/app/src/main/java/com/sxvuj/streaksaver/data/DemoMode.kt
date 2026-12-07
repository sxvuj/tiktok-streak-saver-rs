package com.sxvuj.streaksaver.data

import android.content.Context
import android.content.pm.ApplicationInfo
import java.io.File

/**
 * Screenshot mode for the README, used by scripts/screenshots/take-screenshots.sh on an emulator.
 *
 * It only exists in debug builds: the marker file can only be created with `adb shell run-as`,
 * which Android allows for debuggable apps alone, and the check below also requires the debuggable
 * flag. Release APKs never have that flag, so this can never switch on for a real user.
 *
 * While on, the app treats the TikTok session as logged in (the emulator has no TikTok cookie), so
 * the screens show what a signed-in user sees, and a run gets as far as deciding what is due.
 */
object DemoMode {
    private const val MARKER = "demo_mode"

    fun on(context: Context): Boolean {
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return debuggable && File(context.filesDir, MARKER).exists()
    }
}
