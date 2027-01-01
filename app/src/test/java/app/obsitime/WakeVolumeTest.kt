package app.obsitime

import app.obsitime.data.PhoneSettings
import app.obsitime.data.WakeVolume
import app.obsitime.data.WakeVolume.Problem
import app.obsitime.data.WakeVolume.Say
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakeVolumeTest {
    @Test fun lowVolumeWarns() {
        // A Pixel's alarm stream has 7 steps: 1 and 2 are under 30%, 3 is not.
        assertEquals(Problem.LOW, WakeVolume.problem(1, 7, 0, totalSilence = false, buzzOnly = false))
        assertEquals(Problem.LOW, WakeVolume.problem(2, 7, 0, totalSilence = false, buzzOnly = false))
        assertNull(WakeVolume.problem(3, 7, 0, totalSilence = false, buzzOnly = false))
        assertNull(WakeVolume.problem(7, 7, 0, totalSilence = false, buzzOnly = false))
    }

    @Test fun mutedIsRaisedToHalfSoNotLow() {
        assertEquals(4, WakeVolume.ringVolume(0, 7, 0))
        assertNull(WakeVolume.problem(0, 7, 0, totalSilence = false, buzzOnly = false))
    }

    @Test fun liftCoversALowVolume() {
        assertEquals(4, WakeVolume.ringVolume(1, 7, 50))
        assertEquals(5, WakeVolume.ringVolume(1, 7, 70))
        assertEquals(7, WakeVolume.ringVolume(1, 7, 100))
        // Never turned down.
        assertEquals(6, WakeVolume.ringVolume(6, 7, 50))
        assertNull(WakeVolume.problem(1, 7, 50, totalSilence = false, buzzOnly = false))
        // A lift not in the list is treated as the default.
        assertEquals(1, WakeVolume.ringVolume(1, 7, 33))
    }

    @Test fun totalSilenceComesFirst() {
        assertEquals(Problem.SILENCE, WakeVolume.problem(7, 7, 0, totalSilence = true, buzzOnly = false))
        assertEquals(Problem.SILENCE, WakeVolume.problem(1, 7, 100, totalSilence = true, buzzOnly = false))
    }

    @Test fun buzzOnlyIsNeverWarned() {
        assertNull(WakeVolume.problem(1, 7, 0, totalSilence = true, buzzOnly = true))
    }

    @Test fun noStreamInfoIsNotAProblem() {
        assertNull(WakeVolume.problem(0, 0, 0, totalSilence = false, buzzOnly = false))
    }

    @Test fun fixIsDeskClocksElevenSixteenths() {
        assertEquals(5, WakeVolume.fixVolume(1, 7))
        assertEquals(11, WakeVolume.fixVolume(0, 16))
        assertEquals(15, WakeVolume.fixVolume(15, 16))
        assertEquals(71, WakeVolume.percent(5, 7))
    }

    @Test fun saidOnceADayAndClearedWhenFixed() {
        assertEquals(Say.POST, WakeVolume.say(Problem.LOW, "", "2027-01-05"))
        assertEquals(Say.NONE, WakeVolume.say(Problem.LOW, "2027-01-05", "2027-01-05"))
        assertEquals(Say.POST, WakeVolume.say(Problem.LOW, "2027-01-04", "2027-01-05"))
        assertEquals(Say.CLEAR, WakeVolume.say(null, "2027-01-05", "2027-01-05"))
        assertEquals(Say.NONE, WakeVolume.say(null, "", "2027-01-05"))
    }

    @Test fun defaultsKeepTheOldBehaviour() {
        assertEquals(0, PhoneSettings().wakeVolumeMin)
        assertEquals("", PhoneSettings().wakeVolSaid)
    }
}
