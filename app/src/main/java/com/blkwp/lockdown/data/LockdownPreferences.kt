package com.blkwp.lockdown.data

import android.content.Context
import android.content.SharedPreferences
import com.blkwp.lockdown.privilege.PrivilegeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LockdownConfig(
    val hasUserConsentedToAppAccess: Boolean = false,
    val isLockedDown: Boolean = false,
    val selectedPackages: Set<String> = setOf(WHATSAPP_PACKAGE),
    val privilegeMode: PrivilegeMode = PrivilegeMode.STANDARD,
    val deepFreezeSuspend: Boolean = false,
    val resumeOnBoot: Boolean = true,
    val blockedPacketsCount: Long = 0L,
    val suppressedNotificationsCount: Long = 0L,
    val blockedLaunchesCount: Long = 0L,
    val lastPrivilegeReport: String? = null
) {
    companion object {
        const val WHATSAPP_PACKAGE = "com.whatsapp"
        const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
        val PRIORITY_PACKAGES = listOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE)
    }
}

class LockdownPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadInitialConfig())
    val state: StateFlow<LockdownConfig> = _state.asStateFlow()

    val current: LockdownConfig
        get() = _state.value

    private fun loadInitialConfig(): LockdownConfig {
        val savedPackages = prefs.getStringSet(KEY_SELECTED_PACKAGES, null)
            ?.filter { isValidPackageName(it) }
            ?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: setOf(LockdownConfig.WHATSAPP_PACKAGE)

        val modeName = prefs.getString(KEY_PRIVILEGE_MODE, PrivilegeMode.STANDARD.name)
        val mode = PrivilegeMode.entries.firstOrNull { it.name == modeName } ?: PrivilegeMode.STANDARD

        return LockdownConfig(
            hasUserConsentedToAppAccess = prefs.getBoolean(KEY_USER_CONSENTED_APP_ACCESS, false),
            isLockedDown = prefs.getBoolean(KEY_IS_LOCKED_DOWN, false),
            selectedPackages = savedPackages,
            privilegeMode = mode,
            deepFreezeSuspend = prefs.getBoolean(KEY_DEEP_FREEZE_SUSPEND, false),
            resumeOnBoot = prefs.getBoolean(KEY_RESUME_ON_BOOT, true),
            blockedPacketsCount = prefs.getLong(KEY_BLOCKED_PACKETS, 0L),
            suppressedNotificationsCount = prefs.getLong(KEY_SUPPRESSED_NOTIFS, 0L),
            blockedLaunchesCount = prefs.getLong(KEY_BLOCKED_LAUNCHES, 0L),
            lastPrivilegeReport = prefs.getString(KEY_LAST_PRIVILEGE_REPORT, null)
        )
    }

    fun grantAppAccessConsent() {
        prefs.edit().putBoolean(KEY_USER_CONSENTED_APP_ACCESS, true).apply()
        _state.update { it.copy(hasUserConsentedToAppAccess = true) }
    }

    fun setLockedDown(locked: Boolean) {
        prefs.edit().putBoolean(KEY_IS_LOCKED_DOWN, locked).apply()
        _state.update { it.copy(isLockedDown = locked) }
    }

    fun setSelectedPackages(packages: Set<String>) {
        val sanitized = packages.filter { isValidPackageName(it) }.toSet()
        prefs.edit().putStringSet(KEY_SELECTED_PACKAGES, sanitized).apply()
        _state.update { it.copy(selectedPackages = sanitized) }
    }

    fun togglePackage(packageName: String) {
        if (!isValidPackageName(packageName)) return
        val next = current.selectedPackages.toMutableSet()
        if (!next.add(packageName)) {
            next.remove(packageName)
        }
        setSelectedPackages(next)
    }

    fun setPrivilegeMode(mode: PrivilegeMode) {
        prefs.edit().putString(KEY_PRIVILEGE_MODE, mode.name).apply()
        _state.update { it.copy(privilegeMode = mode) }
    }

    fun setDeepFreezeSuspend(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEEP_FREEZE_SUSPEND, enabled).apply()
        _state.update { it.copy(deepFreezeSuspend = enabled) }
    }

    fun setResumeOnBoot(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_RESUME_ON_BOOT, enabled).apply()
        _state.update { it.copy(resumeOnBoot = enabled) }
    }

    fun setLastPrivilegeReport(report: String?) {
        prefs.edit().putString(KEY_LAST_PRIVILEGE_REPORT, report).apply()
        _state.update { it.copy(lastPrivilegeReport = report) }
    }

    fun incrementBlockedPackets(delta: Long = 1L) {
        if (delta <= 0L) return
        val updated = current.blockedPacketsCount + delta
        prefs.edit().putLong(KEY_BLOCKED_PACKETS, updated).apply()
        _state.update { it.copy(blockedPacketsCount = it.blockedPacketsCount + delta) }
    }

    fun incrementSuppressedNotifications() {
        val updated = current.suppressedNotificationsCount + 1L
        prefs.edit().putLong(KEY_SUPPRESSED_NOTIFS, updated).apply()
        _state.update { it.copy(suppressedNotificationsCount = it.suppressedNotificationsCount + 1L) }
    }

    fun incrementBlockedLaunches() {
        val updated = current.blockedLaunchesCount + 1L
        prefs.edit().putLong(KEY_BLOCKED_LAUNCHES, updated).apply()
        _state.update { it.copy(blockedLaunchesCount = it.blockedLaunchesCount + 1L) }
    }

    fun resetCounters() {
        prefs.edit()
            .putLong(KEY_BLOCKED_PACKETS, 0L)
            .putLong(KEY_SUPPRESSED_NOTIFS, 0L)
            .putLong(KEY_BLOCKED_LAUNCHES, 0L)
            .apply()
        _state.update {
            it.copy(
                blockedPacketsCount = 0L,
                suppressedNotificationsCount = 0L,
                blockedLaunchesCount = 0L
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "blkwp_prefs"
        private const val KEY_USER_CONSENTED_APP_ACCESS = "user_consented_app_access"
        private const val KEY_IS_LOCKED_DOWN = "is_locked_down"
        private const val KEY_SELECTED_PACKAGES = "selected_packages"
        private const val KEY_PRIVILEGE_MODE = "privilege_mode"
        private const val KEY_DEEP_FREEZE_SUSPEND = "deep_freeze_suspend"
        private const val KEY_RESUME_ON_BOOT = "resume_on_boot"
        private const val KEY_BLOCKED_PACKETS = "blocked_packets"
        private const val KEY_SUPPRESSED_NOTIFS = "suppressed_notifs"
        private const val KEY_BLOCKED_LAUNCHES = "blocked_launches"
        private const val KEY_LAST_PRIVILEGE_REPORT = "last_privilege_report"

        private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z0-9_.]+$")

        fun isValidPackageName(packageName: String): Boolean {
            return packageName.isNotBlank() &&
                packageName.length <= 255 &&
                PACKAGE_NAME_REGEX.matches(packageName)
        }
    }
}
