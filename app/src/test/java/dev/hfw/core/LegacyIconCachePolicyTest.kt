package dev.hfw.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyIconCachePolicyTest {
    @Test fun positiveEntrySkipsProviderWithinTtl() {
        assertTrue(LegacyIconCachePolicy.isFresh(1_000L, 1_000L + LegacyIconCachePolicy.POSITIVE_TTL_MS, miss = false))
        assertFalse(LegacyIconCachePolicy.isFresh(1_000L, 1_001L + LegacyIconCachePolicy.POSITIVE_TTL_MS, miss = false))
    }

    @Test fun missingEntryUsesShortNegativeTtl() {
        assertTrue(LegacyIconCachePolicy.isFresh(1_000L, 1_000L + LegacyIconCachePolicy.MISS_TTL_MS, miss = true))
        assertFalse(LegacyIconCachePolicy.isFresh(1_000L, 1_001L + LegacyIconCachePolicy.MISS_TTL_MS, miss = true))
    }

    @Test fun clockMovingBackwardsIsNeverFresh() {
        assertFalse(LegacyIconCachePolicy.isFresh(2_000L, 1_000L, miss = false))
        assertFalse(LegacyIconCachePolicy.isFresh(-1L, 1_000L, miss = false))
    }
}
