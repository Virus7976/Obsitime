package app.obsitime

import app.obsi.core.time.PathRow
import app.obsitime.data.Buzz
import app.obsitime.data.LockScreen
import app.obsitime.data.PhoneSettings
import app.obsitime.data.Plan
import app.obsitime.data.PlanBells
import app.obsitime.system.Shortcuts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The buzz, the lock screen, plan block times and the launcher's Plan today: the rules with no Android in them. */
class PartOfThePhoneTest {
    @Test fun settingsDefaults() {
        val d = PhoneSettings()
        assertEquals("a task change buzzes lightly out of the box", Buzz.LIGHT, d.buzz)
        assertFalse("block buzz is opt in", d.planBuzz)
        assertFalse("Do Not Disturb is opt in", d.criticalDnd)
        assertFalse(d.dndByUs)
        assertEquals("the lock screen is minimal by default", LockScreen.TASK, LockScreen.styleOf(d.privateLock, d.lockFull))
    }

    @Test fun oldSettingsFileKeepsItsChoice() {
        // A file from 1.12 has no buzz or lockFull keys: defaults fill in, and a hidden path stays hidden.
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val old = json.decodeFromString(PhoneSettings.serializer(), """{"privateLock":true}""")
        assertEquals(LockScreen.TIME, LockScreen.styleOf(old.privateLock, old.lockFull))
        assertEquals(Buzz.LIGHT, old.buzz)
    }

    @Test fun offPlaysNothing() {
        Buzz.Event.values().forEach { assertNull(Buzz.pattern(it, Buzz.OFF)) }
    }

    @Test fun eachEventHasItsOwnShape() {
        val shapes = Buzz.Event.values().map { e -> Buzz.pattern(e, Buzz.LIGHT)!!.let { it.timings.toList() to it.amplitudes.toList() } }
        assertEquals("start, switch, stop and block all differ", shapes.size, shapes.toSet().size)
        assertEquals("start is one tap", 1, Buzz.pattern(Buzz.Event.START, Buzz.LIGHT)!!.amplitudes.count { it > 0 })
        assertEquals("switch is two", 2, Buzz.pattern(Buzz.Event.SWITCH, Buzz.LIGHT)!!.amplitudes.count { it > 0 })
        assertEquals("a block is three", 3, Buzz.pattern(Buzz.Event.BLOCK, Buzz.LIGHT)!!.amplitudes.count { it > 0 })
        val start = Buzz.pattern(Buzz.Event.START, Buzz.LIGHT)!!
        val stop = Buzz.pattern(Buzz.Event.STOP, Buzz.LIGHT)!!
        assertTrue("stop is longer", stop.timings.sum() > start.timings.sum())
        assertTrue("stop is softer", stop.amplitudes.max() < start.amplitudes.max())
    }

    @Test fun strongIsStronger() {
        Buzz.Event.values().forEach { e ->
            val l = Buzz.pattern(e, Buzz.LIGHT)!!
            val s = Buzz.pattern(e, Buzz.STRONG)!!
            assertTrue(e.name, s.amplitudes.max() > l.amplitudes.max())
            assertEquals("timings and amplitudes pair up", s.timings.size, s.amplitudes.size)
            assertTrue("amplitudes fit the vibrator", s.amplitudes.all { it in 0..255 })
        }
    }

    @Test fun unknownStrengthReadsAsLight() {
        assertEquals(Buzz.LIGHT, Buzz.clean("loud"))
        assertEquals(Buzz.LIGHT, Buzz.clean(""))
        assertNotNull(Buzz.pattern(Buzz.Event.START, "loud"))
    }

    @Test fun eventFromWhatRan() {
        assertEquals(Buzz.Event.START, Buzz.eventOf(wasRunning = false, nowRunning = true))
        assertEquals(Buzz.Event.SWITCH, Buzz.eventOf(wasRunning = true, nowRunning = true))
        assertEquals(Buzz.Event.STOP, Buzz.eventOf(wasRunning = true, nowRunning = false))
        assertNull(Buzz.eventOf(wasRunning = false, nowRunning = false))
    }

    @Test fun lockScreenText() {
        assertEquals("School/Math", LockScreen.title(privateLock = false, path = "School/Math"))
        assertEquals("Tracking", LockScreen.title(privateLock = true, path = "School/Math"))
        assertEquals("Tracking", LockScreen.title(privateLock = false, path = " "))
    }

    @Test fun lockScreenChoiceRoundTrips() {
        LockScreen.CHOICES.forEach { (style, _) ->
            val p = LockScreen.apply(style, PhoneSettings())
            assertEquals(style, LockScreen.styleOf(p.privateLock, p.lockFull))
        }
    }

    private fun item(s: Int, e: Int, critical: Boolean = false, done: Boolean = false) = Plan.Item(s, e, "P", critical, done)

    @Test fun nextBlockTime() {
        val plan = listOf(item(540, 600), item(600, 660, critical = true), item(800, 830, done = true))
        assertEquals(540, PlanBells.next(plan, 500))
        assertEquals("an end that is also a start counts once", 600, PlanBells.next(plan, 540))
        assertEquals(660, PlanBells.next(plan, 600))
        assertNull("a ticked block is left out", PlanBells.next(plan, 660))
        assertNull(PlanBells.next(emptyList(), 0))
    }

    @Test fun aLateAlarmStillRings() {
        val plan = listOf(item(540, 600))
        assertEquals(540, PlanBells.rangAt(plan, 540))
        assertEquals("up to half an hour late (Doze)", 540, PlanBells.rangAt(plan, 569))
        assertNull(PlanBells.rangAt(plan, 570))
        assertNull("never early", PlanBells.rangAt(plan, 539))
    }

    @Test fun criticalCovers() {
        val plan = listOf(item(600, 660, critical = true), item(660, 700))
        assertTrue(PlanBells.inCritical(plan, 600))
        assertTrue(PlanBells.inCritical(plan, 659))
        assertFalse("ends at its end", PlanBells.inCritical(plan, 660))
        assertFalse(PlanBells.inCritical(listOf(item(600, 660, critical = true, done = true)), 610))
    }

    @Test fun dndEndsWhenItsCriticalBlockIsTickedOrRemoved() {
        val block = item(600, 660, critical = true)
        assertFalse("still in the block", PlanBells.dndOver(listOf(block), 610, byUs = true, isToday = true))
        assertTrue("ticked done mid-block", PlanBells.dndOver(listOf(block.copy(done = true)), 610, byUs = true, isToday = true))
        assertTrue("taken out mid-block", PlanBells.dndOver(emptyList(), 610, byUs = true, isToday = true))
        assertTrue("past midnight, yesterday's plan", PlanBells.dndOver(listOf(block), 610, byUs = true, isToday = false))
        assertFalse("not ours: never touched", PlanBells.dndOver(emptyList(), 610, byUs = false, isToday = true))
    }

    @Test fun dndNeverFightsYou() {
        assertEquals("a critical block turns it on", true, PlanBells.dnd(wantOn = true, dndOn = false, byUs = false))
        assertNull("already on: leave it", PlanBells.dnd(wantOn = true, dndOn = true, byUs = false))
        assertEquals("ours, block over: off", false, PlanBells.dnd(wantOn = false, dndOn = true, byUs = true))
        assertNull("yours, block over: leave it", PlanBells.dnd(wantOn = false, dndOn = true, byUs = false))
        assertNull("you turned ours off already", PlanBells.dnd(wantOn = false, dndOn = false, byUs = true))
    }

    @Test fun launcherKeepsStopFirstAndPlanLast() {
        val rows = emptyMap<String, PathRow>()
        val ranked = listOf("School", "Phone", "Body", "Music")
        assertEquals(listOf("stop:Work", "School", "Phone", Shortcuts.PLAN), Shortcuts.plan(ranked, rows, running = "Work", withPlan = true))
        assertEquals(listOf("School", "Phone", "Body", Shortcuts.PLAN), Shortcuts.plan(ranked, rows, running = null, withPlan = true))
        assertEquals(listOf(Shortcuts.PLAN), Shortcuts.plan(emptyList(), rows, running = null, withPlan = true))
        assertEquals("no vault, no plan", listOf("School", "Phone", "Body", "Music"), Shortcuts.plan(ranked, rows, running = null))
    }
}
