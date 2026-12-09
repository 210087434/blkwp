package com.blkwp.lockdown.privilege

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.blkwp.lockdown.BuildConfig
import com.blkwp.lockdown.ILockdownShellService
import com.blkwp.lockdown.data.LockdownPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

data class PrivilegeActionResult(
    val success: Boolean,
    val summary: String
)

object PrivilegeCommands {

    fun buildEnforceCommands(packageName: String, deepFreezeSuspend: Boolean): List<String> {
        require(LockdownPreferences.isValidPackageName(packageName)) {
            "Invalid package name: $packageName"
        }
        val cmds = mutableListOf(
            "am force-stop $packageName",
            "cmd appops set $packageName RUN_ANY_IN_BACKGROUND ignore",
            "cmd appops set $packageName RUN_IN_BACKGROUND ignore",
            "cmd appops set $packageName POST_NOTIFICATION ignore"
        )
        if (deepFreezeSuspend) {
            cmds += "cmd package suspend $packageName || pm suspend $packageName"
        }
        return cmds
    }

    fun buildReleaseCommands(packageName: String): List<String> {
        require(LockdownPreferences.isValidPackageName(packageName)) {
            "Invalid package name: $packageName"
        }
        return listOf(
            "cmd package unsuspend $packageName || pm unsuspend $packageName",
            "cmd appops set $packageName RUN_ANY_IN_BACKGROUND allow",
            "cmd appops set $packageName RUN_IN_BACKGROUND allow",
            "cmd appops set $packageName POST_NOTIFICATION allow"
        )
    }
}

class PrivilegedShutdownEngine(private val context: Context) {

    fun isShizukuRunning(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasShizukuPermission(): Boolean {
        if (!isShizukuRunning()) return false
        return runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    suspend fun isRootAvailable(): Boolean = withContext(Dispatchers.IO) {
        execRoot("id") == 0
    }

    suspend fun enforceLockdown(
        packages: Set<String>,
        mode: PrivilegeMode,
        deepFreezeSuspend: Boolean
    ): PrivilegeActionResult = withContext(Dispatchers.IO) {
        if (mode == PrivilegeMode.STANDARD) {
            return@withContext PrivilegeActionResult(
                success = true,
                summary = "Standard shield active (VPN firewall + notification & launch blockers)"
            )
        }

        val validPackages = packages.filter { LockdownPreferences.isValidPackageName(it) }
        if (validPackages.isEmpty()) {
            return@withContext PrivilegeActionResult(false, "No valid packages selected")
        }

        val commands = validPackages.flatMap { pkg ->
            PrivilegeCommands.buildEnforceCommands(pkg, deepFreezeSuspend)
        }

        executeBatch(mode, commands, actionLabel = "Shutdown applied")
    }

    suspend fun releaseLockdown(
        packages: Set<String>,
        mode: PrivilegeMode
    ): PrivilegeActionResult = withContext(Dispatchers.IO) {
        if (mode == PrivilegeMode.STANDARD) {
            return@withContext PrivilegeActionResult(true, "Standard shield released")
        }

        val validPackages = packages.filter { LockdownPreferences.isValidPackageName(it) }
        if (validPackages.isEmpty()) {
            return@withContext PrivilegeActionResult(true, "Nothing to release")
        }

        val commands = validPackages.flatMap { pkg ->
            PrivilegeCommands.buildReleaseCommands(pkg)
        }

        executeBatch(mode, commands, actionLabel = "Restrictions cleared")
    }

    private suspend fun executeBatch(
        mode: PrivilegeMode,
        commands: List<String>,
        actionLabel: String
    ): PrivilegeActionResult {
        return when (mode) {
            PrivilegeMode.STANDARD -> PrivilegeActionResult(true, actionLabel)
            PrivilegeMode.ROOT -> {
                var successCount = 0
                for (cmd in commands) {
                    if (execRoot(cmd) == 0) successCount++
                }
                if (successCount > 0) {
                    PrivilegeActionResult(
                        success = true,
                        summary = "$actionLabel via Root ($successCount/${commands.size} ops)"
                    )
                } else {
                    PrivilegeActionResult(
                        success = false,
                        summary = "Root shell denied or unavailable; standard shields still active"
                    )
                }
            }
            PrivilegeMode.SHIZUKU -> {
                if (!hasShizukuPermission()) {
                    return PrivilegeActionResult(
                        success = false,
                        summary = "Shizuku not running or permission missing; standard shields still active"
                    )
                }
                val bound = bindShizukuUserService()
                    ?: return PrivilegeActionResult(
                        success = false,
                        summary = "Could not bind Shizuku shell service; standard shields still active"
                    )

                try {
                    var successCount = 0
                    for (cmd in commands) {
                        if (runCatching { bound.service.exec(cmd) }.getOrDefault(-1) == 0) {
                            successCount++
                        }
                    }
                    PrivilegeActionResult(
                        success = successCount > 0,
                        summary = "$actionLabel via Shizuku ($successCount/${commands.size} ops)"
                    )
                } finally {
                    unbindShizukuUserServiceQuietly(bound)
                }
            }
        }
    }

    private fun execRoot(command: String): Int {
        return try {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            process.inputStream.bufferedReader().use { it.readText() }
            if (!process.waitFor(8L, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                -2
            } else {
                process.exitValue()
            }
        } catch (_: Throwable) {
            -1
        }
    }

    private data class BoundShizukuService(
        val service: ILockdownShellService,
        val connection: ServiceConnection
    )

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, LockdownShellUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("lockdown_shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private suspend fun bindShizukuUserService(): BoundShizukuService? {
        val deferred = CompletableDeferred<ILockdownShellService?>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null && binder.pingBinder()) {
                    deferred.complete(ILockdownShellService.Stub.asInterface(binder))
                } else {
                    deferred.complete(null)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!deferred.isCompleted) deferred.complete(null)
            }
        }

        return try {
            Shizuku.bindUserService(userServiceArgs, connection)
            val service = withTimeoutOrNull(4_000L) { deferred.await() }
            if (service != null) {
                BoundShizukuService(service, connection)
            } else {
                runCatching { Shizuku.unbindUserService(userServiceArgs, connection, true) }
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun unbindShizukuUserServiceQuietly(bound: BoundShizukuService) {
        runCatching {
            Shizuku.unbindUserService(userServiceArgs, bound.connection, true)
        }
        runCatching {
            bound.service.destroy()
        }
    }
}
