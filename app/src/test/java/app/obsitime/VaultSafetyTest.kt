package app.obsitime

import app.obsi.core.time.Lines
import app.obsitime.data.DataTools
import app.obsitime.data.Snapshots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** An import's Undo never takes the person's text, and every file it touched has a copy from before. */
class VaultSafetyTest {
    @Test fun undoKeepsARegionWithAHandTypedLine() {
        val l = Lines("# Day\nMine\n\n%% hours import %%\nremember the receipt\n%% /hours import %%\n")
        assertFalse(DataTools.dropIfEmpty(l, "import"))
        assertTrue(l.toString().contains("remember the receipt"))
    }

    @Test fun undoDropsAnEmptiedRegionOnly() {
        val l = Lines("# Day\nMine\n\n%% hours import %%\n%% /hours import %%\n")
        assertTrue(DataTools.dropIfEmpty(l, "import"))
        assertEquals("# Day\nMine\n", l.toString())
        assertFalse("no region, nothing to drop", DataTools.dropIfEmpty(l, "import"))
    }

    @Test fun undoRemovesOnlyItsOwnLines() {
        val text = "# Day\nMine\n\n# Time\n%% hours import %%\n- 09:00 – 10:00 **A** ^a\n- 10:00 – 11:00 **B** ^b\n%% /hours import %%\nAfter\n"
        val l = Lines(text)
        assertEquals(1, DataTools.removeMany(l, setOf(Triple("import", "2026-12-19", "a"))))
        assertEquals(text.replace("- 09:00 – 10:00 **A** ^a\n", ""), l.toString())
    }

    @Test fun snapshotsKeepTheFirstCopyOfEachFile() {
        val dir = Files.createTempDirectory("obsitime-snap").toFile()
        try {
            val s = Snapshots(dir)
            assertNull(s.copyOf("vault", "Daily/2026-12-19.md"))
            s.take("vault", "Daily/2026-12-19.md", "# Day\nMine\n")
            // A second import of the same note keeps the copy from before the first one.
            s.take("vault", "Daily/2026-12-19.md", "# Day\nMine\n%% hours import %%\n")
            s.take("vault", "Obsi/ObsiTime/Imported from Toggl.md", null)
            assertEquals("# Day\nMine\n", s.copyOf("vault", "Daily/2026-12-19.md"))
            assertEquals("", s.copyOf("vault", "Obsi/ObsiTime/Imported from Toggl.md"))
            assertNull("the phone's files are apart", s.copyOf("phone", "Daily/2026-12-19.md"))
            assertEquals(2, s.count())
            s.clear()
            assertEquals(0, s.count())
        } finally {
            dir.deleteRecursively()
        }
    }
}
