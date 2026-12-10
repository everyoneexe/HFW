package dev.hfw.app

import dev.hfw.state.Limits
import dev.hfw.state.Op
import dev.hfw.state.StateCodec
import dev.hfw.state.StateData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class RuleStoreTest {
    @Test fun restoreRejectsRulesThatCannotFitTheHookBeforeCommitting() {
        val dir = Files.createTempDirectory("hfw-rules-limit").toFile()
        try {
            val store = RuleStore(dir)
            assertTrue(store.apply(listOf(Op.Name("com.keep", "Keep"))))
            val before = store.hash()
            val pending = store.pendingCount
            val hide = LinkedHashMap<String, Boolean>(Limits.MAX_PACKAGES)
            val scopes = LinkedHashMap<String, Int>(Limits.MAX_PACKAGES)
            for (i in 0 until Limits.MAX_PACKAGES) {
                val pkg = "com.example.${"p".repeat(180)}.$i"
                hide[pkg] = true
                scopes[pkg] = 1
            }
            val imported = StateData(hide = mapOf(0 to hide), hideScopes = mapOf(0 to scopes))
            assertTrue(StateCodec.encodeText(imported, includeRuntime = false).toByteArray().size > Limits.MAX_RULES_BYTES)

            assertNull(store.restoreBackup(imported, emptyMap()))
            assertEquals(before, store.hash())
            assertEquals(pending, store.pendingCount)
        } finally {
            dir.deleteRecursively()
        }
    }
}
