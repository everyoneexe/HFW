package dev.hfw.app

import android.content.Context
import android.content.res.Configuration
import dev.hfw.data.ActivityEntry
import dev.hfw.data.ActivityKind
import dev.hfw.data.AppSort
import dev.hfw.data.IconSize
import dev.hfw.data.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Local UI preferences and process-health markers; rule edits do not reach the hook through this class. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)

    private inline fun <reified E : Enum<E>> enumOf(key: String, def: E): E =
        enumValues<E>().getOrElse(sp.getInt(key, def.ordinal)) { def }

    /** The icon pack applied to every app it has an icon for (package name), or null. */
    var defaultPack: String?
        get() = sp.getString("defaultPack", null)
        set(v) = sp.edit().apply { if (v == null) remove("defaultPack") else putString("defaultPack", v) }.apply()
    /** How a flat pack icon gets a background (see [PackStyle]). */
    var packStyle: PackStyle
        get() = enumOf("packStyle", PackStyle.LAUNCHER)
        set(v) = sp.edit().putInt("packStyle", v.ordinal).apply()
    /** What happens to pack icons that are filled tiles when a style gives icons a background. */
    var packTilePolicy: TilePolicy
        get() = enumOf("packTilePolicy", TilePolicy.NEUTRAL)
        set(v) = sp.edit().putInt("packTilePolicy", v.ordinal).apply()
    /** The colour of [PackStyle.FIXED]. */
    /** Icon packs whose icons are drawn on a rounded square tile instead of the launcher's shape. */
    var packSquare: Set<String>
        get() = sp.getString("packSquare", "")!!.split('\n').filter { it.isNotBlank() }.toSet()
        set(v) = sp.edit().putString("packSquare", v.joinToString("\n")).apply()

    var packStyleColor: Int
        get() = sp.getInt("packStyleColor", 0xFF2B2B2B.toInt())
        set(v) = sp.edit().putInt("packStyleColor", v).apply()
    /** Packs asked next, in order, for apps the default pack has no icon for. */
    var fallbackPacks: List<String>
        get() = sp.getString("fallbackPacks", "")!!.split('\n').filter { it.isNotBlank() }
        set(v) = sp.edit().putString("fallbackPacks", v.joinToString("\n")).apply()
    /** Apps the person added as icon packs by hand because HFW did not find them. */
    var manualPacks: Set<String>
        get() = sp.getString("manualPacks", "")!!.split('\n').filter { it.isNotBlank() }.toSet()
        set(v) = sp.edit().putString("manualPacks", v.joinToString("\n")).apply()
    /** Apps the person switched off in the pack list ("userId:pkg"): a bulk apply leaves them alone. */
    var packExcluded: Set<String>
        get() = sp.getString("packExcluded", "")!!.split('\n').filter { it.isNotBlank() }.toSet()
        set(v) = sp.edit().putString("packExcluded", v.joinToString("\n")).apply()
    /** "userId:pkg" -> the pack that supplied that app's icon. Icons chosen by hand are not in here and are never overwritten. */
    var packIcons: Map<String, String>
        get() = sp.getString("packIcons", "")!!.lines().mapNotNull { l -> l.split('\t').takeIf { it.size == 2 && it[0].isNotBlank() }?.let { it[0] to it[1] } }.toMap()
        set(v) = sp.edit().putString("packIcons", v.entries.joinToString("\n") { "${it.key}\t${it.value}" }).apply()

    var themeMode: ThemeMode
        get() = enumOf("theme", ThemeMode.SYSTEM)
        set(v) = sp.edit().putInt("theme", v.ordinal).apply()
    var dynamicColor: Boolean
        get() = sp.getBoolean("dynamic", true)
        set(v) = sp.edit().putBoolean("dynamic", v).apply()
    var amoled: Boolean
        get() = sp.getBoolean("amoled", true)
        set(v) = sp.edit().putBoolean("amoled", v).apply()
    /** Color of the custom palette (ARGB). Used when [palette] is -1. */
    var customColor: Int
        get() = sp.getInt("customColor", 0xFF4F7CAC.toInt())
        set(v) = sp.edit().putInt("customColor", v).apply()
    var palette: Int
        get() = sp.getInt("palette", dev.hfw.ui.theme.Palettes.DEFAULT)
        set(v) = sp.edit().putInt("palette", v).apply()
    var reduceMotion: Boolean
        get() = sp.getBoolean("reduceMotion", false)
        set(v) = sp.edit().putBoolean("reduceMotion", v).apply()
    /** 0 = wide bottom bar (the selected tab shows its label), 1 = compact. */
    var navStyle: Int
        get() = sp.getInt("navStyle", 0)
        set(v) = sp.edit().putInt("navStyle", v).apply()
    var uiScale: Float
        get() = sp.getFloat("scale", 1.0f)
        set(v) = sp.edit().putFloat("scale", v).apply()
    var languageTag: String
        get() = sp.getString("langTag", null) ?: when (sp.getInt("lang", 0)) {
            1 -> "tr"
            2 -> "en"
            else -> ""
        }
        set(v) = sp.edit().putString("langTag", v).apply()
    var iconSize: IconSize
        get() = enumOf("iconSize", IconSize.PX_192)
        set(v) = sp.edit().putInt("iconSize", v.ordinal).apply()
    var advancedMode: Boolean
        get() = sp.getBoolean("advancedMode", false)
        set(v) = sp.edit().putBoolean("advancedMode", v).apply()
    /** Per-user/per-launcher heartbeats and their boot identity; local health evidence only. */
    val legacyIconBoot: String get() = sp.getString("legacyIconBoot", "").orEmpty()
    val legacyIconHeartbeats: Map<String, Long>
        get() = sp.all.filterKeys { it.startsWith("legacyIconHeartbeat_") }.mapValues { it.value as Long }

    fun setLegacyIconHeartbeat(userId: Int, launcher: String, at: Long, bootId: String) {
        sp.edit()
            .putLong("legacyIconHeartbeat_${userId}_$launcher", at)
            .putString("legacyIconBoot", bootId)
            .apply()
    }

    fun clearLegacyIconHeartbeats() {
        val editor = sp.edit()
        legacyIconHeartbeats.keys.forEach { editor.remove(it) }
        editor.remove("legacyIconBoot")
        editor.remove("legacyIconHeartbeat")
        editor.remove("legacyIconLauncher")
        editor.apply()
    }

    /** Master switch: nothing in this app contacts the internet while it is off (default). */
    var networkAccess: Boolean
        get() = sp.getBoolean("networkAccess", false)
        set(v) = sp.edit().putBoolean("networkAccess", v).apply()
    /**
     * True once the setup wizard was finished or skipped. Written synchronously: switching the launcher icon at the end of
     * the wizard restarts the app, and an asynchronous write could be lost with the process.
     */
    var setupDone: Boolean
        get() = sp.getBoolean("setupDone", false)
        set(v) { sp.edit().putBoolean("setupDone", v).commit() }

    /** Writes the setup marker and reports whether Android persisted it. */
    fun saveSetupDone(value: Boolean): Boolean = sp.edit().putBoolean("setupDone", value).commit()

    /** Persists the setup marker and the network answer together; both stay unchanged if the commit fails. */
    fun saveSetupCompletion(networkAccess: Boolean): Boolean =
        sp.edit().putBoolean("setupDone", true).putBoolean("networkAccess", networkAccess).commit()
    /** Launcher icon picked in the wizard that is applied when the app is left (switching it restarts the app); empty = none. */
    var pendingIcon: String
        get() = sp.getString("pendingIcon", "")!!
        set(v) { sp.edit().putString("pendingIcon", v).commit() }
    /** The versionName whose "What's new" notes the person has seen (see WhatsNew). */
    var whatsNewSeenVersion: String
        get() = sp.getString("whatsNewSeenVersion", "") ?: ""
        set(v) { sp.edit().putString("whatsNewSeenVersion", v).commit() }
    /** Hidden feature: the setting row exists once the title was tapped enough times; the switch shows the full name. */
    var fullNameUnlocked: Boolean
        get() = sp.getBoolean("fullNameUnlocked", false)
        set(v) = sp.edit().putBoolean("fullNameUnlocked", v).apply()
    var fullNameOn: Boolean
        get() = sp.getBoolean("fullNameOn", false)
        set(v) = sp.edit().putBoolean("fullNameOn", v).apply()
    /** Ask GitHub once a day whether a newer release exists (see [UpdateChecker]). Off until the person turns it on. */
    var updateCheck: Boolean
        get() = sp.getBoolean("updateCheck", false)
        set(v) = sp.edit().putBoolean("updateCheck", v).apply()
    var updateCheckedAt: Long
        get() = sp.getLong("updateCheckedAt", 0L)
        set(v) = sp.edit().putLong("updateCheckedAt", v).apply()
    /** The newer release found by the last check ("tag\turl"), or empty. */
    var updateFound: String
        get() = sp.getString("updateFound", "")!!
        set(v) = sp.edit().putString("updateFound", v).apply()

    /** Hides and shows HFW itself set from Google Play categories, "userId:pkg" to hidden. Lets them be taken back when the choice changes. */
    var playHides: Map<String, Boolean>
        get() = sp.getString("playHides", "")!!.lines().mapNotNull { l -> l.split('\t').takeIf { it.size == 2 && it[0].isNotBlank() }?.let { it[0] to (it[1] == "1") } }.toMap()
        set(v) = sp.edit().putString("playHides", v.entries.joinToString("\n") { "${it.key}\t${if (it.value) "1" else "0"}" }).apply()

    /** Backend gate only; no UI is wired yet. Offline unless explicitly enabled by a future settings control. */
    var onlineCategories: Boolean
        get() = sp.getBoolean("onlineCategories", false)
        set(v) = sp.edit().putBoolean("onlineCategories", v).apply()

    var showSystemApps: Boolean
        get() = sp.getBoolean("showSystemApps", false)
        set(v) = sp.edit().putBoolean("showSystemApps", v).apply()
    var systemWarningAccepted: Boolean
        get() = sp.getBoolean("systemWarningAccepted", false)
        set(v) = sp.edit().putBoolean("systemWarningAccepted", v).apply()
    var hideSelfWarning: Boolean
        get() = sp.getBoolean("hideSelfWarning", false)
        set(v) = sp.edit().putBoolean("hideSelfWarning", v).apply()
    var sort: AppSort
        get() = enumOf("sort", AppSort.CHANGED_FIRST)
        set(v) = sp.edit().putInt("sort", v.ordinal).apply()

    fun loadActivity(): List<ActivityEntry> = try {
        val a = JSONArray(sp.getString("activity", "[]"))
        (0 until a.length()).mapNotNull {
            val o = a.getJSONObject(it)
            val kind = ActivityKind.entries.getOrNull(o.getInt("k")) ?: return@mapNotNull null
            ActivityEntry(kind, o.getString("p"), o.optString("l"), o.getLong("t"), o.optString("key"))
        }
    } catch (_: Throwable) {
        emptyList()
    }

    fun saveActivity(list: List<ActivityEntry>) {
        val a = JSONArray()
        list.take(20).forEach {
            val obj = JSONObject().put("k", it.kind.ordinal).put("p", it.pkg).put("l", it.label).put("t", it.at)
            if (it.key.isNotEmpty()) obj.put("key", it.key)
            a.put(obj)
        }
        sp.edit().putString("activity", a.toString()).apply()
    }

    /** Applies the chosen language to a context (used from attachBaseContext). */
    fun wrap(base: Context): Context {
        if (android.os.Build.VERSION.SDK_INT >= 33) return base
        val tag = languageTag
        if (tag.isEmpty()) return base
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(Locale.forLanguageTag(tag))
        return base.createConfigurationContext(cfg)
    }
}
