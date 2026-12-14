package dev.hfw.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import dev.hfw.MainActivity
import dev.hfw.data.AppIcons

/** Keeps at least one launcher alias enabled, so the app can always be opened. */
internal object LauncherAliases {
    private fun component(pkg: String, aliasClass: String) =
        ComponentName(pkg, MainActivity::class.java.name.substringBeforeLast('.') + aliasClass)

    /**
     * An update that renames the alias the person had enabled leaves the new ones with their manifest defaults, and the old
     * "disabled" state of the default alias can still be stored, so nothing would be enabled. Runs after every update and boot.
     */
    fun ensureOneEnabled(ctx: Context) {
        runCatching {
            val pm = ctx.packageManager
            val enabled = AppIcons.all.any {
                when (pm.getComponentEnabledSetting(component(ctx.packageName, it.aliasClass))) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> it.id == AppIcons.default.id
                    else -> false
                }
            }
            if (!enabled) {
                pm.setComponentEnabledSetting(
                    component(ctx.packageName, AppIcons.default.aliasClass),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}
