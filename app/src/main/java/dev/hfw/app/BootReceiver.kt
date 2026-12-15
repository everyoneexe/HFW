package dev.hfw.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/** After a reboot the hook may be reachable again: replay the offline queue and re-check the hash. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                val services = Services.get(context)
                LauncherAliases.ensureOneEnabled(context)
                if (Build.VERSION.SDK_INT < 34) {
                    // A direct-boot launcher may have cached originals before the credential-protected provider became available.
                    val refresh = LegacyBootRefresh.ops(services.store.state)
                    if (refresh.isNotEmpty()) services.store.apply(refresh)
                }
                services.syncer.syncAsync()
            }
            // Right after an update the app may have no launcher entry; nobody could open it to repair that.
            Intent.ACTION_MY_PACKAGE_REPLACED -> LauncherAliases.ensureOneEnabled(context)
        }
    }
}
