package app.obsitime

import app.obsitime.data.DayStart
import app.obsitime.data.Hm
import app.obsitime.data.SettingChoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

/** Typed times work both ways on every phone; what is stored stays 24-hour. */
class HmParseTest {
    private val us = Locale.US

    @Test fun twentyFourHour() {
        assertEquals(14 * 60 + 5, Hm.parse("14:05", us))
        assertEquals(9 * 60, Hm.parse("9", us))
        assertEquals(4 * 60 + 30, Hm.parse("4.30", us))
        assertNull(Hm.parse("24:00", us))
        assertNull(Hm.parse("9:60", us))
        assertNull(Hm.parse("soon", us))
    }

    @Test fun twelveHour() {
        assertEquals(14 * 60 + 5, Hm.parse("2:05 PM", us))
        assertEquals(14 * 60 + 5, Hm.parse("2:05pm", us))
        assertEquals(14 * 60, Hm.parse("2p", us))
        assertEquals(7 * 60, Hm.parse("7 a.m.", us))
        assertEquals(0, Hm.parse("12:00 AM", us))
        assertEquals(12 * 60, Hm.parse("12 PM", us))
        assertNull(Hm.parse("13:00 PM", us))
        assertNull(Hm.parse("0:30 AM", us))
    }

    @Test fun whatTheRowShowsReadsBack() {
        // The 12-hour hint and value a row shows parse back to the stored 24-hour text.
        assertEquals("19:00", SettingChoices.clockOrNull(Hm.of(19 * 60, h24 = false, locale = us)))
        assertEquals("06:30-22:30", SettingChoices.awakeOrNull(Hm.span("06:30-22:30", h24 = false, locale = us)))
        assertEquals("06:30-22:30", SettingChoices.awakeOrNull(Hm.span("06:30-22:30", h24 = true, locale = us)))
        assertEquals("19:00", Hm.ofText("19:00", h24 = true, locale = us))
        assertEquals("7:00 PM", Hm.ofText("19:00", h24 = false, locale = us))
        assertEquals("", Hm.ofText("", h24 = false, locale = us))
        assertEquals("04:30", DayStart.clean("4:30 AM"))
        assertNull(DayStart.clean("4:30 PM"))
    }
}
