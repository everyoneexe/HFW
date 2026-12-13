package dev.hfw.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After a reboot the hook may be reachable again: replay the offline queue and re-check the hash. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                Services.get(context).syncer.syncAsync()
                CalendarRefresh.runAsync(context)
            }
            // a new day, a changed clock or a new zone: the pack's calendar icons show another date now
            Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED -> CalendarRefresh.runAsync(context, force = true)
        }
    }
}
