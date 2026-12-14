package dev.hfw.app

import dev.hfw.state.Op
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class LegacyQueueOverflowTest {
    @Test fun refreshSurvivesPendingQueueOverflowFallback() {
        val dir = Files.createTempDirectory("hfw-refresh-overflow").toFile()
        try {
            val store = RuleStore(dir)
            val edits = (0 until 512).map { Op.Hide(0, "com.app$it", true) }
            assertTrue(store.apply(edits))
            assertTrue(store.apply(listOf(Op.Refresh(listOf("com.app"), true))))

            val queued = store.batch(1_000, 2_000_000)
            assertTrue(queued.any { it is Op.Replace })
            assertTrue(queued.any { it is Op.Refresh && it.force && "com.app" in it.pkgs })
        } finally {
            dir.deleteRecursively()
        }
    }
}
