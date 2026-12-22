package dev.hfw.core

import android.content.pm.ApplicationInfo
import dev.hfw.state.StateData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleCacheLookupTest {
    @Test fun exactEntryWinsOverPackageVerdict() {
        assertEquals(ModuleCache.Lookup(false, false), ModuleCache.lookup(true, false, true))
        assertEquals(ModuleCache.Lookup(true, false), ModuleCache.lookup(true, true, false))
    }

    @Test fun missScansAndKeepsOriginalBehaviourUnlessKnownModule() {
        assertEquals(ModuleCache.Lookup(false, true), ModuleCache.lookup(false, null, null))
        assertEquals(ModuleCache.Lookup(false, true), ModuleCache.lookup(true, null, false))
        assertEquals(ModuleCache.Lookup(true, true), ModuleCache.lookup(true, null, true))
    }

    @Test fun packageVerdictAnswersWhenApkPathIsUnknown() {
        assertEquals(ModuleCache.Lookup(true, false), ModuleCache.lookup(false, null, true))
        assertEquals(ModuleCache.Lookup(false, false), ModuleCache.lookup(false, null, false))
    }

    @Test fun onlyUnmodifiedRomAppsSkipTheScan() {
        val system = ApplicationInfo.FLAG_SYSTEM
        assertTrue(ModuleCache.isPureRomSystemApp(system, "/system/app/a/a.apk"))
        assertFalse(ModuleCache.isPureRomSystemApp(system, "/data/app/a/base.apk"))
        assertFalse(ModuleCache.isPureRomSystemApp(system or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP, "/system/app/a/a.apk"))
        assertFalse(ModuleCache.isPureRomSystemApp(0, "/product/app/a/a.apk"))
    }

    @Test fun signalsOnlyUsersWhereTheModuleVerdictChangesVisibility() {
        val users = listOf(0, 10)
        assertEquals(users, ModuleCache.usersNewlyHiding(StateData(), "a.b", users))
        assertEquals(listOf(0), ModuleCache.usersNewlyHiding(StateData(autoHideClone = false), "a.b", users))
        assertTrue(ModuleCache.usersNewlyHiding(StateData(autoHide = false), "a.b", users).isEmpty())
        assertTrue(ModuleCache.usersNewlyHiding(StateData(hideLauncher = false), "a.b", users).isEmpty())
        val explicit = StateData(hide = mapOf(0 to mapOf("a.b" to true), 10 to mapOf("a.b" to false)))
        assertTrue(ModuleCache.usersNewlyHiding(explicit, "a.b", users).isEmpty())
    }
}
