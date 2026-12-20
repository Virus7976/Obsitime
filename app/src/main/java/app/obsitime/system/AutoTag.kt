package app.obsitime.system

import android.content.Context
import app.obsi.core.ai.Ai
import app.obsi.core.ai.AiAuto
import app.obsi.core.ai.TimeTagIdeas
import app.obsi.core.ai.TimeTags

/**
 * Auto (off by default), the one switch at the top of Settings › AI service, shared by every Obsi app
 * ([AiAuto.flag]). It was "Add tags for me" in Notifications; [migrate] carries that choice over once.
 * After an entry's note is saved, from the notification's Note, the Stop sheet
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

    /** Auto is on. No AI needed: without a service the note's words are matched against your own tags. */
    fun isOn(context: Context): Boolean = AiAuto.flag(context)

    /**
     * Once: the old "Add tags for me" switch, if it was on, turns Auto on. The AI setup is first pulled from the
     * other Obsi apps, so this change (the newest) never replaces their services and keys with an empty setup.
     */
    suspend fun migrate(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains(KEY_ON)) return
        val wasOn = p.getBoolean(KEY_ON, false)
        if (wasOn) {
            runCatching { Ai.pullFromOthers(context) }
            if (!AiAuto.flag(context)) AiAuto.set(context, true)
        }
        p.edit().remove(KEY_ON).apply()
    }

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
