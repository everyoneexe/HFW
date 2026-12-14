package dev.hfw.core

import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.PackageItemInfo
import android.os.Process

/** Process-local icon hooks for API 26-33. Installed only in packages explicitly selected in the module scope. */
internal object LegacyIconHooks {
    private const val USER_NULL = -10_000
    private const val PER_USER_RANGE = 100_000

    fun install(classLoader: ClassLoader, backend: HookBackend, packageName: String = ""): Boolean {
        var launcherHook = false
        var packageHook = false
        val launcherInfo = backend.findClassIfExists("android.content.pm.LauncherActivityInfo", classLoader)
        if (launcherInfo != null) {
            launcherHook = runCatching {
                backend.findAndHookMethod(launcherInfo, "getIcon", Integer.TYPE, callback = object : HookCallback() {
                    override fun before(param: HookParam) {
                        try {
                            val info = param.thisObject as? LauncherActivityInfo ?: return
                            val app = info.applicationInfo ?: return
                            val density = param.args.getOrNull(0) as? Int ?: 0
                            LegacyIconRepository.icon(
                                pkg = app.packageName,
                                userId = userId(app),
                                density = density,
                                original = { param.proceed() as? android.graphics.drawable.Drawable },
                            )?.let { param.result = it }
                        } catch (_: Throwable) {
                            // A legacy consumer must always retain its original icon on a failed lookup.
                        }
                    }
                }) != null
            }.onFailure { backend.log("Unable to hook LauncherActivityInfo.getIcon", it) }.getOrDefault(false)
        }
        val packageManager = backend.findClassIfExists("android.app.ApplicationPackageManager", classLoader)
        if (packageManager != null) {
            packageHook = runCatching {
                backend.findAndHookMethod(
                    packageManager,
                    "loadUnbadgedItemIcon",
                    PackageItemInfo::class.java,
                    ApplicationInfo::class.java,
                    callback = object : HookCallback() {
                        override fun before(param: HookParam) {
                            try {
                                val item = param.args.getOrNull(0) as? PackageItemInfo ?: return
                                if (backend.getIntField(item, "showUserIcon") != USER_NULL) return
                                if (item !is ApplicationInfo && item !is ActivityInfo) return
                                val app = param.args.getOrNull(1) as? ApplicationInfo
                                    ?: (item as? ActivityInfo)?.applicationInfo
                                    ?: return
                                val pkg = item.packageName ?: return
                                LegacyIconRepository.icon(pkg, userId(app), density = 0) {
                                    param.proceed() as? android.graphics.drawable.Drawable
                                }?.let { param.result = it }
                            } catch (_: Throwable) {
                                // Hidden API differences or a provider failure must not break package-manager callers.
                            }
                        }
                    },
                ) != null
            }.onFailure { backend.log("Unable to hook ApplicationPackageManager.loadUnbadgedItemIcon", it) }.getOrDefault(false)
        }
        val settingsRefresh = packageName == "com.android.settings" && runCatching {
            backend.findAndHookMethod(
                android.app.Activity::class.java,
                "onWindowFocusChanged",
                Boolean::class.javaPrimitiveType!!,
                callback = object : HookCallback() {
                    override fun after(param: HookParam) {
                        val activity = param.thisObject as? android.app.Activity ?: return
                        val focused = param.args.getOrNull(0) as? Boolean == true
                        if (!focused || !LegacySettingsRefresh.consume(activity.javaClass.name, activity.intent?.action)) return
                        activity.runOnUiThread {
                            if (!activity.isFinishing && !activity.isDestroyed) activity.recreate()
                        }
                    }
                },
            ) != null
        }.onFailure { backend.log("Unable to hook Settings App info refresh", it) }.getOrDefault(false)
        return launcherHook || packageHook || settingsRefresh
    }

    private fun userId(app: ApplicationInfo): Int = if (app.uid >= 0) app.uid / PER_USER_RANGE else Process.myUid() / PER_USER_RANGE
}
