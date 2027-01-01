package app.obsitime

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import app.obsi.core.Brand
import app.obsi.core.ObsiApp
import app.obsi.core.ObsiHost
import app.obsi.core.ObsiStart
import app.obsi.core.data.AppSettings
import app.obsi.core.data.SettingsStore
import app.obsi.core.data.VaultStore
import app.obsi.core.obsidian.SyncTriggers
import app.obsi.core.quick.QuickNote
import app.obsi.core.share.SharedSettings
import app.obsi.core.share.SharedSetup
import app.obsi.core.share.SharedStyle
import app.obsi.core.time.TimeShare
import app.obsi.core.time.notify.TimeChannels
import app.obsi.core.time.notify.TimeTargets
import app.obsi.core.ui.Onboarding
import app.obsi.core.update.SelfUpdate
import app.obsitime.data.PhoneStore
import app.obsitime.data.Tracker
import app.obsitime.system.Alarms
import app.obsitime.system.AutoTag
import app.obsitime.system.TimeReceiver
import app.obsitime.ui.MainActivity
import app.obsitime.ui.PickActivity
import app.obsitime.ui.SpeakActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** ObsiTime: track your day in one tap, say how it went, read it back. Built on obsi-core. */
class ObsiTimeApp : Application(), ObsiHost {
    override lateinit var settings: SettingsStore
        private set
    override lateinit var vaults: VaultStore
        private set
    override lateinit var updates: SelfUpdate
        private set
    lateinit var phone: PhoneStore
        private set
    lateinit var tracker: Tracker
        private set

    /** Paths used lately stand in for "recent tags" in the shared screens. */
    override val recentTags: StateFlow<List<String>> = MutableStateFlow(emptyList())

    /** Where the notifications send their taps. */
    val targets by lazy {
        TimeTargets(TimeReceiver::class.java, MainActivity::class.java, PickActivity::class.java, SpeakActivity::class.java, R.drawable.ic_stat_time)
    }

    override fun onCreate() {
        super.onCreate()
        Brand.init(ObsiApp.Time)
        ObsiStart.onCreate(this)
        settings = SettingsStore(this)
        vaults = VaultStore(this) { settings.value.vaultFolders }
        updates = SelfUpdate(this, settings)
        // Like the other Obsi apps: look for a new release on start (at most every 12 hours).
        updates.checkIfDue()
        SharedSetup.source = { SharedSetup.of(settings.value) }
        SharedStyle.source = { app.obsi.core.share.ObsiStyle.of(settings.value) }
        SharedSettings.source = { settings.value }
        phone = PhoneStore(this)
        // Times shown follow the phone's 24-hour setting (Hm); read before anything draws one.
        app.obsitime.data.Hm.sync(this)
        tracker = Tracker(this)
        // The other Obsi apps: what runs now, and their "Track this" and Stop.
        // A cold start (a tag tap, another app asking) reads the vault first, so "nothing runs" is never said before it
        // was read. Called off the main thread (the share provider, NFC); never waits more than a few seconds.
        TimeShare.source = {
            if (!tracker.state.value.loaded) runBlocking { withTimeoutOrNull(5_000) { tracker.ensureLoaded() } }
            tracker.refreshIfOld(); tracker.now()
        }
        TimeShare.act = { method, path ->
            when (method) {
                TimeShare.START -> if (!path.isNullOrBlank()) tracker.start(path)
                TimeShare.STOP -> tracker.stop()
            }
        }
        // NFC tags: start, stop and switch timers from a tag, in any Obsi app's Tags screen.
        TimeNfc.register(tracker)
        TimeChannels.ensure(this)
        Alarms.armDaily(this)
        // Quick notes kept on the phone (no vault yet, or it could not be reached) go into their daily notes now.
        QuickNote.start(this)
        tracker.scope.launch { runCatching { tracker.load() } }
        // Settings › Sync: open, unlock, the timer and GitSync's answers all read the vault again, so the screen,
        // widgets and running card show what synced in without reopening. Cheap when no file changed.
        SyncTriggers.start(this) { tracker.refreshIfChanged() }
        // Debug builds only: a file named sync-dry-run in the app's storage turns the GitSync asks into log lines.
        if (BuildConfig.DEBUG && java.io.File(filesDir, "sync-dry-run").exists()) SyncTriggers.dryRun = true
        // "Add tags for me" moved to Auto in AI service: an old switch that was on turns Auto on, once.
        tracker.scope.launch { runCatching { AutoTag.migrate(this@ObsiTimeApp) } }
        // Picture wallpaper (Settings › Screens): set again when a task changes, and the quarter-hour refresh after a restart.
        app.obsitime.wallpaper.WallPicture.start(this)
        // This phone's own settings, kept in the vault 30 s after a change, for a new phone (Phone settings.json).
        app.obsitime.system.PhoneBackupSync.start(this)
        // A vault linked (or changed, or unlinked) anywhere, in the first run or in Settings: read it again. The
        // time kept on the phone until now moves into it then.
        tracker.scope.launch {
            settings.state.map { s -> s.vaultFolders[Onboarding.linkedVault(s)] }.distinctUntilChanged().drop(1)
                .collect {
                    runCatching { tracker.load() }
                    // Quick notes kept while no vault was linked go in now, not at the next start.
                    QuickNote.start(this@ObsiTimeApp)
                }
        }
    }

    override fun sampleVariables(s: AppSettings): Map<String, String> = emptyMap()

    @Composable
    override fun IconPicker() {
        Text("ObsiTime has one icon.")
    }
}
