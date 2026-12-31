package app.obsitime

import app.obsitime.data.PhoneSettings
import app.obsitime.data.Plan
import app.obsitime.data.WakeHome
import app.obsitime.data.WakeHome.Net
import app.obsitime.data.WakeMission
import app.obsitime.data.WakePlan
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

class WakeTest {
    private fun block(start: String, end: String, path: String) =
        Plan.Item(hm(start), hm(end), path, critical = false, done = false)

    private fun hm(s: String) = s.split(':').let { it[0].toInt() * 60 + it[1].toInt() }

    private val all = WakePlan.Rules(lead = 30, days = WakePlan.ALL_DAYS, fallback = null)

    // 2027-01-05 is a Tuesday.
    private val tue = LocalDate.of(2027, 1, 5)
    private val tueEvening = tue.atTime(21, 0)

    // ------------------------------------------------------------ Lead, first block

    @Test fun ringsLeadBeforeTheFirstBlockTomorrow() {
        val plans = mapOf("2027-01-06" to listOf(block("09:00", "10:00", "Work"), block("07:00", "08:00", "Health/Gym")))
        val r = WakePlan.next(tueEvening, plans, all)!!
        assertEquals("2027-01-06", r.date)
        assertEquals(LocalDateTime.of(2027, 1, 6, 6, 30), r.at)
        assertEquals("Health/Gym", r.path)
        assertEquals(hm("07:00"), r.blockStart)
    }

    @Test fun leadZeroRingsAsTheBlockStarts() {
        val plans = mapOf("2027-01-06" to listOf(block("07:00", "08:00", "Gym")))
        assertEquals(LocalDateTime.of(2027, 1, 6, 7, 0), WakePlan.next(tueEvening, plans, all.copy(lead = 0))!!.at)
    }

    @Test fun leadIsCappedAtTwoHours() {
        val plans = mapOf("2027-01-06" to listOf(block("07:00", "08:00", "Gym")))
        assertEquals(LocalDateTime.of(2027, 1, 6, 5, 0), WakePlan.next(tueEvening, plans, all.copy(lead = 500))!!.at)
    }

    @Test fun anEarlyBlockCanRingTheEveningBefore() {
        val plans = mapOf("2027-01-06" to listOf(block("00:30", "01:00", "Night shift")))
        val r = WakePlan.next(tue.atTime(20, 0), plans, all.copy(lead = 60))!!
        assertEquals(LocalDateTime.of(2027, 1, 5, 23, 30), r.at)
        assertEquals("2027-01-06", r.date)
    }

    @Test fun laterTodayBeatsTomorrow() {
        // 1 a.m.: today's plan still lies ahead.
        val plans = mapOf("2027-01-05" to listOf(block("08:00", "09:00", "School")), "2027-01-06" to listOf(block("07:00", "08:00", "Gym")))
        val r = WakePlan.next(tue.atTime(1, 0), plans, all)!!
        assertEquals("2027-01-05", r.date)
        assertEquals(LocalDateTime.of(2027, 1, 5, 7, 30), r.at)
    }

    @Test fun aRingTimeAlreadyPastIsNotUsed() {
        val plans = mapOf("2027-01-05" to listOf(block("08:00", "09:00", "School")), "2027-01-06" to listOf(block("07:00", "08:00", "Gym")))
        // 7:45 today: today's 7:30 has gone, even though the block has not started.
        assertEquals("2027-01-06", WakePlan.next(tue.atTime(7, 45), plans, all)!!.date)
    }

    // ------------------------------------------------------------ Fallback

    @Test fun noPlanAndNoFallbackRingsNothing() {
        assertNull(WakePlan.next(tueEvening, emptyMap(), all))
        assertNull(WakePlan.next(tueEvening, mapOf("2027-01-06" to emptyList()), all))
    }

    @Test fun fallbackRingsOnADayWithNoPlan() {
        val r = WakePlan.next(tueEvening, mapOf("2027-01-06" to emptyList()), all.copy(fallback = hm("07:15")))!!
        assertEquals(LocalDateTime.of(2027, 1, 6, 7, 15), r.at)
        assertNull(r.path)
        assertNull(r.blockStart)
    }

    @Test fun thePlanBeatsTheFallback() {
        val plans = mapOf("2027-01-06" to listOf(block("09:00", "10:00", "Work")))
        val r = WakePlan.next(tueEvening, plans, all.copy(fallback = hm("06:00")))!!
        assertEquals(LocalDateTime.of(2027, 1, 6, 8, 30), r.at)
    }

    @Test fun aDayNotReadUsesOnlyTheFallback() {
        // Tomorrow off; the day after is not in the map (not read), so only the fallback can ring then.
        val r = WakePlan.next(tueEvening, emptyMap(), all.copy(days = setOf(4), fallback = hm("08:00")))!!
        assertEquals(LocalDateTime.of(2027, 1, 7, 8, 0), r.at)
    }

    // ------------------------------------------------------------ Weekdays and skip

    @Test fun anOffWeekdayIsPassedOver() {
        // Wednesday off: the plan on Thursday rings.
        val plans = mapOf("2027-01-06" to listOf(block("07:00", "08:00", "Gym")), "2027-01-07" to listOf(block("08:00", "09:00", "Work")))
        val r = WakePlan.next(tueEvening, plans, all.copy(days = setOf(1, 2, 4, 5)))!!
        assertEquals("2027-01-07", r.date)
        assertEquals(LocalDateTime.of(2027, 1, 7, 7, 30), r.at)
    }

    @Test fun noDaysRingsNothing() {
        assertNull(WakePlan.next(tueEvening, mapOf("2027-01-06" to listOf(block("07:00", "08:00", "Gym"))), all.copy(days = emptySet(), fallback = 420)))
    }

    @Test fun skipTurnsOffThatDayOnly() {
        val plans = mapOf("2027-01-06" to listOf(block("07:00", "08:00", "Gym")), "2027-01-07" to listOf(block("08:00", "09:00", "Work")))
        val r = WakePlan.next(tueEvening, plans, all.copy(skip = "2027-01-06"))!!
        assertEquals("2027-01-07", r.date)
    }

    @Test fun aDayThatRangNeverRingsAgain() {
        // Rang at 6:30 for Gym, then the block moved to 10:00: no second ring that day, tomorrow's comes next.
        val now = LocalDate.of(2027, 1, 6).atTime(7, 0)
        val plans = mapOf("2027-01-06" to listOf(block("10:00", "11:00", "Gym")), "2027-01-07" to listOf(block("08:00", "09:00", "Work")))
        assertEquals("2027-01-06", WakePlan.next(now, plans, all)!!.date)
        assertEquals("2027-01-07", WakePlan.next(now, plans, all.copy(rang = "2027-01-06"))!!.date)
    }

    @Test fun daysWords() {
        assertEquals("Every day", WakePlan.daysWords(WakePlan.ALL_DAYS))
        assertEquals("Mon to Fri", WakePlan.daysWords(setOf(1, 2, 3, 4, 5)))
        assertEquals("Weekends", WakePlan.daysWords(setOf(6, 7)))
        assertEquals("No days", WakePlan.daysWords(emptySet()))
        assertEquals(listOf(7, 1, 2, 3, 4, 5, 6), WakePlan.order(mondayFirst = false))
    }

    // ------------------------------------------------------------ Clock changes

    // Fixed rules shaped like Edmonton in 2027 (-07:00, -06:00 from 14 Mar 2:00 to 7 Nov 2:00). Not ZoneId.of: Alberta's
    // rules differ between tzdata versions, so the CI JDK and this computer disagreed.
    private val edmonton: java.time.zone.ZoneRules = run {
        val std = java.time.ZoneOffset.ofHours(-7); val dst = java.time.ZoneOffset.ofHours(-6)
        val t = listOf(
            java.time.zone.ZoneOffsetTransition.of(LocalDateTime.of(2027, 3, 14, 2, 0), std, dst),
            java.time.zone.ZoneOffsetTransition.of(LocalDateTime.of(2027, 11, 7, 2, 0), dst, std),
        )
        java.time.zone.ZoneRules.of(std, std, emptyList(), t, emptyList())
    }

    @Test fun springForwardGapRingsAtTheChange() {
        // 2027-03-14: 2:00 becomes 3:00 in Edmonton. A 2:30 alarm rings at 3:00 (09:00 UTC), not 3:30.
        val ms = WakePlan.epochMs(LocalDateTime.of(2027, 3, 14, 2, 30), edmonton)
        assertEquals(Instant.parse("2027-03-14T09:00:00Z").toEpochMilli(), ms)
    }

    @Test fun fallBackOverlapRingsTheFirstTime() {
        // 2027-11-07: 1:00 to 2:00 comes twice. 1:30 rings the first time, still on -06:00 (07:30 UTC).
        val ms = WakePlan.epochMs(LocalDateTime.of(2027, 11, 7, 1, 30), edmonton)
        assertEquals(Instant.parse("2027-11-07T07:30:00Z").toEpochMilli(), ms)
    }

    @Test fun anOrdinaryTimeIsItsInstant() {
        val ms = WakePlan.epochMs(LocalDateTime.of(2027, 1, 6, 6, 30), edmonton)
        assertEquals(Instant.parse("2027-01-06T13:30:00Z").toEpochMilli(), ms)
    }

    @Test fun theLeadCrossesTheSpringForwardNightInWallTime() {
        // A 7:00 block with a 30 min lead rings at 6:30 on the clock, whatever the night did.
        val plans = mapOf("2027-03-14" to listOf(block("07:00", "08:00", "Gym")))
        val r = WakePlan.next(LocalDateTime.of(2027, 3, 13, 22, 0), plans, all)!!
        assertEquals(LocalDateTime.of(2027, 3, 14, 6, 30), r.at)
        assertEquals(Instant.parse("2027-03-14T12:30:00Z").toEpochMilli(), WakePlan.epochMs(r.at, edmonton))
    }

    // ------------------------------------------------------------ Quiet and start

    @Test fun quietOnlyForSomethingStartedLately() {
        val now = 10_000_000_000L
        assertTrue(WakePlan.quietForTracking(true, now - 20 * 60_000L, now))
        // Left running all night: still rings.
        assertFalse(WakePlan.quietForTracking(true, now - 8 * 3_600_000L, now))
        assertFalse(WakePlan.quietForTracking(true, null, now))
        assertFalse(WakePlan.quietForTracking(false, now - 60_000L, now))
    }

    @Test fun startsTheBlockOnlyWhenItIsNotRunning() {
        val key: (String) -> String = { it.lowercase() }
        assertTrue(WakePlan.shouldStart(true, "Health/Gym", null, key))
        assertTrue(WakePlan.shouldStart(true, "Health/Gym", "work", key))
        assertFalse(WakePlan.shouldStart(true, "Health/Gym", "health/gym", key))
        assertFalse(WakePlan.shouldStart(false, "Health/Gym", null, key))
        assertFalse(WakePlan.shouldStart(true, "", null, key))
        assertFalse(WakePlan.shouldStart(true, null, null, key))
    }

    // ------------------------------------------------------------ Mission

    @Test fun theSavedCodeStopsItAndNothingElseDoes() {
        val saved = WakeMission.hash(WakeMission.CODE, "https://example.com/kitchen")
        assertTrue(WakeMission.matches(saved, WakeMission.CODE, "https://example.com/kitchen"))
        assertTrue(WakeMission.matches(saved, WakeMission.CODE, "  https://example.com/kitchen \n"))
        assertFalse(WakeMission.matches(saved, WakeMission.CODE, "https://example.com/bedroom"))
        // The same text as an NFC id is a different thing.
        assertFalse(WakeMission.matches(saved, WakeMission.NFC, "https://example.com/kitchen"))
        assertFalse(WakeMission.matches("", WakeMission.CODE, "anything"))
        assertFalse(WakeMission.matches(saved, WakeMission.CODE, ""))
    }

    @Test fun anNfcTagMatchesByItsId() {
        val hex = WakeMission.hex(byteArrayOf(0x04, 0xA2.toByte(), 0x1F, 0x00))
        assertEquals("04a21f00", hex)
        val saved = WakeMission.hash(WakeMission.NFC, hex)
        assertTrue(WakeMission.matches(saved, WakeMission.NFC, "04a21f00"))
        assertFalse(WakeMission.matches(saved, WakeMission.NFC, "04a21f01"))
    }

    @Test fun theHashNeverHoldsTheCode() {
        val saved = WakeMission.hash(WakeMission.CODE, "my secret sticker")
        assertEquals(64, saved.length)
        assertFalse(saved.contains("secret"))
    }

    @Test fun aMissionWithNothingSavedFallsBackToTheButton() {
        assertEquals(WakeMission.BUTTON, WakeMission.effective(WakeMission.CODE, ""))
        assertEquals(WakeMission.CODE, WakeMission.effective(WakeMission.CODE, "abc"))
        assertEquals(WakeMission.BUTTON, WakeMission.effective("junk", "abc"))
    }

    @Test fun lostTheCodeNeedsTheShownNumber() {
        val c = WakeMission.escapeCode(Random(7))
        assertEquals(6, c.length)
        assertTrue(c.all { it.isDigit() })
        assertTrue(WakeMission.escapeOk(c, c))
        assertFalse(WakeMission.escapeOk(c, c.reversed().takeIf { it != c } ?: "000000x"))
        assertFalse(WakeMission.escapeOk(c, ""))
        assertFalse(WakeMission.escapeOk("123", "123"))
    }

    @Test fun snoozeHasALimit() {
        assertFalse(WakeMission.canSnooze(false, 0, 3))
        assertTrue(WakeMission.canSnooze(true, 1, 2))
        assertFalse(WakeMission.canSnooze(true, 2, 2))
        assertFalse(WakeMission.canSnooze(true, 0, -1))
    }

    // ------------------------------------------------------------ Home

    private val home = WakeHome.idOf("192.168.1.1", "192.168.1.0/24", "192.168.1.1")!!

    @Test fun aNetworkIsKnownByItsRouter() {
        assertEquals("192.168.1.1|192.168.1.0/24|192.168.1.1", home)
        assertNull(WakeHome.idOf(null, "10.0.0.0/8", null))
        assertNull(WakeHome.idOf("0.0.0.0", null, null))
        assertEquals("10.0.0.1||", WakeHome.idOf("/10.0.0.1", null, null))
    }

    @Test fun sameNetworkMatchesWithPartsMissing() {
        assertTrue(WakeHome.same(home, "192.168.1.1|192.168.1.0/24|"))
        assertTrue(WakeHome.same(home, "192.168.1.1||"))
        assertFalse(WakeHome.same(home, "192.168.1.254|192.168.1.0/24|192.168.1.254"))
        assertFalse(WakeHome.same(home, "192.168.1.1|192.168.0.0/16|192.168.1.1"))
        assertFalse(WakeHome.same(home, "192.168.1.1|192.168.1.0/24|192.168.1.2"))
    }

    @Test fun ringsAlwaysWhenOffOrNoHomeIsSet() {
        assertTrue(WakeHome.shouldRing(false, Net.Wifi("10.0.0.1||"), listOf(home), eveningAway = true))
        assertTrue(WakeHome.shouldRing(true, Net.Wifi("10.0.0.1||"), emptyList(), eveningAway = true))
    }

    @Test fun homeWifiRingsEvenAfterAnAwayEvening() {
        assertTrue(WakeHome.shouldRing(true, Net.Wifi(home), listOf(home), eveningAway = true))
    }

    @Test fun anotherWifiStaysQuiet() {
        assertFalse(WakeHome.shouldRing(true, Net.Wifi("10.0.0.1|10.0.0.0/24|"), listOf(home), eveningAway = false))
    }

    @Test fun noWifiIsUnsureSoItRings() {
        assertTrue(WakeHome.shouldRing(true, Net.None, listOf(home), eveningAway = false))
        assertTrue(WakeHome.shouldRing(true, Net.None, listOf(home), eveningAway = true))
        // Wi-Fi with no router details cannot be judged: like no Wi-Fi.
        assertTrue(WakeHome.shouldRing(true, Net.Wifi(null), listOf(home), eveningAway = true))
    }

    @Test fun theEveningCheckCallsOnlyAnotherWifiAway() {
        assertFalse(WakeHome.eveningAway(Net.Wifi(home), listOf(home)))
        assertFalse(WakeHome.eveningAway(Net.None, listOf(home)))
        assertFalse(WakeHome.eveningAway(Net.Wifi(null), listOf(home)))
        assertTrue(WakeHome.eveningAway(Net.Wifi("10.0.0.1||"), listOf(home)))
        assertFalse(WakeHome.eveningAway(Net.None, emptyList()))
    }

    // ------------------------------------------------------------ Settings file

    @Test fun anOldSettingsFileReadsWithTheAlarmOff() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString(PhoneSettings.serializer(), """{"device":"phone","buzz":"light"}""")
        assertFalse(old.wakeOn)
        assertEquals(30, old.wakeLead)
        assertEquals(WakeMission.BUTTON, old.wakeMission)
        assertNull(old.wakeNext)
        // And round-trips with an alarm set.
        val withNext = old.copy(wakeOn = true, wakeNext = app.obsitime.data.WakeNext("2027-01-06", 1L, "Gym", 420))
        val back = json.decodeFromString(PhoneSettings.serializer(), json.encodeToString(PhoneSettings.serializer(), withNext))
        assertNotNull(back.wakeNext)
        assertEquals("Gym", back.wakeNext!!.path)
    }
}
