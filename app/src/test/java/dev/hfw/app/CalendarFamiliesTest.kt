package dev.hfw.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarFamiliesTest {
    private fun series(prefix: String, pad: Boolean = false, to: Int = 31) =
        (1..to).map { prefix + if (pad) "%02d".format(it) else it.toString() }

    @Test
    fun findsPlainAndPaddedSeries() {
        val names = series("calendar_") + series("cal_", pad = true) + listOf("camera", "icon_5")
        assertEquals(listOf("cal_%02d", "calendar_%d"), CalendarFamilies.detect(names))
    }

    @Test
    fun incompleteSeriesIsNotACalendar() {
        assertTrue(CalendarFamilies.detect(series("calendar_", to = 27)).isEmpty())
        assertTrue(CalendarFamilies.detect(series("page_", to = 12)).isEmpty())
        assertTrue(CalendarFamilies.detect(series("calendar_").filterNot { it == "calendar_30" }).isEmpty())
    }

    @Test
    fun namesComeBackWithTheDay() {
        assertEquals("calendar_7", CalendarFamilies.nameFor("calendar_%d", 7))
        assertEquals("cal_07", CalendarFamilies.nameFor("cal_%02d", 7))
        assertEquals("a%b_9", CalendarFamilies.nameFor("a%%b_%d", 9))
    }
}
