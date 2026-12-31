package app.obsitime.data

/**
 * Keyboard shortcuts for a tablet or Chromebook keyboard: Ctrl and one key, on the main screens (a sheet is a
 * window of its own and keeps its keys). Ctrl + A, C, V, X and Z are never taken, so editing text works as
 * always. The same list shows in the app (Ctrl + /) and in Android's own keyboard shortcuts list. No Android in
 * it: keys are the lower-case names after "KEYCODE_".
 */
object KeyMap {
    /** One shortcut: the action it asks for, the key with Ctrl, what it does, and how the key is written. */
    data class Shortcut(val action: String, val key: String, val what: String, val shown: String)

    val all: List<Shortcut> = listOf(
        Shortcut("start", "enter", "Start, or switch task", "Ctrl + Enter"),
        Shortcut("stop", "s", "Stop", "Ctrl + S"),
        Shortcut("resume", "r", "Resume what just ended", "Ctrl + R"),
        Shortcut("add", "n", "Add past entry", "Ctrl + N"),
        Shortcut("day", "d", "Today, full screen", "Ctrl + D"),
        Shortcut("fold", "h", "Fold or open the timer card", "Ctrl + H"),
        Shortcut("plan", "p", "Plan today", "Ctrl + P"),
        Shortcut("rate", "t", "Rate the day", "Ctrl + T"),
        Shortcut("search", "f", "Search entries", "Ctrl + F"),
        Shortcut("log", "1", "Time log", "Ctrl + 1"),
        Shortcut("review", "2", "Review", "Ctrl + 2"),
        Shortcut("settings", "comma", "Settings", "Ctrl + ,"),
        Shortcut("keys", "slash", "These shortcuts", "Ctrl + /"),
    )

    /** The shortcuts that still work while a text box has the keyboard: none of them changes any entry. */
    val whileTyping = setOf("search", "keys", "log", "review")

    /** Keys that mean the same as another: the number pad's Enter, the number pad's digits. */
    private val SAME = mapOf("numpad_enter" to "enter", "numpad_1" to "1", "numpad_2" to "2", "numpad_divide" to "slash")

    /**
     * The action for [key] pressed with Ctrl (and not Alt). Shift is allowed only for "/" (it is "?" on many
     * layouts). Null when the key is not a shortcut, so it passes on.
     */
    fun of(ctrl: Boolean, shift: Boolean, alt: Boolean, key: String): String? {
        if (!ctrl || alt) return null
        val k = key.lowercase().removePrefix("keycode_").let { SAME[it] ?: it }
        if (shift && k != "slash") return null
        return all.firstOrNull { it.key == k }?.action
    }
}
