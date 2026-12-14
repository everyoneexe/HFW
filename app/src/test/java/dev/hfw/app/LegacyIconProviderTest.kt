package dev.hfw.app

import dev.hfw.state.Limits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LegacyIconProviderTest {
    @Test fun iconRequestRequiresAnExplicitProfile() {
        assertNull(parseLegacyIconRequest(null))
        assertNull(parseLegacyIconRequest(""))
        assertNull(parseLegacyIconRequest("com.example.app"))
        assertNull(parseLegacyIconRequest(":com.example.app"))
    }

    @Test fun iconRequestRejectsMalformedUsersAndPackages() {
        assertNull(parseLegacyIconRequest("user:com.example.app"))
        assertNull(parseLegacyIconRequest("-1:com.example.app"))
        assertNull(parseLegacyIconRequest("${Limits.MAX_USER_ID + 1}:com.example.app"))
        assertNull(parseLegacyIconRequest("0:"))
        assertNull(parseLegacyIconRequest("0:com/example"))
        assertNull(parseLegacyIconRequest("0:com..example"))
    }

    @Test fun iconRequestKeepsTheRequestedProfileAndPackage() {
        assertEquals(0 to "com.example.app", parseLegacyIconRequest("0:com.example.app"))
        assertEquals(10 to "com.example.work_app", parseLegacyIconRequest("10:com.example.work_app"))
        assertEquals(Limits.MAX_USER_ID to "com.example.app", parseLegacyIconRequest("${Limits.MAX_USER_ID}:com.example.app"))
    }
}
