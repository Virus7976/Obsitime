package app.obsitime

import app.obsitime.data.LockScreen
import app.obsitime.data.PhoneSettings
import app.obsitime.data.Saver
import app.obsitime.data.WallLayout
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SaverTest {
    @Test fun driftStaysWithinItsBox() {
        for (m in 0L..5000L) {
            val (x, y) = Saver.drift(m, 12f)
            assertTrue("x $x at $m", abs(x) <= 12f)
            assertTrue("y $y at $m", abs(y) <= 12f)
        }
        assertEquals(0f to 0f, Saver.drift(42L, 0f))
        assertEquals(0f to 0f, Saver.drift(42L, -3f))
    }

    @Test fun driftMovesEveryMinuteAndRarelyRepeatsWithinAnHour() {
        val spots = (0L until 60L).map { Saver.driftPx(29_000_000L + it, 20f) }
        for (i in 1 until spots.size) assertNotEquals("minute $i stood still", spots[i - 1], spots[i])
        assertTrue("most minutes sit in their own spot", spots.toSet().size >= 50)
        // It really travels: not stuck in one corner.
        assertTrue(spots.maxOf { it.first } - spots.minOf { it.first } >= 20)
        assertTrue(spots.maxOf { it.second } - spots.minOf { it.second } >= 20)
    }

    private fun part(s: Int, e: Int, path: String, done: Boolean = false) = WallLayout.Part(s, e, path, plan = true, done = done)

    @Test fun nextBlockIsTheFirstOpenOneAfterNow() {
        val plan = listOf(part(540, 600, "Work/Email"), part(600, 660, "Gym", done = true), part(720, 780, "School/Reading"), part(700, 700, "Empty"))
        assertEquals("Work/Email", Saver.nextBlock(plan, 500)?.path)
        assertEquals("a block already started is not next", "School/Reading", Saver.nextBlock(plan, 540)?.path)
        assertEquals("Next: Reading at 12:00", Saver.nextLine(plan, 541))
        assertNull(Saver.nextBlock(plan, 720))
        assertNull(Saver.nextLine(emptyList(), 0))
        assertEquals("Next: Reading at 12:00", Saver.nextLine(plan.reversed(), 600))
    }

    @Test fun clockFollowsThePhone() {
        assertEquals("09:05", Saver.clock(545, h24 = true))
        assertEquals("14:30", Saver.clock(870, h24 = true))
        assertEquals("00:00", Saver.clock(0, h24 = true))
        assertEquals("12:00", Saver.clock(0, h24 = false))
        assertEquals("2:30", Saver.clock(870, h24 = false))
        assertEquals("12:15", Saver.clock(735, h24 = false))
        assertEquals("wraps past midnight", "00:10", Saver.clock(1450, h24 = true))
    }

    @Test fun showChoiceIsAlwaysOneItKnows() {
        assertEquals(Saver.CLOCK, Saver.clean("clock"))
        assertEquals(Saver.RING, Saver.clean("ring"))
        assertEquals(Saver.RING, Saver.clean(""))
        assertEquals(Saver.RING, Saver.clean("something old"))
    }

    @Test fun lockOffHidesTheCardAndNames() {
        val off = LockScreen.apply(LockScreen.OFF, PhoneSettings())
        assertTrue(off.lockHidden)
        assertTrue("other notices keep the path off the lock screen too", off.privateLock)
        assertEquals(LockScreen.OFF, LockScreen.styleOf(off))
        val back = LockScreen.apply(LockScreen.TASK, off)
        assertFalse(back.lockHidden)
        assertFalse(back.privateLock)
        assertEquals(LockScreen.TASK, LockScreen.styleOf(back))
        assertEquals("old two-switch reads still work", LockScreen.TIME, LockScreen.styleOf(privateLock = true, lockFull = false))
        LockScreen.CHOICES.forEach { (k, _) -> assertTrue(LockScreen.hint(k).isNotBlank()) }
    }

    @Test fun oldSettingsFilesGetTheNewDefaults() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString(PhoneSettings.serializer(), """{"privateLock":true,"wallStyle":"bar"}""")
        assertFalse(old.lockHidden)
        assertTrue("screen saver works as soon as it is picked in the phone", old.saverOn)
        assertEquals(Saver.RING, old.saverShow)
        assertEquals(LockScreen.TIME, LockScreen.styleOf(old))
        val round = json.decodeFromString(PhoneSettings.serializer(), json.encodeToString(PhoneSettings.serializer(), old.copy(saverOn = false, saverShow = Saver.CLOCK, lockHidden = true)))
        assertFalse(round.saverOn)
        assertEquals(Saver.CLOCK, round.saverShow)
        assertTrue(round.lockHidden)
    }
}
