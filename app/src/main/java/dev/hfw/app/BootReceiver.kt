package dev.hfw.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** After a reboot the hook may be reachable again: replay the offline queue and re-check the hash. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                val pending = goAsync()
                val appContext = context.applicationContext
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        LauncherAliases.ensureOneEnabled(appContext)
                        val services = Services.get(appContext)
                        if (Build.VERSION.SDK_INT < 34) {
                            // A direct-boot launcher may have cached originals before the provider became available.
                            val refresh = LegacyBootRefresh.ops(services.store.state)
                            if (refresh.isNotEmpty()) services.store.apply(refresh)
                        }
                        // Keep the broadcast process alive until the refresh has actually been replayed.
                        services.syncer.sync()
                    } finally {
                        pending.finish()
                    }
                }
            }
            // Right after an update the app may have no launcher entry; nobody could open it to repair that.
            Intent.ACTION_MY_PACKAGE_REPLACED -> LauncherAliases.ensureOneEnabled(context)
        }
    }
}
