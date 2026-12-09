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
