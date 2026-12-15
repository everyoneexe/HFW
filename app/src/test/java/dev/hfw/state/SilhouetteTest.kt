package dev.hfw.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SilhouetteTest {
    private val w = 40
    private val h = 40

    private fun plane(draw: (Int, Int) -> Int) = IntArray(w * h) { draw(it % w, it / w) }

    @Test
    fun softShadowIsDroppedAndTheBodyKept() {
        val a = plane { x, y ->
            when {
                x in 10..29 && y in 10..24 -> 255 // body
                x in 10..29 && y in 25..28 -> 60 // soft shadow under it
                else -> 0
            }
        }
        val m = Silhouette.mask(a, w, h)
        assertEquals(255, m[17 * w + 20])
        assertTrue("shadow must not survive", m[27 * w + 20] < 20)
        assertEquals(0, m[2 * w + 2])
    }

    @Test
    fun aHairlineSeamIsClosed() {
        val a = plane { x, y ->
            when {
                x in 8..31 && y in 8..17 -> 255 // flap
                x in 8..31 && y in 20..32 -> 255 // body, a 2 px gap above it
                else -> 0
            }
        }
        val m = Silhouette.mask(a, w, h)
        assertTrue("the gap must be filled", m[18 * w + 20] > 230)
        assertTrue("the gap must be filled", m[19 * w + 20] > 230)
        assertEquals(0, m[3 * w + 3])
    }

    @Test
    fun aWideGapStaysOpen() {
        val a = plane { x, y ->
            when {
                x in 4..14 && y in 10..30 -> 255
                x in 25..35 && y in 10..30 -> 255
                else -> 0
            }
        }
        val m = Silhouette.mask(a, w, h)
        assertEquals(0, m[20 * w + 20])
    }

    @Test
    fun aShapeTouchingTheEdgeIsNotEaten() {
        val a = plane { x, _ -> if (x < 12) 255 else 0 }
        val m = Silhouette.mask(a, w, h)
        assertEquals(255, m[20 * w + 0])
        assertEquals(255, m[0 * w + 0])
    }
}
