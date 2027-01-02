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

<!-- impeccable:design-map -->
Name: Featherline
Colors: primary: ink-blue #4C5E8B; secondary: slate #585F72; tertiary: rose #6B5780; neutral: canvas #FAF8FE; primary: ink-blue-soft #4C5E8B1F; neutral: plate #EDEDF6; neutral: plate-subtle #E1E2ED (+4 more in the sidecar)
Fonts: Google Sans Flex (hero, display, title, body, caption)
Spacing: segment-gap 2dp, row-gap 12dp, page-x 16dp, section-gap 24dp
Radius: extra-small 4dp, medium 12dp, large 16dp, extra-large 24dp, sheet 28dp, full 9999dp
North Star: "The Quiet Ledger"
Rules:
- The No Traffic Lights Rule. Status never uses red or green.
- The Two Voices Rule. Ink Blue means "done or chosen"; Rose means "soon".
- The Red Means Loss Rule. The theme's error color (Material's `error`, iOS's destructive red) is not an accent.
- The Five Sizes Rule. Only 46, 32, 22, 16 and 13sp exist.
- The Tabular Rule. Every time, date, count, dose and level uses tabular numerals, so columns of times line up and numbers do not jitter as they change.
- The CJK Rule. Chinese text gets zero letter-spacing at every size; the negative tracking is for Latin only.
- The Flat Page Rule. If it scrolls, it is flat.
- The Blocked Isn't Disabled Rule. A control blocked only because something else is running keeps its look and ignores taps; only a control that can't be used at all looks disabled.
- The No Flash Rule. A spinner stays at least 400 ms, a "…ing" status line at least 900 ms, then the result shows in its place.
- The Working Button Rule. A button whose own work is running looks disabled and keeps its label until the work ends: no spinner in a button or at a row's end. A spinner belongs to a sheet that waits, in its state circle at 48dp, or to a page that is loading; never beside a line, never under 24dp.
- The Labeled Icon Rule. A button with both an icon and a label is `HrtButton`, `HrtFilledTonalButton` or `HrtPill`, never a raw Material button or a hand-built `Surface` or `clickable` row; these hold the optical centering, less padding on the icon's side: 2dp in a button, which also puts the icon in a 24dp box, and 1dp in a pill, whose icon is half the size. A button with only an icon is outside it, and so is a text toggle (7D/30D, Day N), which has no pill.
- The Where A Message Goes Rule. A message has one place, and a page never has two for the same kind. What was typed wrong turns the field's text red until it is edited; a wrong key or password also shakes the field and gets no line. A line goes under the field only where red can't say what to do (a range, a missing name, the PIN attempts left). Everything a button or chip did, done or failed (a paste, a scan, a saved key, a passkey), is the snackbar, never a line under the buttons, which a full-screen key page shows above its bottom button, and takes with it as it closes, and which waits for a page that closes with it to have gone; changing page (a sub page, a flow's step, not a tab) dismisses a snackbar that has been in sight for 2 s, while a newer one, one with an action and one posted by that change stay on the new page; a new message takes the place of the one in sight, except one with an action, which only an error interrupts and which then goes on with the time it had left, and except an error, which one with an action waits for; an error goes ahead of any message not seen yet; a sheet never shows a snackbar, so one that stays open says it with a Toast; a state that lasts is its row's line. An error may add a line and push down what is below; nothing is held empty for one. A cancel says nothing.
- The Dialog Over A Sheet Rule. A sheet never turns into a second question: asking again (stop adding the passkey?) is a centered dialog over it, and the sheet stays as it was underneath until the answer closes it.
- The Quiet Icon Rule. A normal icon (a row's, a card's, a sheet's choices) is plain onSurfaceVariant, never primary. A highlighted icon, the circle behind it on a set-up card, an intro's points, a page's state icon or a figure's new key, is secondaryContainer with onSecondaryContainer; primaryContainer is never used on these. A call-to-action button stays the filled primary button.
- The Slow Folder Rule. Reading or writing a file the user picked may hang on a cloud provider: after 1 s it shows a sheet that says what it is doing, with Cancel.
Elevation:
- Floating pill: 0 4px 24px rgba(0,0,0,0.10), 0 1px 3px rgba(0,0,0,0.05)
- Popover: 0 10px 28px rgba(0,0,0,0.14)
- Top app bar button: 0 3px 18px 4px rgba(0,0,0,0.03) at rest, 0.06 once the bar takes over; none with blur off
- Sheet: no shadow and no blur; a scrim (light rgba(16,18,28,0.28), dark 0.55, AMOLED 0.68) sets it apart.
Don't:
- Don't use red, green or a warning icon for dose status.
- Don't add helper text, counters, chips or status lines under section heads; low stock is Rose eyebrow text on Home, not a chip.
- Don't put shadows or outlines on anything that scrolls with the page.
- Don't draw a target band or minimap on the E2 chart.
- Don't add a sixth font size or a third accent color.
- Don't let the layout differ between Android and iOS beyond native polarity, fonts and list grammar.
Do:
- Do use the seeded scheme from `DefaultSeedColor` when dynamic color is off and on iOS, and the system's dynamic scheme on Android when it is on.
- Do show done as Ink Blue `✓ HH:mm`, due soon as Rose, and overdue or missed as bold Ink.
- Do keep lists as segmented plates on Android (2dp gaps, 16dp outer and 4dp inner corners) and inset grouped plates with inset hairlines on iOS.
- Do draw a text field as a tonal plate one step above what it sits on, with its label above (`HrtTextField`): surfaceContainerLow on a page, surfaceContainer on a sheet or a page's card, surfaceContainerHighest on a dialog; no outline or underline in any state.
- Do step up, never down: a control inside a plate (a field, a tile, a stepper's buttons) is one step above that plate, never Lowest and never two steps. Lowest would vanish on AMOLED's black page and go darker than the page in dark; M3's own filled field also sits above its surface. If the plates' tone moves (the redesign puts cards on surfaceContainer), the fields move with them through `LocalContainerTone`; don't set a field's colour by hand.
- Do give a short value (a date, a time, an amount) as the row's value, as the redesign's sheets do: the row's title on the left, the value in Ink Blue on the right, no field. Keep `HrtTextField` for what is typed: names, notes, passwords, the recovery key, a PIN, search.
- (+4 more)
Map: app/src/main/java/com/mkx/hrttracker/ui/theme/AppColorScheme.kt
Full: .impeccable/design-full.md (read a section when you need its detail)
