package dev.hfw.app

import dev.hfw.state.Limits
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesProviderTest {
    @Test fun unusableIconsAreRejectedBeforeCreatingABinderReply() {
        assertFalse(isRulesProviderIconUsable(ByteArray(0), rev = 1L))
        assertFalse(isRulesProviderIconUsable(ByteArray(1), rev = 0L))
        assertFalse(isRulesProviderIconUsable(ByteArray(1), rev = -1L))
        assertFalse(isRulesProviderIconUsable(ByteArray(Limits.MAX_ICON_BYTES + 1), rev = 1L))
        assertTrue(isRulesProviderIconUsable(ByteArray(1), rev = 1L))
        assertTrue(isRulesProviderIconUsable(ByteArray(Limits.MAX_ICON_BYTES), rev = 1L))
    }
}
