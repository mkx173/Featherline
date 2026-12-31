# Blood tests

How Featherline models lab analytes, converts between units without
drift, and validates unit choices at the layer boundary.
The whole subsystem lives in
[`model/bloodtest/`](https://github.com/mkx173/Featherline/tree/main/app/src/main/java/com/mkx/hrttracker/model/bloodtest)
(four files, ~280 LOC, plus the [report scan](#report-scan)'s rules in
`scan/`).

## Analyte catalog

[`BloodTestCatalog.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/model/bloodtest/BloodTestCatalog.kt)
exposes a single `object BloodTestCatalog` keyed by two enums and one
data class:

- `BloodAnalyteKey` — the six builtin analytes: `E2`, `T`, `PROG`,
  `PRL`, `FSH`, `LH`. Each has a stable `storageValue` used in Room
  rows, DataStore keys, and backup JSON.
- `BloodUnitKey` — the eight builtin units: `PG_ML`, `NG_ML`,
  `NG_DL`, `PMOL_L`, `NMOL_L`, `MIU_L`, `MIU_ML`, `IU_L`. Same
  stable-storage pattern.
- `BloodAnalyteDefinition` — the per-analyte record: `canonicalUnit`
  plus a `factorsToCanonical: Map<BloodUnitKey, Double>`.

The builtin catalog pins one canonical unit per analyte:

| Analyte | Canonical unit | Other allowed units |
| --- | --- | --- |
| `E2` | `PG_ML` | `PMOL_L`, `NG_DL` |
| `T` | `NG_DL` | `NMOL_L`, `NG_ML` |
| `PROG` | `NG_ML` | `NMOL_L` |
| `PRL` | `NG_ML` | `MIU_L` |
| `FSH` | `MIU_ML` | `IU_L` |
| `LH` | `MIU_ML` | `IU_L` |

The factor-table mappings live only in the catalog. Adding a new
**unit** for an existing analyte means extending the `BloodUnitKey`
enum, adding one row to the analyte's `factorsToCanonical` map, and
adding a display-label case in `formatCalibrationUnitLabel` so the
unit picker can render it. Adding a new **analyte** is larger: beyond
the catalog `definitions` map and the `BloodAnalyteKey` enum,
`CalibrationEditorViewModel` declares the mode-ordered analyte list
(`calibrationAnalytesFor(hrtMode)`, leading with `E2` in feminizing mode
and `T` in masculinizing mode), `CalibrationScreen` maps each analyte to
its display-name string resource, `HormoneTargets` defines the
mode-aware `HormoneCanonicalTarget` reference ranges (`E2` and `T`), and
default-unit persistence/resolution runs through `SettingsRepository`,
`SettingsState.calibrationDefaultUnitFor`, and
`SettingsState.homeDisplayUnitFor`. The report scan lists the
analytes and the unit parts its model may answer with in
`MlKitBloodReportScanner`, so a new one is added there too. Each touch is
mechanical; include the calibration UI surfaces as a second seat.

## Factor-table pattern

Every definition stores its conversions as `factorsToCanonical` in one
consistent direction: `canonical = factor * input`. The init block on
`BloodAnalyteDefinition` enforces that the canonical unit appears in
its own table with a factor of exactly `1.0` — the invariant
`factorsToCanonical[canonicalUnit] == 1.0` is checked at construction
time, so a malformed definition fails fast at app start.

`toCanonical(analyte, value, unit)` and
`fromCanonical(analyte, canonicalValue, unit)` are one-liners that
look up the factor and multiply or divide; division reuses the same
factor instead of storing a second table, so the two directions cannot
drift. `isUnitAllowed` and `canonicalUnitFor` answer the two questions
the rest of the codebase asks about a unit choice.

The shape pays off in two places. First, the conversion logic itself
stays in one place — there are no scattered `if (unit == X)` arms in
repositories or UI code (calibration's per-analyte defaults and
display strings are a UI seat, not a conversion seat). Second,
**canonical-value persistence** (the `canonicalValue` column on
[`BloodTestResultEntity`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/BloodTestEntities.kt#L74))
lets the trend chart sort and compare across rows that were entered in
different units without re-converting on every read.

## Custom analytes

Users can define their own analytes outside the catalog —
[`CustomBloodAnalyteEntity`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/BloodTestEntities.kt#L36)
holds an abbreviation, a display name, and a free-text `unitLabel`.
See the entity blurb in
[`data-model.md`](data-model.md#custombloodanalyteentity) for the
schema and FK shape.

Custom analytes have no factor table, so there is nothing to convert
against. The write path in
[`BloodTestRepository.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/repository/BloodTestRepository.kt)
splits on the result-input sealed type: the
`BloodTestResultInput.Builtin` branch calls `BloodTestCatalog.toCanonical(...)`,
and the `BloodTestResultInput.Custom` branch sets
`canonicalValue = value` directly and copies the custom analyte's
`unitLabel` into `unitSnapshot`. The catalog cannot answer for custom
analytes, so the split lives one layer up at the repository.

The trade-off: trend math on custom analytes is
unit-agnostic and only meaningful row-to-row within the same custom
analyte, since two rows for the same custom analyte are assumed to
share their `unitLabel`.

## Report scan

The `play` build can fill the editor from a photo of a lab report. The
on-device model reads builtin analytes only, and
[`BloodReportScan`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/model/bloodtest/scan/BloodReportScan.kt)
decides what the form takes:

- A unit is compared by its letters alone and must be one the analyte
  allows. Five other spellings of the same amount are taken too: `ng/L`
  as pg/mL, `µg/L` as ng/mL, `µIU/mL` and `mU/L` as mIU/L, and `U/L` as
  IU/L.
- A bound such as `<0.2`, a value of zero or below, or a unit the analyte
  does not allow is not filled.
- An analyte read more than once, on one page or across pages, is kept
  once when the readings agree within 2% after conversion, and dropped
  when they differ.
- Pages whose collection times lie more than an hour apart are taken as
  different reports, and nothing is filled.
- A page whose text runs past 3,000 characters is refused, not cut
  (`MAX_OCR_CHARS`).

The user checks the filled rows before saving. In the editor, scanned or
typed, a row left blank is not saved (clearing an existing result deletes
it), and Save needs at least one result. After a scan that filled a
result, it also needs the collection date and time, where the report
printed none.

## Target ranges and rounding

`HormoneTargets` holds the E2 and T targets in canonical units, by HRT
mode. A badge (below, in range, above) is decided from the printed
numbers (`printedRangeStatus` in `BloodValueFormatters.kt`): the target's
ends are rounded to the display unit's decimals, and the value is compared
as it is printed. An estimate on Home, the chart tooltip and the widgets
prints at those same decimals, so 299.6 ng/dL prints as 300 and is in
range of 300–1000. A lab value is judged as typed, in the unit it was
entered in, so a typed 299.9 ng/dL is below; the list and the editor agree
whatever unit the list shows it in. Both ends of a target are in range: one with
only an upper end reads "≤ 50", so 50 itself is in range. The decimals
(`mainConcentrationBaseDecimals`) are none for pg/mL, pmol/L and
testosterone's ng/dL, two for ng/mL, and one otherwise.

Rounding is half up on the decimal as it reads, not on the binary value:
401.5 ng/dL is 4.015 ng/mL, stored as 4.01499…, and prints 4.02. A lab
value converted to another unit rounds the same way at its own precision
(`roundCalibrationConvertedValue`: one decimal from 100, two from 1,
three below); a value in the unit it was entered in is shown as typed.

## External import reconciliation

External tracker JSON imports write only builtin lab results: E2 and T,
and from Kira also prolactin, LH and FSH. Kira keeps one blood draw in one
row, so each of those tests becomes its own result, with the row ID plus
`#prolactin`, `#lh` or `#fsh` (a `#` in Kira's own ID is doubled, so the
two never meet). A Kira row names its hormone; a row whose
name and unit disagree, or that says `unknown`, is skipped. An
Oyama lab row's hormone is taken from its unit (pg/mL or pmol/L is E2;
ng/dL, ng/mL or nmol/L is T), and rows are read from both of its modes:
its lab form saves either hormone under whichever mode is active. They
do not match user-created panels by timestamp or analyte value. Instead,
the importer stores explicit provenance on both levels:

- `BloodTestPanelEntity.importSourceApp` plus `importPanelKey`, where
  `importPanelKey` is the source row time rounded to epoch
  milliseconds (or the next free one, below).
- `BloodTestResultEntity.importSourceApp` plus `importExternalId`, where
  `importExternalId` is the source lab row ID.

Preview and commit use the same rules. A source lab row targets the
imported panel with matching `(sourceApp, importPanelKey)`, creating it
if none exists. The result itself is keyed by `(sourceApp,
importExternalId)`, so reimport updates the existing imported result
even if it moves to a different imported panel key. A panel's
collection time and time zone come from its rows, and a change of them
alone counts the panel's rows as updated. A row the file gives no time
zone (all but Kira's) keeps the stored zone while its time is unchanged,
and otherwise takes the device's.

Kira keeps a record's ID when an edit turns one test into another (LH
into FSH), so a result imported before is deleted when its record is in
the file and no longer holds that test. This happens before any row is
placed, and the review counts it as removed. A record that is not in the
file at all keeps its results.

The schema allows only one builtin/custom analyte result per panel. A
result with another external ID is another record, so where the panel at a
row's time already holds one for its analyte (another row of the file, or
one since deleted in the source), the row goes to a panel of its own with
the same collection time, whose `importPanelKey` is the next free
millisecond. The rows already stored at their time stay in their panels,
so importing the file again changes nothing.

Importing a file again overwrites an imported result that was edited in
the app. A result the user added to an imported panel stays, listed after
the file's, and so do the panel's notes; both go along when the source
moves the whole draw to another time. The exception is an added result of
an analyte the file has for that panel: the file's replaces it, and the
review counts it as removed. Existing user-created panels with the same
collection time are ignored because they have null import provenance.
Empty imported panels left behind after a moved result are deleted by
the importer cleanup helper.

Kira reads a Featherline backup and keeps each record's uuid as its ID
(a panel's uuid for its first hormone, `<uuid>-t` or `<uuid>-e2` for a
second). Its own file then brings those records back as new ones, so the
review says how many new rows have the ID of a record already in the
app.

## E2 and T results and estimate calibration

Built-in results of the mode's hormone feed the route-scale lab
adjustment described in
[pk-differences.md](pk-differences.md#route-scale-estimate-calibration):
E2 results (canonical pg/mL) when `SettingsState.hrtMode` is
`FEMINIZING`, T results (canonical ng/dL) when it is `MASCULINIZING`.
The intro, status section and review prompts are the same in both
modes. No other analyte, and no custom analyte, is read by the fit.

- **Collection time matters.** The fit compares each value with the
  modeled drug-attributable level at `collectedAtEpochMillis`, so the
  collection time should be when the blood was drawn, not when the
  result was entered.
- **Results the fit sets aside.** A result whose modeled drug signal at
  collection time is below the floor (5 pg/mL for E2, 100 ng/dL for T)
  is marked "Not used", as a result drawn long after the last dose
  usually is. A value of zero
  or below cannot be log-transformed; it is set aside and listed for
  review. A result collected after now is left out until its time
  comes ("Not used yet"): the doses due before it aren't logged yet, so
  it would read as high and scale every estimate up. Each set-aside
  result shows its reason on its row.
- **Review.** A result the robust fit down-weights strongly (Student-t
  weight below 0.25) is listed under results to check. The user can keep
  it, which hides the tip and leaves it in the fit at its robust weight,
  exclude it, or undo either choice. The choice is stored per result in
  `e2_calibration_metadata` (`REVIEWED`, `EXCLUDED`); undoing a choice
  deletes the row (`AUTO`).
- **Edits.** Changing a result's analyte drops its metadata row.
  Changing its value or collection time drops a `REVIEWED` choice, so
  the edited value is checked again. `EXCLUDED` survives value edits.
- **Backups.** Review choices are carried in the backup snapshot on the
  result they belong to; see [backup-format.md](backup-format.md).

## `AllowedAnalyteUnit` validated type

[`AllowedAnalyteUnit`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/model/bloodtest/AllowedAnalyteUnit.kt)
is a `data class` with a private constructor and a smart constructor
`AllowedAnalyteUnit.of(analyte, unit)` that requires
`BloodTestCatalog.isUnitAllowed(analyte, unit)`. Once you hold an
`AllowedAnalyteUnit`, the type system says the pair has already been
validated against the catalog.

It crosses layer boundaries at exactly the points where an
out-of-catalog pair would be a bug:

- [`SettingsRepository.setCalibrationDefaultUnit`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/repository/SettingsRepository.kt)
  `setHomeE2DisplayUnit` and `setHomeTDisplayUnit` take `AllowedAnalyteUnit` rather than a
  raw `(BloodAnalyteKey, BloodUnitKey)` tuple — UI cannot push a
  nonsense pair into DataStore.
- `SettingsRepository.restoreSettings` accepts `Set<AllowedAnalyteUnit>`
  and a single `AllowedAnalyteUnit` for the E2 display unit, plus an
  optional one for the testosterone display unit. Backup restore reuses
  this entry point.
- [`BackupRestoreService.toValidatedSettings`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupRestoreService.kt)
  decodes raw storage strings from a backup snapshot and constructs
  `AllowedAnalyteUnit.of(...)` per entry; an unsupported pair throws
  during validation, before any Room write happens. The testosterone
  display unit is the exception: one the catalog doesn't know or allow
  restores as ng/dL.

Two pieces of unit handling are deliberately left in
`SettingsRepository`, not lifted into the validated type:

- **Read-path defense.** `preferencesToStoredSettingsState` decodes
  each persisted unit through `BloodUnitKey.fromStorageValue` and then
  re-checks `BloodTestCatalog.isUnitAllowed(...)`, dropping the entry
  (or falling back to `canonicalUnitFor(BloodAnalyteKey.E2)` for the
  home E2 display unit) if the persisted code no longer parses or is
  no longer allowed. This is the safety net for storage written by an
  older app version whose catalog disagrees with the current catalog.
- **Default-marker encoding.** `setCalibrationDefaultUnit`,
  `setHomeE2DisplayUnit` and `setHomeTDisplayUnit` compare the chosen unit against
  `BloodTestCatalog.canonicalUnitFor(analyte)` and *remove* the
  DataStore key instead of writing it when the two match. Absence of a
  key encodes "use the canonical default," which keeps DataStore
  smaller and lets a catalog change to the canonical unit take effect
  without a migration.
