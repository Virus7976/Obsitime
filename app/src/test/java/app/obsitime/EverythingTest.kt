package app.obsitime

import app.obsi.core.time.DailyConfig
import app.obsi.core.time.Entry
import app.obsi.core.time.Lines
import app.obsi.core.time.PathRow
import app.obsi.core.time.StorageMode
import app.obsi.core.time.StoreEnv
import app.obsi.core.time.TimeShared
import app.obsi.core.time.TimeStore
import app.obsitime.data.DayNote
import app.obsitime.data.Everything
import app.obsitime.data.ExportOptions
import app.obsitime.data.FileTimeIo
import app.obsitime.data.PhoneBackup
import app.obsitime.data.PhoneSettings
import app.obsitime.data.Plan
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Random

/**
 * Export everything and Import everything, end to end on folders on disk: one vault's entries, plans, ratings,
 * paths with rates and settings go out as one folder and come back into a fresh vault; a vault with notes of its
 * own is merged into, never replaced; a second import adds nothing.
 */
class EverythingTest {
    private lateinit var dir: File
    private val rand = Random(3)
    private val now = LocalDateTime.of(2026, 12, 20, 12, 0)

    private fun io(name: String) = FileTimeIo(File(dir, name))

    private fun store(io: FileTimeIo, device: String = "phone") = TimeStore(
        StoreEnv(
            io = io, device = { device }, daily = { DailyConfig("", "YYYY-MM-DD", "", "default") },
            clock = { now }, rand = { rand.nextDouble() },
        ),
    ).also { it.loadShared() }

    @Before fun setUp() { dir = Files.createTempDirectory("obsitime-everything").toFile() }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun entry(id: String, start: Int, end: Int, path: String, note: String = "") = Entry(id, start, end, path, null, note, true)

    /** Vault A: a settings note with a rate and a template, two days of entries, a plan and a rating. */
    private fun vaultA(): Pair<FileTimeIo, TimeStore> {
        val io = io("a")
        io.create(TimeShared.SHARED_PATH, TimeShared.newSharedFile(TimeShared.DEFAULT.copy(rounding = 15, roundingScope = "export")) + "\n## Day templates\n\n- School day\n")
        val s = store(io)
        s.saveRow(PathRow("Work", colour = "#4c7bd9", goal = "2h a day", rate = 40.0))
        s.loadShared()
        s.add("2026-12-18", entry("w1", 540, 780, "Work/Acme", "#deep"))
        s.add("2026-12-19", entry("m1", 600, 660, "School/Math"))
        io.process("2026-12-19.md") { t -> DayNote.writeRating(Plan.write(t, listOf(Plan.Item(540, 600, "Work/Acme", true, false))), 5, listOf("Start earlier"), 80, 60) }
        return io to s
    }

    private fun export(io: FileTimeIo, s: TimeStore): File {
        val entries = s.allEntries(StorageMode.DailyNote).flatMap { it.entries }
        val b = Everything.Bundle(
            entries = entries, settings = s.shared, rows = s.rows, sharedText = io.read(TimeShared.SHARED_PATH),
            days = Everything.daysIn(s, io), phoneText = PhoneBackup.text(PhoneSettings(wakeCode = "abc123", planSlot = 15), "phoneA", "2026-12-20T12:00:00Z"),
            exported = "2026-12-20T12:00:00Z", options = ExportOptions(ZoneOffset.UTC, rows = s.rowMap()),
        )
        val out = File(dir, "export/ObsiTime 2026-12-20").also { it.mkdirs() }
        for ((name, text) in Everything.files(b)) File(out, name).writeText(text, Charsets.UTF_8)
        return out
    }

    private fun readFolder(f: File) = Everything.read { name -> File(f, name).takeIf { it.isFile }?.readText(Charsets.UTF_8) }

    @Test fun theFolderHoldsEveryPart() {
        val (io, s) = vaultA()
        val out = export(io, s)
        val names = out.list()!!.toSet()
        assertEquals(setOf(Everything.MANIFEST, Everything.ENTRIES_CSV, Everything.ENTRIES_JSON, Everything.DAYS, Everything.GOALS, Everything.SHARED, Everything.PHONE), names)
        assertTrue(File(out, Everything.ENTRIES_CSV).readText().contains("Work/Acme"))
        // Money goes in the CSV because a path has a rate.
        assertTrue(File(out, Everything.ENTRIES_CSV).readText().lineSequence().first().endsWith(",rate,amount"))
        assertTrue(File(out, Everything.GOALS).readText().contains("2h a day"))
    }

    @Test fun roundTripIntoAFreshVault() {
        val (ioA, sA) = vaultA()
        val r = readFolder(export(ioA, sA))
        assertEquals(2, r.backup.entries.size)
        assertEquals("abc123", r.phone!!.settings["wakeCode"].toString().trim('"'))

        val ioB = io("b")
        val sB = store(ioB)
        val done = Everything.importInto(sB, ioB, r)
        assertEquals(2, done.added)
        assertEquals(2, done.notesMade)
        assertEquals(1, done.plans)
        assertEquals(1, done.ratings)
        assertTrue(done.settingsCopied)
        // The settings note came over as it was: template section, rounding, the rate.
        val shared = ioB.read(TimeShared.SHARED_PATH)!!
        assertTrue(shared.contains("## Day templates"))
        assertEquals(15, sB.shared.rounding)
        assertEquals(40.0, sB.row("Work").rate!!, 0.0)
        // Same entries, same days, same plan and rating.
        val back = sB.allEntries(StorageMode.DailyNote).flatMap { it.entries }.sortedBy { it.date }
        // The ids came over as they were, so a second import (or a sync) matches them.
        assertEquals(sA.allEntries(StorageMode.DailyNote).flatMap { it.entries }.sortedBy { it.date }.map { it.id }, back.map { it.id })
        assertEquals("#deep", back[0].note)
        assertEquals(listOf(540 to 780, 600 to 660), back.map { it.start to it.end })
        val note = ioB.read("2026-12-19.md")!!
        assertEquals("Work/Acme", Plan.parse(note).single().path)
        assertEquals(5, DayNote.rating(note)!!.rating)
        assertTrue(Everything.summary(done).startsWith("Added 2 entries. Made 2 notes. 1 plan"))

        // A second import finds everything there and adds nothing.
        val again = Everything.importInto(sB, ioB, r)
        assertEquals(0, again.added)
        assertEquals(2, again.already)
        assertEquals(0, again.notesMade)
        assertEquals(0, again.plans)
        assertEquals(1, again.plansKept)
        assertEquals(0, again.ratings)
    }

    @Test fun aVaultWithItsOwnNotesIsMergedNeverReplaced() {
        val (ioA, sA) = vaultA()
        val r = readFolder(export(ioA, sA))

        val ioC = io("c")
        ioC.create(TimeShared.SHARED_PATH, TimeShared.newSharedFile(TimeShared.DEFAULT))
        val mine = "---\nmood: fine\n---\nMy own words.\n\n%% hours-plan %%\n- [ ] 08:00 – 09:00 **Body/Run**\n%% /hours-plan %%\n"
        ioC.create("2026-12-19.md", mine)
        val sC = store(ioC)
        sC.saveRow(PathRow("Work", colour = "#d9534f"))
        sC.loadShared()
        val done = Everything.importInto(sC, ioC, r)
        assertFalse(done.settingsCopied)
        assertEquals(1, done.notesMade)
        assertEquals(1, done.notesMerged)
        assertEquals(1, done.plansKept)
        val note = ioC.read("2026-12-19.md")!!
        // Their words, property and plan stay; the entry and the rating were added.
        assertTrue(note.contains("My own words."))
        assertTrue(note.contains("mood: fine"))
        assertEquals("Body/Run", Plan.parse(note).single().path)
        assertEquals(5, DayNote.rating(note)!!.rating)
        assertTrue(note.contains("School/Math"))
        // A colour set here stays; the rate and goal it did not have came over.
        val work = sC.row("Work")
        assertEquals("#d9534f", work.colour)
        assertEquals(40.0, work.rate!!, 0.0)
        assertEquals("2h a day", work.goal)
        // Nothing of the vault's own text was lost.
        assertNotNull(Lines(note))
    }

    @Test fun aFolderThatIsNotAnExportIsRefusedInWords() {
        val empty = File(dir, "nothing").also { it.mkdirs() }
        val e = runCatching { readFolder(empty) }.exceptionOrNull()
        assertTrue(e is Everything.NotOurs)
        assertTrue(e!!.message!!.contains("not an ObsiTime export"))
    }
}
