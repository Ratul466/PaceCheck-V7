package com.me.focus

import android.app.Application
import android.content.Context
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

/** remembers the reason for a crash so the app can show it next time it opens */
class FocusApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Alerts.createChannels(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                getSharedPreferences("focus", Context.MODE_PRIVATE)
                    .edit()
                    .putString("crash_last", "PaceCheck crash · ${Date()}\nthread: ${thread.name}\n$sw")
                    .commit()
            } catch (t: Throwable) {
                // ignore, we are already crashing
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
