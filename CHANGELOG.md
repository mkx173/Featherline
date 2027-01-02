# Changelog

All notable changes to Featherline will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- Import external data can take a file from Kira HRT Tracker: doses, patches with their removals, and estradiol, testosterone, prolactin, LH and FSH results. A result whose hormone Kira marks as unknown is skipped, and so are ALT, AST and potassium, and GnRH records, which have no dose. Before, such a file was taken as one from Oyama Tracker and partly misread; it is now refused there. If records in the file were already imported from the other of the two trackers, the review says how many, as importing them again creates duplicates.
- Importing from Oyama Tracker brings in the drugs that were skipped before: raloxifene, leuprorelin, triptorelin, medroxyprogesterone, progesterone, anastrozole, letrozole, exemestane and custom medications. Those not in the app’s own list become custom medications. An injected custom medication is still skipped.

### Changed

- A plan with records can be edited: its days, times, doses, medications and Night owl mode. The change applies from the moment you save it, and every dose before then stays as it was, on the day it was on. Turning Night owl mode on or off keeps every dose at its time, and moves the weekdays of a weekly dose before 04:00 by a day for that. Only a plan every 2 or more days with doses both before and after 04:00 asks when the next dose is. Before, such a plan had to be archived and created again. Its start stays as it is, and a change waits while a dose that is not due yet is already logged.
- Backups made with this version can only be restored by this version or later.
- A patch with a removal time of its own ends at that time, also when a “Remove patch” record comes before it.
- Importing a file again replaces a result you added to an imported blood test when the file has a result of the same analyte for it. Before, the file’s result was skipped. Other results you added stay, and move along when the test’s time was changed in the other tracker.
- Importing from HRT Recorder skips injections of plain estradiol, rather than of an ester such as estradiol valerate. The app has no such medication, and its estimate counted those doses as nothing.
- On Home, the cards of antiandrogens, SERMs, and GnRH agonists show the amount of the next dose, next to the time it is due. They used to show the amount last logged.
- A message at the bottom of the screen stays when you switch tabs. When you open or leave another page, it stays if it has a button, such as View, or has been on screen for less than two seconds. Any page change used to close it, sometimes before it could be read. A new message replaces the one showing rather than waiting for it. Only an error interrupts one with a button, which then continues with the time it had left.
- A message at the bottom of the screen moves up above the keyboard when it opens. It used to stay behind it, where it could end unread.
- A message at the bottom of the screen moves down with the navigation bar when you open a page. It used to stay at the height it appeared at.

### Fixed

- Importing a file no longer skips a blood test result because another one of the same hormone was taken at the same time, such as a result deleted in the other tracker and entered again. Both are kept, and results whose times were swapped are updated.
- Finasteride and dutasteride from HRT Recorder are imported.
- A removal deleted in the other tracker, or moved to another patch there, no longer stays on the patch when its file is imported again. For patches imported with an earlier version, the old removal time stays until you change it.
- A patch changed into a removal in the other tracker is deleted when its file is imported again. It used to stay on.
- Importing a file again after the phone’s time zone changed no longer counts every record as updated.
- A medication or custom analyte whose name looks the same as an existing one is recognized as the same, also when its accents, kana marks, or Hangul are encoded differently, as in some pasted text. If you already have two such entries, one of them gets “(1)” after its name.
- Adding an archived custom analyte again with its unit in another case, such as ng/dl for ng/dL, no longer makes later backups impossible to restore. Backups that already have this problem can now be restored.
- Opening a record to edit it no longer shows Delete growing in next to Save as the sheet slides up, such as after logging a dose. The buttons of a removed patch no longer move as its sheet opens either.
- On Samsung phones, the time picker opened from a sheet, such as when logging a dose, is no longer as wide as the screen.
- In the first hour after the clocks go forward, archiving a plan also ends a dose from the skipped hour that is still to come: at 03:05, a 02:30 dose is due at 03:30. It used to stay, and showed as missed later.
- On the night the clocks go forward, the medium home-screen widget names the dose that really comes next. A 02:30 dose, due at 03:30 that night, came before a 03:00 one.
- The home-screen widget catches up within about 15 minutes when drawing it fails after a change of language, unit or another setting, when a blood test dated in the future comes due while the app is closed, and when a dose of a plan you archived before flying west is missed. Each could take hours.

## [1.5.1] - 2026-12-29

### Fixed

- For the days around a clock change, touching the estradiol or testosterone chart on Home shows the right time. It was an hour off for every point on the far side of the change, and near midnight it named the wrong day.
- A dose taken in the hour that repeats when the clocks go back, and logged on a later day, is saved at the time you set. It used to be saved an hour late, and setting the time again did not correct it. The same goes for a blood test and for a patch’s removal time.
- In the second pass of the hour that repeats when the clocks go back, a dose logged at a time later on the clock than now is saved in the first pass, when that time has already come. It used to be saved in the future.
- On the day the clocks go forward, choosing a time in the skipped hour for a dose shows the time it is saved at, such as 03:30 for 02:30.
- Around a clock change, "Last dose" and overdue times on Home count the hours that really passed.
- In the hour that repeats when the clocks go back, Home and the home-screen widget show the level for the current time, not for an hour earlier, and Plan and the plan editor no longer list a dose that has passed as the next one. In the first hour after the clocks go forward, they still list a dose from the skipped hour until its real time comes, and Batch add from plan and the plan editor do not treat it as past before then.
- In the second pass of that repeated hour, a plan that starts now, or one saved with its past doses hidden, no longer keeps the doses of the first pass. They had already passed, and showed as missed on Home with a reminder.
- In that second pass, a plan can be archived when a dose of the first pass is logged, and an archived plan keeps a first-pass dose that was missed. Archiving was refused until the hour ended, and the missed dose was dropped.
- A reminder that comes more than five minutes after another plan’s reminder rang makes a sound. When the system delayed it, which can happen without the exact alarm permission, it could appear silently.
- A reminder on screen follows a change of the phone’s 12- or 24-hour clock while the app is running.
- History lists the newest day first when the latest record is a night-owl dose taken after midnight, which counts toward the day before.
- Between midnight and 04:00, Tomorrow on Home shows a night-owl plan’s dose on that date too.
- A night-owl plan started between midnight and 04:00 shows the start date you chose on its card, not the day before.
- An archived plan keeps the date you archived it on when you travel to another time zone.
- If you restore a backup while the Repeat reminders wheels are open in Settings, they show the restored values.
- If the app cannot save the change when you turn reminders on from the plan editor, the editor shows that reminders are off, instead of the app closing.
- If Health Connect does not answer, weight sync now stops waiting after ten seconds and says it is unable to sync. The weight used to stay locked, and sync could not be turned off until the app restarted.
- If Health Connect cannot be reached when you turn weight sync on, or takes more than ten seconds, sync stays off and a message says it is unable to sync. The weight is read-only while it tries. It could be typed and saved meanwhile, and the next sync replaced it.
- Turning weight sync off while it is still turning on cancels it at once. The first sync used to finish and replace the weight you typed.
- If you tap Confirm on a "Patch automatically removed" reminder while that patch’s sheet is open, the sheet follows it: Save no longer puts the old wear time back on the record.
- A patch in an hrt.mahiro.uk file with a wear time too long to be real, one that ends after the year 9999, is imported without a wear time. It used to keep new removal reminders from being set for any patch.
- A weight sync that fails right after a restore or a change of unit is tried again the next time you open the app, even within a minute.
- Switching a body weight from lb to kg and back shows the number you started with, not one 0.1 lb off.
- The messages in the Body weight sheet that open Google Play or Health Connect say so when the phone cannot open them.
- On Android 10 and earlier with app lock on, allowing Health Connect access from the message in the Body weight sheet, or notifications from the one in Settings, turns the switch on after you unlock.

## [1.5.0] - 2026-12-28

### Added

- Featherline now supports masculinizing HRT. Onboarding asks you to choose your HRT mode, Feminizing or Masculinizing, and HRT mode in Settings changes it later. The mode sets the hormone shown on Home and on the home-screen widgets and hides the other mode’s medications. After you change it, Settings shows the updating indicator and its HRT mode and Calibration rows change together once the new estimate is ready. Your existing records are kept, and an app updated from an earlier version stays in Feminizing until you change it. Backups keep the mode, and restoring a backup made before this version leaves it as it is.
- In Masculinizing mode you can add testosterone cypionate, enanthate and undecanoate injections, testosterone gel, testosterone patches and oral testosterone undecanoate. Home and the widgets show an estimated testosterone level and trend from your doses, in ng/dL, nmol/L or ng/mL. Blood tests list testosterone first, with its target range, and Home’s Antiandrogen card becomes a GnRHa card. The estimate starts from population averages and leaves out the testosterone your body makes, so a level long after an injection reads low. An injected ester has one curve, whether it goes into muscle or under the skin. Add stock offers the pack sizes testosterone is sold in.
- In Masculinizing mode the testosterone estimate is calibrated to your testosterone test results, as the estradiol estimate is to estradiol results in Feminizing mode. Each route you use is scaled to your results, Home shows the prediction interval around the estimate, and the calibration page lists the calibrated routes and any result to check. A result taken when your doses are expected to give less than 100 ng/dL is not used, because much of it would be the testosterone your body makes. This calibration is new, and its settings may still change, which would refit your results.
- Importing from hrt.mahiro.uk brings in testosterone cypionate, enanthate and undecanoate injections and testosterone gel, which were skipped before. Its nasal, pellet and subcutaneous testosterone records are still skipped, and a gel’s application site is not imported. Testosterone blood test results come in with the estradiol ones, whichever of the site’s modes they were entered in. Testosterone records from HRT Recorder are imported too.
- Each plan now has a "Night owl mode" option in the plan editor, off by default. When it is on, the plan's doses before 04:00 count toward the previous evening on Home, Plan, History and the widget, so a dose taken after midnight stays with the evening it belongs to, and it is listed at its own time after that evening's doses, led by a moon so a lone 01:00 under Today reads as tonight rather than this morning. For a night-owl plan that repeats every few days or on chosen weekdays, a dose before 04:00 belongs to the day before, so a Monday 01:00 dose and its reminder come in the early hours of Tuesday. Other plans and records not from a plan stay on their calendar day. A plan's upcoming doses on the Plan tab and the plan editor's preview name the plan's own day too, and call a night-owl plan's doses before 04:00 that day's night: Tonight, Tomorrow night or, for 03:00 on Monday, Nov 2, "Nov 1 night" on the Plan tab and "Nov 1 Sun night" in the editor's preview. On the Plan tab, a night-owl plan's card shows a single moon next to its reminder bell. Anywhere else a date is printed next to a time, such as reminders and the record editor, it is the real calendar date and time. Once a plan has records, its Night owl mode is locked, so no logged dose ever moves to another day; to change it, archive the plan and create it again. The plan editor lists a night-owl plan's times before 04:00 after the evening ones, with the same moon. Backups keep a plan's Night owl mode.
- The plan editor has a Start section above Schedule, with the start date, a start time and the past schedule choice. A new plan starts Now; picking a date starts it with the whole day, and the start time picker's Reset button goes back to Now. No dose is scheduled or reminded before the start. Past schedule now offers Mark as completed, Mark as missed and Hide, and only shows while the plan has no records and a dose falls between the start and now. In a plan that has records, a dose time that would put a logged dose before the plan's start is refused as you pick it, with a message saying why.
- With a night-owl plan, between midnight and 04:00 Home and the home-screen widget show its doses due later that morning under This morning, so you can see the next dose before 04:00.
- Body weight can sync from Health Connect. Settings' Body weight is now a sheet with a Health Connect switch and Sync now, and onboarding's weight step uses the same sheet. With sync on, the app reads your latest weight when you open it, when you tap Sync now and when you turn sync on. It also asks for your weight history, so a weight recorded more than 30 days before you first allowed access is found, and it leaves a weight dated in the future alone until that time comes. It only reads your weight and never writes to Health Connect. While sync is on, the weight can't be typed; turn sync off to enter one. If you deny access, a message under the switch opens Health Connect, and allowing access there and coming back turns sync on. If access is removed later, sync turns off. The sheet shows the date of your weight, the date Health Connect recorded it or, for a weight you typed, the date you saved it, and says No records when Health Connect has none. The kg and lb switch is now inside the weight field and converts the value; with sync on, it shows Health Connect's reading in the other unit. Clear asks before it removes your weight.
- Settings has a Classic navigation bar switch at the end of Appearance, which brings back the standard bottom bar, or the standard side rail on tablets and unfolded foldables, in place of the floating one. It is off by default, and backups keep it.
- App language has a Follow system option, first in the list, which shows the app in your phone's language when the app has it, and in English otherwise. A new install follows the system, and a language you chose before is kept. On Android 13 and later it is the same setting as Android's per-app language page, so a change in either shows in the other, and a change made there while the app is open switches the app and the reminders on screen right away. Backups keep Follow system.
- Čeština (Czech) is in the language list, and a phone set to Czech shows the app in Czech under Follow system, with dates such as 18. 11. The Czech translation is kept up by the community and offered as it is, so some newer text still shows in English.
- The plan editor and the calibration editor ask before you leave them with unsaved changes, by Back, a tab or a reminder or widget opening Home. In Journal, Today and All notes ask the same before a changed note is discarded, and saving a note with all its text cleared offers to delete it.
- Saving a backup, or opening a backup or import file, that is slow to answer (a cloud folder, say) shows what the app is doing after a second, with Cancel.
- Backup & restore has an Export & import section. Export as JSON saves all your data, the same as a backup holds, as a plain JSON file you name and place, for moving it to other tools. The file isn't encrypted, so the app asks first and then asks for your screen lock (with none set, it goes straight on). It leaves out your device's name and the app lock's settings.
- Import external data now asks where the file is from before you pick it: a Featherline JSON export, Oyama Tracker, Transmtf HRT Tracker or HRT Recorder. A file from another source than the one you chose is refused. JSON export takes this app's own export: it replaces the data on this device, as restoring a backup does, after you confirm. A file from a newer version of the app says so.
- Importing from hrt.mahiro.uk brings in bicalutamide and spironolactone doses, which were skipped before, as hrt.transmtf.com's bicalutamide already was. Its other drugs, such as medroxyprogesterone or leuprorelin, are still skipped, and the list from Copy skipped records gives them as unsupported medications rather than unsupported estrogens. A complete backup from hrt.mahiro.uk of a format version the app does not know is refused.
- An imported patch ends at its own removal time, as one you log does, and a patch removal from hrt.mahiro.uk, hrt.transmtf.com or HRT Recorder no longer comes in as a "Remove patch" record. It becomes the removal time of the patch that site or app pairs it with, so the estimated levels match the source's: hrt.mahiro.uk's rule, which can keep a patch on past its wear time; hrt.transmtf.com's, which names the patch removed; or HRT Recorder's, the next removal after the patch. A removal that ends no imported patch is skipped. Importing the same file again gives patches imported before their own removal times and deletes the "Remove patch" records imported from those removals, never records of your own. A removal time or wear time you set on an imported patch stays when the file has none for it.
- A patch can be given a wear time, for each record and each plan step, under Remove automatically, and it then comes off by itself when the wear time is up, unless you remove it first. Patches logged before this update have no wear time: the next "Remove patch" ends them, as before, and existing plans keep working as they are. To have a plan's patches come off by themselves, set Remove automatically on its patch step; for a plan that already has records, archive it and create it again, as for its other locked settings.
- Home has a Patch card, above Antiandrogen, with a row for each patch you're wearing that says when it will be removed, such as "Wearing · until Dec 16 08:00", or for a patch with no wear time how long it has been on, such as "Wearing · 4d" (for ten days, after which the card takes it as removed without a record), and for a day after a patch came off by its wear time, how long ago that was. Tap a patch to open its sheet, which shows how much of the wear time has passed. While the patch is on, you can extend its wear time, Remove now takes it off, and Delete deletes its record. After it came off by its wear time, Confirm records that time as its removal. Tap Automatically removed to choose another removal date and time, or Now. The X at the end of that row is Still wearing it: the row then shows what the patch will be, on until you remove it, Remove automatically comes back under it to give the patch a wear time again, and Save keeps it so. Remove now and Confirm each close the sheet and turn off the patch's automatic removal. Remove now also saves a date or time you changed with it; once you change something on a patch that came off by its wear time, Save takes Confirm's place. A patch you removed shows Manually removed with its time, which you change the same way, and its X puts it back on; a patch that a "Remove patch" record ended keeps that record's time, which you change on the record. A "Remove patch" record still takes off every patch that is on at its time, while Remove now takes off that patch alone. Save saves everything you changed together. It appears once you change something, or from the start where Delete would otherwise stand alone, such as on a patch you removed.
- On the Plan tab's day list, a patch's record reads Wearing under its time while the patch is on, and Removed once it has come off. Tap it to open the patch's sheet.
- When a patch comes off by its wear time, a "Patch automatically removed" reminder comes, while reminders are on in Settings. Its Confirm records that time as the patch's removal. A patch logged from a plan follows that plan's reminders as well. Tapping the reminder opens Home at the patch on the Patch card. The Patch card can be moved in Home's layout, but not hidden.
- History shows how each patch ends: Until Dec 16 08:00 or Until removed while it is on, then Automatically removed or Manually removed with the time. Tapping a patch there opens its sheet.
- Import's review lists how many "Remove patch" records it will remove, next to the new, updated and existing counts, when there are any.
- In the Google Play version, a new blood test result has a Scan report button on phones with Gemini Nano. It fills the form from a photo or an image of a lab report: Google's document scanner takes the pages, and a model you download once through Google Play services reads them on your phone. The app sends nothing anywhere and deletes the page images after reading. It fills in the results of the built-in tests with their units, and the collection date and time. A result it can't use, such as "<18" or one in a unit the app doesn't take, is left empty and marked. Check the values before you save. The GitHub and F-Droid versions don't have it.
- When dose reminders stop working as they should, the app says so. The line under Dose reminders in Settings reads "Check permissions", and Home shows an icon in its top bar. Tap either to see what went wrong and open App info, where you can turn off battery restrictions and allow Autostart. It shows after a reminder comes 15 minutes or more late or not at all, and goes away once they work on time again, or once you open App info or tap Dismiss. "Don't remind me again" turns that warning off for good.

### Fixed

- A level’s range badge agrees with the numbers on screen. On Home, the level and the ends of the target range are rounded as they are shown and then compared, so a level that shows as either end of a range, such as 300 in 300–1000 or 50 in ≤50, counts as in range. A blood test result is judged in the unit it was entered in, so showing it in another unit cannot move it across an end of the range.
- A comma in a typed number is read by your region, for blood test values, doses, strengths, stock and weight. Where your region writes decimals with a comma, it is the decimal mark. Elsewhere a number with a comma is no longer accepted, so 1,050 cannot be saved as 1.05. Full-width digits, such as １２．５, are read as 12.5.
- The keyboard no longer covers the field you tapped when it is the last one on a sheet or page, such as the strength in Add medication or a result in a blood test. On phones whose navigation bar is tall while the keyboard is up, such as a Pixel, only the top edge of the field showed.
- In Edit medication, Save with a strength or size that is not a valid number shows a message under that field, such as "Enter a valid capsule strength", instead of doing nothing. The sheet also stays open when saving fails, for example because another medication has that name, so what you typed is no longer lost.
- A chip that fills in a strength or dose leaves the cursor at the end of the number instead of inside it, so you can keep typing after it.
- The medium home-screen widget no longer shows an empty space below Today when nothing is scheduled today and you already took last night's dose, for example after archiving the plan. It shows "Nothing scheduled today" instead.
- In a weekly schedule, the day-of-week letters are centered in their buttons on narrow phones like the Galaxy S20 instead of sitting slightly to the right.
- In Add stock, the Add button is no longer available when the amount is 0 and stock tracking is on, for example after tapping + and then −.
- In Adjust stock, tapping the stock card puts the cursor at the end of the amount instead of the start, also after + or − or a quick-add chip.
- In History, after you delete the last record of a month you're viewing, swiping to the next month no longer briefly enables the previous-month button.
- History now lets you select dates with records even when they fall after today in the device's time zone, including dates in the next month. Those records also appear in calendar indicators and month summaries.
- The home-screen widget's Tonight list now includes manual records and archived plans like Home, and appears at 18:00 as on Home. On Home and the widget, Last night now stays until noon instead of 06:00.
- After a planned dose's time passes, opening the app no longer shows an estradiol curve that looks like the population estimate, or the calibrated curve without its prediction interval. Home now works the estimate out again whenever the time, your data or the chart window moves it, usually in the background before you open the app.
- The home-screen widget no longer goes blank when you change a widget setting, such as its appearance or the estradiol unit, while the app's saved copy of your data is out of date, for example right after an app update or a time zone change. It keeps showing your doses while the app brings them up to date.
- When the device's clock moves ahead, for example when you set it forward, or a reminder's time passes while the phone is off or the system holds its alarm back, the app no longer sends a reminder for every dose time it missed, nor skips them all. Each plan reminds you at most once, of its latest reminder if it is less than an hour old and you haven't logged that dose yet. A reminder more than an hour late doesn't come, and Home shows the dose as missed. The plan's next reminder comes at the usual time.
- A dose reminder still on screen now goes away once none of its doses are left to take: after you log them in the app, change the plan so it no longer has them (for example its days, interval or start date), archive or delete the plan, or turn off its reminders or all reminders, and a dose the plan no longer has doesn't ring again. If only some are left, for example after you log one of two tablets, or the plan's medications, counts or name changed, the reminder is replaced, without a sound, by one showing only what's left to take. Log now on a reminder for a dose that has left its plan says so instead of "Already logged."
- A backup restores even if the phone's clock was set back while you used the app, for example by an automatic time correction, so that a note, a date or a medication looks edited before it was created. Such backups used to be refused.
- If the key that protects the app's database is lost or replaced, the app says the database is corrupted and asks you to clear its data, then closes, instead of opening with nothing in it.
- If the app can't read its settings for a moment, it tries again instead of closing at start, showing onboarding again or showing default settings over your own.
- If the settings file is damaged while the app holds your data, the settings that come back turn on Hide screen content and, when the phone has a screen lock, App lock, instead of leaving your data unlocked, and onboarding doesn't run again. Your other settings are back to their defaults.
- In Journal, if a note can't be read for a moment, Today and the notes list keep what they showed and read it again, instead of showing no note that Save would then write over. A Today note you only added a space to now takes the newer text when the note is changed elsewhere, such as in All notes, so Save no longer writes the old text back.
- If a dose is logged while you edit its plan, for example from a reminder, Save no longer quietly keeps the old past schedule choice. It says "Unable to save group" and your edit stays in the editor.
- Batch add from plan fills in a dose time you logged only part of, for example one of two medications, instead of skipping it, and counts as skipped only what is already logged. If the rest are logged elsewhere before you confirm, it says "No records added".
- A dose is no longer logged twice, or its stock taken twice, when it is logged from a reminder, the widget and the log sheet at about the same moment, or while Batch add from plan or the plan editor adds past records. A reminder or the log sheet then says "Already logged."
- With First day of week on Default and a language chosen in the app, the Plan week strip and the History calendar start on the first day of your phone's region on Android 13 and later, instead of the chosen language's. The 12- or 24-hour clock, when the phone leaves it to its region, follows the phone the same way.
- On Android 8 to 12, the home-screen widgets, the widget settings screen and reminders that come while the app isn't open use the language chosen in the app instead of the phone's.
- The "Medication already exists" message and the message on a home-screen shortcut to a removed date are in the app's language.
- A failed restore says what went wrong instead of always blaming the password or the file. A wrong password turns the field red and lets you type it again. A damaged file says "The backup file is corrupted", and a failure that is neither the password's nor the file's says "Unable to restore this backup. Try again."
- On the night the clocks spring forward, a dose in the skipped hour rings once the clocks have jumped, an hour later. When the plan's next dose falls before that, for example a 03:00 dose after a 02:30 one, only the next dose rings, with its repeats, and the dose in the skipped hour shows as missed on Home. The dose that rings counts as on time when logged a few minutes early or late.
- On the night the clocks fall back, a dose logged during the repeated hour keeps its time. Saving it without changing the time no longer moves it an hour earlier, and a dose logged in the second pass of that hour, from the log sheet, a medication's page, a reminder's Log now or the widget, is stamped at the moment you tap. A blood test entered or edited in that hour keeps its time too, and is used in the estimate as soon as its time comes. A dose reminder in that hour rings once, not again when the hour repeats.
- On the two days the clocks change, whether a dose counts as on time, and Home's Due soon and late labels, are worked out in real time, so they match the dose's offset label and no longer run backwards in the repeated hour.
- The message after saving in another time zone names the zone in the app's language.
- The stock preview in the log sheet now matches what saving leaves, also when you log one of two instructions of the same medication at a dose time, for example one oral and one sublingual tablet.
- If a dose is logged while the plan editor is saving and the save is refused, the editor locks at once instead of up to a minute later.
- A plan whose doses are more than 90 days apart, or that starts more than 90 days from now, now gets its reminders, and Home's upcoming list, the antiandrogen card and the Plan upcoming list show its next dose.
- A display name you give a medication from the list when you add it is now kept, instead of the medication showing its usual name until you rename it from its page.
- A backup whose dose times are impossible is refused as "Not a compatible backup" instead of replacing your data and leaving the app stuck at start. Importing from another tracker skips a dose or lab whose time is far outside years 1 to 9999, for example a time given in seconds, with the usual invalid-row warning.
- In Journal, a Today note you're writing, saving or deleting when the date changes, at midnight or after a time zone change, stays on the day you began, dated instead of Today, and saves to that day, instead of being lost or written over the new day's note. Once you close it, Today moves on to the new day. A Today note left open for 30 days or more keeps its text the same way.
- Tapping a widget's log button when the app's data can't be opened now says "Unable to quick-log dose" instead of doing nothing.
- After you travel west, the home-screen widget no longer shows the later day's doses.
- With App lock on, sheets, dialogs, menus and tooltips stay hidden under the lock screen, and Back, the keyboard and taps can't reach them or the page behind it. A sheet or dialog that was opening as the app locked no longer shows over the lock screen when you come back, and what you had typed is still there after you unlock. A reminder, widget or shortcut tapped while the app is locked opens its page once you unlock.
- A Back swipe while a dose or a new medication is saving no longer leaves its sheet shrunk, in the log sheet, on a medication's page and in onboarding.
- In the widget settings window with App lock on, cancelling the unlock prompt while it loads shows the Unlock button instead of a blank window, and locking again no longer discards the choices you made.
- Tapping the Timeline widget or shortcut while a file picker or a settings page is open over the app now opens Timeline once, instead of adding a second copy of the app or losing the link.
- A backup whose plan has rows of one dose with counts adding up past about 2.1 billion is refused as "Not a compatible backup" instead of stopping Home from opening.
- A dose logged early or late, outside its on-time window, now counts as taken everywhere it should: its reminder stops, the stock runway no longer counts it as still to take, and it no longer shows in Plan's upcoming list, in Home's Tomorrow or Upcoming list or as the antiandrogen card's next dose.
- Granting notification access while the app is starting no longer leaves the Dose reminders switch off.
- The home-screen widget catches up within about 15 minutes when an update to it fails, instead of showing a logged dose as not taken until something else changes. It also corrects itself after the clock is set back.
- Editing a dose opened from Home after a time-zone change no longer warns that it falls outside its window when Home calls it on time.
- A restored backup whose records on one dose add up past about two billion no longer leaves that dose missing, ringing and owing stock, or counts it again in the estimate.
- App lock now works on Android 9 and 10, where it used to say it couldn't be used: it unlocks with the phone's fingerprint or face unlock, or its PIN, pattern or password. On Android 10 it asks with Android's own screen lock page, and Back there, or leaving it with Home, leaves you on the lock screen with its Unlock button.
- With App lock on, the app stays locked from the moment it opens until it has read its settings, and Hide screen content applies from then too, so nothing shows before the lock does. Leaving the app before then no longer starts the grace period.
- The widget settings window honors Hide screen content, so it no longer shows in screenshots, recordings or Recents when that setting is on.
- Opening the app again from the launcher or Recents after Android closed it in the background no longer takes you back to the dose or Timeline page an earlier reminder, widget or shortcut tap opened, and a reminder or widget tap that reopens the app then goes to Home, as later taps do.
- On Android 8 to 10, the plan editor and a sheet no longer stay cut off at the keyboard's old height when you come back to the app or unlock it.
- Changing the time of a logged dose keeps its count, so a record of 2 or 3 vials or doses of gel no longer goes back to 1. A medication's vial or container size can't be made smaller than what is left in the open one; the app asks you to edit the remaining amount first.
- When you archive a plan, Plan ended on goes up to yesterday, and Now covers today. A plan archived through today used to stop its reminders at once while its doses for the rest of the day still counted.
- A plan editor reopened after Android closed the app in the background keeps its medications and first day of week, and if the plan can't be loaded, the editor offers Try again.
- In onboarding, if notification access is turned off after the reminders step began, the step shows the permission card and Skip again, so you can go on.
- When all your doses are older than the time your test results look back over (180 days for estradiol, 900 for testosterone) and the latest is a patch, the estimate calibration no longer counts that patch as still worn, whether or not it was removed. It could scale your patch estimates up to explain a result the patch had no part in, and a dose logged later could then set that result aside.
- Home and the calibration page now agree on whether the estimate is calibrated when a calibrated route counts only briefly, such as a patch worn for two hours beside an injection. The page judged it at fewer times than Home, so it could say Population estimate while Home said Calibrated.
- An estradiol result dated after now is left out of the estimate calibration until its time comes, and the calibration page marks it "Not used yet". It used to be fitted against only the doses logged so far, which raised every estimate. Calibrations it affected are worked out again on the first open after the update.
- A new blood test result is saved once, even when Android closes the app while it saves, and saving an edit to a result that was deleted meanwhile fails instead of bringing it back. In Journal, a second tap on Save in the add-date sheet, for example with TalkBack, no longer adds the date twice.
- Restoring a backup no longer clears the dose reminders on screen; they are updated to match the restored data.
- Reminders already on screen follow changes you make in Settings: turning on Hide medication details hides their details, and changing the app language shows them in the new language, without a sound.
- A backup made while the app is saving a change, for example a dose logged from a reminder, no longer holds only part of it, such as a dose without its medication.
- A home-screen shortcut to a date you deleted stays off.
- On Journal's Timeline page, Back while you edit the list ends editing instead of leaving the page.
- A home-screen widget that follows the system theme now changes all of its colors when the phone switches between light and dark, instead of leaving dark text on light cards.
- On today's day in the Plan week strip and the History calendar, the dash for a day without doses is now visible.
- In the plan editor, the number of days between doses is centered in its stepper.
- Dose reminders that Android dropped without telling the app, for example when alarm access was turned off and on again, are set again within about a day, even if the app isn't opened.
- The home-screen widget's regular background refresh no longer stops after some app starts until the phone is restarted.
- Two medications of the same drug and strength can both be added when their display names differ, such as two brands of estradiol valerate 2 mg. The second used to be refused as already existing.

### Changed

- Back up to file opens the system's save dialog, where you name the file and choose its place, instead of asking for a folder. A backup can now go straight into Downloads, and the app no longer asks for access to a folder's other files. Done says "Backup saved". Neither it nor Export as JSON writes over a file that already exists: choosing one says so, and the file is left as it was.
- Dose reminders ring again while the dose is unlogged: by default 3 more times, 15 minutes apart, set in Settings under Repeat reminders (Off or 1-4 times, every 15-60 minutes in 5-minute steps). They stop when you log the dose, when the plan's next dose is due, or when you tap Skip, which stops that dose's reminders without logging it. Swiping a reminder away keeps the repeats, and while that dose has one to come, a short message says when. Each plan now has its own reminder; plans due at the same time each get one, and only the first makes a sound. Log all and Remind later are gone; Log now logs that plan's doses. Backups keep the repeat setting.
- In the Plan week strip and the History calendar, today no longer shows as missed while its doses are still to come. A dose counts as missed an hour after its time, on any day, the moment its row on the Plan tab stops reading Due soon. The month summary counts a day as missed or partial only once a dose was actually missed, today included.
- Dose rows show fewer icons. Home and the home-screen widget no longer mark archived, imported or manual records, and Plan only marks records logged in another time zone. History shows its icons under the time. Tap a record to see where it came from. Home shows how early or late a dose was in the same short form as the record editor, such as +2h or -1d, and the record editor shows the archive icon next to the plan name.
- The Plan week strip's buttons and labels now switch halfway through a swipe, like the History calendar, instead of only near its end.
- In the History calendar and the Plan week strip, the previous and next buttons fade in and out as they turn on and off.
- History calendar days use consistent vertical padding, and plan cards show upcoming doses without a separate heading.
- Estradiol cypionate injection estimates peak around day 4 again instead of day 2, matching cypionate in oil such as Depo-Estradiol. The day-2 peak came from studies of a different product, the cypionate suspension in monthly contraceptive injections. Total exposure is unchanged, and existing calibrations are refit on the first open after the update.
- Dose reminders now show the date and time of the dose they're for instead of the time they were posted, so two reminders for the same plan are easy to tell apart.
- Tapping a dose reminder opens the app and leaves the reminder in place; on the lock screen, Android asks you to unlock first. A reminder stays until you log or skip the dose, swipe it away, or the plan's next dose comes. Reminders are marked as reminders, so Do Not Disturb set to allow reminders lets them through. The Dose reminders switch in Settings asks for notification access when you turn it on, like the Health Connect switch, and after a denial a message opens the settings that grant it; granting it there and coming back turns the switch on.
- Android's per-app language page, on Android 13 and later, lists only the languages the app offers.
- On Android 14 and 15, Back shows the predictive back animations.
- When you come back to the app after the estimate has moved, for example after a planned dose's time passed with reminders off, the estradiol card and chart can show a loading placeholder for a moment before the new estimate appears. The calibration page can show its loading indicator for a moment the same way, for example when you come back to it after midnight.
- The app no longer works out your estimate calibration again each time it starts or you change something. It does so only when something the calibration uses changes (your test results for your mode's hormone or how you reviewed them, your doses of it or your weight), after an app update that changes how estimates are worked out, or when you tap Try again.
- The Estimate calibration section and the estimate sheet on Home now use the same doses as the Home chart, with days that start at midnight like it, so where they overlap they show the same band. Near the ends of the calibration page's range, its estimate can differ very slightly from before.
- The first time you open the app after this update, Home's lists take a moment longer to appear, and the estradiol card shows a loading placeholder until the estimate is worked out. This happens once.
- The language list calls Cantonese 廣東話 instead of 粵語.
- Simplified and Traditional Chinese address you as 你 instead of 您. Chinese text puts a space between Chinese and Latin letters or digits, as in 24 小时, and short messages no longer end with 。.
- The bottom navigation bar now floats above the bottom edge as a rounded bar with a soft shadow, and a highlight that slides to the selected tab. Touch a tab and the highlight slides to it; drag along the bar and it follows your finger and picks the tab you let go on. On wide screens, such as a tablet held sideways, the floating bar stands upright at the side and shows icons only, with labels while you hold it or drag along it.
- The bottom navigation bar now shows only on Home, Plan, Journal and Settings, and slides away with the page when you open something from them; Back returns from those screens. On wide screens, such as a tablet held sideways, and on tablets and unfolded foldables with the classic side rail, the side navigation stays beside every page, and picking a tab from a page you opened goes back to that tab.
- Switching tabs no longer pauses while the page loads, so the bar's animation no longer freezes. Pages stay loaded once opened.
- History opens more smoothly: its calendar fills in over the first few frames instead of holding up the opening animation.
- Archiving a plan with Create a copy after archiving now opens the copy in the editor, unsaved and starting where the archived plan ends, so you can change it before you save. Backing out asks first, and leaves the plan archived without a copy.
- Restoring a backup no longer changes this phone's App lock grace period or Hide screen content, so a backup can't loosen them, and a backup whose grace period comes from a newer version still restores.
- On Home, the first section of the day is called Midnight instead of Night and runs from midnight to 04:00 instead of 06:00, so doses from 04:00 to 05:59 are now listed under Morning.
- Rounded corners inside cards, such as Home's chart, its low-stock and antiandrogen rows and the onboarding progress bar, now follow the corner around them.
- The plan editor's upcoming doses are now their own Preview section below Schedule, in one row that scrolls sideways.
- Backup, restore and import moved from Settings to their own Backup & restore page, redesigned as pages and sheets.
- Version 1.4.2 and earlier can't restore backups made with this version.
- Featherline has a new icon, two feathers in blue and pink, and reminders show the new feather too.
- Medication icons are redrawn: a tablet is a round tablet with a score line, a sublingual one adds a small time badge, and oral is a plain pill.
- Plan colors are more even, and rose, coral and amber are easier to tell apart, above all in dark mode. The home-screen widget now shows the same colors as the app. Each plan keeps the color you chose.
- Pages open with a large title above their content, which moves into the top bar as you scroll. The top bar's buttons are redesigned: Save is a check mark, Plan's History button is on the left, and Calibration settings is in the More menu.
- Background blur effect now needs Android 13 or later instead of Android 12, and blurs only the top bar and the navigation bar. Sheets and dialogs are solid.
- Text fields are filled boxes with the label above, and a record's date and time are two rows you tap.
- The time picker has scroll wheels for the hour and minute, and for AM and PM on a 12-hour clock, instead of the clock dial. A button switches to typing the time.
- In History, tapping the month title opens a strip of months to choose from, instead of a dialog.
- In Settings, a row that opens a menu shows the current choice at its end, and the menu opens over the row with that choice checked. Calibration units are chosen from such menus too, instead of side-by-side buttons.
- Home's day headers no longer show counts, such as the DONE count for today. On Home, tap a time of day, such as Morning, to see its hours.
- A message at the bottom of the screen can be swiped away. One with a button, such as View, stays 10 seconds instead of 5 and shows the time left as a bar, and its time stops while something covers it, such as a sheet, the keyboard or App lock, or while the app is in the background. A message that comes while a sheet or a dialog is open shows once it closes. Messages stay longer when Android's "Time to take action" setting or TalkBack asks for it. Opening another page or tab dismisses a message that is showing.
- When exact alarms aren't allowed, Dose reminders in Settings and Remind me in the plan editor say "Check permissions" instead of "Reminders may be delayed", and tapping the line opens a sheet to allow them.
- In the calibration editor, a result left blank is left out, so Save needs only one value. Clearing a saved result and saving deletes it.
- Settings' Widgets is now a full page, with a preview that shows example data and a button that steps through the widgets. There and in a widget's own settings, Save is in the top bar, leaving with unsaved changes asks first, and Accent color is a switch between Adaptive and a color you choose. Reset to default is in the page's More menu.
- Medicines are now called medications throughout the app.
- In onboarding, Back follows the gesture to the step before, and out of the plan editor and the stock page, and the progress bar stays in place and moves with it. On the last step, Back opens the app, as Open Featherline does, instead of returning to the HRT mode step, and the gesture slides onboarding away with Home coming in under it. Opening the plan editor or the stock page from onboarding slides the step away too, as between other pages.

## [1.4.2] - 2026-10-14

### Fixed

- After you log a dose or add a result, the dose lists on Home and the results on the calibration page update right away. Only the estimate waits under the refresh indicator until the update is ready: the estradiol card and chart on Home, and the Estimate calibration section on the calibration page.
- The estradiol line on the Home chart no longer dips below a dose marker, and below the bottom of the chart, right after a sublingual dose.
- The 30-day chart labels five dates six days apart. As you zoom in, more dates appear between them, and the dates already shown no longer move or change. Dates at the chart's ends are no longer cut short on small screens.
- When you zoom far into the chart on a narrow screen, the start and end dates under it no longer overlap.

## [1.4.1] - 2026-10-13

### Changed

- Estradiol estimates were refit to the primary pharmacokinetic literature. Oral estradiol and valerate estimates are about 30% lower on average and peak about an hour later, matching blood levels measured by mass spectrometry in trans women. Sublingual estimates peak about a quarter lower and no longer fall below what the same tablet swallowed would give from 8 hours on. Benzoate, valerate, cypionate and enanthate injections now share one bioavailability: valerate estimates rise about 25%, cypionate falls about 18% and now peaks on day 2 instead of day 4, enanthate falls about 12%, benzoate is unchanged. Gel estimates are about 43% higher, in line with the Oestrogel label and a 2025 cohort of trans people on EstroGel. Existing calibrations are refit on the first open after the update.
- Patch routes in calibration show the patch icon instead of the "apply patch" icon, and the rows in the routes sheet are tidier.

### Fixed

- When you remove a medicine from a plan you are editing and then add another, the medicine list no longer counts the unsaved plan as still using the removed medicine.
- Right after the app starts, "About this estimate" shows a loading indicator and then grows smoothly to fit the routes, instead of blinking from a "still loading" row.
- In the date picker, tapping the next-month arrow quickly now moves forward one month per tap, as the previous-month arrow already did, and the month name updates right away.
- The colon in the time picker no longer sits below the digits with its lower dot cut off on some phones, such as the Galaxy S20.

## [1.4.0] - 2026-10-12

### Added

- The Calibration entry in Settings shows whether the estimate is calibrated or the population estimate.
- The icon beside the estradiol title on Home now opens "About this estimate", which lists the routes behind the estimate and the estimate disclaimer. A calibrated route that makes up only a small share of the curve is marked "Small share". It replaces the info button.

### Fixed

- After you log a dose, add a result, or switch the chart between 7 and 30 days, Home and the calibration page no longer flash in-between states such as the population estimate. They keep showing the previous state with a refresh indicator under the top bar until the update is ready, then switch to it all at once.
- Home-screen widgets placed before 1.4.0 no longer grow after the update. The widget content scale is lowered once to match the size the widget had before. If you already lowered the scale on 1.4.0-pre, check it again.
- Chinese text no longer sits below the icon next to it, and text fields no longer jump when a Chinese character follows Latin text. This affected phones whose Latin and Chinese system fonts differ (Pixel, Samsung); phones whose system font covers both, such as Xiaomi with MiSans, are unchanged. The "Adjust Chinese text display" setting is gone, since it is no longer needed.
- Estimate calibration fits only the routes that at least one result supports; a route no result supports is held at the population estimate instead of being fitted and then dropped, so the drawn curve and its prediction interval describe the same fit.
- When every logged estradiol dose is more than 180 days older than your earliest estradiol result, calibration now reports those results as below the modeled signal instead of saying no dose has been logged.
- Home and the calibration page call the estimate calibrated only when a calibrated route makes up a meaningful share of the curve somewhere on Home's visible chart, so a curve from a new, uncalibrated route (for example gel after only oral results) is no longer called calibrated. The prediction interval is drawn only where a calibrated route shapes the curve, so "calibrated" and a visible band go together, and both screens now agree.
- The prediction interval now breaks where calibration stops shaping the curve, instead of bridging short gaps with a straight line.
- The "results to check" sheet now slides away before opening a result instead of blinking off.
- Tapping a route in the calibration page's Routes card now opens the routes sheet, like tapping the card's header.
- The day you selected on the History calendar stays selected when you switch to another tab and back. Leaving History with the back button still resets the calendar.
- Turning reminders on from the "notifications are off" message no longer makes the switch flick off before it turns on after you grant the permission, and a failed save no longer leaves the switch showing on.
- The Calibration entry in Settings shows "calibrated" or "population estimate" as soon as Settings opens, instead of appearing a few seconds after the app starts. It now reads the same information as the estradiol title on Home.
- The refresh indicator under the top bar no longer appears a few seconds after the app starts when nothing changed. Rebuilds caused by the device booting, the clock or time zone changing, an app update, or the midnight refresh now run silently; the indicator shows only after you change data.

### Changed

- Oral and sublingual estradiol estimates now follow published blood levels. Oral estradiol estimates are about 43% higher on average with a peak about 36% lower, and no longer drop to almost zero before the next dose, so results drawn just before a dose now count toward calibration. Sublingual estradiol now drops quickly after its peak, as measured in published studies, instead of staying high for hours. Estradiol valerate tablets, swallowed or under the tongue, are now estimated like estradiol tablets with the same estradiol content. Swallowed valerate estimates rise by about 40%, and sublingual valerate peaks within the first hour. Patches entered by their total amount, such as Estrana tape, are now estimated about half as high, matching the package insert. Estradiol benzoate, cypionate and enanthate injection estimates are about 20–30% lower, in line with published blood levels and other estimators. Gel estimates are about 30% lower and peak sooner after each dose, in line with the EstroGel and Oestrogel labels. Existing calibrations are refit automatically.
- Estimate calibration solves about ten times faster. On a Galaxy S20, a five-route history with 20 results took about 5 seconds per Home refresh and now takes about half a second.
- The shaded band on the Home chart is now called a prediction interval and is drawn lighter, and its legend matches the chart.
- Calibration text is shorter and clearer in every language.
- Settings > About the model now opens Featherline's notes on how its model differs from the original, instead of the original model's repository.
- Sheets and cards look more consistent: calibration sheets use the same cards as the rest of the app, every editor sheet has the same gap under its title, sheet cards share one background color, and cards nested in cards have even margins.

## [1.4.0-pre] - 2026-10-07

### Added

- Estimate calibration for the estradiol estimate. Featherline can now tune its E2 curve to your own E2 blood test results. Each result counts toward the routes (injection, patch, gel, oral, sublingual) that were active when the blood was drawn, and each route's level is adjusted separately while its absorption timing stays the same.
- Each adjusted route shows how many results support it, a low, medium, or high confidence, and warnings such as a large correction or a poor fit.
- Results that disagree strongly with the estimate, or that are zero or below, are collected in a "results to check" list where you can keep them, exclude them, or undo your choice.
- The Home chart shows whether the curve is calibrated or the population estimate, and draws a shaded range where a new result would likely fall. This range is not a target.
- A short "How estimate calibration works" guide opens the first time you visit, with tips for getting more useful results.
- A new small home-screen widget shows a chosen Journal date and its running day count. You can also create a new tracked date while setting up the widget.
- You can pin any Journal date to your home screen as a shortcut that shows its day count and opens straight to that date's milestones.
- The milestones timeline now marks every 100 days, interleaved with anniversaries.
- New catalog medications: Finasteride and Dutasteride (antiandrogens), Raloxifene and Tamoxifen (a new SERM category), GnRH-agonist depot injections, and estradiol undecylate.
- Bicalutamide now offers an 80 mg dose-assist preset.
- Traditional Chinese and Cantonese (Hong Kong) translations.

### Changed

- Home now shows antiandrogen, SERM, and GnRH-agonist doses as separate grouped cards.
- Medicines with a custom route are labelled "Custom" and use a generic medication icon in the app, reminders, and widgets.
- Home-screen widgets resize more smoothly, keep their rounded corners while dragging, and no longer scale with the launcher's grid size.
- Backups now include your calibration review choices. Older versions of the app cannot restore backups made with this version.

### Fixed

- The medium home-screen widget keeps a missed dose visible until its next scheduled window opens, instead of dropping it when the day rolls over.
- Last night's doses stay on the medium home-screen widget through midnight instead of disappearing at the date change.
- Logging a scheduled dose after its window has closed no longer records a duplicate entry.
- SERM and GnRH-agonist doses now appear in last-dose history.
- Pinch-zooming the E2 chart no longer jumps between pages or snaps unexpectedly.
- Widgets now respect the correct minimum size on Android 12.
- Widget previews now show the correct colors instead of always using dynamic color.
- Restoring a backup with an unknown app language now falls back to the system language.

## [1.3.3] - 2026-06-27

### Added

- Added F-Droid listing metadata and a reproducible release build path for F-Droid verification.

## [1.3.2] - 2026-06-27

### Changed

- Re-enabled background blur effect for dialogs by forking material3 DatePicker
- Added background blur effect for HomeCardLayoutRow

### Fixed

- Fixed the wording for future-dated journal timeline milestones, which now read "Planned for <date>" instead of "Since <date>".

## [1.3.1] - 2026-06-27

### Fixed

- The year selector in date pickers no longer turns see-through, showing the calendar behind it, when the background blur effect is enabled. Dialogs no longer use the blur effect as a result.
- Switching a date picker between its calendar and text-entry modes no longer stutters.

## [1.3.0] - 2026-06-25

### Added

- You can now import your dose history and blood test results from another HRT tracker's exported file.
- A new Journal tab lets you track meaningful dates, each with a custom icon and color, and see how long it has been on a timeline with upcoming milestones.
- You can write a short note for each day from the Journal tab, then browse, edit, or delete past notes.
- You can now reorder and hide the home-screen cards from a "Customize cards" option in the top-bar menu.

### Fixed

- The medium home-screen widget no longer shows "0/0" above an empty panel on a day with a logged manual dose but nothing scheduled.
- Custom medication group and journal date colors now follow the in-app dark/light theme instead of the system setting.
- On Android 12 and below, the navigation bar no longer keeps the wrong width for one rotation before correcting itself.

## [1.2.0] - 2026-06-13

### Added

- On Android 12+, the top app bar, bottom navigation bar, bottom sheets, and dialogs now show a translucent blur of the content behind them, with an appearance setting ("Background blur effect") to turn it off.
- The home-screen widget's theme can now be customized in Settings or the widget editor: accent color, saturation, and light balance, with a button in the editor to preview both the light and dark look. The chosen appearance is included in backups.

### Changed

- App content now draws edge-to-edge behind the bottom navigation bar, so lists scroll under it instead of stopping above it.
- The top app bar's background now fades in as content scrolls beneath it, instead of switching color at a threshold.
- Scrolling to the top (double-tapping the top app bar, or re-tapping the current tab) now plays the same smooth animation on every screen, and extra taps while it is running no longer restart it.
- Switching between the Home, Plan, and Settings tabs is now instant instead of cross-fading.
- Rotating, folding, or resizing the window now updates the layout in place instead of recreating the screen.
- In the group schedule editor, "Also generate past records as planned" is now a checkbox shown while "Show" is selected, and it remembers its choice when switching to "Do not show" and back.
- Reconfiguring a home-screen widget (long-press → settings) now opens a full-screen editor with a live widget preview over your wallpaper.
- The home-screen widget now tints its background and cards from the color theme (your wallpaper colors on Android 12+) instead of neutral grays, matching how system widgets blend with the home screen.

### Fixed

- Smoother scrolling through long lists on the plan, history, and medicines screens.
- The delete button shown while selecting history entries no longer flickers during slow scrolls.
- History entries no longer play a stray icon crossfade while scrolling.
- Opening a sheet or dialog at the same moment as navigating no longer flashes it over the wrong screen or makes it reappear unexpectedly when returning to the page.
- Saving, deleting, or archiving can no longer be cut short by navigating away at the same moment, and a deleted group's editor no longer stays on screen after quick navigation.
- Notification permission changes are now picked up reliably when returning to the app, and reminders are rebuilt only when permissions actually change instead of on every return.
- Returning to a tab after data changed elsewhere (such as restoring a backup) no longer shows the old data for a brief moment before updating.
- The home estradiol chart now updates in the same frame as the rest of the screen after a change, such as deleting a plan or the date rolling over, instead of briefly keeping the old curve.
- The home estradiol chart's opening animation no longer gets cut short on slow app starts, and no longer interrupts a touch in progress when it finishes.
- Per-minute screen updates now pause while the app is in the background instead of running continuously; date and time zone changes are still picked up immediately.
- Disabled rows in settings and editors now gray out their labels in step with their switches instead of a moment behind.
- The home-screen widget no longer briefly flips back to out-of-date content — such as a dose row reverting to its previous state — when you return to the launcher page or close the widget editor.

## [1.1.4] - 2026-06-09

### Added

- The antiandrogen card now lists an ad-hoc (manual) dose as its own row after the planned doses, marked "manual", instead of replacing a planned dose's details.

### Fixed

- The antiandrogen card no longer treats a dose pre-logged for later today as the most recent dose.
- When a group tracks the same antiandrogen at more than one dose, each dose now shows its own last dose, including doses logged on earlier days.
- Restoring a backup now reliably refreshes the home screen, blood tests, low-stock warnings, and medicine details, instead of occasionally showing stale data until the app was restarted.

## [1.1.3] - 2026-06-08

### Added

- The medication log editor now shows an archive icon when logging or editing a dose from an archived group, matching the indicator on the home, plan, and history lists.

### Changed

- Multi-unit dose summaries now fold the count into the dose (e.g. "1.5 tablets · 15 mg") instead of showing a separate count multiplier like "2x".
- General UI polish: refresh icons and unify paddings.

### Fixed

- Stock and dose numbers now use the selected app language's number format (such as a decimal comma) consistently across the app, reminders, and the widget.
- Reminder and widget text, including the toast shown after logging a dose, now appears in the chosen app language on older Android versions, instead of occasionally falling back to the system language.

## [1.1.2] - 2026-06-07

### Changed

- On Android 12+, the app and widget now follow the system's full Material You palette (its secondary and tertiary accents, not just the primary color).

## [1.1.1] - 2026-06-07

### Fixed

- Restoring a backup now reliably refreshes the Plan screen (and the medicines list) instead of occasionally showing stale data until the app was restarted.

## [1.1.0] - 2026-06-07

### Added

- Logging an injection or gel dose can record the actual administered amount as an offset from the plan, set with a snap ruler; it feeds stock and the estradiol projection and shows across Home, Plan, and History.
- A nudge to start stock tracking after creating a medicine, with a manager toggle and auto-opt-out after three dismissals.
- A post-log low-stock snackbar with a "View" action and auto-dismiss.
- Backdated archiving: set the date a plan ended instead of always archiving as of now.
- An AMOLED pure-black dark theme toggle.
- Renaming of custom medicines.
- An appearance setting to adjust Chinese text alignment.
- Support for Android 8.0 (Oreo) and later.
- Optional stock deduction when batch-adding backfilled doses, with a per-medicine before/after preview.
- The blood-test result editor now keeps an in-progress entry if the app is killed in the background.
- The home-screen widget's appearance can now be adjusted from the launcher's long-press reconfigure menu (Android 12+), not just in Settings.

### Changed

- The app and the home-screen widget now share one Material You palette.
- Operation and save failures now show as toasts instead of inline red text.
- Creating a medicine from the manager now opens its detail screen.
- Group slot removal moved into the slot editor sheet; cards show a tap-to-edit chevron.
- Single-use vials (ampules) hide the count editor; the amount is set via the dose adjustment.
- Sealed stock now shows as an inline "(+x)" instead of a separate chip.
- Dose summaries no longer repeat the group name.
- The post-log low-stock warning now fires only when a medicine drops to a worse stock tier, and several medicines collapse into one message.
- Stock counts now take on the low/out status color, and the dose editor's projected after-dose value blinks when the dose would change the status tier.
- The batch-add date range is now limited to today and earlier.
- Deleting selected History records now reports how many were removed.
- Opening a dose from the home-screen widget now scrolls the highlighted dose near the center of the screen instead of just into view.
- General UI polish: refreshed icons, the pre-Android-12 splash icon, widget previews, stock chip labels, and assorted spacing and wording.

### Fixed

- In-app language and theme changes now apply reliably in place, without a blank-screen flash, and the system bars stay correct.
- The Home screen now reflects system timezone changes while in foreground.
- Stock counts for multi-use vials and gels are no longer off by one container in some cases.
- Restoring a backup now safely rejects oversized or corrupt files instead of hanging or running out of memory.
- The estradiol projection chart fill no longer renders above the curve or disappears while panning.
- Onboarding now reflects already-granted permissions, marking the reminder and exact-alarm steps as done instead of prompting again.
- Stock and dose unit labels are now correctly pluralized and localized.
- Removed a spurious preset-dose disclaimer in the group slot editor.
- Event-driven toasts now appear in the app's current language instead of the one active at launch.
- Editing or renaming a medicine's preparation no longer clears its stock or turns off tracking.
- Batch-add no longer shows an inverted range for a not-yet-started plan, and the range stays correct across a date rollover.
- The medication-group editor now restores the group you were editing after the app is killed, instead of an archived original.
- Batch-add now keeps your selection when a save fails, instead of discarding it.
- The home-screen widget no longer renders its content too small on some devices and launchers.
- The widget content-scale and opacity sliders now save the exact percentage shown.
- The large home-screen widget no longer sometimes renders the medium widget layout in release builds.
- A dose that crosses into a freshly opened multi-use vial or gel container now carries the leftover amount across instead of discarding it, and a dose larger than one container draws from as many as needed.
- Stock runway and status no longer jump the moment a scheduled dose's time passes unlogged; the dose still counts for the rest of that day.
- Batch-add no longer loses its post-log low-stock warning after a rotation, or shows a duplicate toast alongside the snackbar.
- On Android 8, editor sheets no longer open the keyboard on entry or leave it stuck open; editing a medicine also steps through its fields with the keyboard's Next button.
- On Android 8–12, the smaller home-screen widget no longer briefly flashes a loading spinner when it refreshes.

## [1.0.3] - 2026-05-31

### Added

- 1/8 tablet fraction option when entering a tablet dose.

### Fixed

- Numeric inputs for medicine and stock now accept a comma as the decimal separator.
- The Home screen and widget now update immediately after settings or data changes, including while the app is in the background.
- The estradiol projection no longer treats a future-dated dose as the most recent dose.
- The dose highlight animation no longer replays when switching tabs.
- The Home screen now reflects system date and time changes after the app returns to the foreground.
- Doses from archived medication groups can now be logged from the widget and from the reminder "Log all" action.
- The archive indicator now also appears on the medium widget's active dose.
- The widget no longer shows blank rows after a background refresh or when medication-detail privacy is toggled.

## [1.0.2] - 2026-05-30

### Added

- Doses from archived medication groups can now appear on the Home screen and widget when "show archived group records" is enabled, marked with an archive indicator.
- 1/3 tablet fraction option when entering a tablet dose.

### Changed

- Reordered the display settings and clarified their summaries.

## [1.0.1] - 2026-05-30

### Fixed

- Restoring a backup no longer reports a valid file as incompatible when its widget content scale was set outside the previous narrower range.
- Home-screen widget content can no longer render illegibly small when an unexpectedly small cell baseline is captured.

### Changed

- Updated icons on the medicine details page.

## [1.0.0] - 2026-05-30

First public release on Google Play.

### Added

- Dose logging across injection, patch, gel, oral, and sublingual routes.
- Configurable daily and weekly reminder schedules with snooze and exact-alarm handling; reminders survive reboots and time changes.
- Medication grouping, with schedules applied to grouped doses.
- Optional medicine stock tracking with low-stock warnings and schedule-aware "days remaining" estimates.
- Estradiol pharmacokinetic projection from your dose history, using a three-compartment population model.
- Blood test catalog with automatic unit conversion (pg/mL ↔ pmol/L, ng/dL ↔ nmol/L).
- Encrypted, compressed backup format with restore validation.
- App lock with biometric unlock.
- Home-screen quick-log widget in two sizes, with progress, next-dose, and tap-to-log.
- English and Simplified Chinese localization.
- Material 3 interface with dynamic color.
- Fully on-device, encrypted local storage — no accounts, no telemetry, no network calls.

[Unreleased]: https://github.com/mkx173/Featherline/compare/v1.5.1...HEAD
[1.5.1]: https://github.com/mkx173/Featherline/compare/v1.5.0...v1.5.1
[1.5.0]: https://github.com/mkx173/Featherline/compare/v1.4.2...v1.5.0
[1.4.2]: https://github.com/mkx173/Featherline/compare/v1.4.1...v1.4.2
[1.4.1]: https://github.com/mkx173/Featherline/compare/v1.4.0...v1.4.1
[1.4.0]: https://github.com/mkx173/Featherline/compare/v1.4.0-pre...v1.4.0
[1.4.0-pre]: https://github.com/mkx173/Featherline/compare/v1.3.3...v1.4.0-pre
[1.3.3]: https://github.com/mkx173/Featherline/compare/v1.3.2...v1.3.3
[1.3.2]: https://github.com/mkx173/Featherline/compare/v1.3.1...v1.3.2
[1.3.1]: https://github.com/mkx173/Featherline/compare/v1.3.0...v1.3.1
[1.3.0]: https://github.com/mkx173/Featherline/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/mkx173/Featherline/compare/v1.1.4...v1.2.0
[1.1.4]: https://github.com/mkx173/Featherline/compare/v1.1.3...v1.1.4
[1.1.3]: https://github.com/mkx173/Featherline/compare/v1.1.2...v1.1.3
[1.1.2]: https://github.com/mkx173/Featherline/compare/v1.1.1...v1.1.2
[1.1.1]: https://github.com/mkx173/Featherline/compare/v1.1.0...v1.1.1
[1.1.0]: https://github.com/mkx173/Featherline/compare/v1.0.3...v1.1.0
[1.0.3]: https://github.com/mkx173/Featherline/compare/v1.0.2...v1.0.3
[1.0.2]: https://github.com/mkx173/Featherline/compare/v1.0.1...v1.0.2
[1.0.1]: https://github.com/mkx173/Featherline/compare/v1.0.0...v1.0.1
[1.0.0]: https://github.com/mkx173/Featherline/releases/tag/v1.0.0
