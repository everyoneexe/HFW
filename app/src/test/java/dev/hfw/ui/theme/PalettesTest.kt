package dev.hfw.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class PalettesTest {
    @Test fun defaultIsTheHfwPaletteAndComesFirst() {
        assertNotNull(Palettes.list[Palettes.DEFAULT].swatchColors)
        assertEquals(Palettes.DEFAULT, Palettes.displayOrder.first())
    }

    @Test fun displayOrderListsEveryPaletteOnce() {
        assertEquals(Palettes.list.indices.toList(), Palettes.displayOrder.sorted())
    }

    @Test fun everyPaletteBuildsBothSchemes() {
        Palettes.list.forEach { p ->
            Palettes.scheme(p, dark = false)
            Palettes.scheme(p, dark = true)
        }
    }
}
