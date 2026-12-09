package dev.hfw.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageKindTest {
    @Test
    fun opaqueImageIsAPicture() {
        assertTrue(ImageKind.isPicture(IntArray(4096) { 255 }))
    }

    @Test
    fun transparentRoomMakesItAnIcon() {
        // a quarter of the pixels clear, like a logo on a transparent canvas
        assertFalse(ImageKind.isPicture(IntArray(4096) { if (it % 4 == 0) 0 else 255 }))
    }

    @Test
    fun aFewClearEdgePixelsStillMeanPicture() {
        // anti-aliased rounded corners of a photo: well under 2 percent
        assertTrue(ImageKind.isPicture(IntArray(4096) { if (it < 20) 0 else 255 }))
    }

    @Test
    fun emptyIsNotAPicture() {
        assertFalse(ImageKind.isPicture(IntArray(0)))
    }
}

class IconPlanTest {
    private fun plan(opaque: Boolean, fit: Boolean = false, bg: Boolean = false, themed: Boolean = false, icon: Boolean = true) =
        IconPlan.decide(opaque, fit, bg, themed, icon)

    @Test
    fun plainPictureStaysFlat() {
        assertTrue(plan(opaque = true) == IconPlan.Kind.FLAT)
    }

    @Test
    fun anythingElseIsLayered() {
        assertTrue(plan(opaque = false) == IconPlan.Kind.LAYERED)
        assertTrue(plan(opaque = true, fit = true) == IconPlan.Kind.LAYERED)
        assertTrue(plan(opaque = true, bg = true) == IconPlan.Kind.LAYERED)
        assertTrue(plan(opaque = true, themed = true) == IconPlan.Kind.LAYERED)
        assertTrue(plan(opaque = true, icon = false) == IconPlan.Kind.LAYERED)
    }
}
