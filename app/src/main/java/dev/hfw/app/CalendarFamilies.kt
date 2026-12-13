package dev.hfw.app

/**
 * Icon packs that draw a calendar icon for every day of the month name them alike: `calendar_1` … `calendar_31`, or with
 * two-digit days. A family is such a series, given as a format string for [String.format] taking the day (`calendar_%d`).
 */
object CalendarFamilies {
    private val DAYED = Regex("^(.*?)(\\d{1,2})$")

    /** Every family in [drawables]: the names carry a day of the month for at least 28 different days, 28 to 31 among them. */
    fun detect(drawables: List<String>): List<String> {
        val days = HashMap<String, MutableSet<Int>>()
        val padded = HashSet<String>()
        for (name in drawables) {
            val m = DAYED.matchEntire(name) ?: continue
            val prefix = m.groupValues[1]
            if (prefix.isEmpty() || !prefix.any { it.isLetter() }) continue
            val digits = m.groupValues[2]
            val day = digits.toInt()
            if (day !in 1..31) continue
            days.getOrPut(prefix) { HashSet() }.add(day)
            if (digits.length == 2 && digits[0] == '0') padded.add(prefix)
        }
        return days.filter { (_, set) -> set.size >= 28 && (28..31).all { it in set } }
            .keys.map { it.replace("%", "%%") + if (it in padded) "%02d" else "%d" }.sorted()
    }

    fun nameFor(format: String, day: Int): String = String.format(java.util.Locale.ROOT, format, day)
}
