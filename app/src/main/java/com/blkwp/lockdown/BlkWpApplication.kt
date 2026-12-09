package com.blkwp.lockdown

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.blkwp.lockdown.data.InstalledAppRepository
import com.blkwp.lockdown.data.LockdownPreferences
import com.blkwp.lockdown.engine.LockdownOrchestrator
import com.blkwp.lockdown.privilege.PrivilegedShutdownEngine
import java.io.PrintWriter
import java.io.StringWriter

class BlkWpApplication : Application() {

    lateinit var preferences: LockdownPreferences
        private set

    lateinit var appRepository: InstalledAppRepository
        private set

    lateinit var privilegedEngine: PrivilegedShutdownEngine
        private set

    lateinit var orchestrator: LockdownOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()
        installCrashLogger()
        preferences = LockdownPreferences(this)
        appRepository = InstalledAppRepository(this)
        privilegedEngine = PrivilegedShutdownEngine(this)
        orchestrator = LockdownOrchestrator(this, preferences, privilegedEngine)
        createNotificationChannel()
    }

    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val trace = sw.toString().take(4000)
                getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_CRASH, trace)
                    .commit()
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun getLastCrashReport(): String? {
        return getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CRASH, null)
    }

    fun clearLastCrashReport() {
        getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_CRASH)
            .apply()
    }

    private fun createNotificationChannel() {
        runCatching {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                LOCKDOWN_CHANNEL_ID,
                "Lockdown Firewall",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent status while locked-down apps are blocked from network access"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val LOCKDOWN_CHANNEL_ID = "lockdown_status"
        private const val CRASH_PREFS = "blkwp_crash_prefs"
        private const val KEY_LAST_CRASH = "last_crash_trace"
    }
}
