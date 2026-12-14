package dev.hfw.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppCatalogTest {
    @Test fun originalIconFallbackIsLimitedToTheManagersOwnProfile() {
        assertEquals("com.example.app", ownProfileIconFallbackPackage("0:com.example.app", ownUser = 0))
        assertNull(ownProfileIconFallbackPackage("10:com.example.app", ownUser = 0))

        assertEquals("com.example.app", ownProfileIconFallbackPackage("10:com.example.app", ownUser = 10))
        assertNull(ownProfileIconFallbackPackage("0:com.example.app", ownUser = 10))
    }
}
