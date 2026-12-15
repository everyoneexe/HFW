package dev.hfw.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyResetCodecTest {
    @Test fun managerSnapshotRetainsExplicitProfileReset() {
        val data = StateData(
            apps = mapOf("com.app" to AppRule(iconRev = 7L)),
            icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 123L))),
        )
        val json = StateCodec.toJson(data, includeRuntime = false)
        val decoded = StateCodec.fromJson(json, strict = true)!!
        assertEquals(0L, decoded.icons[0]?.get("com.app")?.iconRev)
        assertEquals(123L, decoded.icons[0]?.get("com.app")?.changedAt)
        assertTrue(decoded.apps["com.app"]?.iconRev == 7L)
    }

    @Test fun canonicalHashIncludesDurableResetMarkers() {
        val global = StateData(apps = mapOf("com.app" to AppRule(iconRev = 7L)))
        val withReset = global.copy(icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 100L))))
        assertNotEquals(Canonical.hash(global), Canonical.hash(withReset))
    }
}
