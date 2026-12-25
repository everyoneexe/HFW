package dev.hfw.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FlatIconInsetTest {
    @Test fun squareIconFillsTheVisibleTwoThirds() {
        assertEquals(FlatIconInset(288, 48, 48, 240, 240), FlatIconInset.of(192, 192))
    }

    @Test fun largeAndTinyIconsStayWithinTheCanvasLimits() {
        assertEquals(FlatIconInset(432, 72, 72, 360, 360), FlatIconInset.of(4000, 4000))
        assertEquals(FlatIconInset(108, 18, 18, 90, 90), FlatIconInset.of(1, 1))
    }

    @Test fun otherShapesKeepTheirProportionsAndStayCentred() {
        assertEquals(FlatIconInset(288, 48, 96, 240, 192), FlatIconInset.of(192, 96))
    }

    @Test fun emptyPicturesAreRejected() {
        assertNull(FlatIconInset.of(0, 10))
        assertNull(FlatIconInset.of(10, -1))
    }
}
