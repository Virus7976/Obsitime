<p align="center">
  <a href="../../releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Virus7976/Obsitime?style=for-the-badge&label=release&color=7C4DFF&labelColor=000000"></a>
  <img alt="Android 8 or newer" src="https://img.shields.io/badge/Android-8%2B-7C4DFF?style=for-the-badge&labelColor=000000">
  <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Compose-7C4DFF?style=for-the-badge&labelColor=000000">
  <a href="LICENSE"><img alt="Licence GPL-3.0" src="https://img.shields.io/badge/licence-GPL--3.0-7C4DFF?style=for-the-badge&labelColor=000000"></a>
</p>

<h1 align="center">ObsiTime</h1>

<p align="center">
  <b>Track your time with one tap. See later what was worth it.</b><br>
  Start from a widget, the shade or a notification. When you stop, tap Bad, OK or Good and say what you did. It all goes into your Obsidian vault.
</p>

<p align="center">
  <a href="../../releases/latest"><b>Download the latest APK</b></a>
</p>

---

## How it works

1. **Start.** Tap a path on a widget, the Quick Settings tile, a launcher shortcut or in the app. Paths have levels: `School/Math/Homework`.
2. **Switch or stop.** The timer sits in your notifications with **Stop**, **Switch** and **Note**. On Android 16 it is a Live Update in the status bar.
3. **Say how it went.** After a stop: **Bad · OK · Good**, then **Speak** or **Type** what you did. It goes away by itself; nothing to open.
4. **Look back.** Review shows good hours against hours tracked, where the time went, level by level, and the gaps.

## Outside the app

- **Widgets:** *Tasks* (your favourites and recents, set per widget), *One task* (1×1, tap to start, tap to stop) and *Now* (what runs, with Stop). They follow your wallpaper colours and act without opening the app.
- **Quick Settings tile:** shows what runs; tap to stop or pick.
- **Launcher shortcuts:** long-press the icon for your top paths. Pin any path to the home screen from Paths.
- **Notifications:** a nudge after 20, 40 and 80 minutes with nothing running, then quiet. Never on a day off, outside your hours or in Do not disturb. One evening check if more than 15 minutes went untracked.
- **The other Obsi apps** show what runs and can start the picker.

## In your vault

Pick one in Settings › Storage. You can move between them later and every entry comes along.

| Where | What it makes |
|---|---|
| Daily notes (default) | A **Time** section in each daily note, totals like `time-total: 6h 10m` in its front matter. Uses your daily note folder, format and template. No new files. |
| A file a month | `Obsi/ObsiTime/2026-12.md` |
| A file a year | `Obsi/ObsiTime/2026.md` |

Settings both devices share live in `Obsi/ObsiTime/ObsiTime.md`, so the phone and the Obsidian plugin always agree.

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
