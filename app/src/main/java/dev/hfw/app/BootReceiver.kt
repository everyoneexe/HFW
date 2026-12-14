package dev.hfw.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/** After a reboot the hook may be reachable again: replay the offline queue and re-check the hash. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val services = Services.get(context)
        if (Build.VERSION.SDK_INT < 34) {
            // A direct-boot launcher may have cached originals before the credential-protected provider became available.
            val refresh = LegacyBootRefresh.ops(services.store.state)
            if (refresh.isNotEmpty()) services.store.apply(refresh)
        }
        services.syncer.syncAsync()
    }
}
