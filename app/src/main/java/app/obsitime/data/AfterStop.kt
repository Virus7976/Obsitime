package app.obsitime.data

import app.obsi.core.time.TimeSettings
import app.obsi.core.time.TimeShared
import app.obsi.core.time.notify.TimeActions

/**
 * What to ask after an entry ends. Nothing is asked twice: an entry that already has a rating (set while it ran,
 * in Edit entry, or in Obsidian) gets no "How was it?", and one that already has a note gets no "Add a note".
 */
object AfterStop {
    /** "How was it?" (the notice and the widget's Bad · OK · Good). */
    fun askRating(minutes: Int, rating: Int?, s: TimeSettings): Boolean =
        rating == null && TimeActions.askAfterStop(minutes, s)

    /** The questions after an entry ends, asked one at a time in this order. */
    enum class Step { RATE, DETAILS }

    /**
     * What to ask after [minutes] of a path ended, by a Stop or by starting something else (a switch asks the same
     * as a Stop, never more): "How was it?" when unrated, then the note and tags when [asksDetails] (Ask for details
     * or the path's Ask, not asked before) or, with ratings off, when the note is empty. Off the clock asks nothing.
     */
    fun steps(minutes: Int, rating: Int?, note: String, s: TimeSettings, offClock: Boolean, asksDetails: Boolean): List<Step> =
        if (offClock) emptyList()
        else listOfNotNull(
            Step.RATE.takeIf { askRating(minutes, rating, s) },
            Step.DETAILS.takeIf { asksDetails || askNote(minutes, note, s) },
        )

    /** "Add a note", for when ratings are off. */
    fun askNote(minutes: Int, note: String, s: TimeSettings): Boolean =
        note.isBlank() && s.rating == "off" && TimeShared.askAfter(s.ask).let { it != Int.MAX_VALUE && minutes >= it }
}
