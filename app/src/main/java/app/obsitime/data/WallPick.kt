package app.obsitime.data

/**
 * How the wallpaper reaches the phone, with no Android in it so it can be tested. Live is the moving wallpaper;
 * Picture is a still image of the same drawing, set again when something changes and every quarter hour. Picture
 * works where live wallpapers do not: Samsung's lock screen, and launchers or phones that skip live wallpapers.
 */
object WallPick {
    /** Settings › Screens › Wallpaper › Kind. */
    const val LIVE = "live"
    const val PICTURE = "picture"
    val KINDS = listOf(LIVE to "Live", PICTURE to "Picture")

    /** Settings › Screens › Wallpaper › Show on. */
    const val HOME = "home"
    const val LOCK = "lock"
    const val BOTH = "both"
    val WHERE = listOf(HOME to "Home screen", LOCK to "Lock screen", BOTH to "Both")

    /** How often a picture is drawn again while nothing changes. Inexact and never wakes the phone. */
    const val REFRESH_MS = 15 * 60_000L

    fun kind(v: String): String = if (v == PICTURE) PICTURE else LIVE
    fun where(v: String): String = when (v) { HOME, LOCK -> v; else -> BOTH }

    /** What to set: the live wallpaper (the system's picker decides home and lock), and pictures for each screen. */
    data class Targets(val live: Boolean, val pictureHome: Boolean, val pictureLock: Boolean) {
        val anyPicture: Boolean get() = pictureHome || pictureLock
    }

    /**
     * The targets for [kind] and [where]. Samsung's lock screen never runs a live wallpaper, so there the lock screen
     * takes a picture even when the kind is Live. Live on the lock screen only is a picture too: the system's picker
     * can not set a live wallpaper on the lock screen alone on most phones.
     */
    fun targets(kind: String, where: String, samsung: Boolean): Targets {
        val w = where(where)
        val home = w != LOCK
        val lock = w != HOME
        return if (kind(kind) == PICTURE) Targets(live = false, pictureHome = home, pictureLock = lock)
        else Targets(live = home, pictureHome = false, pictureLock = lock && (samsung || !home))
    }

    fun isSamsung(manufacturer: String?): Boolean = manufacturer?.trim()?.equals("samsung", ignoreCase = true) == true

    /** The live wallpaper took: the phone's live wallpaper is ours. */
    fun liveTook(ourPackage: String, currentPackage: String?): Boolean = currentPackage != null && currentPackage == ourPackage

    /**
     * You set it and it is gone: a launcher (minimal launchers set their own plain wallpaper), a theme or the phone
     * replaced it. Said once in one line with Set it again; never set again by itself.
     */
    fun replaced(wanted: Boolean, liveOn: Boolean, pictureOn: Boolean): Boolean = wanted && !liveOn && !pictureOn

    /**
     * The picture's size: the whole screen, or the launcher's wished size when it is bigger (a launcher that scrolls
     * the wallpaper asks for a wider one). 0 or less means it does not say.
     */
    fun pictureSize(screenW: Int, screenH: Int, desiredW: Int, desiredH: Int): Pair<Int, Int> {
        val w = minOf(screenW, screenH).coerceAtLeast(1)
        val h = maxOf(screenW, screenH).coerceAtLeast(1)
        return maxOf(w, if (desiredW > 0) desiredW else 0) to maxOf(h, if (desiredH > 0) desiredH else 0)
    }

    /** The part of a [bw]×[bh] picture the phone should show: a [sw]×[sh] screen in its middle. */
    fun cropHint(bw: Int, bh: Int, sw: Int, sh: Int): IntArray {
        val w = minOf(bw, minOf(sw, sh)); val h = minOf(bh, maxOf(sw, sh))
        val l = (bw - w) / 2; val t = (bh - h) / 2
        return intArrayOf(l, t, l + w, t + h)
    }

    /** Back from the system's picker without our live wallpaper on: offer a picture instead. */
    fun offerPicture(wentToPicker: Boolean, liveTook: Boolean): Boolean = wentToPicker && !liveTook

    /**
     * The picture we set is still the phone's wallpaper: the id the phone gave it is still the current one. 0 or less
     * means we never set one there (or the phone does not say), so it is not ours.
     */
    fun stillOurs(savedId: Int, currentId: Int): Boolean = savedId > 0 && savedId == currentId

    /**
     * Whether to draw and set the picture now. A change (task started, stopped, switched, settings) always counts.
     * The quarter-hour tick waits while the screen is off: nobody sees it, and the next tick or change catches up.
     * Never set the same picture twice.
     */
    fun shouldSet(changed: Boolean, screenOn: Boolean, lastKey: Long, newKey: Long): Boolean {
        if (newKey == lastKey) return false
        return changed || screenOn
    }

    /** The key of one picture: what it draws, rounded to the quarter hour so the ring's now dot does not force a set. */
    fun key(vararg parts: Any?, nowMin: Int): Long {
        var h = 1125899906842597L
        for (p in parts) h = 31 * h + (p?.hashCode() ?: 0)
        return 31 * h + nowMin / 15
    }
}
