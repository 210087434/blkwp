package com.blkwp.lockdown.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.blkwp.lockdown.BlkWpApplication
import com.blkwp.lockdown.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class LockdownTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val app = application as? BlkWpApplication ?: return
        val currentlyLocked = app.preferences.current.isLockedDown

        if (!currentlyLocked && app.orchestrator.needsVpnConsent()) {
            openMainActivity()
            return
        }

        scope.launch {
            if (currentlyLocked) {
                app.orchestrator.disableLockdown()
            } else {
                app.orchestrator.enableLockdown()
            }
            updateTileState()
        }
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val app = application as? BlkWpApplication ?: return
        val config = app.preferences.current

        tile.state = if (config.isLockedDown) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (config.isLockedDown) "WP Locked" else "WP Lockdown"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (config.isLockedDown) {
                "${config.selectedPackages.size} app(s) isolated"
            } else {
                "Tap to shut down"
            }
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
