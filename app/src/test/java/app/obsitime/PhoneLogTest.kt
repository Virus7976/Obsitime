package app.obsitime

import app.obsi.core.time.DailyConfig
import app.obsi.core.time.Entry
import app.obsi.core.time.StorageMode
import app.obsi.core.time.StoreEnv
import app.obsi.core.time.TimeShared
import app.obsi.core.time.TimeStore
import app.obsitime.data.FileTimeIo
import app.obsitime.data.PhoneLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import java.util.Random

/**
 * No vault linked: tracking still works, kept on the phone (the same store over the app's own folder), and every
 * entry moves into the vault once one is linked, exactly once.
 */
class PhoneLogTest {
    private lateinit var dir: File
    private lateinit var phoneIo: FileTimeIo
    private lateinit var vaultIo: FileTimeIo
    private var now: LocalDateTime = at(9, 0)
    private val rand = Random(7)

    private fun at(h: Int, m: Int): LocalDateTime = LocalDateTime.of(2026, 12, 19, h, m)

    private fun env(io: FileTimeIo) = StoreEnv(
        io = io,
        device = { "phone" },
        daily = { DailyConfig("", "YYYY-MM-DD", "", "default") },
        clock = { now },
        rand = { rand.nextDouble() },
    )

    /** The phone store as the Tracker runs it with no vault: pinned settings. */
    private fun phoneStore(): TimeStore = TimeStore(env(phoneIo)).also { s ->
        if (phoneIo.read(TimeShared.SHARED_PATH) != null) s.loadShared()
        s.adopt(PhoneLog.pinned(s.shared), s.rows)
    }

    private fun vaultStore(): TimeStore = TimeStore(env(vaultIo)).also { it.loadShared() }

    @Before fun setUp() {
        dir = Files.createTempDirectory("obsitime-phone").toFile()
        phoneIo = FileTimeIo(File(dir, "phone"))
        vaultIo = FileTimeIo(File(dir, "vault"))
    }

    @After fun tearDown() { dir.deleteRecursively() }

    /** Work 09:00–09:30, then School running from 09:30. */
    private fun trackOnPhone(phone: TimeStore) {
        phone.start("Work", at(9, 0))
        now = at(9, 30)
        phone.start("School", at(9, 30))
        now = at(10, 0)
    }

    @Test fun withNoVaultEntriesAreKeptOnThePhone() {
        val phone = phoneStore()
        trackOnPhone(phone)
        assertEquals(2, PhoneLog.count(phone))
        val day = phone.day("2026-12-19")
        assertEquals(listOf("Work", "School"), day.entries.map { it.path })
        assertEquals("School", phone.running()?.path)
        // One Waiting file, no daily notes made on the phone.
        assertEquals(listOf(TimeStore.WAITING_PATH), phoneIo.list(""))
    }

    @Test fun pinnedSettingsKeepWhatWasChosen() {
        val chosen = TimeShared.DEFAULT.copy(storage = StorageMode.Month, createDaily = true, rating = "off")
        val p = PhoneLog.pinned(chosen)
        assertEquals(StorageMode.DailyNote, p.storage)
        assertEquals(false, p.createDaily)
        assertEquals("off", p.rating)
    }

    @Test fun linkingAVaultMovesEveryEntryIn() {
        val phone = phoneStore()
        trackOnPhone(phone)
        val ids = phone.day("2026-12-19").entries.map { it.id }
        val vault = vaultStore()

        val moved = PhoneLog.flushInto(phone, phoneIo, vault, vaultIo)

        assertEquals(2, moved)
        assertEquals(0, PhoneLog.count(phone))
        val day = vault.day("2026-12-19")
        assertEquals(ids, day.entries.map { it.id })
        assertEquals(listOf("Work", "School"), day.entries.map { it.path })
        assertEquals(30, day.entries.first().min)
        // The running entry still runs, now in the vault.
        assertEquals("School", vault.running()?.path)
        // Into the daily note (made, since the vault's settings allow it), not left waiting.
        assertNotNull(vaultIo.read("2026-12-19.md"))
        assertTrue(vault.waitingEntries().isEmpty())
    }

    @Test fun movingTwiceMakesNoCopies() {
        val phone = phoneStore()
        trackOnPhone(phone)
        val vault = vaultStore()
        PhoneLog.flushInto(phone, phoneIo, vault, vaultIo)
        assertEquals(0, PhoneLog.flushInto(phone, phoneIo, vault, vaultIo))
        assertEquals(2, vault.day("2026-12-19").entries.size)
    }

    @Test fun aMoveCutOffAfterTheVaultWriteMakesNoCopy() {
        val phone = phoneStore()
        trackOnPhone(phone)
        val vault = vaultStore()
        // The first entry reached the vault, but the phone copy was never removed.
        val first = phone.day("2026-12-19").entries.first().entry
        vault.add("2026-12-19", first.copy(device = "", date = "", line = -1), first.id)

        assertEquals(2, PhoneLog.flushInto(phone, phoneIo, vault, vaultIo))

        assertEquals(0, PhoneLog.count(phone))
        val day = vault.day("2026-12-19")
        assertEquals(2, day.entries.size)
        assertEquals(1, day.entries.count { it.id == first.id })
    }

    @Test fun ratingAndNoteMoveWithTheEntry() {
        val phone = phoneStore()
        phone.add("2026-12-19", Entry("", 8 * 60, 8 * 60 + 45, "Reading", 5, "Finished chapter 3 #focus"))
        val vault = vaultStore()
        PhoneLog.flushInto(phone, phoneIo, vault, vaultIo)
        val e = vault.day("2026-12-19").entries.single()
        assertEquals(5, e.rating)
        assertEquals("Finished chapter 3 #focus", e.note)
    }

    @Test fun settingsChosenOnThePhoneGoToAVaultThatHasNone() {
        // The first run with no vault: "A file a month" was picked. The file holds the choice, not the pinned one.
        phoneIo.create(TimeShared.SHARED_PATH, TimeShared.newSharedFile(TimeShared.DEFAULT.copy(storage = StorageMode.Month)))
        val phone = phoneStore()
        assertEquals(StorageMode.DailyNote, phone.shared.storage)
        trackOnPhone(phone)
        val vault = vaultStore()

        PhoneLog.flushInto(phone, phoneIo, vault, vaultIo)

        assertEquals(StorageMode.Month, vault.shared.storage)
        assertEquals(2, vault.day("2026-12-19").entries.size)
        assertNull(vaultIo.read("2026-12-19.md"))
    }

    @Test fun aVaultWithItsOwnSettingsKeepsThem() {
        vaultIo.create(TimeShared.SHARED_PATH, TimeShared.newSharedFile(TimeShared.DEFAULT))
        phoneIo.create(TimeShared.SHARED_PATH, TimeShared.newSharedFile(TimeShared.DEFAULT.copy(storage = StorageMode.Year)))
        val phone = phoneStore()
        trackOnPhone(phone)
        val vault = vaultStore()

        PhoneLog.flushInto(phone, phoneIo, vault, vaultIo)

        assertEquals(StorageMode.DailyNote, vault.shared.storage)
        assertEquals(2, vault.day("2026-12-19").entries.size)
    }

    private val ARCHIVE = "Obsi/ObsiTime/Imported from WorkingHours.md"
    private val ARCHIVE_TEXT = "---\ntags: [hours-log]\n---\n%% hours import %%\n## 2025-03-01\n- 09:00 – 10:00 **School** ^ta1\n## 2025-03-02\n- 08:00 – 09:00 **Gym** ^ta2\n%% /hours import %%\n"

    @Test fun anArchiveOnThePhoneMovesIntoTheVaultWhole() {
        phoneIo.create(ARCHIVE, ARCHIVE_TEXT)
        val phone = phoneStore()
        assertEquals(60, phone.day("2025-03-01").total)
        val vault = vaultStore()

        assertEquals(2, PhoneLog.flushInto(phone, phoneIo, vault, vaultIo))

        assertEquals(ARCHIVE_TEXT, vaultIo.read(ARCHIVE))
        assertNull(phoneIo.read(ARCHIVE))
        assertEquals(60, vault.day("2025-03-02").total)
        assertNull("no daily note is made for imported days", vaultIo.read("2025-03-01.md"))
    }

    @Test fun anArchiveTheVaultHasGetsOnlyTheMissingLines() {
        phoneIo.create(ARCHIVE, ARCHIVE_TEXT)
        vaultIo.create(ARCHIVE, "%% hours import %%\n## 2025-03-01\n- 09:00 – 10:00 **School** ^ta1\n%% /hours import %%\n")
        val phone = phoneStore()
        val vault = vaultStore()

        PhoneLog.flushInto(phone, phoneIo, vault, vaultIo)

        assertEquals(listOf("ta1", "ta2"), listOf("2025-03-01", "2025-03-02").flatMap { d -> vault.day(d).entries.map { it.id } })
        assertNull(phoneIo.read(ARCHIVE))
        assertEquals(0, PhoneLog.flushInto(phone, phoneIo, vault, vaultIo))
    }

    @Test fun onlyHeaderTellsAnEmptiedArchive() {
        assertTrue(app.obsitime.data.DataTools.onlyHeader("---\ntags: [hours-log]\n---\n\n"))
        assertTrue(app.obsitime.data.DataTools.onlyHeader(""))
        assertEquals(false, app.obsitime.data.DataTools.onlyHeader("---\ntags: [hours-log]\n---\nMy own line\n"))
    }
}
