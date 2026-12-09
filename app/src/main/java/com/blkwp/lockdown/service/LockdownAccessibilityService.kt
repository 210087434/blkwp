package com.blkwp.lockdown.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.blkwp.lockdown.BlkWpApplication
import com.blkwp.lockdown.privilege.PrivilegeMode
import com.blkwp.lockdown.ui.LockdownBlockedActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class LockdownAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var lastBlockedPackage: String? = null
    private var lastBlockedAtMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
        ) {
            return
        }

        val packageName = event.packageName?.toString() ?: return
        if (packageName == this.packageName) return

        val app = application as? BlkWpApplication ?: return
        val config = app.preferences.current
        if (!config.isLockedDown) return
        if (packageName !in config.selectedPackages) return

        if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            LockdownNotificationService.sweepIfConnected()
            return
        }

        val now = System.currentTimeMillis()
        if (packageName == lastBlockedPackage && now - lastBlockedAtMs < DEBOUNCE_MS) {
            return
        }
        lastBlockedPackage = packageName
        lastBlockedAtMs = now

        app.preferences.incrementBlockedLaunches()

        // Immediately push the locked app out of foreground with our Lockdown screen
        val blockIntent = Intent(this, LockdownBlockedActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(LockdownBlockedActivity.EXTRA_BLOCKED_PACKAGE, packageName)
        }
        startActivity(blockIntent)

        // If privileged mode is active, force-stop the process right away as well
        if (config.privilegeMode != PrivilegeMode.STANDARD) {
            scope.launch {
                app.privilegedEngine.enforceLockdown(
                    packages = setOf(packageName),
                    mode = config.privilegeMode,
                    deepFreezeSuspend = config.deepFreezeSuspend
                )
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        _isConnected.value = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val DEBOUNCE_MS = 350L

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun isServiceEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val component = ComponentName(context, LockdownAccessibilityService::class.java)
            return enabled.split(':').any {
                ComponentName.unflattenFromString(it) == component
            }
        }
    }
}
