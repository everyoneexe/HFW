package dev.hfw.core

import dev.hfw.Identity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherRestartTest {
    private val parents = mapOf(10 to 0, 11 to 0)

    private fun targets(requested: Boolean, requester: Int, auto: Boolean, changed: List<Int>) =
        LauncherRestart.targetUsers(if (requested) listOf(requester) else emptyList(), auto, changed) { parents[it] }.toList()

    @Test fun onlyChangedUsersAreRestartedAutomatically() {
        assertEquals(listOf(12), targets(requested = false, requester = 0, auto = true, changed = listOf(12)))
    }

    @Test fun profilesCollapseIntoTheirParentOnce() {
        assertEquals(listOf(0, 12), targets(requested = false, requester = 0, auto = true, changed = listOf(10, 0, 11, 12)))
    }

    @Test fun explicitRequestRestartsOnlyTheRequesterWhenAutoIsOff() {
        assertEquals(listOf(0), targets(requested = true, requester = 10, auto = false, changed = listOf(12)))
    }

    @Test fun explicitRequestAndAutoRestartAreUnited() {
        assertEquals(listOf(0, 12), targets(requested = true, requester = 10, auto = true, changed = listOf(12, 11)))
    }

    @Test fun requestForSeveralUsersRestartsEachOfTheirLaunchersOnce() {
        val users = LauncherRestart.targetUsers(listOf(12, 10, 11), false, emptyList()) { parents[it] }

        assertEquals(listOf(12, 0), users.toList())
    }

    @Test fun nothingToRestartWithoutRequestOrChange() {
        assertEquals(emptyList<Int>(), targets(requested = false, requester = 0, auto = true, changed = emptyList()))
        assertEquals(emptyList<Int>(), targets(requested = false, requester = 0, auto = false, changed = listOf(0)))
    }

    @Test fun failedParentLookupKeepsTheUser() {
        val users = LauncherRestart.targetUsers(emptyList(), true, listOf(10)) { throw IllegalStateException() }

        assertEquals(listOf(10), users.toList())
    }

    @Test fun manualRestartFromAProfileTargetsTheParent() {
        assertEquals(0, LauncherRestart.launcherUserOf(10) { parents[it] })
        assertEquals(0, LauncherRestart.launcherUserOf(0) { parents[it] })
        assertEquals(12, LauncherRestart.launcherUserOf(12) { parents[it] })
        assertEquals(10, LauncherRestart.launcherUserOf(10) { throw IllegalStateException() })
    }

    @Test fun aLauncherShowsItsOwnUserAndItsProfiles() {
        val users = LauncherRestart.usersShownBy(0, listOf(0, 10, 12, 11, 10)) { parents[it] }

        assertEquals(listOf(0, 10, 11), users.toList())
        assertEquals(listOf(12), LauncherRestart.usersShownBy(12, listOf(0, 10, 12)) { parents[it] }.toList())
    }

    @Test fun systemAndFallbackHomesAreNeverStopped() {
        for (pkg in listOf(null, "", "android", Identity.PACKAGE, "com.android.settings", "com.android.tv.settings")) {
            assertFalse(LauncherRestart.mayForceStop(pkg, null))
        }
        assertFalse(LauncherRestart.mayForceStop("com.vendor.settings", "com.vendor.settings.FallbackHome"))
        assertTrue(LauncherRestart.mayForceStop("com.example.launcher", "com.example.launcher.Home"))
    }

    @Test fun missingEntryMeansNoCooldownEvenRightAfterBoot() {
        assertFalse(LauncherRestart.coolingDown(null, 1L))
    }

    @Test fun cooldownLastsOneMinute() {
        assertTrue(LauncherRestart.coolingDown(5L, 5L + LauncherRestart.COOLDOWN_NANOS - 1))
        assertFalse(LauncherRestart.coolingDown(5L, 5L + LauncherRestart.COOLDOWN_NANOS))
    }
}
