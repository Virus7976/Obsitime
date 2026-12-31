package app.obsitime.system

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import app.obsi.core.time.notify.TimeChannels

/**
 * Letting ObsiTime's reminders through Do Not Disturb, the Android way. No app can force this; the phone decides.
 *
 * What lets a notification through DND, and what ObsiTime does about each:
 *  1. Its category. Every nudge, evening check, "How was it" and "Still running?" is CATEGORY_REMINDER, so the
 *     DND "Reminders" exception lets them through when it is on. That switch is the phone's, for every app.
 *  2. Its channel's "Override Do Not Disturb" (Pixel: channel page › "Override Do Not Disturb"; Samsung One UI:
 *     channel page › "Ignore Do not disturb", and the app then shows in DND › App notifications; Android 15+
 *     Modes: the app counts as one that "can interrupt"). Only the user can turn that on for an existing channel,
 *     EXCEPT an app with Do Not Disturb access (ACCESS_NOTIFICATION_POLICY, granted on the phone's "Do Not
 *     Disturb access" page): Android lets it set setBypassDnd(true) on its channels, as long as the user has not
 *     changed that channel by hand. Core's [TimeChannels.ensure] does that for [CHANNELS] once access is granted
 *     (core newer than 3f3fc03), and [RunAlarms] for its own channel.
 *
 * So the one Settings row asks for DND access first (one switch, covers every reminder channel at once). With
 * access already given and a channel still held back (it was changed by hand), it opens that channel's page,
 * where the phone offers the override switch.
 */
object DndPass {
    /** The reminder channels. Never the running timer: it is silent and stays in the shade anyway. */
    val CHANNELS = listOf(TimeChannels.NUDGE, TimeChannels.EVENING, TimeChannels.REFLECT, RunAlarms.CHANNEL, Notices.PLAN, Notices.USUAL, Notices.GOALS)

    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    /** ObsiTime has Do Not Disturb access. */
    fun hasAccess(c: Context): Boolean = runCatching { nm(c)?.isNotificationPolicyAccessGranted == true }.getOrDefault(false)

    /** The nudge and evening channels (the ones that come by themselves) may show during Do Not Disturb. */
    fun passes(c: Context): Boolean {
        val nm = nm(c) ?: return false
        return listOf(TimeChannels.NUDGE, TimeChannels.EVENING).all { nm.getNotificationChannel(it)?.canBypassDnd() == true }
    }

    /**
     * True when Do Not Disturb would hide a nudge now. A nudge passes when its channel may override DND, or when
     * DND is on "priority only" and lets reminders through.
     */
    fun hidesNudge(c: Context): Boolean {
        val nm = nm(c) ?: return false
        val filter = nm.currentInterruptionFilter
        if (filter == NotificationManager.INTERRUPTION_FILTER_ALL || filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return false
        if (filter != NotificationManager.INTERRUPTION_FILTER_PRIORITY) return true
        if (nm.getNotificationChannel(TimeChannels.NUDGE)?.canBypassDnd() == true) return false
        val reminders = runCatching {
            (nm.notificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_REMINDERS) != 0
        }.getOrDefault(false)
        return !reminders
    }

    /** Makes the channels again, so a newly given access is applied now rather than at the next notification. */
    fun apply(c: Context) {
        TimeChannels.ensure(c)
        RunAlarms.ensureChannel(c)
    }

    /**
     * The one tap: the phone's Do Not Disturb access list (turn ObsiTime on there) while access is missing; with
     * access, the nudge channel's page, where "Override Do Not Disturb" is.
     */
    fun open(c: Context) {
        if (!hasAccess(c)) {
            val i = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { c.startActivity(i) }.isSuccess) return
        }
        TimeChannels.openChannel(c, TimeChannels.NUDGE)
    }
}
