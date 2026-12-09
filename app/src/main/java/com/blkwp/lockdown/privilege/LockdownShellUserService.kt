package com.blkwp.lockdown.privilege

import com.blkwp.lockdown.ILockdownShellService
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

class LockdownShellUserService : ILockdownShellService.Stub() {

    override fun exec(command: String?): Int {
        if (command.isNullOrBlank()) return -1
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            process.inputStream.bufferedReader().use { it.readText() }
            if (!process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                -2
            } else {
                process.exitValue()
            }
        } catch (_: Throwable) {
            -3
        }
    }

    override fun destroy() {
        exitProcess(0)
    }

    companion object {
        private const val COMMAND_TIMEOUT_SECONDS = 10L
    }
}
