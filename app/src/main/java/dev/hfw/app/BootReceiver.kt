package dev.hfw.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After a reboot the hook may be reachable again: replay the offline queue and re-check the hash. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                LauncherAliases.ensureOneEnabled(context)
                Services.get(context).syncer.syncAsync()
            }
            // Right after an update the app may have no launcher entry; nobody could open it to repair that.
            Intent.ACTION_MY_PACKAGE_REPLACED -> LauncherAliases.ensureOneEnabled(context)
        }
    }
}
