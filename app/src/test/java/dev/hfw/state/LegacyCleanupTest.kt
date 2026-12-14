package dev.hfw.state

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyCleanupTest {
    @Test fun uninstallCleanupDoesNotCreateDurableReset() {
        val before = StateData(apps = mapOf("com.app" to AppRule(iconRev = 7L)))
        val cleaned = Reducer.reduce(before, listOf(Op.Icon("com.app", 0L, 10, cleanup = true)), System.currentTimeMillis())
        assertNull(cleaned.data.icons[10]?.get("com.app"))
        assertTrue(cleaned.data.apps["com.app"]?.iconRev == 7L)

        val decoded = OpCodec.decodeOps(OpCodec.encodeOps(listOf(Op.Icon("com.app", 0L, 10, cleanup = true))))!!.single() as Op.Icon
        assertTrue(decoded.cleanup)
        assertTrue(decoded.rev == 0L && decoded.user == 10)
    }
}
