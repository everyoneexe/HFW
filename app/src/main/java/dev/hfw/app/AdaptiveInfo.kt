package dev.hfw.app

import android.content.pm.PackageManager
import org.xmlpull.v1.XmlPullParser

/**
 * How an app builds its launcher icon, as far as the layered-icon sheet needs to know: whether it is an `<adaptive-icon>`
 * at all, whether each layer can be replaced by a file, and whether `<monochrome>` is a drawable of its own or the very
 * drawable of the foreground (one file cannot be two layers). Read from the app's own resources, so it needs no hook.
 */
class AdaptiveInfo(
    val adaptive: Boolean,
    val hasForeground: Boolean,
    val hasBackground: Boolean,
    /** The background lives in another package (e.g. `@android:color/black`): an overlay on the app cannot recolour it. */
    val backgroundForeign: Boolean,
    val hasMonochrome: Boolean,
    val monochromeShared: Boolean,
) {
    companion object {
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

        /** Null when the icon cannot be read (other profile, no launcher icon, unreadable XML). */
        fun read(pm: PackageManager, pkg: String): AdaptiveInfo? = try {
            val iconId = launcherIconId(pm, pkg)
            if (iconId == 0) null else parse(pm, pkg, iconId)
        } catch (_: Throwable) {
            null
        }

        /**
         * True when the app ships several launcher icons (activity-aliases) and lets the user choose between them in its own
         * settings. HFW then changes the icon being shown right now, not the app's default one.
         */
        fun hasIconChoices(pm: PackageManager, pkg: String): Boolean = try {
            val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(pkg)
            pm.queryIntentActivities(intent, PackageManager.MATCH_DISABLED_COMPONENTS)
                .mapNotNull { it.activityInfo?.icon?.takeIf { id -> id != 0 } }.toSet().size > 1
        } catch (_: Throwable) {
            false
        }

        private fun launcherIconId(pm: PackageManager, pkg: String): Int {
            val component = pm.getLaunchIntentForPackage(pkg)?.component
            val activityIcon = if (component != null) runCatching { pm.getActivityInfo(component, 0).icon }.getOrDefault(0) else 0
            return if (activityIcon != 0) activityIcon else pm.getApplicationInfo(pkg, 0).icon
        }

        private fun parse(pm: PackageManager, pkg: String, iconId: Int): AdaptiveInfo? {
            val res = pm.getResourcesForApplication(pkg)
            val p = try { res.getXml(iconId) } catch (_: Throwable) { return AdaptiveInfo(false, false, false, false, false, false) }
            try {
                var bg = 0
                var fg = 0
                var mono = 0
                var ev = p.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        if (p.depth == 1 && p.name != "adaptive-icon") return AdaptiveInfo(false, false, false, false, false, false)
                        if (p.depth == 2) {
                            val ref = p.getAttributeResourceValue(ANDROID_NS, "drawable", 0)
                            when (p.name) {
                                "background" -> bg = ref
                                "foreground" -> fg = ref
                                "monochrome" -> mono = ref
                            }
                        }
                    }
                    ev = p.next()
                }
                val foreign = bg != 0 && runCatching { !res.getResourceName(bg).startsWith("$pkg:") }.getOrDefault(false)
                val shared = mono != 0 && fg != 0 && runCatching { res.getResourceName(mono) == res.getResourceName(fg) }.getOrDefault(false)
                return AdaptiveInfo(true, fg != 0, bg != 0, foreign, mono != 0, shared)
            } finally {
                runCatching { p.close() }
            }
        }
    }
}
