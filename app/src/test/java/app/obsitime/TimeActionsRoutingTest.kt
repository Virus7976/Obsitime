package app.obsitime

import app.obsi.core.time.TimeSettings
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeActions.Act
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure routing behind every notification, widget and alarm tap. */
class TimeActionsRoutingTest {
    private fun ex(vararg p: Pair<String, String?>) = mapOf(*p)

    @Test fun startNeedsAPath() {
        assertEquals(Act.Start("School/Math"), TimeActions.route(TimeActions.START, ex(TimeActions.EXTRA_PATH to " School / Math ")))
        assertNull(TimeActions.route(TimeActions.START, ex(TimeActions.EXTRA_PATH to "  ")))
        assertNull(TimeActions.route(TimeActions.START, emptyMap()))
    }

    @Test fun startAgoIsClamped() {
        assertEquals(Act.Start("Eat", 15), TimeActions.route(TimeActions.START, ex(TimeActions.EXTRA_PATH to "Eat", TimeActions.EXTRA_AGO to "15")))
        assertEquals(Act.Start("Eat", 1440), TimeActions.route(TimeActions.START, ex(TimeActions.EXTRA_PATH to "Eat", TimeActions.EXTRA_AGO to "99999")))
        assertEquals(Act.Start("Eat", 0), TimeActions.route(TimeActions.START, ex(TimeActions.EXTRA_PATH to "Eat", TimeActions.EXTRA_AGO to "-5")))
        assertEquals(Act.Start("Eat", 0), TimeActions.route(TimeActions.START, ex(TimeActions.EXTRA_PATH to "Eat", TimeActions.EXTRA_AGO to "x")))
    }

    @Test fun typedSwitchUsesTheTypedText() {
        assertEquals(Act.Start("Read"), TimeActions.route(TimeActions.SWITCH_TYPED, emptyMap(), "Read"))
        assertNull(TimeActions.route(TimeActions.SWITCH_TYPED, emptyMap(), "   "))
        assertNull(TimeActions.route(TimeActions.SWITCH_TYPED, emptyMap(), null))
    }

    @Test fun rateChecksRatingDateAndId() {
        val ok = ex(TimeActions.EXTRA_DATE to "2026-12-19", TimeActions.EXTRA_ID to "t1a2", TimeActions.EXTRA_RATING to "5")
        assertEquals(Act.Rate("2026-12-19", "t1a2", 5), TimeActions.route(TimeActions.RATE, ok))
        assertNull(TimeActions.route(TimeActions.RATE, ok + (TimeActions.EXTRA_RATING to "6")))
        assertNull(TimeActions.route(TimeActions.RATE, ok + (TimeActions.EXTRA_RATING to "0")))
        assertNull(TimeActions.route(TimeActions.RATE, ok + (TimeActions.EXTRA_ID to "")))
        assertNull(TimeActions.route(TimeActions.RATE, ok + (TimeActions.EXTRA_DATE to "19/12/2026")))
    }

    @Test fun noteNeedsText() {
        assertEquals(Act.Note("2026-12-19", "a", "Did the homework"), TimeActions.route(TimeActions.NOTE, ex(TimeActions.EXTRA_DATE to "2026-12-19", TimeActions.EXTRA_ID to "a"), "  Did the homework "))
        assertNull(TimeActions.route(TimeActions.NOTE, emptyMap(), ""))
        // Empty date and id mean the running entry.
        assertEquals(Act.Note("", "", "x"), TimeActions.route(TimeActions.NOTE, emptyMap(), "x"))
    }

    @Test fun plainActions() {
        assertEquals(Act.Stop, TimeActions.route(TimeActions.STOP, emptyMap()))
        assertEquals(Act.DayOff, TimeActions.route(TimeActions.DAY_OFF, emptyMap()))
        assertEquals(Act.Dismissed, TimeActions.route(TimeActions.DISMISSED, emptyMap()))
        assertEquals(Act.Nudge, TimeActions.route(TimeActions.ALARM_NUDGE, emptyMap()))
        assertEquals(Act.Evening, TimeActions.route(TimeActions.ALARM_EVENING, emptyMap()))
        assertEquals(Act.Midnight, TimeActions.route(TimeActions.ALARM_MIDNIGHT, emptyMap()))
        assertEquals(Act.WidgetTimeout, TimeActions.route(TimeActions.ALARM_WIDGET, emptyMap()))
        assertNull(TimeActions.route("something.else", emptyMap()))
        assertNull(TimeActions.route(null, emptyMap()))
    }

    @Test fun toggleStopsWhatRunsUnderIt() {
        assertEquals(Act.Stop, TimeActions.resolveToggle("School", "School/Math"))
        assertEquals(Act.Stop, TimeActions.resolveToggle("school", "School"))
        assertEquals(Act.Start("School"), TimeActions.resolveToggle("School", "Schoolwork"))
        assertEquals(Act.Start("School"), TimeActions.resolveToggle("School", null))
        assertEquals(Act.Toggle("Eat"), TimeActions.route(TimeActions.TOGGLE, ex(TimeActions.EXTRA_PATH to "Eat")))
    }

    @Test fun askAfterStopFollowsTheSetting() {
        val s = TimeSettings(ask = "over-10-min")
        assertFalse(TimeActions.askAfterStop(9, s))
        assertTrue(TimeActions.askAfterStop(10, s))
        assertTrue(TimeActions.askAfterStop(0, s.copy(ask = "every-stop")))
        assertFalse(TimeActions.askAfterStop(600, s.copy(ask = "never")))
        assertFalse(TimeActions.askAfterStop(600, s.copy(ask = "end-of-day")))
        assertFalse(TimeActions.askAfterStop(600, s.copy(ask = "every-stop", rating = "off")))
    }

    @Test fun nudgeBlockReasons() {
        val s = TimeSettings(mode = "every-minute", awake = "06:30-22:30")
        val day = "2026-12-19"
        assertNull(TimeActions.nudgeBlock(s, day, 12 * 60, false, false, 0, true))
        assertEquals("off", TimeActions.nudgeBlock(s, day, 12 * 60, false, false, 0, false))
        assertEquals("normal mode", TimeActions.nudgeBlock(s.copy(mode = "normal"), day, 12 * 60, false, false, 0, true))
        assertEquals("day off", TimeActions.nudgeBlock(s.copy(daysOff = listOf(day)), day, 12 * 60, false, false, 0, true))
        assertEquals("asleep", TimeActions.nudgeBlock(s, day, 23 * 60, false, false, 0, true))
        assertEquals("do not disturb", TimeActions.nudgeBlock(s, day, 12 * 60, false, true, 0, true))
        assertEquals("tracking", TimeActions.nudgeBlock(s, day, 12 * 60, true, false, 0, true))
        assertEquals("enough", TimeActions.nudgeBlock(s, day, 12 * 60, false, false, 3, true))
    }

    @Test fun nudgeSteps() {
        assertEquals(20, TimeActions.nudgeAt(0))
        assertEquals(40, TimeActions.nudgeAt(1))
        assertEquals(80, TimeActions.nudgeAt(2))
        assertNull(TimeActions.nudgeAt(3))
    }

    @Test fun awakeHoursWrapPastMidnight() {
        assertTrue(TimeActions.isAwake(7 * 60, "06:30-22:30"))
        assertFalse(TimeActions.isAwake(6 * 60, "06:30-22:30"))
        assertFalse(TimeActions.isAwake(22 * 60 + 30, "06:30-22:30"))
        assertTrue(TimeActions.isAwake(0, "08:00-01:00"))
        assertTrue(TimeActions.isAwake(23 * 60, "08:00-01:00"))
        assertFalse(TimeActions.isAwake(3 * 60, "08:00-01:00"))
        // A bad value means all day, never a silent "never".
        assertTrue(TimeActions.isAwake(3 * 60, "nonsense"))
    }

    @Test fun eveningOnlyWithEnoughUntracked() {
        val s = TimeSettings()
        assertFalse(TimeActions.eveningDue(s, "2026-12-19", 15, true))
        assertTrue(TimeActions.eveningDue(s, "2026-12-19", 16, true))
        assertFalse(TimeActions.eveningDue(s, "2026-12-19", 300, false))
        assertFalse(TimeActions.eveningDue(s.copy(daysOff = listOf("2026-12-19")), "2026-12-19", 300, true))
    }

    @Test fun chipAndPaths() {
        assertEquals("Math", TimeActions.chipText("School/Math"))
        assertNull(TimeActions.chipText("School/Homework"))
        assertEquals(listOf("Eat", "Read"), TimeActions.nudgePaths(listOf("Eat", "eat", "Read", "Walk")))
    }

    @Test fun entryIdsStayClearOfTheFixedCards() {
        val ids = (0 until 20_000).map { TimeActions.idFor("2026-12-19", "e$it") }
        assertTrue(ids.none { it in 0x7100..0x71ff })
        assertEquals(TimeActions.idFor("2026-12-19", "a"), TimeActions.idFor("2026-12-19", "a"))
        assertNotEquals(TimeActions.idFor("2026-12-19", "a"), TimeActions.idFor("2026-12-20", "a"))
    }
}
