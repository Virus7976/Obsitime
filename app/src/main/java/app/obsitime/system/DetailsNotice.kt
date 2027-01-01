package app.obsitime.system

import android.app.Notification
import android.app.NotificationManager
import android.app.RemoteInput
import android.content.Context
import android.graphics.drawable.Icon
import app.obsi.core.notify.NoticeKit
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeChannels
import app.obsi.core.time.notify.TimeLinks
import app.obsi.core.time.notify.TimeNotifications
import app.obsi.core.time.notify.TimeTargets

/**
 * "Math · 58m · Add details": the card after a stop when Ask for details is When it stops (or the path always
 * asks). One **Add details** button opens the inline reply; your tags for this path sit above the keyboard as
 * choices, so one tap saves `#algebra`. A typed reply keeps its #tags (the note format does not change). It goes to
 * the same receiver as the running card's Note, so the save, the "Note saved" line and Undo are the ones you know.
 * Same id as the entry's How was it card, so it replaces it and is never shown twice. Gone after 10 minutes.
 */
object DetailsNotice {
    private const val TIMEOUT = 10 * 60_000L

    /** Tag choices as the reply chips show them: "#algebra", at most five. Pure, for tests. */
    fun choices(tags: List<String>): List<String> =
        tags.map { it.trim().trimStart('#') }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(5).map { "#$it" }

    fun post(context: Context, t: TimeTargets, date: String, entryId: String, path: String, minutes: Int, rating: Int?, tags: List<String>, private: Boolean) {
        TimeChannels.ensure(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled()) return
        val id = TimeActions.idFor(date, entryId)
        val reply = NoticeKit.broadcast(context, t.receiver, id * 4 + 2, TimeActions.NOTE, mutable = true) {
            putString(TimeActions.EXTRA_DATE, date)
            putString(TimeActions.EXTRA_ID, entryId)
        }
        val chips = choices(tags)
        val input = RemoteInput.Builder(TimeActions.KEY_TEXT).setLabel("Note or #tag").apply {
            if (chips.isNotEmpty()) setChoices(chips.toTypedArray())
        }.build()
        val add = Notification.Action.Builder(Icon.createWithResource("android", android.R.drawable.ic_menu_edit), "Add details", reply)
            .addRemoteInput(input)
            .setAllowGeneratedReplies(false)
            .build()
        val open = TimeNotifications.activity(context, t.main, id * 4 + 3) {
            putString(TimeLinks.EXTRA_OPEN, TimeLinks.OPEN_ENTRY)
            putString(TimeLinks.EXTRA_DATE, date)
            putString(TimeLinks.EXTRA_ENTRY, entryId)
        }
        val title = listOfNotNull(TimePaths.leafOf(path).ifEmpty { path }, TimeDates.duration(minutes), rating?.let { "★$it" }).joinToString(" · ")
        fun base() = Notification.Builder(context, TimeChannels.REFLECT)
            .setSmallIcon(t.smallIcon)
            .setColor(TimeNotifications.accent(context))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setTimeoutAfter(TIMEOUT)
            .setContentIntent(open)
        val b = base()
            .setContentTitle(title)
            .setContentText(if (chips.isEmpty()) "Add details" else "Add details: " + chips.take(3).joinToString(" "))
            .setVisibility(if (private) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC)
            .addAction(add)
        if (private) b.setPublicVersion(base().setContentTitle("Add details").build())
        runCatching { nm.notify(id, b.build()) }
    }
}
