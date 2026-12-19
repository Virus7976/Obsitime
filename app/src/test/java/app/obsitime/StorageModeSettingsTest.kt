package app.obsitime

import app.obsi.core.time.Lines
import app.obsi.core.time.StorageMode
import app.obsi.core.time.TimeShared
import app.obsitime.data.SettingChoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The settings screens write values the shared file and the desktop plugin both understand. */
class StorageModeSettingsTest {
    @Test fun everyStorageChoiceIsAMode() {
        assertEquals(StorageMode.entries.map { it.id }, SettingChoices.STORAGE.map { it.first })
        SettingChoices.STORAGE.forEach { (id, _) -> assertNotNull(StorageMode.of(id)) }
        assertNull(StorageMode.of("weekly"))
    }

    @Test fun storageChoiceSurvivesTheSharedFile() {
        for (m in StorageMode.entries) {
            val l = Lines(TimeShared.newSharedFile())
            TimeShared.setShared(l, "storage", TimeShared.DEFAULT.copy(storage = m))
            assertEquals(m, TimeShared.readShared(l.toString()).storage)
        }
    }

    @Test fun askChoicesMapToMinutes() {
        assertEquals(0, SettingChoices.askMinutes("every-stop"))
        assertEquals(10, SettingChoices.askMinutes("over-10-min"))
        assertEquals(30, SettingChoices.askMinutes("over-30-min"))
        assertNull(SettingChoices.askMinutes("end-of-day"))
        assertNull(SettingChoices.askMinutes("never"))
        // Every offered answer is one the shared file reads back as itself.
        for ((id, _) in SettingChoices.ASK) {
            val l = Lines(TimeShared.newSharedFile())
            TimeShared.setShared(l, "ask", TimeShared.DEFAULT.copy(ask = id))
            assertEquals(id, TimeShared.readShared(l.toString()).ask)
        }
    }

    @Test fun ratingAndModeChoicesRoundTrip() {
        for ((id, _) in SettingChoices.RATING) {
            val l = Lines(TimeShared.newSharedFile())
            TimeShared.setShared(l, "rating", TimeShared.DEFAULT.copy(rating = id))
            assertEquals(id, TimeShared.readShared(l.toString()).rating)
        }
        for ((id, _) in SettingChoices.MODE) {
            val l = Lines(TimeShared.newSharedFile())
            TimeShared.setShared(l, "mode", TimeShared.DEFAULT.copy(mode = id))
            assertEquals(id, TimeShared.readShared(l.toString()).mode)
        }
    }

    @Test fun awakeAndClockInput() {
        assertEquals("06:30-22:30", SettingChoices.awakeOrNull("6:30 - 22:30"))
        assertEquals("08:00-01:00", SettingChoices.awakeOrNull("08:00-01:00"))
        assertNull(SettingChoices.awakeOrNull("25:00-10:00"))
        assertNull(SettingChoices.awakeOrNull("morning"))
        assertEquals("09:05", SettingChoices.clockOrNull("9:05"))
        assertNull(SettingChoices.clockOrNull("9:60"))
    }

    @Test fun deviceNamesAreSafe() {
        assertEquals("pixel-9", SettingChoices.deviceName(" Pixel 9 "))
        assertEquals("phone", SettingChoices.deviceName("!!!"))
        assertTrue(SettingChoices.deviceName("Jake's Phone").matches(Regex("""[a-z0-9-]+""")))
    }
}
