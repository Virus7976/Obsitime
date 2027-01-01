package app.obsitime.system

import app.obsitime.BuildConfig
import android.content.Context
import android.util.Log
import app.obsi.core.time.SafTimeIo
import app.obsi.core.time.TimeShared
import app.obsitime.ObsiTimeApp
import app.obsitime.data.PhoneBackup
import app.obsitime.data.PhoneSettings
import app.obsitime.data.readOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Keeps `Obsi/ObsiTime/Phone settings.json` in the vault up to date ([PhoneBackup]): 30 s after the last change
 * to this phone's settings, and only when what travels changed. Nothing polls: it follows the settings as they
 * change. On a new phone that opens a vault with the file, Today asks once, "Use the settings from your other
 * phone?", and this holds its own writes until that is answered, so the other phone's file is never replaced first.
 */
object PhoneBackupSync {
    private const val PREFS = "obsitime_phone_backup"
    private const val KEY_ID = "id"
    private const val KEY_ANSWERED = "answered"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** This install's id: tells this phone's own file from another phone's. Made once. */
    fun id(c: Context): String {
        val p = prefs(c)
        p.getString(KEY_ID, null)?.let { return it }
        val made = UUID.randomUUID().toString().take(8)
        p.edit().putString(KEY_ID, made).apply()
        return made
    }

    /** The offer was answered on this phone (Yes, Not now, or settings taken from an export). */
    fun answered(c: Context): Boolean = prefs(c).getBoolean(KEY_ANSWERED, false)

    fun setAnswered(c: Context) = prefs(c).edit().putBoolean(KEY_ANSWERED, true).apply()

    private fun io(app: ObsiTimeApp) = SafTimeIo(app) { app.tracker.treeUri() }

    private fun now(): String = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX"))

    private fun declined(app: ObsiTimeApp): (String) -> Boolean = { id -> app.tracker.state.value.shared.hasDeclined(id) }

    /** Another phone's newest backup in the vault (not declined), or null (no vault, no file, or none). */
    fun read(app: ObsiTimeApp): PhoneBackup.Read? {
        if (app.tracker.treeUri() == null) return null
        return PhoneBackup.newestOther(PhoneBackup.readAll(io(app).readOrNull(PhoneBackup.PATH)), id(app), declined(app))
    }

    /** Starts following this phone's settings. Called once from the app. */
    @OptIn(FlowPreview::class)
    fun start(app: ObsiTimeApp) {
        app.tracker.scope.launch {
            // After the first read of the vault, so the file and the shared declines are known.
            app.tracker.state.first { it.loaded }
            app.phone.state.map { PhoneBackup.part(it) }.distinctUntilChanged().debounce(PhoneBackup.DEBOUNCE_MS).collect {
                runCatching { writeNow(app) }.onFailure { e -> Log.w("ObsiTime", "Phone settings backup failed", e) }
            }
        }
    }

    /** Writes the file now when it may ([PhoneBackup.mayWrite]). True when it wrote. */
    suspend fun writeNow(app: ObsiTimeApp): Boolean = withContext(Dispatchers.IO) {
        if (app.tracker.treeUri() == null || !app.tracker.state.value.loaded) return@withContext false
        // Debug builds run on the test phone, whose vault is real: they never write the file unless asked to
        // (adb shell run-as app.obsitime touch files/backup-on).
        if (BuildConfig.DEBUG && !java.io.File(app.filesDir, "backup-on").exists()) return@withContext false
        val io = io(app)
        val local = app.phone.value
        val me = id(app)
        val had = io.readOrNull(PhoneBackup.PATH)
        val all = PhoneBackup.readAll(had)
        val other = PhoneBackup.newestOther(all, me, declined(app))
        if (!PhoneBackup.mayWrite(local, PhoneBackup.mine(all, me), other, me, declined(app), answered(app))) return@withContext false
        val saved = now()
        // Only this phone's entry changes: another phone's settings in the same file stay as they are.
        if (had == null) io.create(PhoneBackup.PATH, PhoneBackup.withPhone(null, local, me, saved))
        else io.process(PhoneBackup.PATH) { t -> PhoneBackup.withPhone(t, local, me, saved) }
        true
    }

    /** The backup to offer on Today, or null when there is nothing to ask. Reads the vault: call off the main thread. */
    fun offer(app: ObsiTimeApp): PhoneBackup.Read? {
        val r = read(app) ?: return null
        return r.takeIf { PhoneBackup.offers(app.phone.value, it, id(app), declined(app), answered(app)) }
    }

    /** Yes: this phone takes the backup's settings. Returns the settings before, for Undo. */
    fun accept(app: ObsiTimeApp, r: PhoneBackup.Read): PhoneSettings {
        val before = app.phone.value
        app.phone.update { PhoneBackup.apply(it, r.settings) }
        setAnswered(app)
        rearm(app)
        return before
    }

    /** Undo of Yes: the settings as they were. The offer stays answered, so it does not come back. */
    fun undo(app: ObsiTimeApp, before: PhoneSettings) {
        app.phone.update { now -> PhoneBackup.apply(now, PhoneBackup.part(before)) }
        rearm(app)
    }

    /** Not now: never asked again for this backup, on any device (shared `declined-offers`). */
    fun decline(app: ObsiTimeApp, r: PhoneBackup.Read) {
        setAnswered(app)
        val id = PhoneBackup.offerId(r.from)
        app.tracker.setShared("declinedOffers") { it.copy(declinedOffers = TimeShared.declineOffer(it.declinedOffers, id)) }
    }

    /** Alarms and reminders read their settings when armed: arm them again after the settings changed. */
    private fun rearm(app: ObsiTimeApp) {
        runCatching { Alarms.armDaily(app) }
        runCatching { MorningNote.arm(app) }
        runCatching { AutoBackup.arm(app) }
    }
}
