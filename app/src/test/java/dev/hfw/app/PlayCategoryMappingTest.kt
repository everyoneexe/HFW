package dev.hfw.app

import dev.hfw.state.HideCategory
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayCategoryMappingTest {
    @Test fun liveObservedPlayCodesMapToHfwMasks() {
        val expected = mapOf(
            "SOCIAL" to HideCategory.SOCIAL,
            "MUSIC_AND_AUDIO" to HideCategory.AUDIO,
            "TRAVEL_AND_LOCAL" to HideCategory.MAPS,
            "VIDEO_PLAYERS" to HideCategory.VIDEO,
            "COMMUNICATION" to HideCategory.SOCIAL,
            "GAME_STRATEGY" to HideCategory.GAME,
        )
        for ((label, mask) in expected) assertEquals(label, mask, PlayCategoryMapping.maskFor(label))
    }

    @Test fun directApplicationCategoriesMapToHfwMasks() {
        val expected = mapOf(
            "Social" to HideCategory.SOCIAL,
            "Productivity" to HideCategory.PRODUCTIVITY,
            "Music & Audio" to HideCategory.AUDIO,
            "Video Players & Editors" to HideCategory.VIDEO,
            "Photography" to HideCategory.IMAGE,
            "Maps & Navigation" to HideCategory.MAPS,
            "News & Magazines" to HideCategory.NEWS,
        )
        for ((label, mask) in expected) assertEquals(label, mask, PlayCategoryMapping.maskFor(label))
    }

    @Test fun reviewedGameLabelsMapToGame() {
        for (label in listOf("Action", "Role Playing", "Strategy", "Puzzle", "Games", "GAME_STRATEGY", "GAME_SPORTS")) {
            assertEquals(label, HideCategory.GAME, PlayCategoryMapping.maskFor(label))
        }
    }

    @Test fun ambiguousBlankAndUnknownLabelsStayUnclassified() {
        for (label in listOf(null, "", "   ", "Tools", "Sports", "Music", "Educational", "Entertainment", "Not a category")) {
            assertEquals("label=$label", 0, PlayCategoryMapping.maskFor(label))
        }
    }

    @Test fun normalizationDoesNotDependOnCaseOrRepeatedWhitespace() {
        assertEquals(HideCategory.SOCIAL, PlayCategoryMapping.maskFor("  SoCiAl \t"))
        assertEquals(HideCategory.MAPS, PlayCategoryMapping.maskFor("Maps &   Navigation"))
    }
}
