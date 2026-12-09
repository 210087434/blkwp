package com.blkwp.lockdown.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.blkwp.lockdown.BlkWpApplication
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

class LockdownNotificationService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
        sweepActiveNotifications()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
        instanceRef = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val app = application as? BlkWpApplication ?: return
        val config = app.preferences.current

        if (!config.isLockedDown) return
        if (sbn.packageName !in config.selectedPackages) return

        suppressNotification(sbn, app)
    }

    fun sweepActiveNotifications() {
        val app = application as? BlkWpApplication ?: return
        val config = app.preferences.current
        if (!config.isLockedDown) return

        val active = runCatching { activeNotifications }.getOrNull() ?: return
        for (sbn in active) {
            if (sbn.packageName in config.selectedPackages) {
                suppressNotification(sbn, app)
            }
        }
    }

    private fun suppressNotification(sbn: StatusBarNotification, app: BlkWpApplication) {
        if (isCallNotification(sbn)) {
            declineCallActionIfPresent(sbn)
        }
        runCatching { cancelNotification(sbn.key) }
        if (sbn.isOngoing) {
            runCatching { snoozeNotification(sbn.key, SNOOZE_ONGOING_MS) }
        }
        app.preferences.incrementSuppressedNotifications()
    }

    private fun isCallNotification(sbn: StatusBarNotification): Boolean {
        val notif = sbn.notification ?: return false
        if (notif.category == Notification.CATEGORY_CALL) return true
        val channelId = notif.channelId?.lowercase().orEmpty()
        return "voip" in channelId || "call" in channelId
    }

    private fun declineCallActionIfPresent(sbn: StatusBarNotification) {
        val actions = sbn.notification?.actions ?: return
        val declineAction = actions.firstOrNull { action ->
            val title = action.title?.toString()?.lowercase().orEmpty()
            DECLINE_KEYWORDS.any { keyword -> keyword in title }
        }
        if (declineAction?.actionIntent != null) {
            runCatching { declineAction.actionIntent.send() }
        }
    }

    companion object {
        private const val SNOOZE_ONGOING_MS = 60_000L
        private val DECLINE_KEYWORDS = listOf("decline", "reject", "dismiss", "end", "hang")

        private var instanceRef: WeakReference<LockdownNotificationService>? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun sweepIfConnected() {
            instanceRef?.get()?.sweepActiveNotifications()
        }

        fun isPermissionGranted(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val component = ComponentName(context, LockdownNotificationService::class.java)
            return enabled.split(':').any {
                ComponentName.unflattenFromString(it) == component
            }
        }
    }
}
