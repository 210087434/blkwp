package com.blkwp.lockdown.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.blkwp.lockdown.BlkWpApplication
import com.blkwp.lockdown.service.LockdownVpnService

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val app = context.applicationContext as? BlkWpApplication ?: return
        val config = app.preferences.current
        if (config.isLockedDown && config.resumeOnBoot && VpnService.prepare(context) == null) {
            LockdownVpnService.start(context)
        }
    }
}
