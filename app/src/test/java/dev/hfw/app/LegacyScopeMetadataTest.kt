package dev.hfw.app

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyScopeMetadataTest {
    private val legacyConsumers = listOf(
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.miui.home",
        "com.teslacoilsw.launcher",
        "app.lawnchair",
        "com.android.settings",
    )

    @Test fun vectorRecommendedScopeContainsEveryLegacyConsumer() {
        val scope = File("src/main/resources/META-INF/xposed/scope.list").readLines().map { it.trim() }.toSet()
        assertTrue("android" in scope)
        assertTrue("system" in scope)
        for (pkg in legacyConsumers) assertTrue("$pkg is not recommended by Vector", pkg in scope)
    }

    @Test fun legacyManifestRecommendationsRemainApiQualified() {
        val legacy = File("src/main/res/values/arrays.xml").readText()
        val modern = File("src/main/res/values-v34/arrays.xml").readText()
        for (pkg in legacyConsumers) {
            assertTrue("$pkg is missing from the legacy resource", "<item>$pkg</item>" in legacy)
            assertFalse("$pkg must not be recommended by the Android 14 legacy resource", "<item>$pkg</item>" in modern)
        }
        assertTrue("<item>system</item>" in modern)
    }
}
