package dev.hfw.app

import dev.hfw.state.HideCategory
import java.util.Locale

/** Explicit Play category codes and US-English labels that have a reviewed HFW mapping. */
object PlayCategoryMapping {
    private val whitespace = Regex("\\s+")

    private val labels = buildMap<String, Int> {
        put("SOCIAL", HideCategory.SOCIAL)
        // Communication covers messaging apps such as Telegram in the HFW Social bucket.
        put("COMMUNICATION", HideCategory.SOCIAL)
        put("PRODUCTIVITY", HideCategory.PRODUCTIVITY)
        put("MUSIC_AND_AUDIO", HideCategory.AUDIO)
        put("MUSIC & AUDIO", HideCategory.AUDIO)
        put("VIDEO_PLAYERS", HideCategory.VIDEO)
        put("VIDEO_PLAYERS_AND_EDITORS", HideCategory.VIDEO)
        put("VIDEO PLAYERS & EDITORS", HideCategory.VIDEO)
        put("PHOTOGRAPHY", HideCategory.IMAGE)
        put("MAPS_AND_NAVIGATION", HideCategory.MAPS)
        // Play uses this broader bucket for Google Maps; HFW's closest category is Maps.
        put("TRAVEL_AND_LOCAL", HideCategory.MAPS)
        put("MAPS & NAVIGATION", HideCategory.MAPS)
        put("NEWS_AND_MAGAZINES", HideCategory.NEWS)
        put("NEWS & MAGAZINES", HideCategory.NEWS)

        // Human-readable game labels are accepted as a fallback. Ambiguous bare labels such as
        // Sports, Music and Educational deliberately stay unclassified.
        listOf(
            "GAME", "GAMES", "ACTION", "ADVENTURE", "ARCADE", "BOARD", "CARD", "CASINO",
            "CASUAL", "PUZZLE", "RACING", "ROLE PLAYING", "SIMULATION", "STRATEGY", "TRIVIA", "WORD",
        ).forEach { put(it, HideCategory.GAME) }
    }

    fun maskFor(categoryName: String?): Int {
        val normalized = categoryName
            ?.trim()
            ?.replace(whitespace, " ")
            ?.uppercase(Locale.US)
            ?: return 0
        // WebPlayClient currently returns canonical codes such as GAME_STRATEGY. The prefix
        // distinguishes game subcategories from ambiguous app labels like Sports or Music.
        if (normalized == "GAME" || normalized.startsWith("GAME_")) return HideCategory.GAME
        return labels[normalized] ?: 0
    }
}
