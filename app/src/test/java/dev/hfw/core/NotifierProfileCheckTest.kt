package dev.hfw.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotifierProfileCheckTest {
    private val cookie = Any()
    private val listeningUser = Any()
    private val target = Any()

    @Test fun android11To14UseCookieUserAsListeningProfile() {
        val args = Notifier.profileCheckArguments(34, cookie, listeningUser, target, "onPackageChanged")

        assertArrayEquals(arrayOf(listeningUser, target, "onPackageChanged"), args)
    }

    @Test fun android15PlusUseCookieAsFirstArgument() {
        val args = Notifier.profileCheckArguments(35, cookie, null, target, "onPackageAdded")

        assertArrayEquals(arrayOf(cookie, target, "onPackageAdded"), args)
    }

    @Test fun legacyCheckFailsClosedWhenCookieUserCannotBeRead() {
        assertNull(Notifier.profileCheckArguments(34, cookie, null, target, "onPackageChanged"))
    }
}
