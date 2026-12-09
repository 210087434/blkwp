package com.blkwp.lockdown.engine

import android.content.ComponentName
import android.content.Context
import android.net.VpnService
import android.service.quicksettings.TileService
import com.blkwp.lockdown.data.LockdownPreferences
import com.blkwp.lockdown.privilege.PrivilegedShutdownEngine
import com.blkwp.lockdown.service.LockdownNotificationService
import com.blkwp.lockdown.service.LockdownTileService
import com.blkwp.lockdown.service.LockdownVpnService

class LockdownOrchestrator(
    private val context: Context,
    private val preferences: LockdownPreferences,
    private val privilegedEngine: PrivilegedShutdownEngine
) {

    fun needsVpnConsent(): Boolean = runCatching { VpnService.prepare(context) != null }.getOrDefault(true)

    suspend fun enableLockdown(): Result<String> {
        val config = preferences.current
        if (config.selectedPackages.isEmpty()) {
            return Result.failure(IllegalStateException("Select at least one app to lock down"))
        }

        preferences.setLockedDown(true)

        val vpnReady = VpnService.prepare(context) == null
        if (vpnReady) {
            LockdownVpnService.start(context)
        }

        LockdownNotificationService.sweepIfConnected()

        val privResult = privilegedEngine.enforceLockdown(
            packages = config.selectedPackages,
            mode = config.privilegeMode,
            deepFreezeSuspend = config.deepFreezeSuspend
        )
        preferences.setLastPrivilegeReport(privResult.summary)

        requestTileRefresh()
        return Result.success(privResult.summary)
    }

    suspend fun disableLockdown(): String {
        val config = preferences.current
        preferences.setLockedDown(false)
        LockdownVpnService.stop(context)

        val privResult = privilegedEngine.releaseLockdown(
            packages = config.selectedPackages,
            mode = config.privilegeMode
        )
        preferences.setLastPrivilegeReport(privResult.summary)

        requestTileRefresh()
        return privResult.summary
    }

    suspend fun togglePackage(packageName: String) {
        val wasLocked = preferences.current.isLockedDown
        val wasSelected = packageName in preferences.current.selectedPackages
        preferences.togglePackage(packageName)

        if (!wasLocked) return

        val nowSelected = preferences.current.selectedPackages
        if (nowSelected.isEmpty()) {
            disableLockdown()
            return
        }

        if (VpnService.prepare(context) == null) {
            LockdownVpnService.start(context)
        }

        val mode = preferences.current.privilegeMode
        if (wasSelected) {
            privilegedEngine.releaseLockdown(setOf(packageName), mode)
        } else {
            LockdownNotificationService.sweepIfConnected()
            privilegedEngine.enforceLockdown(
                packages = setOf(packageName),
                mode = mode,
                deepFreezeSuspend = preferences.current.deepFreezeSuspend
            )
        }
    }

    private fun requestTileRefresh() {
        runCatching {
            TileService.requestListeningState(
                context,
                ComponentName(context, LockdownTileService::class.java)
            )
        }
    }
}
