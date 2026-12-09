package com.blkwp.lockdown.ui

import android.app.Application
import android.net.VpnService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.blkwp.lockdown.BlkWpApplication
import com.blkwp.lockdown.data.InstalledApp
import com.blkwp.lockdown.data.LockdownConfig
import com.blkwp.lockdown.privilege.PrivilegeMode
import com.blkwp.lockdown.service.LockdownAccessibilityService
import com.blkwp.lockdown.service.LockdownNotificationService
import com.blkwp.lockdown.service.LockdownVpnService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EnvironmentStatus(
    val vpnConsentGranted: Boolean = false,
    val vpnRunning: Boolean = false,
    val notificationPermissionGranted: Boolean = false,
    val notificationServiceConnected: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val accessibilityConnected: Boolean = false,
    val shizukuRunning: Boolean = false,
    val shizukuPermissionGranted: Boolean = false,
    val rootAvailable: Boolean = false
)

data class LockdownUiState(
    val config: LockdownConfig = LockdownConfig(),
    val apps: List<InstalledApp> = emptyList(),
    val searchQuery: String = "",
    val isLoadingApps: Boolean = false,
    val isBusy: Boolean = false,
    val statusBanner: String? = null,
    val lastCrashReport: String? = null,
    val env: EnvironmentStatus = EnvironmentStatus()
) {
    val filteredApps: List<InstalledApp>
        get() {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) return apps
            return apps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
}

class LockdownViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as BlkWpApplication
    private val preferences = app.preferences
    private val orchestrator = app.orchestrator
    private val privilegedEngine = app.privilegedEngine

    private val appsFlow = MutableStateFlow<List<InstalledApp>>(emptyList())
    private val loadingAppsFlow = MutableStateFlow(false)
    private val searchFlow = MutableStateFlow("")
    private val busyFlow = MutableStateFlow(false)
    private val bannerFlow = MutableStateFlow<String?>(null)
    private val crashReportFlow = MutableStateFlow(app.getLastCrashReport())
    private val envBaseFlow = MutableStateFlow(EnvironmentStatus())

    private val serviceLiveFlow = combine(
        LockdownVpnService.isRunning,
        LockdownNotificationService.isConnected,
        LockdownAccessibilityService.isConnected
    ) { vpnRunning, notifConnected, accConnected ->
        Triple(vpnRunning, notifConnected, accConnected)
    }

    private val metaFlow = combine(
        loadingAppsFlow,
        busyFlow,
        bannerFlow,
        crashReportFlow
    ) { loading, busy, banner, crash ->
        MetaUiState(loading, busy, banner, crash)
    }

    private data class MetaUiState(
        val loading: Boolean,
        val busy: Boolean,
        val banner: String?,
        val crashReport: String?
    )

    val uiState: StateFlow<LockdownUiState> = combine(
        preferences.state,
        appsFlow,
        searchFlow,
        metaFlow,
        envBaseFlow,
        serviceLiveFlow
    ) { values ->
        val config = values[0] as LockdownConfig
        @Suppress("UNCHECKED_CAST")
        val apps = values[1] as List<InstalledApp>
        val query = values[2] as String
        val meta = values[3] as MetaUiState
        val envBase = values[4] as EnvironmentStatus
        @Suppress("UNCHECKED_CAST")
        val live = values[5] as Triple<Boolean, Boolean, Boolean>

        LockdownUiState(
            config = config,
            apps = apps,
            searchQuery = query,
            isLoadingApps = meta.loading,
            isBusy = meta.busy,
            statusBanner = meta.banner,
            lastCrashReport = meta.crashReport,
            env = envBase.copy(
                vpnRunning = live.first,
                notificationServiceConnected = live.second,
                accessibilityConnected = live.third
            )
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LockdownUiState()
    )

    init {
        if (preferences.current.hasUserConsentedToAppAccess) {
            loadInstalledApps()
        }
        refreshEnvironment()
    }

    fun grantAppAccessConsent() {
        preferences.grantAppAccessConsent()
        loadInstalledApps()
        refreshEnvironment()
    }

    fun loadInstalledApps() {
        viewModelScope.launch {
            loadingAppsFlow.value = true
            val loaded = runCatching { app.appRepository.loadApps() }
                .onFailure { bannerFlow.value = "Could not load app list: ${it.message}" }
                .getOrDefault(emptyList())
            appsFlow.value = loaded
            loadingAppsFlow.value = false
        }
    }

    fun refreshEnvironment() {
        viewModelScope.launch {
            val vpnReady = runCatching { VpnService.prepare(app) == null }.getOrDefault(false)
            val notifGranted = runCatching {
                LockdownNotificationService.isPermissionGranted(app)
            }.getOrDefault(false)
            val accEnabled = runCatching {
                LockdownAccessibilityService.isServiceEnabled(app)
            }.getOrDefault(false)
            val shizukuUp = runCatching { privilegedEngine.isShizukuRunning() }.getOrDefault(false)
            val shizukuPerm = runCatching { privilegedEngine.hasShizukuPermission() }.getOrDefault(false)
            val rootOk = runCatching { privilegedEngine.isRootAvailable() }.getOrDefault(false)

            envBaseFlow.update {
                it.copy(
                    vpnConsentGranted = vpnReady,
                    notificationPermissionGranted = notifGranted,
                    accessibilityEnabled = accEnabled,
                    shizukuRunning = shizukuUp,
                    shizukuPermissionGranted = shizukuPerm,
                    rootAvailable = rootOk
                )
            }
        }
    }

    fun clearCrashReport() {
        app.clearLastCrashReport()
        crashReportFlow.value = null
    }

    fun updateSearchQuery(query: String) {
        searchFlow.value = query
    }

    fun clearBanner() {
        bannerFlow.value = null
    }

    fun toggleLockdown(onNeedVpnConsent: () -> Unit) {
        val currentlyLocked = preferences.current.isLockedDown
        if (!currentlyLocked && orchestrator.needsVpnConsent()) {
            onNeedVpnConsent()
            return
        }

        viewModelScope.launch {
            busyFlow.value = true
            if (currentlyLocked) {
                val report = orchestrator.disableLockdown()
                bannerFlow.value = report
            } else {
                val result = orchestrator.enableLockdown()
                bannerFlow.value = result.getOrElse { it.message ?: "Could not enable lockdown" }
            }
            busyFlow.value = false
            refreshEnvironment()
        }
    }

    fun onVpnConsentGranted() {
        refreshEnvironment()
        viewModelScope.launch {
            busyFlow.value = true
            val result = orchestrator.enableLockdown()
            bannerFlow.value = result.getOrElse { it.message ?: "Could not enable lockdown" }
            busyFlow.value = false
            refreshEnvironment()
        }
    }

    fun togglePackage(packageName: String) {
        viewModelScope.launch {
            orchestrator.togglePackage(packageName)
        }
    }

    fun selectPrivilegeMode(mode: PrivilegeMode) {
        preferences.setPrivilegeMode(mode)
        if (preferences.current.isLockedDown) {
            viewModelScope.launch {
                busyFlow.value = true
                val result = orchestrator.enableLockdown()
                bannerFlow.value = result.getOrNull()
                busyFlow.value = false
            }
        }
    }

    fun setDeepFreezeSuspend(enabled: Boolean) {
        preferences.setDeepFreezeSuspend(enabled)
        if (preferences.current.isLockedDown && preferences.current.privilegeMode != PrivilegeMode.STANDARD) {
            viewModelScope.launch {
                orchestrator.enableLockdown()
            }
        }
    }

    fun setResumeOnBoot(enabled: Boolean) {
        preferences.setResumeOnBoot(enabled)
    }

    fun resetCounters() {
        preferences.resetCounters()
    }
}
