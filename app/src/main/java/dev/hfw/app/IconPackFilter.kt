package dev.hfw.app

/** One start tag of a pack's `appfilter.xml`, already read out of the XML (so the rules below need no Android classes). */
class PackTag(val name: String, val attrs: Map<String, String>)

/** A `<dynamic-clock>`: the drawable that holds the hands and where they rest when drawn still. */
class ClockSpec(val defaultHour: Int, val defaultMinute: Int)

/** What an icon pack declares. Names only; no pixels are read here. */
class IconPackIndex(
    /** Sorted, distinct drawable names. */
    val drawables: List<String>,
    /** "pkg/cls" -> drawable. */
    val byComponent: Map<String, String>,
    /** package -> first drawable declared for any of its components. */
    val byPackage: Map<String, String>,
    /** "pkg/cls" -> drawable prefix of a calendar icon; the day number is appended (prefix + 1 .. prefix + 31). */
    val calendars: Map<String, String>,
    /** drawable name -> clock layout, for clock icons (drawn still; see [IconPackFilter]). */
    val clocks: Map<String, ClockSpec>,
    /** Backgrounds, mask and overlay a launcher puts around apps the pack has no icon for. */
    val back: List<String>,
    val mask: String?,
    val upon: String?,
    val scale: Float,
) {
    val hasWrap: Boolean get() = back.isNotEmpty() || mask != null || upon != null
}

/** Turns the tags of an `appfilter.xml` into an [IconPackIndex]. Pure, so the JVM tests cover it. */
object IconPackFilter {
    private val COMPONENT = Regex("ComponentInfo\\{([^/]+)/([^}]+)\\}")

    fun clean(v: String?): String? =
        v?.removePrefix("@drawable/")?.removePrefix("@mipmap/")?.trim()?.takeIf { it.isNotEmpty() }

    /** "ComponentInfo{pkg/.Cls}" -> "pkg/pkg.Cls"; null for anything else. */
    fun component(raw: String?): String? {
        val m = COMPONENT.find(raw ?: return null) ?: return null
        val pkg = m.groupValues[1]
        var cls = m.groupValues[2]
        if (cls.startsWith(".")) cls = pkg + cls
        return "$pkg/$cls"
    }

    fun parse(filterTags: List<PackTag>, listedDrawables: List<String> = emptyList()): IconPackIndex? {
        val names = HashSet<String>(listedDrawables)
        val byComponent = LinkedHashMap<String, String>()
        val byPackage = LinkedHashMap<String, String>()
        val calendars = LinkedHashMap<String, String>()
        val clocks = LinkedHashMap<String, ClockSpec>()
        val back = ArrayList<String>()
        var mask: String? = null
        var upon: String? = null
        var scale = 1f
        for (t in filterTags) when (t.name) {
            "item" -> {
                val dr = clean(t.attrs["drawable"]) ?: continue
                names.add(dr)
                val comp = component(t.attrs["component"]) ?: continue
                byComponent.putIfAbsent(comp, dr)
                byPackage.putIfAbsent(comp.substringBefore('/'), dr)
            }
            "calendar" -> {
                val prefix = clean(t.attrs["prefix"]) ?: continue
                val comp = component(t.attrs["component"]) ?: continue
                calendars.putIfAbsent(comp, prefix)
                byPackage.putIfAbsent(comp.substringBefore('/'), prefix + "1")
            }
            "dynamic-clock" -> {
                val dr = clean(t.attrs["drawable"]) ?: continue
                names.add(dr)
                clocks[dr] = ClockSpec(t.attrs["defaultHour"]?.toIntOrNull() ?: 10, t.attrs["defaultMinute"]?.toIntOrNull() ?: 10)
            }
            "iconback" -> t.attrs.filterKeys { it.startsWith("img") }.toSortedMap().values.mapNotNullTo(back) { clean(it) }
            "iconmask" -> mask = clean(t.attrs["img1"]) ?: mask
            "iconupon" -> upon = clean(t.attrs["img1"]) ?: upon
            "scale" -> scale = t.attrs["factor"]?.toFloatOrNull()?.takeIf { it in 0.2f..2f } ?: scale
        }
        if (names.isEmpty() && calendars.isEmpty()) return null
        return IconPackIndex(names.sorted(), byComponent, byPackage, calendars, clocks, back, mask, upon, scale)
    }

    /** Today's drawable of a calendar icon, or null when the pack does not list the component as a calendar. */
    fun calendarDrawable(index: IconPackIndex, component: String, dayOfMonth: Int): String? =
        index.calendars[component]?.let { it + dayOfMonth }
}
