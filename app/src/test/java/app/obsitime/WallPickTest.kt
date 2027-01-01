package app.obsitime

import app.obsitime.data.PhoneSettings
import app.obsitime.data.WallPick
import app.obsitime.data.WallPick.Targets
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallPickTest {
    @Test fun liveStaysTheDefaultWhereItWorks() {
        assertEquals(Targets(live = true, pictureHome = false, pictureLock = false), WallPick.targets(WallPick.LIVE, WallPick.BOTH, samsung = false))
        assertEquals(Targets(live = true, pictureHome = false, pictureLock = false), WallPick.targets(WallPick.LIVE, WallPick.HOME, samsung = false))
    }

    @Test fun samsungsLockScreenTakesAPicture() {
        assertEquals(Targets(live = true, pictureHome = false, pictureLock = true), WallPick.targets(WallPick.LIVE, WallPick.BOTH, samsung = true))
        assertEquals("home only never touches the lock screen", Targets(true, false, false), WallPick.targets(WallPick.LIVE, WallPick.HOME, samsung = true))
        assertTrue(WallPick.isSamsung("samsung"))
        assertTrue(WallPick.isSamsung(" Samsung "))
        assertFalse(WallPick.isSamsung("Google"))
        assertFalse(WallPick.isSamsung(null))
    }

    @Test fun liveOnTheLockScreenAloneIsAPicture() {
        assertEquals(Targets(live = false, pictureHome = false, pictureLock = true), WallPick.targets(WallPick.LIVE, WallPick.LOCK, samsung = false))
    }

    @Test fun pictureGoesWhereItIsAsked() {
        assertEquals(Targets(false, true, true), WallPick.targets(WallPick.PICTURE, WallPick.BOTH, samsung = false))
        assertEquals(Targets(false, true, false), WallPick.targets(WallPick.PICTURE, WallPick.HOME, samsung = true))
        assertEquals(Targets(false, false, true), WallPick.targets(WallPick.PICTURE, WallPick.LOCK, samsung = false))
        assertTrue(WallPick.targets(WallPick.PICTURE, WallPick.LOCK, false).anyPicture)
        assertFalse(WallPick.targets(WallPick.LIVE, WallPick.HOME, false).anyPicture)
    }

    @Test fun unknownValuesFallBackToTheDefaults() {
        assertEquals(WallPick.LIVE, WallPick.kind(""))
        assertEquals(WallPick.LIVE, WallPick.kind("video"))
        assertEquals(WallPick.BOTH, WallPick.where(""))
        assertEquals(WallPick.BOTH, WallPick.where("sky"))
    }

    @Test fun backFromThePickerWithoutOursOffersAPicture() {
        assertTrue(WallPick.liveTook("app.obsitime", "app.obsitime"))
        assertFalse("a picture on the phone has no live package", WallPick.liveTook("app.obsitime", null))
        assertFalse(WallPick.liveTook("app.obsitime", "com.other.live"))
        assertTrue(WallPick.offerPicture(wentToPicker = true, liveTook = false))
        assertFalse(WallPick.offerPicture(wentToPicker = true, liveTook = true))
        assertFalse("never offered without a try", WallPick.offerPicture(wentToPicker = false, liveTook = false))
    }

    @Test fun anotherWallpaperPickedStopsTheRefresh() {
        assertTrue(WallPick.stillOurs(42, 42))
        assertFalse("someone picked another wallpaper", WallPick.stillOurs(42, 43))
        assertFalse("never set", WallPick.stillOurs(0, 0))
        assertFalse("the phone does not say", WallPick.stillOurs(42, 0))
        assertFalse(WallPick.stillOurs(-1, -1))
    }

    @Test fun thePictureIsSetOnlyWhenItChangesAndSomeoneCanSeeIt() {
        assertFalse("the same picture twice", WallPick.shouldSet(changed = true, screenOn = true, lastKey = 7, newKey = 7))
        assertTrue(WallPick.shouldSet(changed = true, screenOn = false, lastKey = 7, newKey = 8))
        assertTrue(WallPick.shouldSet(changed = false, screenOn = true, lastKey = 7, newKey = 8))
        assertFalse("the tick waits while the screen is off", WallPick.shouldSet(changed = false, screenOn = false, lastKey = 7, newKey = 8))
    }

    @Test fun theKeyMovesOnlyOnTheQuarterHourOrWhatItDraws() {
        val a = WallPick.key("Reading", "ring", 1080, nowMin = 600)
        assertEquals("within the same quarter hour", a, WallPick.key("Reading", "ring", 1080, nowMin = 614))
        assertNotEquals("next quarter hour", a, WallPick.key("Reading", "ring", 1080, nowMin = 615))
        assertNotEquals("another task", a, WallPick.key("Gym", "ring", 1080, nowMin = 600))
        assertNotEquals("nothing runs", a, WallPick.key(null, "ring", 1080, nowMin = 600))
        assertEquals(WallPick.REFRESH_MS, 15 * 60_000L)
    }

    @Test fun oldSettingsFilesKeepLive() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString(PhoneSettings.serializer(), """{"wallStyle":"ring"}""")
        assertEquals(WallPick.LIVE, old.wallKind)
        assertEquals(WallPick.BOTH, old.wallWhere)
        assertEquals(0, old.wallPicHome)
        assertEquals(0, old.wallPicLock)
    }

    @Test fun somethingElseReplacingItIsNoticedButNeverFought() {
        assertTrue("a launcher set its own plain wallpaper", WallPick.replaced(wanted = true, liveOn = false, pictureOn = false))
        assertFalse(WallPick.replaced(wanted = true, liveOn = true, pictureOn = false))
        assertFalse(WallPick.replaced(wanted = true, liveOn = false, pictureOn = true))
        assertFalse("removed by you is not replaced", WallPick.replaced(wanted = false, liveOn = false, pictureOn = false))
    }

    @Test fun thePictureFillsTheScreenOrTheLaunchersWish() {
        assertEquals(1080 to 2400, WallPick.pictureSize(1080, 2400, 0, 0))
        assertEquals("landscape is turned to portrait", 1080 to 2400, WallPick.pictureSize(2400, 1080, -1, -1))
        assertEquals("a scrolling launcher asks for a wider one", 2160 to 2400, WallPick.pictureSize(1080, 2400, 2160, 2400))
        assertEquals("a smaller wish never shrinks it", 1080 to 2400, WallPick.pictureSize(1080, 2400, 800, 1200))
    }

    @Test fun theScreenSitsInTheMiddleOfAWiderPicture() {
        assertEquals(listOf(540, 0, 1620, 2400), WallPick.cropHint(2160, 2400, 1080, 2400).toList())
        assertEquals(listOf(0, 0, 1080, 2400), WallPick.cropHint(1080, 2400, 1080, 2400).toList())
        assertEquals(listOf(0, 0, 1080, 2400), WallPick.cropHint(1080, 2400, 2400, 1080).toList())
    }
}
