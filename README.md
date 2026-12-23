<p align="center">
  <a href="../../releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Virus7976/Obsitime?style=for-the-badge&label=release&color=7C4DFF&labelColor=000000"></a>
  <img alt="Android 8 or newer" src="https://img.shields.io/badge/Android-8%2B-7C4DFF?style=for-the-badge&labelColor=000000">
  <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Compose-7C4DFF?style=for-the-badge&labelColor=000000">
  <a href="LICENSE"><img alt="Licence GPL-3.0" src="https://img.shields.io/badge/licence-GPL--3.0-7C4DFF?style=for-the-badge&labelColor=000000"></a>
</p>

<p align="center"><img src="docs/ecosystem/icons/obsitime-large.png" width="128" alt="ObsiTime icon"></p>

<h1 align="center">ObsiTime</h1>

<p align="center">
  <b>Track your time with one tap. See later what was worth it.</b><br>
  Start from a widget, the shade or a notification. When you stop, tap Bad, OK or Good and say what you did. It all goes into your Obsidian vault.
</p>

<p align="center">
  <a href="../../releases/latest"><b>Download the latest APK</b></a>
</p>

<!-- obsi-family:start -->
<p align="center">
  <a href="https://github.com/Virus7976/obsidian-web-clipper-YouTube-android-Private"><img src="docs/ecosystem/icons/obsitube.png" width="30" alt="ObsiTube"></a>
  <a href="https://github.com/Virus7976/obsiread"><img src="docs/ecosystem/icons/obsiread.png" width="30" alt="ObsiRead"></a>
  <a href="https://github.com/Virus7976/Obsi-Learn"><img src="docs/ecosystem/icons/obsilearn.png" width="30" alt="ObsiLearn"></a>
  <a href="https://github.com/Virus7976/Obsitime"><img src="docs/ecosystem/icons/obsitime.png" width="30" alt="ObsiTime"></a>
  &nbsp;&middot;&nbsp;
  <a href="https://community.obsidian.md/plugins/hours"><img src="docs/ecosystem/icons/hours.png" width="30" alt="Hours"></a>
  <a href="https://community.obsidian.md/plugins/clips"><img src="docs/ecosystem/icons/clips.png" width="30" alt="Clips"></a>
  <a href="https://community.obsidian.md/plugins/reel"><img src="docs/ecosystem/icons/reel.png" width="30" alt="Reel"></a>
  <a href="https://community.obsidian.md/plugins/spaced-writing"><img src="docs/ecosystem/icons/spaced-writing.png" width="30" alt="Spaced Writing"></a>
  <br><sub>Part of the <a href="#part-of-the-obsi-family">Obsi family</a>: four Android apps and four Obsidian plugins that share one vault.</sub>
</p>
<!-- obsi-family:end -->

---

## How it works

1. **Start.** Tap a path on a widget, the Quick Settings tile, a launcher shortcut or in the app. Paths have levels: `School/Math/Homework`.
2. **Switch or stop.** The timer sits in your notifications with **Stop**, **Switch** and **Note**. On Android 16 it is a Live Update in the status bar.
3. **Say how it went.** After a stop: **Bad · OK · Good**, then **Speak** or **Type** what you did. It goes away by itself; nothing to open.
4. **Look back.** Review shows good hours against hours tracked, where the time went, level by level, and the gaps. It says how the range compares with the one before (a week still running is held against last week up to the same time), what changed most, and each goal with its run of days in a row.

## Outside the app

- **Widgets:** *Tasks* (what runs, with Stop, then your favourites and recents, set per widget) and *Quick note* (type or say a line into today's daily note). They follow your wallpaper colours and act without opening the app.
- **Quick Settings tile:** shows what runs; tap to stop or pick.
- **Now widget:** what runs with Stop. Make it taller and four paths sit under it: one tap starts or switches, no app opens.
- **The running notification** carries Start buttons for the two paths you most likely do next, on the lock screen and a watch too.
- **Usual times:** at a time you usually start something on that weekday (learned from your own days, no AI), one notification offers it: "Usually Reading now" with Start and Stop asking. Turn it off per path or for all in Settings › Notifications.
- **Calendar:** fill untracked time from your calendar's events, one gap at a time or two weeks at once (Settings › Data). Read only, asked for only when you tap it, and never over an entry. Each event title remembers its path.
- **Launcher shortcuts:** long-press the icon for your top paths. Pin any path to the home screen from Paths.
- **Notifications:** a nudge after 20, 40 and 80 minutes with nothing running, then quiet. Never on a day off, outside your hours or in Do not disturb. One evening check if more than 15 minutes went untracked.
- **Left running:** when a task runs longer than it usually does (learned from your own entries), one notification asks "Still Math?" with Stop at the time you put the phone down or when it usually ends, Stop now and Keep.
- **Goal reached:** one ping when a running task reaches its daily goal or limit, with Stop and Keep going.
- **Two phones at once:** entries that claim the same minutes show on that day with Keep one or Join, and Undo.
- **Keyboard:** Ctrl + Enter starts, Ctrl + S stops, Ctrl + / lists the rest.
- **The other Obsi apps** show what runs and can start the picker.

## In your vault

Pick one in Settings › Storage. You can move between them later and every entry comes along.

| Where | What it makes |
|---|---|
| Daily notes (default) | A **Time** section in each daily note, totals like `time-total: 6h 10m` in its front matter. Uses your daily note folder, format and template. No new files. |
| A file a month | `Obsi/ObsiTime/2026-12.md` |
| A file a year | `Obsi/ObsiTime/2026.md` |

**Make the daily note** (daily notes, with a vault): **When I track** (default) makes a missing note from your
template the first time you track that day; **Every morning** also makes today's note at a time you set, even
if you track nothing (one inexact alarm, no background service); **Never** keeps entries in
`Obsi/ObsiTime/Waiting.md` until you make the note. Notes are made at the path and from the template your Daily
notes or Periodic Notes settings give, with `{{date}}`, `{{date:FORMAT}}`, `{{title}}` and `{{time}}` filled,
and plain Templater tags (`tp.file.title`, `tp.date.now`) too. An existing note is never changed.

Settings both devices share live in `Obsi/ObsiTime/ObsiTime.md`, so the phone and the Obsidian plugin always agree.

<!-- obsi-ecosystem:start -->
## Part of the Obsi family

<p align="center"><img src="docs/ecosystem/banner.png" width="880" alt="Four Android apps and four Obsidian plugins around one Obsidian vault. ObsiTube, ObsiRead, ObsiLearn and ObsiTime write into Obsi/ and your daily notes. Spaced Writing, Reel, Clips and Hours read them. GitSync on Android and Obsidian Git on your computer keep the notes the same."></p>

**Four Android apps and four Obsidian plugins. One vault, in plain markdown.**
Each app writes its notes into its own folder under `Obsi/` in your Obsidian vault. The plugins read them on
your computer. Nothing runs on a server, and every part works on its own.

| | Name | What it does | Get it |
|:-:|---|---|---|
| <img src="docs/ecosystem/icons/obsitube.png" width="40" alt=""> | [**ObsiTube**](https://github.com/Virus7976/obsidian-web-clipper-YouTube-android-Private)<br><sub>Android app</sub> | Watch YouTube and films with the words on screen. Highlight what is said and keep it as a note. | [APK](https://github.com/Virus7976/obsidian-web-clipper-YouTube-android-Private/releases/latest) |
| <img src="docs/ecosystem/icons/obsiread.png" width="40" alt=""> | [**ObsiRead**](https://github.com/Virus7976/obsiread)<br><sub>Android app</sub> | Read web pages, books and PDFs in a clean reader. Highlight them and clip them to your vault. | [APK](https://github.com/Virus7976/obsiread/releases/latest) |
| <img src="docs/ecosystem/icons/obsilearn.png" width="40" alt=""> | [**ObsiLearn**](https://github.com/Virus7976/Obsi-Learn)<br><sub>Android app</sub> | Your video courses from a folder, a NAS, Drive or a feed. Highlight what the teacher says. | [APK](https://github.com/Virus7976/Obsi-Learn/releases/latest) |
| <img src="docs/ecosystem/icons/obsitime.png" width="40" alt=""> | [**ObsiTime**](https://github.com/Virus7976/Obsitime)<br><sub>Android app<br><b>you are here</b></sub> | Track your time with one tap, rate how it went, and find it in your daily notes. | [APK](https://github.com/Virus7976/Obsitime/releases/latest) |
| <img src="docs/ecosystem/icons/hours.png" width="40" alt=""> | [**Hours**](https://github.com/Virus7976/Time-tracker-integration-)<br><sub>Obsidian plugin</sub> | The ObsiTime timer inside Obsidian. Start, stop, and read your days back like a diary. | [Plugin](https://community.obsidian.md/plugins/hours) |
| <img src="docs/ecosystem/icons/clips.png" width="40" alt=""> | [**Clips**](https://github.com/Virus7976/Obsi-Clips)<br><sub>Obsidian plugin</sub> | Puts the highlights that fit the note you are writing beside it, and brings back ones you forgot. | [Plugin](https://community.obsidian.md/plugins/clips) |
| <img src="docs/ecosystem/icons/reel.png" width="40" alt=""> | [**Reel**](https://github.com/Virus7976/2026-08-16_obsidian_plugin-movie-tracker_v1)<br><sub>Obsidian plugin</sub> | Tracks films and series. A film you watch in ObsiTube shows in its diary, with your quotes. | [Plugin](https://community.obsidian.md/plugins/reel) |
| <img src="docs/ecosystem/icons/spaced-writing.png" width="40" alt=""> | [**Spaced Writing**](https://github.com/Virus7976/obsidian-spaced-witing-repetition)<br><sub>Obsidian plugin</sub> | Spaced repetition by writing. The words and quotes you save in the apps come in too. | [Plugin](https://community.obsidian.md/plugins/spaced-writing) |

The four apps are built on one shared library, [obsi-core](https://github.com/Virus7976/obsi-core): one look, one vault setup, one review.

### How they work together

- **Highlight on the phone, use it at the desk.** Save a highlight in ObsiTube, ObsiRead or ObsiLearn. It lands in `Obsi/<App>/`. On your computer, **Clips** shows it beside the note you are writing.
- **Films go to Reel.** Watch a film in ObsiTube and keep a quote. **Reel** logs the day in its diary and shows your quotes on the film's page.
- **One timer, two screens.** Start a timer in ObsiTime. The entry goes into today's daily note, and **Hours** on your computer shows it running. Stop it on the computer and Hours asks Obsidian Git to push, so the phone has it when you open ObsiTime.
- **The timer peeks in every app.** While ObsiTime runs, ObsiTube, ObsiRead and ObsiLearn show it now and then. Tap it for Stop, Switch or Open ObsiTime.
- **One tap between apps.** Hold the bottom bar to switch apps, or swipe it sideways for the next one. A link shared to the wrong app is passed to the right one.
- **Set up once.** A new app offers "Set up like ObsiRead": the same vault and the same tags, in one tap. Your look, your saved words and your review are shared too.
- **Words you save, written about later.** A word saved in any app joins one vocabulary. **Spaced Writing** brings it into your list, and a review on either side sets the same next date.

### Sync

It is all plain markdown in your vault, so any sync that moves files works. With git, the apps and plugins
help each other:

- **On Android, [GitSync](https://play.google.com/store/apps/details?id=com.viscouspot.gitsync).** The apps ask GitSync to pull when one opens, and to push about 25 seconds after the last write. Four apps make one request. It turns itself on when the vault is a git repo (Settings › Obsidian › Git).
- **On your computer, [Obsidian Git](https://github.com/Vinzent03/obsidian-git).** Hours pushes a few seconds after you start or stop a timer.

How it avoids merge conflicts: [obsi-core/docs/gitsync.md](https://github.com/Virus7976/obsi-core/blob/main/docs/gitsync.md).
<!-- obsi-ecosystem:end -->

## Your data

Settings › Your data. Everything here works with or without a vault.

Your time is plain markdown: one line per entry, in your daily notes or month or year files, in the format
`- 07:05 – 09:03 **School/Math** ★5 Finished the worksheet #focus ^t7k2m3`. Any tool can read it. With the
Hours plugin in Obsidian, Dataview reads it through `app.plugins.plugins.hours.api` (`day(date)`,
`range(from, to)`, `totals(from, to, {by})`, `running()`).

### Export

Pick a range (everything, this month, last month, this year or your own dates) and a format, then save the
file to a folder or send it to an app.

**CSV** (UTF-8, no BOM, RFC 4180 quoting, CRLF line ends), one row per entry, oldest first:

| Column | What it holds |
|---|---|
| `date` | The day the entry started, `2026-12-19`. An entry that runs past midnight stays under its start day. |
| `start`, `end` | 24-hour wall-clock times, `07:05`. `end` is empty while the entry runs. |
| `minutes` | `end` minus `start`, across midnight too. Empty while it runs. |
| `path` | The path, with old names already turned into the new ones: `School/Math/Homework`. |
| `level_1`, `level_2`, `level_3` | The path's levels. `level_3` holds the rest when there are more than three. |
| `rating` | 1 to 5 (Bad, OK, Good are 1, 3, 5), or empty. |
| `tags` | The `#tags` in the note, without `#`, joined by `, `. |
| `note` | The note as written, tags included. |
| `device` | The device whose region holds the line (`phone`, `desk`). |
| `id` | The entry's block id, without `^`. |
| `start_iso`, `end_iso` | Full date and time with the device's offset, `2026-12-19T07:05:00-07:00`. |

**JSON**, also the backup file:

```json
{
  "format": "obsitime",
  "version": 1,
  "exported": "2026-12-19T22:00:00-07:00",
  "settings": { "storage": "daily-note", "daily-heading": "Time", "rating": "faces", "devices": { "phone": "America/Edmonton" } },
  "paths": [ { "path": "School", "colour": "#4C7BD9", "goal": "≥ 4h day Mon-Fri", "keywords": ["sch"], "aliases": [], "archived": false } ],
  "entries": [
    { "id": "t7k2m3", "date": "2026-12-19", "start": "2026-12-19T07:05:00-07:00", "end": "2026-12-19T09:03:00-07:00",
      "minutes": 118, "path": "School/Math", "rating": 5, "tags": ["focus"], "note": "Finished the worksheet #focus", "device": "phone" }
  ]
}
```

- `settings` uses the same keys as `Obsi/ObsiTime/ObsiTime.md`. `paths` are its table rows.
- `start` and `end` are ISO 8601 with the device's offset. `end` and `minutes` are `null` while an entry runs.
- `path` is written as stored (old names stay old names), so a restore gives back the same lines.
- A file with a higher `version` is refused, with a message, rather than half read.

**Calendar (.ics)**: one `VEVENT` per finished entry, times in UTC. `SUMMARY` is the path, `DESCRIPTION` the
note and the rating, `CATEGORIES` the tags, `UID` is `<date>-<id>@obsitime`, so importing the file again
updates the same events. Text is escaped and lines folded at 75 octets (RFC 5545).

**Markdown**: the vault's own lines under a `## <date>` heading per day.

### Backup and restore

**Make a backup** saves the JSON file above with everything: settings, paths (colours, goals, keywords, old
names) and every entry. **Restore a backup** shows a summary first ("1,284 entries, 2025-03-02 to
2026-12-19, 14 paths, 37 already here"), then adds only what is missing, each entry back in its own device's
region. Entries match by date and id, so nothing is ever doubled and a second restore adds nothing. Path rows
are merged: what is set here stays, empty fields and old names are filled in. The settings are used only when
there is no settings file yet. **Undo last restore** takes out exactly the entries it added.

**Every week** writes a backup into a folder you pick (an SD card or a cloud folder) and keeps the newest four.
It is off until you pick a folder.

### Import

A **WorkingHours** backup (`.wh`) is read with its projects and tags: each project is a path, a tag used
with one project in 80% or more of its uses becomes a level under it (`School/Math`), tags that say how it
went (Productive, Waste Time) become the rating, and the rest stay #tags. Every choice can be changed
before anything is written; a renamed project keeps its old name as an alias, and colours come along.

CSV from Toggl Track and Clockify (their Detailed reports), Simple Time Tracker, aTimeLogger and Super
Productivity is read as it is. Any other CSV gets a column picker with a preview. An ObsiTime JSON file
imports too. Imported lines go in an `import` region (`%% hours import %%`). By default they all go in one
file per app, `Obsi/ObsiTime/Imported from <Source>.md` (`Imported from WorkingHours.md`), each day under a
`## 2025-03-01` heading, so old time never fills your daily notes. The app and the Hours plugin read every
such file for every date: Today, Log and Review count it like any day, and an entry in a daily note wins over
the same entry there. Tracking never writes to it; editing an imported entry changes its line in that file.
Delete the file and all of that import is gone. **Into my daily notes** puts each day in its note instead,
when the note exists (days with no note go in the one file). **Only days with a daily note** leaves those days
out, and says how many. No import makes new notes. Ids come from a hash of start and path, so a second import adds nothing. **Undo last
import** takes out exactly those lines, and deletes the file when that import was all it held.

### Automation

Off by default: turn on **Let other apps start and stop timers**. While it is off, every request below is
ignored (a line says so in the log).

| Broadcast (package `app.obsitime`) | Extras |
|---|---|
| `app.obsitime.action.START` | `path` (`School/Math`), optional `minutes_ago` (up to 1440) |
| `app.obsitime.action.STOP` | none |
| `app.obsitime.action.TOGGLE` | `path`: stops it when it runs, else starts it |

```
adb shell am broadcast -a app.obsitime.action.START -p app.obsitime --es path "School/Math" --es minutes_ago 5
adb shell am broadcast -a app.obsitime.action.STOP -p app.obsitime
```

In Tasker: Send Intent, Action `app.obsitime.action.START`, Extra `path:School/Math`, Package `app.obsitime`,
Target Broadcast Receiver.

Links, for NFC tags, browsers and launchers: `obsitime://start?path=School/Math&minutes_ago=5`,
`obsitime://stop`, `obsitime://toggle?path=Phone`.

## Optional AI

If you have set up AI in an Obsi app, ObsiTime quietly tidies a spoken note and suggests a path or tags from it. Every change shows on Today with **Undo**. Without AI, everything works the same.

## Build

Needs JDK 17 and the Android SDK. The shared code is the `core` submodule ([obsi-core](https://github.com/Virus7976/obsi-core)).

```
git clone --recursive https://github.com/Virus7976/Obsitime.git
cd Obsitime
./gradlew :app:assembleDebug
```

Set `OBSI_CORE` to a local obsi-core folder to build against it instead of the submodule.

## Licence

GPL-3.0. See [LICENSE](LICENSE).
