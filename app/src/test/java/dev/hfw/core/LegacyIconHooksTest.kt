package dev.hfw.core

import android.content.pm.ApplicationInfo
import android.content.pm.PackageItemInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Executable
import java.lang.reflect.Method

class LegacyIconHooksTest {
    @Test fun installsBothStandardIconHooks() {
        val backend = FakeBackend()
        assertTrue(LegacyIconHooks.install(LegacyIconHooksTest::class.java.classLoader!!, backend))
        assertEquals(listOf("getIcon", "loadUnbadgedItemIcon"), backend.methods.map { it.name })
    }

    @Test fun settingsAlsoInstallsTheAppDetailsRefreshHook() {
        val backend = FakeBackend()
        assertTrue(LegacyIconHooks.install(LegacyIconHooksTest::class.java.classLoader!!, backend, "com.android.settings"))
        assertEquals(listOf("getIcon", "loadUnbadgedItemIcon", "onWindowFocusChanged"), backend.methods.map { it.name })
    }

    @Test fun missingOptionalClassDoesNotPreventTheOtherHook() {
        val backend = FakeBackend(includeLauncher = false)
        assertTrue(LegacyIconHooks.install(LegacyIconHooksTest::class.java.classLoader!!, backend))
        assertEquals(listOf("loadUnbadgedItemIcon"), backend.methods.map { it.name })
    }

    @Test fun noFrameworkTargetsMeansNoInstallation() {
        val backend = FakeBackend(includeLauncher = false, includePackageManager = false)
        assertFalse(LegacyIconHooks.install(LegacyIconHooksTest::class.java.classLoader!!, backend))
        assertTrue(backend.methods.isEmpty())
    }

    private class FakeLauncherInfo {
        @Suppress("unused")
        fun getIcon(density: Int): Any? = null
    }

    private class FakePackageManager {
        @Suppress("unused")
        fun loadUnbadgedItemIcon(item: PackageItemInfo, app: ApplicationInfo): Any? = null
    }

    private class FakeBackend(
        private val includeLauncher: Boolean = true,
        private val includePackageManager: Boolean = true,
    ) : HookBackend {
        val methods = mutableListOf<Method>()

        override fun findClassIfExists(name: String, classLoader: ClassLoader): Class<*>? = when (name) {
            "android.content.pm.LauncherActivityInfo" -> if (includeLauncher) FakeLauncherInfo::class.java else null
            "android.app.ApplicationPackageManager" -> if (includePackageManager) FakePackageManager::class.java else null
            else -> null
        }

        override fun hookMethod(method: Method, callback: HookCallback): HookHandle {
            methods += method
            return object : HookHandle() {
                override val executable: Executable = method
                override fun unhook() = Unit
            }
        }

        override fun log(message: String, error: Throwable?) = Unit
        override fun callMethod(receiver: Any, methodName: String, vararg args: Any?): Any? = null
        override fun callStaticMethod(clazz: Class<*>, methodName: String, vararg args: Any?): Any? = null
        override fun getObjectField(receiver: Any, fieldName: String): Any? = null
        override fun getStaticObjectField(clazz: Class<*>, fieldName: String): Any? = null
        override fun getIntField(receiver: Any, fieldName: String): Int = -10_000
        override fun setObjectField(receiver: Any, fieldName: String, value: Any?) = Unit
        override fun newInstance(clazz: Class<*>, vararg args: Any?): Any? = null
        override fun registerHook(handle: HookHandle) = Unit
    }
}
