# Changelog

## 2.1.7 (1 Jan 2027)

- What to improve is kept. In Review the day, the lines save a moment after you stop typing and when the sheet closes, rated or not. Before, they saved only when you tapped a rating, and the rating sits above them, so lines typed after rating were lost.
- Rate the day keeps your improve lines when you close it without a rating.
- The one thing keeps what you typed when you swipe the sheet away without Save.

## 2.1.6 (1 Jan 2027)

- The Plan grid zooms. Pinch it, double tap the hours, or use Zoom in and Zoom out in the view menu (Day, 3 days, Week). The time under your fingers stays put, from half size to 8 times, and the phone remembers your zoom. Before, it could not zoom at all.
- Many switches in one block read well. Each tracked entry shows as at least a thin sliver and never covers the next, names show only when they fit, and short entries close together stack into one group: tap it for the list, and tap one to open it. Entries from two phones at once sit side by side. Before, short entries piled on top of each other.

## 2.1.5 (1 Jan 2027)

- Switching task now asks what Stop asks. Start something else while a path runs (Start, Switch task, Then, a path's Start) and the one that ended gets "How was it?" and Add details, when your settings ask for them after a stop. One question at a time in one sheet: tap a rating and the next slides in, Skip on each, and it closes after the last. Stop uses the same sheet. The new task runs from the tap; Off the clock paths are never asked. Before, a switch in the app skipped the note and tags, and the rating only showed as a small card.

## 2.1.4 (1 Jan 2027)

- Ask for details moved to Settings › Notifications › After you stop, next to Ask how it went. Set it to When it stops and Stop asks for a note and your tags right away: a sheet in the app, a card in the shade after a stop from a widget or the notification. Before, it sat at the top of Paths, where it was hard to find.
- When most entries across your paths get a note anyway, Setup tips offers once: "Ask when you stop?"

## 2.1.3 (1 Jan 2027)

- Widget suggestions learn from you. The Now widget's buttons and the top of the Tasks list now lead with what you usually start at this time and weekday, and with what usually follows what you just stopped, and they move with the clock (drawn again every half hour, without waking the phone). Before, they showed your favourites first whatever the time. New in Settings › Widgets: Widget suggestions, with Learn from me, My pinned paths (your favourites in your order, as before) or Recent.
- Settings › Alarm › Test opens the alarm screen at once. Before, it only rang with a notice while you were in the app. New: Test with the phone locked, which rings in 30 sec through the real alarm. With the app closed, the alarm screen can open by itself only with Allow full screen or Open over other apps, both in Settings › Alarm.
- The wake alarm says when it would not be heard. When the alarm is set and the alarm volume is under 30%, one notice a day says "Alarm volume is low" with Turn it up, and Settings › Alarm shows the same fix. Do Not Disturb on Total silence is said the same way. New in Settings › Alarm: Lowest ring volume, which turns the alarm volume up for the ring and puts it back after.

- Try next on the Today card can be tapped for the full line, and Kept it or Drop it right on the row puts it away. Before, it just sat there.

## 2.1.2 (1 Jan 2027)

- The wake alarm covers the lock screen with the app closed. When the phone does not allow full screen for ObsiTime, it still rings with a notice, one notice says so with Allow full screen, and Settings › Alarm shows the same fix. New in Settings › Alarm: Open over other apps, so the alarm screen opens by itself on any phone, even while you use it.

## 2.1.1 (1 Jan 2027)

- On a path's page, two quick changes in a row (a rate, then Ask, or a colour, then Counts for) both stay: each change now saves only its own setting.
- Yes on "Mark until Sunday?" after days off starts from the day you are in when Day starts at is set, not the calendar date after midnight.
- Time wheels and typed times follow the phone's 12-hour setting: an AM/PM wheel, hints like 7:00 AM, and either 7:00 PM or 19:00 can be typed. Notes still store 24-hour times.
- Two phones on one vault keep their own settings backup: Phone settings.json holds one entry per phone, so one phone never writes over the other's. A new phone is offered the newest one.
- A daily task you untick after tracked time ticked it stays unticked for the day, even after the app restarts or when you untick it in Obsidian.
- With Day starts at set, editing or adding an entry in the small hours no longer trims an entry of the next date that only shares the clock time, and a new entry at 01:30 goes in the right night.
- An alongside path stopped just as the app is closed is never lost or written twice.
- Reports: an area that is also a path (Work and Work/Acme) shows the money for the whole area.
- Off the clock travels in Export everything and merges on import.
- No goal reminder on a day off.
- Setup tips: one engine for every offer. The pyramid offers (a habit as a daily task, your lowest week as a minimum), "Start your day at 04:00?" and "Let it run alongside?" now follow the same rules as the rest: one a day at most, quiet at first, backing off after a No. A path page shows at most one.
- Tracking late most nights now gives one offer, "You track until 00:50 most nights. Remind until 01:30?", instead of one for each weekday. A weekday rule waits until five of that weekday were tracked, so a rotating shift is not mistaken for one. A daily task is offered only for a habit you keep on most days of three weeks. Only No for two months and tips rest.
- ObsiTime and Hours never both offer on the same day.
- Off the clock, the shortest entry to keep, and totals now come from the shared core, so Hours and ObsiTime give the same numbers. The running notification and the quick tile follow the phone's 12 or 24-hour clock.

- The goal pyramid. Paths is now a tree: each aim on top with a ring for how steadily you kept it over four weeks, how long is left and its next step ("Step 2 of 3"), the paths that serve it under it, and under a path the daily tasks that make up the bottom. Paths under no aim follow as Other paths. Hold and drag a path onto an aim, or a daily task onto another path. Search finds aims, paths and tasks. ⋮ adds an aim or a daily task. Aims and daily tasks live in ObsiTime.md in Obsidian Tasks format, so Obsidian and Hours read the same lines.
- Daily tasks on Today, under your goals: the running path's tasks first, then the block planned now. Tap the circle to tick, swipe right for done, swipe left or hold for Not today, tap the name to start its path. Five show, then "4 more"; done ones fold into "3 done". A task with a time ticks itself once that much is tracked on its path. Ticks go in the day's note only when you tick or the note is written anyway, and a Tasks line you wrote yourself is ticked where it is. Days off have none.
- The one thing: "If one thing gets done, what would make it a good day?" Set it on Today in the morning, from the evening notice, or in Review for tomorrow, with a few suggestions. Link a path and its plan block becomes critical. It shows on Today, leads the running notification, and sits under the ring on the wallpaper, the screen saver and the alarm (Settings › Screens › The one thing). It closes itself when its task is ticked or its critical block is kept. Review asks Done, Partly or No, and on No what got in the way, if you like.
- Try next: yesterday's first What to improve line shows on Today, and Review asks whether you kept it.
- Steps on a path's page (Applied › Interview › Offer): a +1 per step on Today, and +1 on the running notification.
- A path's page shows its aim, its daily tasks, and its lowest, average and best week of the last four. It may offer, once: "Your lowest week was 3h. Make 3h your minimum?" or "Reading on 5 of 7 mornings. Make it a daily task?"
- The running notification and the widget show "Done: Read" for a daily task on what runs. A plan block with daily tasks under it shows a thin line for how many are done.
- Export and import now carry daily tasks and aims (tasks.json) and each day's ticks and one thing.

- Day starts at, in Settings › Plan: midnight, 03:00, 04:00, 05:00 or any time before noon. Tracking after midnight then counts for the day before until that time, on Today, the time log, the day view, Review the day, goals and streaks, the plan, the evening notice, widgets, the wallpaper and the screen saver. An evening from 23:00 to 02:00 is one day. Your notes keep each entry under the date it started. Hours reads the same setting.
- The grid rows in Settings › Plan are now Grid starts at and Grid ends at, so they are not mixed up with Day starts at.
- Runs alongside, on a path's page: a podcast or a drive runs at the same time as other paths. Starting it keeps what runs, and starting something else keeps it running. The timer card shows it on its own line with its own Stop. Both count in full, the overlap is not flagged, and Review shows alongside time on its own line. Shortest entry to keep applies to it too.
- Setup tips: ObsiTime now offers a setting when your days show a clear pattern, one at a time, where you already look: after you rate the day in Review the day, at the foot of a path's page, or on a saved entry. One tap on Yes sets it, with Undo for 10 seconds and where it now lives. Not now never asks again, here or in Hours.
- What it can offer: Off the clock for something that runs overnight ("Bed ran overnight 8 times. Leave it out of totals?"), Always ask for a path whose entries usually have notes, a weekly goal for something you do most days, a day template for weekdays that look alike, later hours on a weekday you track late, break reminders, the shortest entry to keep, the rest of the week off, and Counts for.
- It never gets in the way: nothing in your first week, at most one a day, two a week and twelve a year, never on a day you rated low, never in the first seconds you open the app. Each No makes the next wait longer, two No on one kind quiet that kind for three months, and four in a row rest them for a year. Hold an offer for Don't suggest this kind. Settings › Paths › Setup tips turns them off for good.
- Fresh start, in Settings › Storage: pick a day, and usual times, suggestions and setup tips learn only from then on. Your time log stays as it is. Undo works for a day. After a big change in your days, ObsiTime waits two weeks, then offers a Fresh start first.
- Reminder hours per weekday: Settings › Notifications › Awake hours › Different on some days. Give any day its own hours (later on Fridays, a lie-in on Sunday), even past midnight. Reminders, the evening notice and the plan's buzz all follow them. Hours on the computer reads the same setting.
- Break reminders, in Settings › Notifications: after 1h, 1h 30m or 2h of tracking with no gap, the running notification says "2h without a break" with Break 10 min and Snooze 15. Break starts your Break path when you have one (with a ping after 10 min), else it pauses. Once per stretch, never at night, in Do Not Disturb or in a critical block. Sleep and other off-the-clock time, a Break path or a 5-minute gap starts a new stretch; something running alongside does not.
- Shortest entry to keep, in Settings › Storage: 1, 2 or 5 min. A shorter stop is not kept, with Keep right there to bring it back at its real length.
- Times follow your phone's 12 or 24-hour setting everywhere ObsiTime shows one: the time log, the plan, notifications, widgets, the wallpaper, the screen saver and the alarm screen. Your notes stay 24-hour.
- Off the clock: a path can fill the day without counting. Sleep and Nap are off the clock until you switch them (Paths › a path, or hold an entry). Off-the-clock time still shows on the time log, strip, plan and wallpaper in a quieter colour and still covers the day, but it stays out of totals, Review, goals, plan kept and the report. Tag one entry #off to do the same for just that entry.
- While something off the clock runs there is no "Still Sleep?", no goal card and no "How was it?" when it ends; suggestions only offer it near its usual time or at night.
- The wake alarm rings even when Sleep is running, and stopping it ends Sleep and starts the block it woke you for, with one buzz.
- Settings › Screens, one page for what your phone shows outside the app: the lock screen card (with a live preview, and Off to keep it off the lock screen), the wallpaper (now with Remove), and a new screen saver.
- Screen saver: the clock, today's ring, what runs and the next block while the phone charges or sits in a dock. Dark, dim and slowly drifting so nothing burns in. Pick ObsiTime in the phone's screen saver settings; Preview shows it in the app, and Clock only keeps it simple.
- The wallpaper works on every phone: a new Picture kind draws your day as a still picture, set again when a task starts, stops or switches, when you unlock, and every 15 min. Show it on the home screen, the lock screen or both. If the live wallpaper does not take, one line offers a picture instead; Samsung's lock screen gets a picture by itself. If a launcher or theme replaces it, Screens says so with Set it again, and never fights it.
- Plan page: what you tracked now shows beside the plan, on every day shown. Tap an entry to open it on its note and tags. An entry with a note shows its first words, or a small dot when it is too small for words. Turn it off in Settings › Plan › Show tracked time.
- Tapping an entry anywhere (Plan page, the day strip, the time log) opens it on its details: the note first, then your tags for that path, one tap each. The times are below.
- Typing # in a note offers your tags under the box; a few letters in order find one, and a tap finishes it.
- A path you nearly always tag (Math is nearly always #algebra) offers that tag first while an entry has none.
- Ask for details, in Settings › Paths: Never, When it stops, or In the evening review (the default). Hours on the computer reads the same setting.
- When it stops: the Stop sheet opens on the note and your tags, and Enter saves. Stopped from the notification or a widget, an Add details card comes with your tags as one-tap replies, and a typed reply keeps its #tags. Each entry is asked once, and Skip is always one tap.
- In the evening review: Review the day lists up to five of the day's longest entries with no note. Tap one to add details or Skip it, and a skipped entry stays skipped.
- Always ask for details, on a path's page: that path asks every time it stops (Reading can ask which book), whatever the setting says.
- A path's page now shows its last four weeks by tag ("3h, of which #algebra 1h 40m") and the notes you wrote lately.
- A reply typed into a notification no longer adds a tag the note already has.
- Week starts on (Settings › Plan) is now shared with Hours and used everywhere: the plan's week view, week goals, streaks, Review, the report and export. Saturday is a choice too. A phone that had Sunday keeps Sunday.
- Days off pause goals and streaks: a daily goal does not count on a day off, and a week goal asks for less in a week with days off. A run of days never breaks on one.
- Hold Day off (hold Start) to pick a date: every day until then is off, with no reminders. Start says how long ("Off until Sun"), and turning one of those days back on keeps the rest.
- Counts for, on a path's page: plan blocks this path also fills. With Cleaning counting for Daily tasks, cleaning in a Daily tasks block keeps it, in Review the day, plan kept and Hours.
- Review the day offers it once when a missed block was mostly filled by something else: "Cleaning filled Daily tasks. Count it?" Yes sets it with Undo; Not now never asks again, here or in Hours. At most one offer a day, none in your first days.
- Round times now has its own place in Settings › Storage, in every storage mode. Pick 5 or 15 min, then where it rounds: note totals, Review, exports or everywhere. Entries always keep the exact minute.
- Rate per path, for freelancers: set a path's Rate on its page (money per hour, in your phone's currency). Paths under it get the same rate unless they have their own. Money then shows in Review ("$340 · 8h 30m"), on the path's page, in the report and in the spreadsheet. With no rate anywhere, no money shows at all, and the app never guesses one.
- Export everything: Settings › Export and import › Everything saves one folder with your entries (CSV and JSON), each day's plan and rating, goals, the settings note and this phone's settings.
- Import everything: on a new phone, pick that folder and your vault. Missing notes are made from your template; notes that are there are added to, never replaced. The summary says what it did.
- A new phone on the same vault asks once on Today: "Use the settings from your other phone?" Your phone's own settings are kept in the vault (Obsi/ObsiTime/Phone settings.json) a little after you change one; the phone's name and its widgets stay on each phone.

## 2.0.1 (31 Dec 2026)

- No reminder at night: When nothing is tracked stays quiet after the evening notice, before your alarm, while it rings and for an hour after you stop it, unless a block is planned then.
- Notifications skipped on the first run are asked for once more, in one line with Allow, the first time you start something, and when you turn a reminder on.
- The block your alarm woke you for no longer shows its Start card on top of the ringing alarm, and stopping the alarm buzzes once, not twice.
- Fill empty days by themselves never fills a day whose plan could not be read; it reads the note again just before and fills only a day that is still empty. Review the day hides Same as today when tomorrow could not be read.
- Fixed: the alarm, Left running and focus notices used the same slots and could take each other down.
- In landscape or with a big font, the running card scrolls inside itself, so Stop is always in reach.
- Settings › Alarm asks to allow alarms only once you turn the alarm on. Settings › Notifications says Goal reached where it meant it.
- Day templates: save any day's plan as a named template ("School day", "Weekend") from the Plan page's Fill the day menu. Rename, set weekdays or delete one (with Undo) in Settings › Plan › Day templates.
- Fill the day is now one row with a menu that opens from it: Same as yesterday, Same as last Monday (or whichever weekday), My usual day, then your templates, each with how many blocks it adds. It only fills free time unless you tick Replace the day, and every fill has Undo.
- Give a template weekdays (say Mon to Fri for School day) and an empty day shows it faintly on the grid, with one tap to plan it. Nothing is written until you tap, unless you turn on Fill empty days by themselves in Settings › Plan (each day is filled once, never again after you empty it, and never on a day off).
- In the 3 day and week views, Fill these days plans every day shown from each day's template, or from one template.
- Copying a day, your usual day or a template never joins blocks any more: two School blocks back to back stay two blocks. A copied block that starts during something already planned now starts when that ends, instead of being left out.
- Templates live in the shared settings note (Obsi/ObsiTime/ObsiTime.md) under a "Day templates" heading, in the same plan lines Hours writes, so the desktop sees the same list. Hours ignores that section, so nothing changes there.
- Wake alarm that follows your plan, in Settings › Alarm (off until you turn it on). It rings a set time before your first block (30 min unless you change it, up to 2 hours) and moves on its own when you change the plan, here or on the desktop. Pick the weekdays, and a time for days with no plan if you want one.
- The alarm shows where you look: a small alarm mark by the time of the block it wakes you for on the Plan page, "Alarm at 6:30" in Review the day's Tomorrow step, Settings' Alarm row, the status bar, and the phone's own next alarm.
- The evening before, the evening notice says "Alarm at 6:30 for Gym" with Skip alarm (just that day, with Undo skip).
- Ringing covers the lock screen and starts gently: it buzzes first, then the sound grows to full over the time you pick. Choose any alarm sound, or buzz only. A muted alarm volume is turned up for the ring and put back after.
- To stop it: a button, or scan a code you saved (any QR code or barcode, like a sticker in the kitchen), or tap an NFC tag you saved. The camera is asked for only when you first scan, and used only while the scanner is open. Snooze is off unless you allow it, with a limit.
- Stopping the alarm starts the block it woke you for on the time log, with a buzz.
- Safety: it stops on its own after 30 min (you can change it) and says it rang. "Lost the code?" on the alarm takes a 3 second hold and typing a 6 digit number it shows. Emergency call is always on the alarm screen.
- Only ring at home: mark your home Wi-Fi. When you're on another Wi-Fi the alarm stays quiet, and the evening notice says "You're away, so tomorrow's alarm is off" with Turn alarm on. No Wi-Fi counts as unsure, and when unsure, it rings. No location access is needed.
- The alarm stays quiet when you're already going: something you started in the last hour and a half is running. A timer left running all night still rings.
- The alarm needs Android's Alarms and reminders to ring on time, so until that is allowed it is off: Settings › Alarm starts with "Allow alarms so it can ring on time", and if the phone takes it away later, one notice says "Your alarm is off: allow alarms" with the fix. Rows for notifications and full screen show the same way. Test the alarm rings now for a minute.
- The alarm rings once a day: moving the first block later after it rang does not ring it again.
- Review the day: one calm page in the evening. It shows how the day went against the plan (each block kept, moved or missed), your goals done or still open, and untracked gaps you fill with one tap. Then rate the day with an optional line on what to improve, and plan tomorrow: Same as today, My usual day, or open tomorrow's plan.
- Review the day is where you already look: the time log's card and the Plan page (it was Rate the day), the Review tab, the evening notification (now "Review your day"), and the app icon's long press in the evening.
- One evening notice instead of a pile. Review your day, time not tracked, goals still open and tomorrow's alarm now come together in one notice, once, at one time: the most useful part leads with its button (Review, Fill in or Start), the rest are a line each, and the alarm keeps Skip. Nothing to say, no notice. Its buttons update it in place, quietly. Set the time and what it holds in Settings › Notifications › In the evening (empty uses Rate the day from Hours); Goals and Alarm link there. Ratings are saved in the daily note as before, so Hours reads them unchanged.
- Notices follow your plan. When a planned block starts, its card offers Start, or Switch when something else runs, and it is the only notice for that moment (the block buzz no longer comes on top of it). When a block ends while its task still runs, one card says what is next ("Next: Reading at 14:00") with Stop, Start and Keep going; turn it off in Settings › Notifications › When a block ends.
- The running notification says where you are in the plan: "Block until 14:00 · then Reading at 14:00", or the next block when another task runs.
- Goal reached and goal reminders mention the plan ("Reading: 30m to go, planned at 19:00", "Next: Math at 15:30") and your streak. A goal reached as a block ends is one notice, not two.
- Fresh words. Every reminder has many ways of saying it, built from your real day (the task, the time left, what is next, how much of the plan is kept), and never repeats one of its last few. Settings › Notifications › Wording: Varied, or Plain for the same words every time.
- Suggestions follow the plan everywhere: a block planned now comes first on the time log, the running card, notification buttons, the picker, widgets and the app icon's shortcuts. Otherwise your usual task for this time leads, then the next block, goals still open and your habits. A gap the plan had a block in suggests that block.
- When nothing is tracked: Off, Notice, Notice then buzz, or Ramp up to a sound (a soft alarm sound that grows and stops by itself), after the minutes you choose. The notice offers Start for the best pick, Switch and Not now (back in an hour). It never comes while a timer runs here or on your computer, on days off, outside your hours, in Do Not Disturb, or before you have tracked anything.
- Clearer notification kinds in Android's settings: Plan, Usual times, While a task runs, Evening check, Alarm ringing, Alarm off or quiet, all under Time. Reminders stack under one summary when several are showing. Settings › Notifications links to each, and holding any notice lets you turn that kind off.
- Long task names are shortened in notices so every line reads whole.
- Wallpaper: Size (Small, Medium, Large) and Position (Top, Middle, Bottom) in Settings › Wallpaper. It now starts smaller and in the upper third, so your home screen icons no longer sit on the time. It always stays clear of the dock, and on the lock screen it sits below the clock.
- Plan: in the 3 day and week views, Add a block plans on today (or the day of the block you are holding), not always the first day shown.
- Plan: when a new block's drag reaches the next block, the phone gives a firm tick and the block stops there.
- Review: the colour dot beside each path is gone. Hold a path in Where it went for Change colour and Set a goal.
- Settings are in a clearer order: Paths, Goals, Plan, Notifications, Widgets, Wallpaper, Storage, Export and import, each with one line on what it holds.
- Goal notifications have one home in Settings › Goals; Notifications links there.
- Do Not Disturb turned on for a critical block now turns off as soon as that block is ticked done or taken out.
- A buzz at block time still comes when the phone was asleep and the alarm ran up to half an hour late.
- The goal editor keeps month goals as month goals, allows up to 168 hours for a week or month, keeps minutes like 1h 32m set in Hours, and writes nothing when you save without a change.
- A month goal no longer reads as a Monday goal.
- The lock screen's calm card has Switch next to Stop again. Settings › Notifications says it applies when your phone hides sensitive content on the lock screen.
- Week goals show on the running notification as soon as the week is read, not only after the next change.
- The Plan block's Start no longer buzzes twice with Buzz on task change on. The monthly report counts weeks from the week start in Settings › Plan.
- A buzz when a task starts, switches or stops, from the app, the notification, the tile, a widget or a shortcut. Start is one tap, switch is two, stop is one long buzz, so you can tell them apart in a pocket. Settings › Notifications › Buzz on task change: Off, Light (the default) or Strong. It follows the phone's vibration settings, so silent mode quiets it.
- A calm lock screen. While a task runs, the lock screen shows only its name, the time ticking beside it and Stop. Settings › Notifications › On the lock screen: Task and time, Only the time ("Tracking" until you unlock), or Whole card.
- Buzz at block times: three quick buzzes when a planned block starts or ends. Off by default, in Settings › Plan.
- Do Not Disturb in critical blocks: turns Do Not Disturb on when a critical block starts and off when it ends. Off by default, in Settings › Plan. It needs the phone's Do Not Disturb access once, and never turns off a Do Not Disturb you turned on yourself.
- Plan today is on the app icon's long press, after Stop and your likeliest tasks.
- Plan: holding free time right after a block now always makes a new block. Before, a press just below the block you had just made grabbed its bottom handle and stretched it.
- Plan: a new block never joins the block before it, even one of the same task, and a drag stops at the next block instead of covering it. A plain hold plans your usual length, or up to the next block when that is sooner.
- Plan: the held block's handles sit inside its top and bottom edges, where a press grabs them.
- Plan: while you pick the task for a new block, the block stays drawn on the grid.
- Plan: in the 3 day and week views a critical block has a red edge. With a big font the slots grow so names and times still fit.
- Today as your phone's wallpaper. Settings › Wallpaper sets it with one tap: a calm ring of the whole day (noon at the top) with what you tracked in its path colours, the plan faint underneath, a dot for now, and what runs with its time. Or a thin day bar, or a plain colour. Pick the background or follow the phone's light or dark look, and dim it on the lock screen if you like. The system's colours follow it. It draws only when something changes and once a minute while you can see it, so it costs almost no battery.
- Goals are easy to find and set. Settings › Goals lists every goal with how far along it is, and Add a goal. A path's own page (Settings › Paths) and holding an entry on the time log both have Goal too.
- A goal can be time or a count: at least or at most, by the day or the week, on the days you pick (Mon to Fri, weekends). Counts are per day, as in Hours. Every change has Undo, and Hours on the computer shows the same goal.
- Goals show where you work. Today's card lists today's goals with a ring and what is left; tap one to start it. Each entry's coloured edge fills toward its path's goal. The running card's ring now shows week goals too, and stays when the card is folded.
- The running notification and the widget say when the goal will be reached: "1h goal at 10:35".
- The plan says which goals it does not cover yet ("Reading needs 30m more"), offers those first when you add a block, and a block says how its goal is covered.

## 1.12.0 (31 Dec 2026)

- Stays up to date. With the app open, a change synced in from the computer shows within a few seconds, no reopening. Settings › Sync: sync when you unlock the phone, each time you open the app (unless a sync ran in the last minute), and every 5, 15, 30 or 60 minutes while the screen is on. Unlock also updates the widgets and the running card with the app closed, through a quiet notification Android needs for it. A Priority list says which Obsi app does this (ObsiTime by default); the others sync when you open them, so the apps never all sync at once. The choice is the same in every Obsi app.
- Plan any day, not just today and tomorrow. Swipe sideways for the next or last day, tap the date for a calendar, or switch to 3 days or a week side by side. A plan for a later day goes into that day's daily note, made the way Hours makes it.
- Plan by touch, like a calendar app. Hold free time and drag to plan over the range. Hold a block and drag to move it, even to another day in the 3 day and week views. A held block shows handles to drag its start and end, and a bar to tick it, mark it critical, copy it or take it out. The page scrolls by itself near the edges, and every change has Undo.
- Settings › Plan: the view it opens in, how far ahead you can plan, which day the week starts on, the hours shown, the slot size (15, 30 or 60 minutes), the length of a new block, the tracked time bar and the now line.
- On the plan, X now takes a block out (as in Excalidraw Hotkeys) and C marks it critical. D and Delete still take it out. [ and ] go a day back or on, V changes the view. The keys show only when a keyboard is plugged in, and Ctrl + / lists them.

## 1.11.0 (31 Dec 2026)

- Plan today on the phone. The calendar button on the time log (or Ctrl + P) opens your day in half hours with a now line. Add a block, move it, change its length, mark it critical, tick it done or take it out. Every change has Undo.
- Plan tomorrow from the same page, start from "Same as today", or fill the day with your usual blocks.
- The plan is written to your daily note exactly as Hours writes it, so the phone and the computer share one plan. A plan typed by hand under "## Plan" is read too.
- Rate the day. Once your rate time has passed (Rate the day from, in Hours settings; 8 pm by default), the time log shows Rate the day. Ctrl + T opens it any time. It shows how much of the plan you kept, takes up to three things to improve, and writes the same keys as Hours.
- A notice at your rate time asks you to rate the day, once a day, only if you have not. Not on a day off.
- Count goals on the time log: today's count with a +1 button, with Undo.
- The timer card at the bottom of the time log folds away so you can see your whole day. Swipe it down, tap the line on its top edge, or press Ctrl + H. It shrinks to one slim line with the task, the time and Stop. Tap that line, swipe it up or press Ctrl + H again to open it. The app remembers your choice.
- Every part works with a keyboard alone. On the plan: N adds, J and K jump between blocks, Enter opens one, Space ticks it, X marks it critical, + and - change its length, D takes it out, T flips today and tomorrow. Time wheels turn with the arrow keys. Rate with 1 to 5.

## 1.10.0 (31 Dec 2026)

- Plan your day in Hours on the computer (Plan today), and ObsiTime follows it. The plan is in your daily note.
- Beside Start, the time log offers the planned block ("Start Outreach"). One tap starts it.
- The running card offers the next planned block ("Then Math"). The notice's Start button does too.
- When a planned block starts, a card asks you to start it, even with Suggest the usual task off. It says "Planned now".

## 1.9.0 (24 Dec 2026)

- The time log opens with your days already on screen, even after a quiet day or with a timer left running.
- Settings shows where entries go and how many paths you have, without opening them.
- Beside Start, the time log offers what you usually start about now ("Start School" at 9 on a school day). One tap starts it, with Undo. It is also first in Start's list. Turn it off with Suggest the usual task in Notifications.
- The running card offers what usually comes next at the end of the Since line ("Then Lunch"). One tap switches, with Undo. It is also first when you tap Switch task. It shows only once a path has followed the task at least three times.
- Edit entry: From and To say where the entries either side end and start, and "Use 10:00" moves the time there in one tap, so no gap or overlap is left.
- Review: each path in Where it went says how it changed against the range before ("+2h vs last week").
- Review: daily goals say what is left today ("1h 30m left today").
