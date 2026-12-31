package app.obsitime.system

import app.obsitime.data.EveningDigest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import app.obsi.core.time.TimeDates
import app.obsi.core.time.notify.TimeChannels
import app.obsi.core.time.notify.TimeLinks
import app.obsi.core.time.notify.TimeNotifications
import app.obsitime.ObsiTimeApp
import app.obsitime.data.DayNote
import app.obsitime.data.DayReview
import app.obsitime.data.Plan
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Review the day's evening reminder. It is a part of the one evening notice now ([EveningCard]); this keeps the
 * open value the notice, the app icon's shortcut and MainActivity share, and clears what older versions set.
 */
object RateNudge {
    const val ALARM = "app.obsitime.alarm.RATE"
    /** [TimeLinks.EXTRA_OPEN] value that opens Review the day. */
    const val OPEN = "rate"
    private const val ID = 9500

    /** Sets the evening notice's alarm (Review the day's reminder comes in it), and takes an older version's own away. */
    fun arm(context: Context) {
        Alarms.cancel(context, ALARM)
        Alarms.armEvening(context)
    }

    /** The day was reviewed: the evening notice drops its Review part, and an older version's card goes. */
    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(ID)
        val app = context.applicationContext as? ObsiTimeApp ?: return
        EveningCard.redraw(app) { EveningDigest.reviewed(it) }
    }
}
