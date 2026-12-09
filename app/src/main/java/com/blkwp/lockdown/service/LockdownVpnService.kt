package com.blkwp.lockdown.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.blkwp.lockdown.BlkWpApplication
import com.blkwp.lockdown.R
import com.blkwp.lockdown.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class LockdownVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var drainThread: Thread? = null
    private val draining = AtomicBoolean(false)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            stopVpn()
            return START_NOT_STICKY
        }

        val app = application as BlkWpApplication
        val config = app.preferences.current
        if (!config.isLockedDown || config.selectedPackages.isEmpty()) {
            stopVpn()
            return START_NOT_STICKY
        }

        startForegroundNotification(config.selectedPackages.size)
        val started = establishBlackholeTunnel(config.selectedPackages)
        if (!started) {
            stopVpn()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    private fun startForegroundNotification(packageCount: Int) {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LockdownVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(
            this,
            BlkWpApplication.LOCKDOWN_CHANNEL_ID
        )
            .setSmallIcon(R.drawable.ic_shield_lock)
            .setContentTitle("Lockdown Active")
            .setContentText(
                "Blocking all network traffic & calls for $packageCount selected app(s)"
            )
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .addAction(0, "Release Lockdown", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            }.onFailure {
                runCatching { startForeground(NOTIFICATION_ID, notification) }
            }
        } else {
            runCatching { startForeground(NOTIFICATION_ID, notification) }
        }
    }

    private fun establishBlackholeTunnel(packages: Set<String>): Boolean {
        closeTunnel()

        val builder = Builder()
            .setSession("BlkWP Lockdown")
            .setMtu(1500)
            .addAddress("10.215.173.1", 24)
            .addAddress("fd00:1:fd00:1::1", 128)
            .addRoute("0.0.0.0", 0)
            .addRoute("::", 0)
            .addDnsServer("10.215.173.2")
            .setBlocking(true)

        var addedPackages = 0
        for (pkg in packages) {
            try {
                builder.addAllowedApplication(pkg)
                addedPackages++
            } catch (_: PackageManager.NameNotFoundException) {
                // Skip packages not currently installed on this device
            }
        }

        // Never establish a tunnel without allowlisted packages, or all device traffic would be dropped.
        if (addedPackages == 0) {
            return false
        }

        val tun = try {
            builder.establish()
        } catch (_: Throwable) {
            null
        } ?: return false

        vpnInterface = tun
        _isRunning.value = true
        startPacketDrainLoop(tun)
        return true
    }

    private fun startPacketDrainLoop(tun: ParcelFileDescriptor) {
        val prefs = (application as BlkWpApplication).preferences
        draining.set(true)

        val thread = Thread {
            val buffer = ByteArray(32_768)
            var pendingPackets = 0L
            var lastFlushMs = System.currentTimeMillis()

            try {
                FileInputStream(tun.fileDescriptor).use { input ->
                    while (draining.get() && !Thread.currentThread().isInterrupted) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            // Packet is intentionally dropped (blackholed)
                            pendingPackets++
                            val now = System.currentTimeMillis()
                            if (pendingPackets >= 10 || now - lastFlushMs >= 1000L) {
                                prefs.incrementBlockedPackets(pendingPackets)
                                pendingPackets = 0L
                                lastFlushMs = now
                            }
                        }
                    }
                }
            } catch (_: IOException) {
                // Expected when TUN fd is closed on shutdown
            } finally {
                if (pendingPackets > 0L) {
                    prefs.incrementBlockedPackets(pendingPackets)
                }
            }
        }.apply {
            name = "BlkWP-Blackhole-Drain"
            isDaemon = true
            start()
        }
        drainThread = thread
    }

    private fun closeTunnel() {
        draining.set(false)
        drainThread?.interrupt()
        drainThread = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        _isRunning.value = false
    }

    private fun stopVpn() {
        closeTunnel()
        val app = application as BlkWpApplication
        if (app.preferences.current.isLockedDown) {
            app.preferences.setLockedDown(false)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        closeTunnel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.blkwp.lockdown.action.START_VPN"
        const val ACTION_STOP = "com.blkwp.lockdown.action.STOP_VPN"
        private const val NOTIFICATION_ID = 4101

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, LockdownVpnService::class.java).apply {
                action = ACTION_START
            }
            runCatching { context.startForegroundService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LockdownVpnService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
