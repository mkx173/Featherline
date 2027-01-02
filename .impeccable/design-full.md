---
name: Featherline
description: A calm, on-device HRT tracker; one uniform experience on Android (M3 Expressive) and iOS (iOS 26).
colors:
  ink-blue: "#4C5E8B"
  on-ink-blue: "#F9F8FF"
  ink-blue-soft: "#4C5E8B1F"
  slate: "#585F72"
  rose: "#6B5780"
  canvas: "#FAF8FE"
  plate: "#EDEDF6"
  plate-subtle: "#E1E2ED"
  ink: "#30323A"
  ink-secondary: "#5D5F68"
  ink-tertiary: "#5D5F68A6"
  hairline: "#B0B1BC"
  ink-blue-dark: "#B3C6F9"
  on-ink-blue-dark: "#2C3F6A"
  rose-dark: "#F1DFFF"
  canvas-dark: "#0D0E12"
  plate-dark: "#18191F"
  plate-subtle-dark: "#23262E"
  ink-dark: "#E4E5F0"
  ink-secondary-dark: "#A9AAB5"
  hairline-dark: "#454850"
  canvas-amoled: "#000000"
  plate-amoled: "#0E0F15"
  plate-subtle-amoled: "#181B23"
  ios-canvas: "#F2F2F7"
  ios-plate: "#FFFFFF"
  ios-canvas-dark: "#000000"
  ios-plate-dark: "#1C1C1E"
typography:
  hero:
    fontFamily: "Google Sans Flex, Google Sans, sans-serif"
    fontSize: "46sp"
    fontWeight: 650
    lineHeight: "52sp"
    letterSpacing: "-0.04em"
    fontFeature: "tnum"
    fontVariation: "ROND 70, opsz 46"
  display:
    fontFamily: "Google Sans Flex, Google Sans, sans-serif"
    fontSize: "32sp"
    fontWeight: 700
    lineHeight: "38sp"
    letterSpacing: "-0.03em"
    fontVariation: "ROND 25, opsz 32"
  title:
    fontFamily: "Google Sans Flex, Google Sans, sans-serif"
    fontSize: "22sp"
    fontWeight: 650
    lineHeight: "28sp"
    letterSpacing: "-0.02em"
  body:
    fontFamily: "Google Sans Flex, Google Sans, sans-serif"
    fontSize: "16sp"
    fontWeight: 500
    lineHeight: "22sp"
    letterSpacing: "-0.01em"
  caption:
    fontFamily: "Google Sans Flex, Google Sans, sans-serif"
    fontSize: "13sp"
    fontWeight: 600
    lineHeight: "18sp"
    fontFeature: "tnum"
rounded:
  extra-small: "4dp"
  medium: "12dp"
  large: "16dp"
  extra-large: "24dp"
  sheet: "28dp"
  full: "9999dp"
spacing:
  segment-gap: "2dp"
  row-gap: "12dp"
  page-x: "16dp"
  section-gap: "24dp"
components:
  button-primary:
    backgroundColor: "{colors.ink-blue}"
    textColor: "{colors.on-ink-blue}"
    typography: "{typography.body}"
    rounded: "{rounded.full}"
    padding: "12dp 14dp"
  button-tonal:
    backgroundColor: "{colors.plate-subtle}"
    textColor: "{colors.ink}"
    typography: "{typography.body}"
    rounded: "{rounded.full}"
    padding: "12dp 14dp"
  button-add:
    backgroundColor: "{colors.ink-blue-soft}"
    textColor: "{colors.ink-blue}"
    typography: "{typography.body}"
    rounded: "{rounded.full}"
    height: "48dp"
  hero-card:
    backgroundColor: "{colors.plate}"
    rounded: "{rounded.extra-large}"
    padding: "16dp"
  list-row:
    backgroundColor: "{colors.plate}"
    textColor: "{colors.ink}"
    typography: "{typography.body}"
    rounded: "{rounded.extra-small}"
    padding: "12dp 14dp"
  nav-pill:
    rounded: "{rounded.full}"
    height: "64dp"
  icon-button:
    backgroundColor: "{colors.canvas}"
    textColor: "{colors.ink-secondary}"
    rounded: "{rounded.full}"
    size: "48dp"
  text-field:
    backgroundColor: "{colors.plate}"
    textColor: "{colors.ink}"
    typography: "{typography.body}"
    rounded: "{rounded.large}"
    height: "56dp"
---

# Design System: Featherline

Source of truth: the All-in-One redesign, https://claude.ai/artifact/1abFSFQTEfYfAKMMPHm9vJ. It binds every screen; screens it does not draw (Journal, Settings, editors, Backup) are built from the tokens and components below. Colors are the app's own default scheme (MaterialKolor, seed `#6476A5`, SPEC_2025, `DefaultSeedColor` in `app/src/main/java/com/mkx/hrttracker/ui/theme/AppColorScheme.kt`), not the artifact's hand-tuned approximations.

## Overview

**Creative North Star: "The Quiet Ledger"**

A calm daily record: rows, times, ticks. Nothing on screen is louder than the next dose. The design was reached by subtraction, starting from shipped components and removing chips, counters, helper text and duplicate meta until each screen holds only what the user acts on. Home leads with one large estradiol number and its chart; everything below is lists of plain rows on tonal plates.

Density is moderate and even. Pages sit on a quiet canvas, content sits on slightly darker plates, and nothing floats except the navigation pill, the top bar's buttons, sheets and popovers. Hierarchy comes from five font sizes, weight and ink, never from extra colors, borders or shadows. Android and iOS get the same screens, order and copy; only native polarity, fonts and list grammar change per platform.

**Key Characteristics:**
- One accent (Ink Blue) for done, selected and the chart; one attention color (Rose) for due soon and low stock.
- No red or green status colors anywhere.
- Tonal plates on canvas; shadows only on things that float.
- Five font sizes, tabular numerals for every time, date and amount.
- Dynamic color on Android when the user has it on; this palette is the fallback and the iOS palette.

## Colors

A cool, low-chroma blue-gray world with one ink-blue accent and a soft rose for things that need attention soon.

### Primary
- **Ink Blue** (`ink-blue`, dark `ink-blue-dark`): logged ticks (✓ 08:05), the E2 chart line and its fill, selected day in the week strip, the active nav item, primary buttons, "+14 from 24h ago". On Ink Blue, text is `on-ink-blue`.
- **Ink Blue Soft** (`ink-blue-soft`, Ink Blue at 12%): the Add button, the "Today" jump pill, days fully done in the week strip, the active rail item on tablets.

### Secondary
- **Slate** (`slate`): the manual-dose pip on week-strip days; otherwise rarely used.

### Tertiary
- **Rose** (`rose`, dark `rose-dark`): "due soon" status text, the low-stock eyebrow and its dot, partial-progress rings in the week strip.

### Neutral
- **Canvas** (`canvas`, dark `canvas-dark`, AMOLED `canvas-amoled`): the page background (M3 `surface`).
- **Plate** (`plate`, dark `plate-dark`, AMOLED `plate-amoled`): every card and list row (M3 `surfaceContainer`).
- **Plate Subtle** (`plate-subtle`, dark/AMOLED variants): pressed rows, tonal buttons, stepper buttons, segmented-control tracks, stock bar tracks (M3 `surfaceContainerHighest`).
- **Ink** (`ink`, dark `ink-dark`; AMOLED pure white): titles, row titles, values. Also overdue and missed status, in bold.
- **Ink Secondary** (`ink-secondary`, dark `ink-secondary-dark`): eyebrows, sub-lines, chart toggles.
- **Ink Tertiary** (`ink-tertiary`, Ink Secondary at 65%): units, time-group heads, axis labels, future days, Tomorrow rows.
- **Hairline** (`hairline`, dark `hairline-dark`): iOS row separators, the nav pill and popover edges, chart gridlines at 65%.
- **iOS neutrals** (`ios-canvas`/`ios-plate` and dark variants): iOS keeps HIG polarity, a gray grouped canvas under white plates (black under `#1C1C1E` in dark). Accents are the same Ink Blue and Rose.

Medication group accents (plum, indigo, violet and the rest) come from `MedicationGroupColorPalette.kt` and color only route icons and group bars. They are the user's labels, never status.

### Named Rules
**The No Traffic Lights Rule.** Status never uses red or green. Done is Ink Blue, due soon is Rose, overdue and missed are bold neutral Ink. No icon is added to tell them apart; weight and hue do it.

**The Two Voices Rule.** Ink Blue means "done or chosen"; Rose means "soon". Nothing else on a screen gets an accent color.

**The Red Means Loss Rule.** The theme's error color (Material's `error`, iOS's destructive red) is not an accent. It marks only an error message and a button that deletes something (Discard, Remove); one that only overwrites or stops (Restore, Stop) stays the normal fill. It never marks dose status.

**The Quiet Icon Rule.** A normal icon, a row's, a card's or a sheet's choice's, is plain onSurfaceVariant (Ink Secondary), as every Settings row draws it; never primary. A highlighted icon, the circle behind it on a set-up card (Backup's "Set up encrypted backups", the Passkeys page's first Add), an intro's points, a page's state icon (Passkey added, Security key added) or New key active's new key, is secondaryContainer with onSecondaryContainer. primaryContainer is never used on these. A call-to-action button stays the filled primary button.

## Typography

**Display Font:** Google Sans Flex (with Google Sans fallback) on Android; SF Pro with SF Pro Rounded for the hero number on iOS.
**Body Font:** the same family; PingFang SC/TC/HK for Chinese on iOS.

**Character:** One rounded, friendly sans at five sizes. Google Sans Flex's roundness axis is turned up on the hero number and slightly on page titles, so the big figures feel soft rather than technical.

### Hierarchy
- **Hero** (650, 46sp, 52sp line): the current estradiol value on Home only, followed by its unit in Body at Ink Tertiary.
- **Display** (700, 32sp, 38sp line): the page title ("Friday, Nov 20"); it collapses into the top bar on scroll (left on Android, centered on iOS).
- **Title** (650, 22sp, 28sp line): section heads (Today, Regimen), sheet titles, empty-state titles.
- **Body** (500, 16sp, 22sp line): row titles, buttons, scheduled times, sheet fields.
- **Caption** (550–600, 13sp, 18sp line): eyebrows, status text, sub-lines, time-group heads, day-of-week labels, nav labels.

### Named Rules
**The Five Sizes Rule.** Only 46, 32, 22, 16 and 13sp exist. A new level of hierarchy is made with weight or ink, not a sixth size.

**The Tabular Rule.** Every time, date, count, dose and level uses tabular numerals, so columns of times line up and numbers do not jitter as they change.

**The CJK Rule.** Chinese text gets zero letter-spacing at every size; the negative tracking is for Latin only.

## Layout

Single column on phones. Content is inset 16dp from the screen edges; sections are 24dp apart; a section head sits 8dp above its plate. Rows are 12dp tall-padding by 14dp side-padding, with a 22dp leading icon and 11–12dp between icon and text. Time groups in Today are 12dp apart, each headed by its time in Caption.

The top bar is transparent at rest and gains a blurred canvas fade with the collapsed title once content scrolls under it. The phone scroll area leaves room for the floating nav pill at the bottom (about 116dp).

On tablets and foldables, Home becomes two panes: estradiol and chart on the left (about 55%), the schedule on the right (45%), 24dp apart (16dp on a foldable), with the navigation pill turned vertical on the leading edge.

## Elevation & Depth

Depth is tonal. Canvas, plate and plate-subtle are three steps of the same blue-gray, and nothing that scrolls with the page casts a shadow. Only surfaces that float over content get one, and they also get a blur.

### Shadow Vocabulary
- **Floating pill** (`0 4px 24px rgba(0,0,0,0.10), 0 1px 3px rgba(0,0,0,0.05)`; dark `0 8px 28px rgba(0,0,0,0.45)`; AMOLED 0.65): the navigation pill, with a 24px backdrop blur and a hairline edge.
- **Top bar button** (`0 3px 18px 4px rgba(0,0,0,0.03)`, 0.06 once the title has moved into the bar; none with blur off): lifts the buttons off the page that scrolls under them.
- **Popover** (`0 10px 28px rgba(0,0,0,0.14)`): the in-range popover above the hero card, with a hairline edge on canvas.
- **Sheet**: no shadow and no blur; a scrim (light `rgba(16,18,28,0.28)`, dark 0.55, AMOLED 0.68) sets it apart. Dialogs have no blur either; only the top app bar and the navigation pill blur what scrolls under them.

### Named Rules
**The Flat Page Rule.** If it scrolls, it is flat. Shadows belong only to the nav pill, the top bar's buttons and popovers.

## Shapes

Soft, rounded, never sharp. Cards use 24dp corners, list plates 16dp, sheets 28dp at the top, and every button, toggle and nav element is a full pill.

On Android, lists are M3 Expressive segmented lists: each row is its own plate, 2dp apart on canvas, with 16dp outer corners on the first and last row and 4dp inner corners, and no hairlines. On iOS, lists are inset grouped: one 16dp plate with hairline separators inset to the text (47dp).

Corners are squircles: a custom `CornerBasedShape` built from `PolygonShape` corners with smoothing about 0.6, supporting lerp and copy so M3 shape morphs keep working. Where squircles cannot be drawn, plain round corners at the same radii are correct.

Joined controls share the same grammar. Two or more top-bar actions side by side join with 2dp gaps, 4dp inner corners and fully round outer ends; a lone action stays a circle; More joins the group, last. The page's main action (Save) is its own circle, last of all, set 6dp apart. The Android 7D/30D toggle is a connected button group (2dp gap, 5dp inner corners), and the selected segment morphs to a full pill.

## Components

Soft and quiet throughout: tonal fills, round shapes, no outlines or shadows on anything in the page; state is carried by weight and ink.

### Buttons
- **Shape:** full pill.
- **Icon and label (The Labeled Icon Rule):** always `HrtButton` (Primary), `HrtFilledTonalButton` (Tonal) or `HrtPill` (small chips such as `AddChip`). Each leaves less padding on the icon's side so the pair reads as centered, in proportion to the icon (a Material Symbol carries about 2dp of empty space at 24dp): the two buttons put each icon in a 24dp box and take 2dp off that side, leading or trailing; a pill draws its icon at its size token (12 or 14dp) and gives the label 1dp end padding. A pill built from `HrtPill { … }` with its own icon adds that 1dp itself. A raw Material `Button`, `FilledTonalButton`, `TextButton` or a hand-built `Surface` or `clickable` row never carries an icon with a label. Icon-only buttons and text toggles are outside the rule.
- **Primary:** Ink Blue fill, `on-ink-blue` text, Body 600, 12dp × 14dp padding. One per view at most (Save, Add plan).
- **Tonal:** Plate Subtle fill, Ink text; the partner of Primary (Skip, Add record, Cancel).
- **Add:** full-width, at least 48dp tall, Ink Blue Soft fill, Ink Blue text with a leading plus; ends a list (Add medicine, Add plan).
- **Icon button** (the top bar's): 48dp circle in the nav pill's color, Canvas in light and Plate in dark, with an Ink Secondary icon; joined ones morph to a circle while pressed. Save is filled with the primary color. With blur off the buttons are bare icons. Android uses the vertical three-dot More, iOS the horizontal one.
- **Text toggles** (7D/30D on the chart, Day N, Low stock): no pill and no fill, so outside The Labeled Icon Rule; Caption 600 with a trailing chevron or swap icon; at least 44dp hit target.

### Cards / Containers
- **Hero card:** Plate, 24dp corners, 16dp padding. Holds the eyebrow ("Estradiol · Calibrated"), the 7D/30D toggle, the hero value with unit and in-range icon, the change line, and the chart.
- **List plate:** see Shapes for the per-platform list grammar.
- **Empty state:** the normal screen with the data removed, never a call-to-action card. When there is no plan at all, one plate row sits between the estradiol card and Today: "No schedule yet" in Body with "Set reminders & daily checklist in Plan" below it, and "Set up ›" in Ink Blue Caption at the end; it opens Plan. It never shows when a plan exists. With no records, the hero shows "—" pg/mL, "No logged dose yet" in place of the change line, and an empty chart frame. With nothing due today (no plan, or an off day), Today holds one plain row, "Nothing scheduled today" in Ink Secondary; on an off day the next dose follows right under it, headed "Tomorrow · …" or its date.
- **Shadow strategy:** none (see Elevation & Depth).

### Inputs / Fields
- **Sheet fields:** rows on Plate, label left in Body, value right in Body 600 Ink Blue (time, amount). Steppers use 36dp Plate Subtle circles around a tabular value.
- **Text fields** (`HrtTextField`, on M3's filled `TextField`): a plate always one step above what it sits on (`LocalContainerTone`, provided by sheets, dialogs and rows; the ladder is surface → surfaceContainerLow → surfaceContainer → surfaceContainerHigh → surfaceContainerHighest): surfaceContainerLow on a page, as a list row is; surfaceContainer on a sheet or on a page's card; surfaceContainerHigh on a sheet's row; surfaceContainerHighest on a dialog. 16dp corners, 56dp tall, no outline and no indicator line in any state. The label sits above the plate in Caption 600 and never moves: Ink Secondary, Ink Blue while focused, the error colour on an error. Focus tints the plate with 8% Ink Blue. Typed text is Body (16sp); a placeholder is Ink Secondary. What was typed wrong is the error line under the plate (see Messages). Read-only, blocked by other work, keeps the look; disabled fades the whole field to 38%. iOS: the same plate and label above, on a `TextField` with the plain style. Always a step up, never down: a control inside a plate (a field, a date or time tile, a stepper's buttons) is one step above that plate, not Lowest and not two steps. Lowest is pure black on AMOLED, where a field straight on the page would vanish, and in dark it goes below the page; M3's filled field sits above its surface too. No call site sets a field's colour by hand: when the plates' tone changes (the All-in-One redesign puts cards and rows on surfaceContainer on a page and in a sheet), the fields follow.
- **Value or field.** A short value (a date, a time, an amount with −/+) is the row's value, as in the redesign's sheets: the row's title on the left, the value in Ink Blue on the right, tapping opens its picker; no field. `HrtTextField` is for what is typed: names, notes, passwords, the recovery key, a PIN, search.
- **Error:** see Messages.
- **Disabled vs blocked.** A control looks disabled (M3 defaults, or 38% for a row) only when it can't be used at all: a missing setup step, a phone without the feature, an empty required field. A control blocked only because another action is running keeps its normal look and its taps do nothing; the running action shows its own progress. The rest of the app already works this way.
- **Progress.** Once shown, a spinner stays at least 400 ms (`UPDATING_MIN_HOLD_MILLIS`) and a "…ing" status line ("Syncing…", "Backing up…") with its spinner at least 900 ms (`STATUS_LINE_MIN_MILLIS`, one turn of the sync icon), both through `rememberShownAtLeast`, so quick work doesn't flash; taps on the control stay blocked while it shows. Where the end of the work closes the sheet the spinner is in (Restore, Import), the ViewModel holds the work's end instead: the sheet's own hold goes with the sheet. The sheet then slides away with the spinner still turning (`HrtSheetHost`), never dropped in one frame. An action that ends on a visible result says so in place of the progress, as Health Connect's "Syncing…" becomes "Synced". An action whose own screen answers it at once (a picker opening) shows no spinner.
- **A button at work.** A button whose own work is running (Confirm, Not now, Unlock, Restore, Import, Use passkey) looks disabled and keeps its label until the work ends (`isInProgress` on `HrtActionButton`); the look holds 400 ms so quick work doesn't make it flicker. No spinner in a button or at a row's end: tried at 18 to 24dp and with a one-second wait on 2026-12-03, and dropped. This is the one case where a control that could be used looks disabled; a control blocked by some other work still keeps its look (`blocked`). A spinner belongs to a sheet that waits (for a security key, a slow folder), where it takes the state icon's place in its circle at its own 48dp and the line under it stays plain text, or to a page that is loading. Material's loading indicator is drawn for 24dp to 240dp, so it is never smaller than 24dp.
- **Slow folders and files.** A read or write of a folder or file the user picked can hang where a cloud provider serves it, and can't be interrupted. Once it has run for 1 s (`SLOW_IO_SHEET_DELAY_MILLIS`, through `rememberShownAfter`) a sheet says what the app is doing ("Saving backup…", "Opening backup…", "Reading file…") with a spinner and Cancel; Back, a tap outside and a drag cancel too. Cancel frees the page at once and says nothing; the stuck call runs to its end out of sight and what it made is undone (`abandonableIo`). Work that ends sooner never shows the sheet. Local work, such as preparing a backup or writing the database, isn't cancellable: it holds the navigation lock instead. On iOS: the same sheet over a `Task` that is left to finish.

### Messages
Set by the backup flow redesign (Dec 2026) for the whole app. Screens adopt them as each is redesigned.

- **Error wording.** Validation says what to do ("Enter a valid weight"). A failure says what failed ("Unable to save record"), and adds a second sentence only when the cause or the fix is known. One phrase has no period; two sentences end with periods. Chinese follows AGENTS.md (no `。`).
- **Error look.** A 16dp filled error icon and Caption-size text, both in the error color, announced politely to screen readers (`HrtErrorText`). The icon is centred on the first line at every font size. Inside a text field it fills the supporting line, and what was typed turns the error color with the label. iOS: `exclamationmark.circle.fill` and footnote text, the same placement, in system red's accessible variants (#D70015 light, #FF6961 dark); plain system red is 3.6:1 on white, below 4.5:1.
- **Where a message goes** (agreed 2026-12-04), by what it is about:
  1. *What was typed is wrong*, and editing it fixes it: the field's text turns the error color until it is edited, and screen readers hear the error. A wrong recovery key or password also shakes the field once for each try (`shakeOnWrong`: 400 ms, 8dp at most, none with animations off) and gets no line (2026-12-22). An error obvious from the value itself (an hour of 29 in a typed time) needs neither, and what would take the value stays disabled (2026-12-08). A line under the field, with the error icon, is only for what the color can't say: a range, a missing name, the attempts left after a wrong PIN.
  2. *An action ended*, done or failed, and nothing typed is wrong (backup saved, restore failed, adding a passkey failed, a password manager save failed, no key on the clipboard, a scanned code that isn't a key, a scanner that won't open): the app snackbar, never a line under the buttons or chips (2026-12-22). An older backup's wrong password is the field's alone, and a damaged file is the snackbar's: the two are told apart (`BackupCrypto.decrypt`, 2026-12-23). On a full-screen page a new message replaces the one in sight instead of waiting behind it. The full-screen key pages (setup, Replace, Unlock, Recovery key) are windows over it, so they show it themselves, just above their bottom button; one shown there is the page's, and goes as the page starts to close rather than staying on the page below (2026-12-16). A sheet never shows the snackbar (2026-12-16): one that closes with the result leaves it to the page (an import that fails closes its review sheet, and the snackbar says so); one that stays open, for another attempt, says it with a Toast (Use passkey failed on One more step).
  3. *A state that lasts* (a folder out of reach, a key that can't be read, backups that stopped, a way this device can't use, set up first): its row's line, for as long as it holds; in the error colour, without the icon, where it is an error.

  An error may add a line and push down what is below it; nothing is held empty for one, and it needs no animation. What was just tapped, and the page's main button, never move: main buttons are anchored at the bottom and sheets grow upward. A cancel says nothing, anywhere. A stale "Last backed up …" is status, not an error: bold (600) in the line's usual colour.
- **Confirmations are bottom sheets** (`HrtConfirmSheet`; an editor or a picker is `HrtSheetScaffold`, a title with Cancel and the confirm under the content) with no header icon: a title that asks the question and names the action, at most one line on what happens, then two equal buttons: the dismiss (tonal) and the action (filled), never "OK". The dismiss is "Cancel" when it backs out of an action and "Go back" when it keeps unfinished work. While the action runs, its button looks disabled and the sheet can't be closed. A button that deletes something (Discard, Remove) is filled with the error container on Android (Material `errorContainer`, `onErrorContainer` text); on iOS it takes the destructive role, red text on a neutral fill (white on system red would be 3.6:1). Restore, Stop and other actions keep the normal fill. iOS: the same sheet with its buttons stacked, the action on top in the destructive role. Centered dialogs remain only for system date and time pickers, and for a second question asked over an open sheet; existing ones become sheets when their screen is redesigned.
- **A second question over a sheet is a dialog** (2026-12-16). A sheet that must ask before it goes (stop adding the passkey?) shows a centered dialog over itself, the question as its title, one line on what happens, the dismiss and the action as text buttons; it never turns itself into the question. Go back leaves the sheet as it was; the action closes the dialog and slides the sheet away.
- **Toast, snackbar or inline.** Where a message goes, above, decides between a field's line, a row's line and the snackbar. On a sheet that stays open, and with no app screen in front (a notification action, the widget, work after the app closed), Android uses a Toast. iOS has none: with no screen in front it updates the notification or shows the message when the app next opens; on a sheet, the way is still open, to settle with the iOS port.
- **Snackbar.** One app-level host, the same component on iOS (drawn in-app). A leading icon: a check for something done, the error icon for a failure, none for information. At most two lines; an optional text action at the end (Undo, View), and the close X. It stays five seconds, ten with an action, or as long as the system's accessibility timeout asks (longer with a button, and with TalkBack or VoiceOver on). With an action, a 3dp bar along the bottom edge shrinks as the time runs. A swipe either way dismisses it, as the X does. Its time stops under the app lock and in the background. One that arrives under a sheet, a dialog or a full-screen page waits out of sight until that closes, then gets all its time; when one opens over a snackbar already showing, one with an action waits, paused, and one without ends. It sits above the navigation pill on the top-level pages and at the bottom on sub pages, which have no pill; one still showing when Back brings the pill back follows the pill as it fades in, frame by frame with a predictive back's gesture, and back down if the gesture is cancelled; opening a sub page, it goes down to the bottom as the pill goes (2027-01-02, before that it never went down). Changing page (a sub page opened or left, another step of a key page's flow) dismisses one that has been in sight for two seconds (2026-12-22, two seconds since 2027-01-02): it fades with the page it is on, as a back gesture is drawn too, back in if the gesture is cancelled, and never shows on the page that comes. One in sight for less stays, unfaded, for the time it has left; one with an action always does. A new message takes the place of the one in sight, and the same one never waits twice. An error comes before one with an action (2027-01-02): it shows at once in its place, and that one's time stops meanwhile and goes on after it; one with an action posted while an error is in sight waits for it. Anything else waits for one with an action. An error also goes ahead of any not seen yet, which then follow it. Switching tabs dismisses nothing (2027-01-02). One posted as the page changes (an editor that saves and closes, a step that fails and returns to the one before) belongs to the new page and shows there. While a keyboard is open it sits just above it, and it moves up and down with one that opens or closes, with its time running (2027-01-02); a keyboard opened for a sheet or a dialog doesn't move it. It names where a file went, never the file: "Saved to Documents" (a name is long and says nothing); with no folder name to give, just what was done ("Backup saved").

### Navigation
- **Phone:** a floating glass pill, 20dp above the bottom edge, 344dp wide, four items at 56dp. Icon 21dp over a Caption label. The active item is Ink Blue on a subtle ink indicator (8% in light, 11–12% in dark).
- **Tablet / foldable:** the same pill turned vertical on the leading edge; 52dp circular items; the active one on Ink Blue Soft.
- **Sheets:** rise from the bottom, 28dp top corners, a 36 × 4dp handle, the sheet surface opaque, no blur.

### Dose row (signature)
A row of a route icon tinted with the medication group's accent (outlined when pending, filled when logged), the medicine name in Body, and status text at the end in Caption: `✓ 08:05` in Ink Blue when logged, `in 20m` in Rose when due soon, `due 1h ago` in bold Ink when overdue, nothing when later. Tapping a row for today or earlier opens the log sheet (time and actual amount; Skip or Save, or Delete record or Save once logged). Tomorrow's rows are lighter: 10dp vertical padding, name in Ink Secondary, time in Ink Tertiary, no tap.

### E2 chart (signature)
Ink Blue line at 2.2px with a fill fading from 20% to 0 for the past; the projection ahead at 38% opacity; a dashed "now" line at 35% with a Plate-filled dot ringed in Ink Blue. The y axis starts at 0; x labels sit at each day's noon and move with the pan. Pinch, ctrl + wheel or double-tap zooms, drag pans; while zoomed, a 32dp round reset button appears at the end of the change line. No target band and no minimap. The in-range indicator is a neutral icon beside the value whose popover names the fixed WPATH SOC-8 range.

### Week strip (signature)
On Plan, a horizontally snapping strip of 56dp days: day of week in Caption over a 36dp ring showing that day's progress (Rose arc for partial, Ink Blue Soft fill when done, solid Ink Blue when selected). Today's label is Ink Blue; future days are Ink Tertiary. A centered date title, a small Ink Blue caret, and a "Today" pill that appears only when another day is selected.

## Do's and Don'ts

### Do:
- **Do** use the seeded scheme from `DefaultSeedColor` when dynamic color is off and on iOS, and the system's dynamic scheme on Android when it is on.
- **Do** show done as Ink Blue `✓ HH:mm`, due soon as Rose, and overdue or missed as bold Ink.
- **Do** keep lists as segmented plates on Android (2dp gaps, 16dp outer and 4dp inner corners) and inset grouped plates with inset hairlines on iOS.
- **Do** use only the five type sizes, with tabular numerals for every number.
- **Do** use Material Symbols Rounded, filled, weight 400, 24 for icons, and the M3 Expressive LoadingIndicator for progress.
- **Do** show durations in one unit, rounded down ("2h ago", "in 20m"), and dates only when they are not today or tomorrow.
- **Do** start a redesign of an undrawn screen from its shipped component and remove items before inventing a new layout.

### Don't:
- **Don't** use red, green or a warning icon for dose status.
- **Don't** add helper text, counters, chips or status lines under section heads; low stock is Rose eyebrow text on Home, not a chip.
- **Don't** put shadows or outlines on anything that scrolls with the page.
- **Don't** draw a target band or minimap on the E2 chart.
- **Don't** add a sixth font size or a third accent color.
- **Don't** let the layout differ between Android and iOS beyond native polarity, fonts and list grammar.
