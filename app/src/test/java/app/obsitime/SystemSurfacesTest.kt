package app.obsitime

import app.obsi.core.time.PathRow
import app.obsitime.system.AutoTag
import app.obsitime.system.ShareNote
import app.obsitime.system.Shortcuts
import app.obsitime.system.TileTap
import app.obsitime.system.Trust
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone surfaces' rules with no Android in them: who may start a timer, the shortcuts, the tile, share, auto tags. */
class SystemSurfacesTest {
    @Test fun anotherAppNeedsAutomation() {
        assertTrue("our own shortcut", Trust.allowed(ours = true, automationOn = false))
        assertFalse("another app, Automation off", Trust.allowed(ours = false, automationOn = false))
        assertTrue("another app, Automation on", Trust.allowed(ours = false, automationOn = true))
        assertTrue(Trust.matches("abc", "abc"))
        assertFalse(Trust.matches("", ""))
        assertFalse(Trust.matches(null, "abc"))
        assertFalse(Trust.matches("abd", "abc"))
    }

    @Test fun shortcutsPutStopFirstWhileRunning() {
        val ranked = listOf("School/Math", "Phone", "phone", "Old", "Body", "Music")
        val rows = mapOf("old" to PathRow("Old", archived = true))
        assertEquals(listOf("School/Math", "Phone", "Body", "Music"), Shortcuts.plan(ranked, rows, running = null))
        assertEquals(listOf("stop:school/math", "Phone", "Body", "Music"), Shortcuts.plan(ranked, rows, running = "school/math"))
        assertEquals(emptyList<String>(), Shortcuts.plan(emptyList(), emptyMap(), null))
    }

    @Test fun tileIsAToggle() {
        assertEquals(TileTap.Stop, TileTap.of(running = true, startsLast = true, last = "School"))
        assertEquals(TileTap.StartLast("School"), TileTap.of(running = false, startsLast = true, last = "School"))
        assertEquals(TileTap.Pick, TileTap.of(running = false, startsLast = false, last = "School"))
        assertEquals("nothing ran yet", TileTap.Pick, TileTap.of(running = false, startsLast = true, last = null))
    }

    @Test fun sharedTextIsOneLine() {
        assertEquals("Great article https://x.y/z", ShareNote.textOf("Great article", "https://x.y/z"))
        assertEquals("https://x.y/z", ShareNote.textOf("https://x.y/z", "https://x.y/z"))
        assertEquals("a b", ShareNote.textOf(null, " a\n\n b "))
        assertEquals("", ShareNote.textOf(null, null))
        assertEquals(500, ShareNote.textOf(null, "x".repeat(900)).length)
    }

    @Test fun autoTagsOnlyWhenOnAndAtMostThree() {
        assertNull("off", AutoTag.tagged(false, "Did math", listOf("math")))
        assertEquals("Did math #math", AutoTag.tagged(true, "Did math", listOf("math")))
        assertNull("nothing new", AutoTag.tagged(true, "Did #math", listOf("math")))
        assertEquals("a #b #c #d", AutoTag.tagged(true, "a", listOf("b", "c", "d", "e")))
        assertEquals("room is shared with other background tags", "a #b", AutoTag.tagged(true, "a", listOf("b", "c"), alreadyAdded = 2))
        assertNull(AutoTag.tagged(true, "a", listOf("b"), alreadyAdded = 3))
        assertNull(AutoTag.tagged(true, "  ", listOf("b")))
        assertEquals(listOf("math"), AutoTag.added("Did it #focus", "Did it #focus #math"))
    }
}
