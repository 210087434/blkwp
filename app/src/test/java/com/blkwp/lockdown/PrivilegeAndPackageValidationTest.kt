package com.blkwp.lockdown

import com.blkwp.lockdown.data.LockdownPreferences
import com.blkwp.lockdown.privilege.PrivilegeCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivilegeAndPackageValidationTest {

    @Test
    fun validPackageNames_areAccepted() {
        assertTrue(LockdownPreferences.isValidPackageName("com.whatsapp"))
        assertTrue(LockdownPreferences.isValidPackageName("com.whatsapp.w4b"))
        assertTrue(LockdownPreferences.isValidPackageName("org.telegram.messenger"))
    }

    @Test
    fun invalidOrInjectionPackageNames_areRejected() {
        assertFalse(LockdownPreferences.isValidPackageName(""))
        assertFalse(LockdownPreferences.isValidPackageName("   "))
        assertFalse(LockdownPreferences.isValidPackageName("com.whatsapp; id"))
        assertFalse(LockdownPreferences.isValidPackageName("com.whatsapp && reboot"))
        assertFalse(LockdownPreferences.isValidPackageName("com.whatsapp/foo"))
    }

    @Test
    fun buildEnforceCommands_withoutDeepFreeze_generatesForceStopAndAppOps() {
        val cmds = PrivilegeCommands.buildEnforceCommands("com.whatsapp", deepFreezeSuspend = false)
        assertEquals(
            listOf(
                "am force-stop com.whatsapp",
                "cmd appops set com.whatsapp RUN_ANY_IN_BACKGROUND ignore",
                "cmd appops set com.whatsapp RUN_IN_BACKGROUND ignore",
                "cmd appops set com.whatsapp POST_NOTIFICATION ignore"
            ),
            cmds
        )
    }

    @Test
    fun buildEnforceCommands_withDeepFreeze_addsSuspendCommand() {
        val cmds = PrivilegeCommands.buildEnforceCommands("com.whatsapp.w4b", deepFreezeSuspend = true)
        assertEquals(5, cmds.size)
        assertEquals("cmd package suspend com.whatsapp.w4b || pm suspend com.whatsapp.w4b", cmds.last())
    }

    @Test
    fun buildReleaseCommands_restoresAppOpsAndUnsuspends() {
        val cmds = PrivilegeCommands.buildReleaseCommands("com.whatsapp")
        assertEquals(
            listOf(
                "cmd package unsuspend com.whatsapp || pm unsuspend com.whatsapp",
                "cmd appops set com.whatsapp RUN_ANY_IN_BACKGROUND allow",
                "cmd appops set com.whatsapp RUN_IN_BACKGROUND allow",
                "cmd appops set com.whatsapp POST_NOTIFICATION allow"
            ),
            cmds
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun buildEnforceCommands_rejectsUnsafePackageName() {
        PrivilegeCommands.buildEnforceCommands("com.whatsapp; rm -rf /", deepFreezeSuspend = false)
    }
}
