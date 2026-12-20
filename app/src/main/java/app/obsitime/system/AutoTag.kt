package app.obsitime.system

import android.content.Context
import app.obsi.core.ai.TimeTagIdeas
import app.obsi.core.ai.TimeTags

/**
 * "Add tags for me" (off by default): after an entry's note is saved, from the notification's Note, the Stop sheet
 * or the entry sheet, the fitting #tags are added to the note in the background, silently, with Undo in Today
 * like every background change. Uses the AI service when it is set up and word matching against your own tags
 * otherwise (core [TimeTagIdeas]). At most 3 tags; a tag you have never used only when the AI is sure.
 *
 * With it off, the same ideas show as faint chips under the note instead ([TimeTagIdeas.suggest]), and nothing
 * is added unless you tap one.
 */
object AutoTag {
    private const val PREFS = "obsitime_autotag"
    private const val KEY_ON = "on"

    fun isOn(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)

    fun setOn(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()

    /**
     * The note with the tags to add, or null when nothing changes. Pure: [ideas] are what [TimeTagIdeas.suggest]
     * gave; only [TimeTagIdeas.MAX] are added in all, counting tags added by other background steps.
     */
    fun tagged(on: Boolean, note: String, ideas: List<String>, alreadyAdded: Int = 0): String? {
        if (!on || note.isBlank()) return null
        val room = TimeTagIdeas.MAX - alreadyAdded
        if (room <= 0) return null
        val next = TimeTagIdeas.appendTo(note, ideas.take(room))
        return next.takeIf { it != note }
    }

    /** The tags [tagged] added, for the "Tagged #focus" line under Undo. */
    fun added(before: String, after: String): List<String> {
        val had = TimeTags.tagsIn(before).toSet()
        return TimeTags.tagsIn(after).filter { it !in had }
    }
}
