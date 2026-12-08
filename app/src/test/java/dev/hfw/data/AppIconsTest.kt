package dev.hfw.data

import java.io.File
import kotlin.math.pow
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
        assertTrue("40 to 60 icons, got ${AppIcons.all.size}", AppIcons.all.size in 40..60)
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
    fun everyBackgroundHasItsBaseIcon() {
        for (b in AppIcons.backgrounds) {
            val base = AppIcons.of(b, b.baseMark)
            assertTrue("${b.id} base icon", base != null)
            assertEquals(b.id, base!!.id)
            // a mark without an icon on this background is off in the picker, never a missing alias
            for (m in IconMark.entries) {
                val icon = AppIcons.of(b, m)
                if (icon != null) assertEquals(m, icon.mark)
            }
        }
    }

    @Test
    fun textReadsOnItsBackground() {
        fun lum(c: Int): Double {
            fun ch(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * ch((c shr 16) and 255) + 0.7152 * ch((c shr 8) and 255) + 0.0722 * ch(c and 255)
        }
        for (i in AppIcons.all) {
            val need = if (i.mark == IconMark.OPAL) 2.2 else 3.0
            for (m in i.markColors) {
                val a = lum(i.bg); val b = lum(m)
                val ratio = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
                assertTrue("${i.id} contrast $ratio", ratio >= need)
            }
        }
    }

    @Test
    fun nameAddsTheMarkOnlyWhenItIsNotTheBaseOne() {
        val plum = AppIcons.default
        assertEquals("Plum", plum.name)
        val white = AppIcons.of(plum.background, IconMark.WHITE)!!
        assertEquals("Plum \u00b7 White", white.name)
    }

    @Test
    fun unknownIdFallsBackToDefault() {
        assertEquals(AppIcons.default, AppIcons.byId("nope"))
        assertEquals(AppIcons.default, AppIcons.byId(null))
    }
}
