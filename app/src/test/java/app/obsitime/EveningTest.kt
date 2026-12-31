package app.obsitime

import app.obsitime.data.EveningDigest
import app.obsitime.data.EveningDigest.Alarm
import app.obsitime.data.EveningDigest.Card
import app.obsitime.data.NotTracking
import app.obsitime.system.TimeIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EveningTest {
    private val alarm = Alarm("2027-01-06", "Alarm at 6:30 for Gym", "Tomorrow, 30m before Gym at 7:00", Alarm.State.SET)

    @Test fun everythingInOneNoticeReviewLeads() {
        val c = Card("2027-01-05", review = "3h of 4h of the plan kept (75%)", untracked = "1h 10m not tracked today", goals = "Reading: 30m to go today", alarm = alarm)
        val (title, lines) = EveningDigest.words(c)!!
        assertEquals("Review your day", title)
        assertEquals(listOf("3h of 4h of the plan kept (75%)", "1h 10m not tracked today", "Reading: 30m to go today", "Alarm at 6:30 for Gym"), lines)
        assertTrue(EveningDigest.heard(c))
    }

    @Test fun anEmptyReviewSaysHowDidTodayGo() {
        val (_, lines) = EveningDigest.words(Card("d", review = ""))!!
        assertEquals("How did today go? Then plan tomorrow", lines.first())
    }

    @Test fun theAlarmAloneIsQuietAndSaysWhen() {
        val c = Card("2027-01-05", alarm = alarm)
        assertEquals(EveningDigest.Lead.ALARM, EveningDigest.lead(c))
        assertEquals("Alarm at 6:30 for Gym" to listOf("Tomorrow, 30m before Gym at 7:00"), EveningDigest.words(c))
        assertFalse(EveningDigest.heard(c))
        assertEquals("Skip alarm", EveningDigest.alarmAction(alarm))
    }

    @Test fun awayIsHeardWithTurnItOn() {
        val c = Card("d", alarm = alarm.copy(state = Alarm.State.AWAY))
        assertTrue(EveningDigest.heard(c))
        assertEquals("Turn alarm on", EveningDigest.alarmAction(c.alarm!!))
        assertEquals("You're away, so tomorrow's alarm is off", EveningDigest.words(c)!!.first)
    }

    @Test fun variedLeadWordsAreKeptAndDroppedWhenTheLeadGoes() {
        val c = Card("d", review = "", goals = "Reading: 30m to go today", alarm = alarm, leadTitle = "Look back on today", leadText = "Then plan tomorrow")
        assertEquals("Look back on today", EveningDigest.words(c)!!.first)
        val after = EveningDigest.reviewed(c)
        assertNull(after.review)
        assertEquals("Reading: 30m to go today", EveningDigest.words(after)!!.first)
    }

    @Test fun skipRedrawsTheAlarmLine() {
        val c = Card("d", untracked = "1h not tracked today", alarm = alarm)
        val skipped = EveningDigest.withAlarm(c, alarm.copy(state = Alarm.State.SKIPPED))
        assertEquals("Tomorrow's alarm is skipped", EveningDigest.words(skipped)!!.second.last())
        assertEquals("Undo skip", EveningDigest.alarmAction(skipped.alarm!!))
    }

    @Test fun quietTodayKeepsOnlyTheAlarm() {
        val c = EveningDigest.quiet(Card("d", review = "", untracked = "x", goals = "y", goalPath = "Reading", alarm = alarm))
        assertEquals(Card("d", alarm = alarm), c)
        assertTrue(EveningDigest.quiet(Card("d", review = "")).empty)
    }

    @Test fun startingTheGoalDropsGoals() {
        val c = EveningDigest.goalStarted(Card("d", goals = "Reading: 30m to go today", goalPath = "Reading"))
        assertTrue(c.empty)
    }

    // ------------------------------------------------------------ The night: no not-tracking reminder

    private val h = 60 * 60_000L

    @Test fun noReminderWhileTheAlarmRingsEvenWithABlock() {
        assertTrue(NotTracking.sleeping(10 * h, false, null, ringing = true, wokeAtMs = 0, blockDue = true))
    }

    @Test fun noReminderAfterTheEveningNoticeUnlessABlockIsDue() {
        assertTrue(NotTracking.sleeping(22 * h, eveningDone = true, alarmTodayAt = null, ringing = false, wokeAtMs = 0, blockDue = false))
        assertFalse(NotTracking.sleeping(22 * h, eveningDone = true, alarmTodayAt = null, ringing = false, wokeAtMs = 0, blockDue = true))
    }

    @Test fun noReminderBeforeTodaysAlarm() {
        assertTrue(NotTracking.sleeping(5 * h, false, alarmTodayAt = 6 * h, ringing = false, wokeAtMs = 0, blockDue = false))
        assertFalse(NotTracking.sleeping(7 * h, false, alarmTodayAt = 6 * h, ringing = false, wokeAtMs = 0, blockDue = false))
    }

    @Test fun anHourToGetGoingAfterTheAlarm() {
        assertTrue(NotTracking.sleeping(6 * h + 59 * 60_000L, false, null, false, wokeAtMs = 6 * h, blockDue = false))
        assertFalse(NotTracking.sleeping(7 * h + 1, false, null, false, wokeAtMs = 6 * h, blockDue = false))
        assertFalse(NotTracking.sleeping(6 * h + 10, false, null, false, wokeAtMs = 6 * h, blockDue = true))
    }

    @Test fun sleepingBlocksTheReminder() {
        assertEquals("asleep", NotTracking.block(NotTracking.NOTICE, false, true, false, true, false, false, 0, 0, 0, sleeping = true))
        assertNull(NotTracking.block(NotTracking.NOTICE, false, true, false, true, false, false, 0, 0, 0, sleeping = false))
    }

    // ------------------------------------------------------------ Notification ids

    @Test fun everyNotificationIdIsDifferent() {
        assertEquals(TimeIds.ALL.size, TimeIds.ALL.toSet().size)
        // ObsiTime's own ids sit in the range core gives it.
        listOf(TimeIds.LEFT, TimeIds.FOCUS, TimeIds.GOAL, TimeIds.BLOCK_END, TimeIds.USUAL, TimeIds.USUAL_DONE, TimeIds.WAKE_RING, TimeIds.WAKE_MISSED, TimeIds.SUMMARY)
            .forEach { assertTrue("$it", it in 7500..7599) }
        assertTrue(TimeIds.OLD.none { it in TimeIds.ALL })
    }
}
