package dev.hfw.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchCallersTest {
    @Test fun parseKeepsPackagesAndDropsCommentsAndBlanks() {
        val out = SearchCallers.parse(
            listOf("com.a.search", "  com.b.search  # my rom", "", "# only a comment", "   ", "com.a.search")
        )
        assertEquals(setOf("com.a.search", "com.b.search"), out)
    }

    @Test fun parseOfEmptyFileIsEmpty() {
        assertEquals(emptySet<String>(), SearchCallers.parse(emptyList()))
    }
}
