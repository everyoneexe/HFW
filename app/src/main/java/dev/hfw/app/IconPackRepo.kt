package dev.hfw.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** An installed icon pack (ADW / Nova / Go / Apex / Lawnchair style). */
data class IconPackInfo(val pkg: String, val label: String)

/**
 * One pack icon, split into what HFW's three rows take. An adaptive drawable gives [foreground], [background] (an image or a
 * plain [backgroundColor]) and, on Android 13+, a [monochrome] layer; anything else comes as one [flat] picture.
 */
class PackIcon(
    val flat: Bitmap?,
    val foreground: Bitmap?,
    val background: Bitmap?,
    val backgroundColor: Int?,
    val monochrome: Bitmap?,
)

/** The files of a [PackIcon] written for the Change icon sheet (it works with file addresses, like gallery picks). */
class PackIconFiles(val flat: Uri?, val foreground: Uri?, val background: Uri?, val backgroundColor: Int?, val monochrome: Uri?) {
    val adaptive: Boolean get() = foreground != null
}

/** Finds icon packs and reads icons out of them. Pure reading: no pack is modified and none of its code runs. */
class IconPackRepo(private val ctx: Context) {
    private val pm: PackageManager get() = ctx.packageManager
    private val cache = ConcurrentHashMap<String, Pair<Long, IconPackIndex>>()

    /** Packs that answer a known theme intent and hold a readable appfilter (a pack without one has no icons to offer). */
    /** Packs the person added by hand; the picker of the Change icon sheet reads them from here. */
    @Volatile
    var manualPacks: Set<String> = emptySet()

    fun installedPacks(manual: Set<String> = manualPacks): List<IconPackInfo> {
        val seen = LinkedHashMap<String, IconPackInfo>()
        for (action in ACTIONS) {
            val list = try { pm.queryIntentActivities(Intent(action), 0) } catch (_: Throwable) { emptyList() }
            for (ri in list) {
                val ai = ri.activityInfo?.applicationInfo ?: continue
                if (ai.packageName == ctx.packageName || ai.packageName in seen) continue
                seen[ai.packageName] = IconPackInfo(ai.packageName, ai.loadLabel(pm).toString())
            }
        }
        // packs the person added by hand, kept only while they are installed and still readable
        for (pkg in manual) {
            if (pkg in seen || pkg == ctx.packageName) continue
            val label = try { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() } catch (_: Throwable) { continue }
            if (index(pkg) != null) seen[pkg] = IconPackInfo(pkg, label)
        }
        return seen.values.sortedBy { it.label.lowercase() }
    }

    /** True when [pkg] holds a readable icon list, whatever intents it answers to. */
    fun isReadablePack(pkg: String): Boolean = index(pkg) != null

    /** Launcher apps installed on the device, for choosing a pack by hand. */
    fun installedApps(): List<IconPackInfo> = try {
        pm.getInstalledApplications(0).filter { it.packageName != ctx.packageName }
            .map { IconPackInfo(it.packageName, it.loadLabel(pm).toString()) }
            .sortedBy { it.label.lowercase() }
    } catch (_: Throwable) { emptyList() }

    fun index(pack: String): IconPackIndex? {
        val stamp = try { pm.getPackageInfo(pack, 0).lastUpdateTime } catch (_: Throwable) { return null }
        cache[pack]?.let { if (it.first == stamp) return it.second }
        val built = try { build(pack) } catch (_: Throwable) { null } ?: return null
        cache[pack] = stamp to built
        return built
    }

    private fun build(pack: String): IconPackIndex? {
        val res = pm.getResourcesForApplication(pack)
        val tags = readTags(res, pack, "appfilter")
        val listed = readTags(res, pack, "drawable").filter { it.name == "item" }.mapNotNull { IconPackFilter.clean(it.attrs["drawable"]) }
        return IconPackFilter.parse(tags, listed)
    }

    /** res/xml/<name> first, then assets/<name>.xml (the two places packs keep these files). */
    private fun readTags(res: Resources, pack: String, name: String): List<PackTag> {
        val out = ArrayList<PackTag>()
        val id = res.getIdentifier(name, "xml", pack)
        var stream: java.io.InputStream? = null
        val parser: XmlPullParser = if (id != 0) {
            try { res.getXml(id) } catch (_: Throwable) { return out }
        } else {
            try {
                val s = res.assets.open("$name.xml")
                stream = s
                Xml.newPullParser().also { it.setInput(s, null) }
            } catch (_: Throwable) {
                runCatching { stream?.close() }
                return out
            }
        }
        try {
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue
                val attrs = HashMap<String, String>()
                for (i in 0 until parser.attributeCount) attrs[parser.getAttributeName(i)] = parser.getAttributeValue(i)
                out.add(PackTag(parser.name, attrs))
            }
        } catch (_: Throwable) {
            // a half-readable file still gives what was read
        } finally {
            (parser as? XmlResourceParser)?.close()
            runCatching { stream?.close() }
        }
        return out
    }

    /** The launcher components of [pkg] as "pkg/cls". */
    private fun componentsOf(pkg: String): List<String> = try {
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg), 0)
            .mapNotNull { it.activityInfo?.let { a -> "${a.packageName}/${a.name}" } }
    } catch (_: Throwable) { emptyList() }

    /** The icon this pack has for [pkg]: its component first, then the package. */
    fun suggestion(pack: String, pkg: String): String? {
        val idx = index(pack) ?: return null
        for (c in componentsOf(pkg)) idx.byComponent[c]?.let { return it }
        return idx.byPackage[pkg]
    }

    fun drawable(pack: String, name: String): Drawable? = try {
        val res = pm.getResourcesForApplication(pack)
        var id = res.getIdentifier(name, "drawable", pack)
        if (id == 0) id = res.getIdentifier(name, "mipmap", pack)
        if (id == 0) null else res.getDrawable(id, null)
    } catch (_: Throwable) { null }

    private fun draw(d: Drawable, px: Int): Bitmap? = try {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, px, px)
        d.draw(Canvas(bmp))
        bmp
    } catch (_: Throwable) { null }

    /** A square preview of a pack icon, transparent room kept. Adaptive icons come out as the launcher would show them. */
    fun render(pack: String, name: String, px: Int): Bitmap? = drawable(pack, name)?.let { draw(it, px) }

    /** Splits a pack icon into the layers HFW's rows take. Layers are [px] square (a layer is 108 dp, so 432 px is 4x). */
    fun layers(pack: String, name: String, px: Int = IconCodec.LAYER_PX): PackIcon? {
        val d = drawable(pack, name) ?: return null
        if (Build.VERSION.SDK_INT >= 26 && d is AdaptiveIconDrawable) {
            val fg = d.foreground?.let { draw(it, px) }
            val bgDrawable = d.background
            val color = (bgDrawable as? ColorDrawable)?.color
            val bg = if (color == null) bgDrawable?.let { draw(it, px) } else null
            val mono = if (Build.VERSION.SDK_INT >= 33) d.monochrome?.let { draw(it, px) } else null
            if (fg != null) return PackIcon(null, fg, bg, color, mono)
        }
        val flat = draw(d, px) ?: return null
        return PackIcon(flat, null, null, null, null)
    }

    /** Writes the layers as PNG files in the cache folder; the sheet decodes them like any gallery pick. */
    fun export(pack: String, name: String): PackIconFiles? {
        val icon = layers(pack, name) ?: return null
        val dir = File(ctx.cacheDir, "iconpack").apply { mkdirs() }
        // a fresh set per pick: the previous one may still be on screen
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 10 * 60_000L }?.forEach { it.delete() }
        val stamp = System.nanoTime()
        fun save(b: Bitmap?, part: String): Uri? {
            b ?: return null
            val f = File(dir, "${stamp}_$part.png")
            return try {
                f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Uri.fromFile(f)
            } catch (_: Throwable) { null } finally { b.recycle() }
        }
        // a layer that cannot be saved must not be handed on as if the icon had none
        val wantFlat = icon.flat != null
        val wantFg = icon.foreground != null
        val wantBg = icon.background != null
        val wantMono = icon.monochrome != null
        val files = PackIconFiles(
            save(icon.flat, "flat"), save(icon.foreground, "fg"), save(icon.background, "bg"),
            icon.backgroundColor, save(icon.monochrome, "mono"),
        )
        if ((wantFlat && files.flat == null) || (wantFg && files.foreground == null) ||
            (wantBg && files.background == null) || (wantMono && files.monochrome == null)
        ) return null
        return files
    }

    companion object {
        val ACTIONS = listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.gau.go.launcherex.theme",
            "org.adw.launcher.icons.ACTION_PICK_ICON",
            "com.anddoes.launcher.THEME",
            "app.lawnchair.icons.THEME",
        )
    }
}
