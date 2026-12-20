package app.obsitime.data

import android.content.Context

/**
 * "Add tags for me" (off by default): when on, tags you already use that a saved note names are added to the
 * entry in the background, with no prompt, and shown with Undo like the other background changes.
 * When off, the sheets only suggest them as faint chips.
 */
object AutoTags {
    private const val PREFS = "time-ui"
    private const val KEY = "auto-tags"

    fun isOn(c: Context): Boolean = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun setOn(c: Context, on: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
}
