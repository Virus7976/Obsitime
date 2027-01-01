package app.obsitime.data

import app.obsitime.notify.shared.Phrase

/**
 * ObsiTime's notice wording: a pool per kind, picked by the shared Wordsmith (Settings › Notifications › Wording).
 * The first phrase of each pool is the plain one and needs only the values that kind always has.
 * Placeholders: task, from, at, until, next, nextAt, so_far, usual, left, target, words, streak, minutes, gap,
 * last, untracked, kept, part, why, count, list, plannedAt, goalLeft. No AI: these are the only words.
 */
object NoticeWords {
    const val PLAN_START = "plan-start"
    const val PLAN_SWITCH = "plan-switch"
    const val PLAN_END = "plan-end"
    const val PLAN_END_LAST = "plan-end-last"
    const val USUAL = "usual"
    const val LEFT = "left"
    const val GOAL = "goal"
    const val LIMIT = "limit"
    const val FOCUS = "focus"
    const val NUDGE = "nudge"
    const val NUDGE_PLAN = "nudge-plan"
    const val EVENING = "evening"
    const val BEHIND = "behind"
    const val BEHIND_MANY = "behind-many"
    const val BREAK = "break"

    /** A planned block starts and nothing runs. */
    val planStart = listOf(
        Phrase("Planned now: {task}", "Until {until}"),
        Phrase("{task} starts now", "Planned until {until}"),
        Phrase("Time for {task}", "On the plan until {until}"),
        Phrase("{task}, {at} to {until}", "Start it with one tap"),
        Phrase("Your {task} block is here", "It runs to {until}"),
        Phrase("Next up: {task}", "Planned {at} to {until}"),
        Phrase("Over to {task}", "As planned, until {until}"),
        Phrase("{task} is on the plan now", "{kept} of the plan kept so far"),
        Phrase("{task} this {part}", "The block runs to {until}"),
        Phrase("Ready for {task}?", "Planned now, until {until}"),
        Phrase("Start {task}", "Your plan says now, until {until}"),
        Phrase("{task} now", "{goalLeft} left on its goal today"),
    )

    /** A planned block starts while something else ({from}) runs. */
    val planSwitch = listOf(
        Phrase("Planned now: {task}", "{from} is running. Switch when you are ready."),
        Phrase("Time to switch to {task}", "{from} has had {so_far}"),
        Phrase("{task} starts now", "Still on {from}? Switch with one tap."),
        Phrase("Your plan moves to {task}", "Planned until {until}"),
        Phrase("Wrap up {from}", "{task} is planned until {until}"),
        Phrase("Next on the plan: {task}", "{from} so far: {so_far}"),
        Phrase("Over to {task}?", "Planned {at} to {until}"),
        Phrase("{task} block now", "Switch from {from}, or keep going"),
        Phrase("Ready to move to {task}?", "{kept} of the plan kept so far"),
        Phrase("{task} is up", "Planned until {until}"),
    )

    /** A block ended while its task still runs, and another block comes later today. */
    val planEnd = listOf(
        Phrase("{task} block is over", "Next: {next} at {nextAt}"),
        Phrase("That was the {task} block", "{next} is planned at {nextAt}"),
        Phrase("{task} ran its planned time", "Up next: {next} at {nextAt}"),
        Phrase("Planned {task} time is done", "{next} at {nextAt}, or keep going"),
        Phrase("End of the {task} block", "{so_far} so far. {next} at {nextAt}."),
        Phrase("Time to wrap up {task}", "{next} starts at {nextAt}"),
        Phrase("{task}: block done", "Next on the plan: {next}, {nextAt}"),
        Phrase("Wrapping up {task}?", "{next} comes at {nextAt}"),
    )

    /** A block ended while its task still runs, and it was the last block today. */
    val planEndLast = listOf(
        Phrase("{task} block is over", "That was the last block on today's plan"),
        Phrase("Planned {task} time is done", "The rest of today is open"),
        Phrase("End of the {task} block", "{kept} of the plan kept today"),
        Phrase("That wraps up the plan", "{task} keeps running until you stop it"),
        Phrase("{task} ran its planned time", "Nothing else is planned today"),
        Phrase("Last block done: {task}", "Keep going, or call it here"),
        Phrase("The plan is done for today", "{task}: {so_far} so far"),
        Phrase("{task}: the block is over", "Stop now, or keep going"),
    )

    /** A learned usual time ({why}: "On 4 of the last 5 Mondays, around 07:00"). */
    val usual = listOf(
        Phrase("Usually {task} now", "{why}"),
        Phrase("{task} time?", "{why}"),
        Phrase("Around now it is {task}", "{why}"),
        Phrase("Your usual {task}", "{why}"),
        Phrase("{task}, as usual?", "{why}"),
        Phrase("This is when {task} happens", "{why}"),
        Phrase("Starting {task}?", "{why}"),
        Phrase("{task} this {part}?", "{why}"),
        Phrase("Usual time for {task}", "{why}"),
    )

    /** "Still School?": a run longer than usual. */
    val left = listOf(
        Phrase("Still {task}?", "{so_far} so far, usually {usual}"),
        Phrase("Still {task}?", "{so_far} so far"),
        Phrase("{task} is still running", "{so_far} now. Usually {usual}."),
        Phrase("Still on {task}?", "It has run {so_far}"),
        Phrase("Did {task} end a while ago?", "Stop at the time it really ended"),
        Phrase("{task}, {so_far} and counting", "Longer than usual ({usual})"),
        Phrase("Is {task} still going?", "{so_far} so far. Stop it, or keep it running."),
        Phrase("{task} has run {so_far}", "Usually {usual}. Still at it?"),
        Phrase("Long {task} today", "{so_far} so far. Still going?"),
        Phrase("Checking in on {task}", "{so_far} on the clock"),
        Phrase("{task} for {so_far}?", "Tap Stop at if it ended earlier"),
    )

    /** What runs reached today's goal. */
    val goal = listOf(
        Phrase("{task}: {target} today", "Goal reached. It keeps running until you stop it."),
        Phrase("{task} goal reached", "{target} done today. Next: {next} at {nextAt}."),
        Phrase("{target} of {task} done", "That is the goal for today"),
        Phrase("Goal met: {task}", "{streak} days in a row now"),
        Phrase("{task}: {target} in", "The rest of the block, to {until}, is extra"),
        Phrase("You hit {target} of {task}", "Keep going or stop here"),
        Phrase("{task} is done for today", "{target}, as planned. {next} at {nextAt}."),
        Phrase("That is {target} of {task}", "Goal reached. Anything more is a bonus."),
        Phrase("{task} goal, done", "{streak} days running"),
        Phrase("Today's {task} goal is in", "Stop now, or keep going"),
        Phrase("{target} of {task} today", "Nice work. Next on the plan: {next}."),
    )

    /** What runs reached today's limit. */
    val limit = listOf(
        Phrase("{task}: {target} today, at your limit", "Stop now, or keep going."),
        Phrase("{task} has reached its limit", "{target} today"),
        Phrase("That is your {task} limit", "{target} for today. Stop here?"),
        Phrase("{target} of {task} today", "Your limit. {next} is next on the plan."),
        Phrase("Limit reached: {task}", "Stop now, or keep going"),
        Phrase("{task} is at {target}", "That is the most you wanted today"),
        Phrase("Time to put {task} down?", "{target} today, your limit"),
        Phrase("{task} limit", "{target} done. {next} at {nextAt} is planned."),
        Phrase("Enough {task} for today?", "You set {target} as the limit"),
    )

    /** "Start for 25 min" is up. */
    val focus = listOf(
        Phrase("{minutes} min of {task} is up", "It keeps running until you stop it."),
        Phrase("Focus time is up", "{minutes} min of {task}. Stop or keep going."),
        Phrase("{minutes} min on {task}, done", "Take a break, or keep the timer on"),
        Phrase("That was {minutes} min of {task}", "Next on the plan: {next} at {nextAt}"),
        Phrase("{task}: {minutes} min in", "Good time to stretch"),
        Phrase("Time is up on {task}", "{minutes} min done. Still running."),
        Phrase("Focus done: {task}", "Keep going, or stop here"),
        Phrase("{minutes} minutes of {task}", "The stretch is over. The timer is not."),
        Phrase("{task} stretch complete", "{minutes} min. Stop, or one more round?"),
    )

    /** Nothing has run for a while, and no block is planned now. */
    val nudge = listOf(
        Phrase("Nothing tracked for {gap}", "What are you doing?"),
        Phrase("What are you up to?", "Nothing has run for {gap}"),
        Phrase("{gap} untracked", "Tap what you are doing"),
        Phrase("Quiet {part}?", "Nothing tracked for {gap}"),
        Phrase("Still there?", "{gap} since the last task"),
        Phrase("What is next?", "Nothing running for {gap}"),
        Phrase("Pick up where you left off?", "{last} ended {gap} ago"),
        Phrase("Time between things", "{gap} so far. What now?"),
        Phrase("Back to {last}?", "Nothing has run for {gap}"),
        Phrase("Untracked for {gap}", "One tap starts something"),
        Phrase("A gap of {gap}", "Fill it in now while you remember"),
    )

    /** Nothing has run for a while, and a block is planned now. */
    val nudgePlan = listOf(
        Phrase("Planned now: {task}", "Nothing tracked for {gap}"),
        Phrase("{task} is on the plan", "Until {until}. Start it?"),
        Phrase("Your plan says {task}", "Nothing has run for {gap}"),
        Phrase("Ready for {task}?", "Planned until {until}"),
        Phrase("{task} is waiting", "On the plan until {until}"),
        Phrase("Start {task}?", "{gap} untracked, and {task} is planned now"),
        Phrase("Still time for {task}", "Planned until {until}"),
        Phrase("Not tracking, {task} planned", "One tap starts it"),
        Phrase("Catch the {task} block", "It runs to {until}"),
    )

    /** The evening check: part of today is not tracked. */
    val evening = listOf(
        Phrase("{untracked} not tracked today", "Fill in what you remember"),
        Phrase("Some of today is blank", "{untracked} not tracked. Fill in now?"),
        Phrase("{untracked} to fill in", "A minute now saves guessing later"),
        Phrase("Before the day ends", "{untracked} of today is not tracked"),
        Phrase("A few gaps today", "{untracked} in all. Fill them in while it is fresh."),
        Phrase("{untracked} unaccounted for", "Tap to fill in the gaps"),
        Phrase("Wrap up today", "{untracked} not tracked yet"),
        Phrase("Filling in today?", "{untracked} open. {kept} of the plan kept."),
        Phrase("Today has {untracked} of gaps", "Fill in, or call it a day"),
        Phrase("Your day so far", "{untracked} not tracked"),
    )

    /** Goals still open in the evening: one goal. */
    val behind = listOf(
        Phrase("{task}: {left} to go today", "Your goal is {words}."),
        Phrase("{task}: {left} to go", "Planned at {plannedAt}"),
        Phrase("Still time for {task}", "{left} left on today's goal"),
        Phrase("{left} of {task} to go", "{plannedAt} is on the plan for it"),
        Phrase("{task} goal is open", "{left} more today. Start now?"),
        Phrase("A little more {task}?", "{left} to reach today's goal"),
        Phrase("Room for {task} this {part}?", "{left} to go"),
        Phrase("{task} is waiting", "{left} left on today's goal"),
        Phrase("{task}: {streak} days in a row", "{left} more keeps it going"),
    )

    /** Goals still open in the evening: several. */
    val behindMany = listOf(
        Phrase("{count} goals to go today", "{list}"),
        Phrase("{count} goals still open", "{list}"),
        Phrase("A few goals left today", "{list}"),
        Phrase("Still open today", "{list}"),
        Phrase("Goals for today", "{list}"),
        Phrase("{count} goals in reach", "{list}"),
        Phrase("The day's goals", "{list}"),
        Phrase("{count} to go", "{list}"),
    )

    /** Break reminders: the one line on the running card after {long} with no gap ([BreakNudge]). */
    val breakLine = listOf(
        Phrase("{long} without a break"),
        Phrase("{long} on the go. Time for a break?"),
        Phrase("{long} straight. Stretch your legs?"),
        Phrase("No break for {long}"),
        Phrase("{long} in a row. A short break helps."),
        Phrase("Still going after {long}. Break?"),
        Phrase("{long} of {task}. Rest your eyes?"),
        Phrase("{long} nonstop. Ten minutes off?"),
        Phrase("Break time? {long} without one"),
    )

    /** Every pool by kind, for tests and the debug samples. */
    val ALL: Map<String, List<Phrase>> = mapOf(
        PLAN_START to planStart, PLAN_SWITCH to planSwitch, PLAN_END to planEnd, PLAN_END_LAST to planEndLast,
        USUAL to usual, LEFT to left, GOAL to goal, LIMIT to limit, FOCUS to focus, NUDGE to nudge,
        NUDGE_PLAN to nudgePlan, EVENING to evening, BEHIND to behind, BEHIND_MANY to behindMany, BREAK to breakLine,
    )

    /**
     * A task's name for the words: the last level of its path, cut at [max] characters with "…", so a phrase reads
     * whole in the shade for any name length ("Reading", "A very long project name th…").
     */
    fun name(path: String, max: Int = 26): String {
        val leaf = app.obsi.core.time.TimePaths.leafOf(path).ifEmpty { path }.trim()
        return if (leaf.length <= max) leaf else leaf.take(max - 1).trimEnd() + "…"
    }

    /** "morning" (5 to 12), "afternoon" (to 17), "evening" (to 22), else "night". */
    fun partOf(minute: Int): String = when (Math.floorMod(minute, 24 * 60) / 60) {
        in 5..11 -> "morning"
        in 12..16 -> "afternoon"
        in 17..21 -> "evening"
        else -> "night"
    }
}
