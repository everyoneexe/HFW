package dev.hfw.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The catalog is generated (scripts/gen_icons.py); these tests keep it in step with the manifest and resources. */
class AppIconsTest {
    private val manifest = File("src/main/AndroidManifest.xml").readText()
    private val res = File("src/main/res")

    @Test
    fun idsAndAliasesAreUnique() {
        assertEquals(AppIcons.all.size, AppIcons.all.map { it.id }.toSet().size)
        assertEquals(AppIcons.all.size, AppIcons.all.map { it.aliasClass }.toSet().size)
        assertEquals(25, AppIcons.backgrounds.size)
        assertTrue("25 backgrounds x 3 marks, got ${AppIcons.all.size}", AppIcons.all.size == 75)
        assertEquals(".LauncherDefault", AppIcons.default.aliasClass)
    }

    @Test
    fun everyIconHasAliasAndResources() {
        for (i in AppIcons.all) {
            assertTrue("alias ${i.aliasClass} missing from the manifest", "android:name=\"${i.aliasClass}\"" in manifest)
            assertTrue("adaptive icon ${i.id}", File(res, "mipmap-anydpi-v26/ic_launcher_${i.id}.xml").exists())
            assertTrue("foreground ${i.id}", File(res, "drawable/ic_launcher_fg_${i.mark.name.lowercase()}.xml").exists())
            assertTrue("background ${i.id}", File(res, "drawable/ic_launcher_background_${i.background.id}.xml").exists())
        }
        // only the default entry starts enabled, the rest are switched on by the app
        assertEquals(1, Regex("android:enabled=\"true\"").findAll(manifest.substringAfter("GENERATED-ALIASES-BEGIN")).count())
    }

    @Test
    fun everyBackgroundTakesEveryMark() {
        for (b in AppIcons.backgrounds) {
            for (m in IconMark.entries) assertEquals(m, AppIcons.of(b, m).mark)
            // the base icon keeps the bare id, so a choice made in an earlier release still resolves
            assertEquals(b.id, AppIcons.of(b, b.baseMark).id)
        }
    }

    @Test
    fun defaultIsOpalOnLightGray() {
        assertEquals(0xFFEEEEEE.toInt(), AppIcons.default.bg)
        assertEquals(IconMark.OPAL, AppIcons.default.mark)
    }

    @Test
    fun everyNameIsAStringResource() {
        val names = File(res, "values/icon_names.xml").readText()
        for (b in AppIcons.backgrounds) assertTrue("icon_bg_${b.id}", "name=\"icon_bg_${b.id}\"" in names)
        for (m in IconMark.entries) assertTrue("icon_mark_${m.name.lowercase()}", "name=\"icon_mark_${m.name.lowercase()}\"" in names)
        assertTrue("name=\"icon_name_with_mark\"" in names)
        // one string per background, not per icon
        assertEquals(AppIcons.backgrounds.size, Regex("name=\"icon_bg_").findAll(names).count())
    }

    @Test
    fun unknownIdFallsBackToDefault() {
        assertEquals(AppIcons.default, AppIcons.byId("nope"))
        assertEquals(AppIcons.default, AppIcons.byId(null))
    }
}
