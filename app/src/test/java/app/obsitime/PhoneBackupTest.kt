package app.obsitime

import app.obsitime.data.PhoneBackup
import app.obsitime.data.PhoneSettings
import app.obsitime.data.WakeNext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** This phone's settings in the vault, for a new phone: what travels, what stays, and when it asks or writes. */
class PhoneBackupTest {
    private val fields = Json { encodeDefaults = true }.encodeToJsonElement(PhoneSettings.serializer(), PhoneSettings()).jsonObject.keys

    @Test fun everyFieldThatStaysIsARealField() {
        for (k in PhoneBackup.SKIP) assertTrue("$k is not in PhoneSettings", k in fields)
    }

    @Test fun theNameAndTheMomentStayTheAlarmCodeTravels() {
        val p = PhoneSettings(device = "pixel", wakeCode = "hash-of-qr", wakeCodeKind = "QR code", planSlot = 15, wakeNext = WakeNext("2026-12-20", 1L), usualAsked = listOf("x"))
        val part = PhoneBackup.part(p)
        assertFalse("device" in part)
        assertFalse("wakeNext" in part)
        assertFalse("usualAsked" in part)
        assertEquals(JsonPrimitive("hash-of-qr"), part["wakeCode"])
        assertEquals(JsonPrimitive(15), part["planSlot"])
    }

    @Test fun aNewPhoneTakesTheSettingsAndKeepsItsOwnName() {
        val old = PhoneSettings(device = "old", planSlot = 15, buzz = "strong", favourites = listOf("Work"), wakeCode = "h")
        val r = PhoneBackup.read(PhoneBackup.text(old, "aaaa", "2026-12-20T12:00:00Z"))!!
        assertEquals("aaaa", r.from)
        val fresh = PhoneSettings(device = "new")
        val got = PhoneBackup.apply(fresh, r.settings)
        assertEquals("new", got.device)
        assertEquals(15, got.planSlot)
        assertEquals("strong", got.buzz)
        assertEquals(listOf("Work"), got.favourites)
        assertEquals("h", got.wakeCode)
    }

    @Test fun oneBadFieldNeverCostsTheRest() {
        val r = PhoneBackup.read("""{"format":"obsitime-phone","version":1,"from":"a","settings":{"planSlot":"lots","buzz":"off","unknown":1,"device":"x"}}""")!!
        val got = PhoneBackup.apply(PhoneSettings(), r.settings)
        assertEquals(PhoneSettings().planSlot, got.planSlot)
        assertEquals("off", got.buzz)
        assertEquals("phone", got.device)
    }

    @Test fun aFileThatIsNotOneDoesNothing() {
        assertNull(PhoneBackup.read(null))
        assertNull(PhoneBackup.read("not json"))
        assertNull(PhoneBackup.read("""{"format":"other","settings":{}}"""))
        assertNull(PhoneBackup.read("""{"format":"obsitime-phone","version":99,"settings":{}}"""))
    }

    @Test fun theOfferShowsOnceOnANewPhoneOnly() {
        val theirs = PhoneBackup.read(PhoneBackup.text(PhoneSettings(planSlot = 15), "aaaa", "t"))
        val none: (String) -> Boolean = { false }
        // New phone, still as installed: ask.
        assertTrue(PhoneBackup.offers(PhoneSettings(), theirs, "bbbb", none, answered = false))
        // Its own file, answered, declined on some device, or this phone already set up: never.
        assertFalse(PhoneBackup.offers(PhoneSettings(), theirs, "aaaa", none, answered = false))
        assertFalse(PhoneBackup.offers(PhoneSettings(), theirs, "bbbb", none, answered = true))
        assertFalse(PhoneBackup.offers(PhoneSettings(), theirs, "bbbb", { it == "new-phone:aaaa" }, answered = false))
        assertFalse(PhoneBackup.offers(PhoneSettings(buzz = "off"), theirs, "bbbb", none, answered = false))
        assertFalse(PhoneBackup.offers(PhoneSettings(), null, "bbbb", none, answered = false))
        assertEquals("new-phone:aaaa", PhoneBackup.offerId("aaaa"))
    }

    @Test fun aNewPhoneNeverWritesOverTheOtherPhonesFileBeforeItIsAsked() {
        val theirs = PhoneBackup.read(PhoneBackup.text(PhoneSettings(planSlot = 15), "aaaa", "t"))
        val none: (String) -> Boolean = { false }
        assertFalse(PhoneBackup.mayWrite(PhoneSettings(), null, theirs, "bbbb", none, answered = false))
        // Once answered (or this phone is set up), its own settings go in.
        assertTrue(PhoneBackup.mayWrite(PhoneSettings(), null, theirs, "bbbb", none, answered = true))
        assertTrue(PhoneBackup.mayWrite(PhoneSettings(buzz = "off"), null, theirs, "bbbb", none, answered = false))
        // With no file yet, it writes; with the same settings there, it does not.
        assertTrue(PhoneBackup.mayWrite(PhoneSettings(), null, null, "bbbb", none, answered = false))
        val mine = PhoneBackup.read(PhoneBackup.text(PhoneSettings(buzz = "off"), "bbbb", "t"))
        assertFalse(PhoneBackup.mayWrite(PhoneSettings(buzz = "off"), mine, theirs, "bbbb", none, answered = false))
    }

    @Test fun twoPhonesOnOneVaultNeverWriteOverEachOther() {
        // Phone A writes, then phone B (set up, so it writes at once): A's settings must still be in the file.
        val a = PhoneSettings(planSlot = 15, buzz = "strong")
        val b = PhoneSettings(planSlot = 30, buzz = "off")
        val afterA = PhoneBackup.withPhone(null, a, "aaaa", "2026-12-20T12:00:00Z")
        val afterB = PhoneBackup.withPhone(afterA, b, "bbbb", "2026-12-21T12:00:00Z")
        val all = PhoneBackup.readAll(afterB)
        assertEquals(setOf("aaaa", "bbbb"), all.map { it.from }.toSet())
        assertEquals(PhoneBackup.part(a), PhoneBackup.mine(all, "aaaa")!!.settings)
        // A writes again: still one entry each, B's kept.
        val again = PhoneBackup.readAll(PhoneBackup.withPhone(afterB, a.copy(buzz = "soft"), "aaaa", "2026-12-22T12:00:00Z"))
        assertEquals(2, again.size)
        assertEquals(PhoneBackup.part(b), PhoneBackup.mine(again, "bbbb")!!.settings)
        // A new phone is offered the newest other phone, never its own, never a declined one.
        val none: (String) -> Boolean = { false }
        assertEquals("aaaa", PhoneBackup.newestOther(again, "cccc", none)!!.from)
        assertEquals("bbbb", PhoneBackup.newestOther(again, "aaaa", none)!!.from)
        assertEquals("bbbb", PhoneBackup.newestOther(again, "cccc") { it == "new-phone:aaaa" }!!.from)
        // A file in the export's one-phone form still reads.
        assertEquals("aaaa", PhoneBackup.readAll(PhoneBackup.text(a, "aaaa", "t")).single().from)
    }

    @Test fun defaultsAreDefault() {
        assertTrue(PhoneBackup.isDefault(PhoneSettings()))
        // Moment-to-moment state does not make a phone "set up".
        assertTrue(PhoneBackup.isDefault(PhoneSettings(notifyAsked = true, device = "new", onboarded = true)))
        assertFalse(PhoneBackup.isDefault(PhoneSettings(planSlot = 15)))
    }
}
