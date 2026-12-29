package com.callsync.app

import android.app.Application
import android.os.Build
import com.callsync.app.data.Settings
import com.callsync.app.diag.AppLog

/** Starts the log, for the app's screens and its background work alike, and records crashes in it. */
class CallSyncApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.start(this)
        val role = Settings(this).role?.name?.lowercase() ?: "no role chosen"
        AppLog.i(AppLog.APP, "Call Sync ${BuildConfig.VERSION_NAME} started on Android ${Build.VERSION.RELEASE} ($role)")
        val default = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            AppLog.crash(e)
            default?.uncaughtException(thread, e)
        }
    }
}
