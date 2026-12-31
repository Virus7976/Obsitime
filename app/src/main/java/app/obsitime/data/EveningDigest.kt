package app.obsitime.data

import kotlinx.serialization.Serializable

/**
 * The one evening notice. Before, up to five could land in the same hour (Evening check, Review your day, Goals
 * still open, "Alarm at 6:30 for Gym", "You're away"). Now they come together, once, at the evening time: the
 * most useful part leads (the title and the first button), the others are a line each, and tomorrow's alarm keeps
 * its Skip. Copied from how Google Calendar and Gmail fold several items into one summary notice instead of a pile.
 * No Android in it.
 */
object EveningDigest {
    enum class Lead { REVIEW, UNTRACKED, GOALS, ALARM }

    /** Tomorrow's alarm as the card says it. [title]: "Alarm at 6:30 for Gym"; [line]: "Tomorrow, 30m before Gym at 7:00". */
    @Serializable
    data class Alarm(val date: String, val title: String, val line: String, val state: State) {
        enum class State { SET, SKIPPED, AWAY }
    }

    /**
     * What one evening holds, kept so a button (Skip, Undo, a review done) can redraw the card without reading
     * the day again. Each part is null when it has nothing to say.
     * [review]: how the plan went ("3h of 4h of the plan kept (75%)"), or "" for "How did today go?".
     * [untracked]: "2h 10m not tracked". [goals]: "Reading: 30m to go today". [goalPath]: the one time goal behind, for Start.
     * [leadTitle], [leadText]: the varied words picked for the leading part when it was posted.
     */
    @Serializable
    data class Card(
        val date: String,
        val review: String? = null,
        val untracked: String? = null,
        val goals: String? = null,
        val goalPath: String = "",
        val alarm: Alarm? = null,
        val leadTitle: String = "",
        val leadText: String = "",
    ) {
        val empty: Boolean get() = review == null && untracked == null && goals == null && alarm == null
    }

    fun lead(c: Card): Lead? = when {
        c.review != null -> Lead.REVIEW
        c.untracked != null -> Lead.UNTRACKED
        c.goals != null -> Lead.GOALS
        c.alarm != null -> Lead.ALARM
        else -> null
    }

    fun alarmLine(a: Alarm): String = when (a.state) {
        Alarm.State.SET -> a.title
        Alarm.State.SKIPPED -> "Tomorrow's alarm is skipped"
        Alarm.State.AWAY -> "You're away, so tomorrow's alarm is off"
    }

    /** The alarm's button: Skip alarm, Undo skip, or Turn alarm on. */
    fun alarmAction(a: Alarm): String = when (a.state) {
        Alarm.State.SET -> "Skip alarm"
        Alarm.State.SKIPPED -> "Undo skip"
        Alarm.State.AWAY -> "Turn alarm on"
    }

    /** The plain title and text of the leading part, used when no varied words were picked. */
    fun plain(c: Card): Pair<String, String>? = when (lead(c)) {
        Lead.REVIEW -> "Review your day" to (c.review?.takeIf { it.isNotBlank() } ?: "How did today go? Then plan tomorrow")
        Lead.UNTRACKED -> c.untracked!! to "Fill in what you remember"
        Lead.GOALS -> c.goals!! to "Start one now, or let it be for today"
        Lead.ALARM -> c.alarm!!.let { a ->
            when (a.state) {
                Alarm.State.SET -> a.title to a.line
                Alarm.State.SKIPPED -> alarmLine(a) to a.line
                Alarm.State.AWAY -> alarmLine(a) to "Not on your home Wi-Fi. Turn it on if you'll be home."
            }
        }
        null -> null
    }

    /** The title and the lines under it: the lead's own text first, then one line per other part. */
    fun words(c: Card): Pair<String, List<String>>? {
        val l = lead(c) ?: return null
        val (pt, px) = plain(c) ?: return null
        val title = c.leadTitle.ifBlank { pt }
        val text = c.leadText.ifBlank { px }
        val lines = buildList {
            add(text)
            if (l != Lead.UNTRACKED && c.untracked != null) add(c.untracked)
            if (l != Lead.GOALS && c.goals != null) add(c.goals)
            if (l != Lead.ALARM && c.alarm != null) add(alarmLine(c.alarm))
        }
        return title to lines.filter { it.isNotBlank() }.distinct()
    }

    /**
     * Heard, or shown quietly: a day to review, time to fill in, a goal behind or an alarm that will not ring
     * (away) are worth a sound. Only "Alarm at 6:30" (or skipped) stays quiet, as the alarm's own notice always was.
     */
    fun heard(c: Card): Boolean = c.review != null || c.untracked != null || c.goals != null || c.alarm?.state == Alarm.State.AWAY

    /** The review is done: the card without it. */
    fun reviewed(c: Card): Card = c.copy(review = null, leadTitle = if (lead(c) == Lead.REVIEW) "" else c.leadTitle, leadText = if (lead(c) == Lead.REVIEW) "" else c.leadText)

    /** The goal was started from the card: the card without goals. */
    fun goalStarted(c: Card): Card = c.copy(goals = null, goalPath = "", leadTitle = if (lead(c) == Lead.GOALS) "" else c.leadTitle, leadText = if (lead(c) == Lead.GOALS) "" else c.leadText)

    /** Quiet today: only the alarm stays. */
    fun quiet(c: Card): Card = Card(c.date, alarm = c.alarm)

    /** The alarm changed (Skip, Undo, Turn it on, a new plan): the card with the new one, or without it. */
    fun withAlarm(c: Card, a: Alarm?): Card {
        val wasLead = lead(c) == Lead.ALARM
        val next = c.copy(alarm = a)
        return if (wasLead || lead(next) == Lead.ALARM) next.copy(leadTitle = "", leadText = "") else next
    }
}
