package com.blkwp.lockdown.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isPriorityMessenger: Boolean,
    val isInstalled: Boolean
)

class InstalledAppRepository(private val context: Context) {

    suspend fun loadApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPackage = context.packageName

        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolvedByPackage = pm.queryIntentActivities(launcherIntent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()
            .filter { it != selfPackage }
            .mapNotNull { pkg ->
                runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
            }
            .associateBy { it.packageName }
            .toMutableMap()

        for (priorityPkg in LockdownConfig.PRIORITY_PACKAGES) {
            if (priorityPkg !in resolvedByPackage) {
                runCatching { pm.getApplicationInfo(priorityPkg, 0) }
                    .getOrNull()
                    ?.let { resolvedByPackage[priorityPkg] = it }
            }
        }

        val result = mutableListOf<InstalledApp>()

        for (priorityPkg in LockdownConfig.PRIORITY_PACKAGES) {
            val info = resolvedByPackage[priorityPkg]
            if (info != null) {
                result += InstalledApp(
                    packageName = priorityPkg,
                    label = pm.getApplicationLabel(info).toString(),
                    icon = runCatching { pm.getApplicationIcon(info) }.getOrNull(),
                    isPriorityMessenger = true,
                    isInstalled = true
                )
            } else if (priorityPkg == LockdownConfig.WHATSAPP_PACKAGE) {
                result += InstalledApp(
                    packageName = priorityPkg,
                    label = "WhatsApp (Not Installed)",
                    icon = null,
                    isPriorityMessenger = true,
                    isInstalled = false
                )
            }
        }

        val others = resolvedByPackage.values
            .filter { it.packageName !in LockdownConfig.PRIORITY_PACKAGES }
            .map { info ->
                InstalledApp(
                    packageName = info.packageName,
                    label = pm.getApplicationLabel(info).toString(),
                    icon = runCatching { pm.getApplicationIcon(info) }.getOrNull(),
                    isPriorityMessenger = false,
                    isInstalled = true
                )
            }
            .sortedBy { it.label.lowercase() }

        result + others
    }
}
