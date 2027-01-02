# Data model

This page covers the on-device Room database: how it's set up, what
each entity stores, the cross-cutting patterns (UUIDs, soft-delete,
column conventions), the DAOs, and the migration discipline. The
schema is encrypted at rest with SQLCipher; nothing in this page
describes data that ever leaves the device. For the export/import
format used for manual backups, and the plain JSON export, see
[backup-format.md](backup-format.md).

## Database setup

- [`HrtTrackerDatabase`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/HrtTrackerDatabase.kt)
  is the Room database at schema version 20. It declares 16 entities
  and exposes 8 DAOs. `exportSchema` is on; compiler-produced schema
  JSON for each schema version from v9 on (v9 shipped in 1.3.x, v10 ships in 1.4.0, v11 adds read-only Health Connect weight sync, v12 adds a plan's own day ending, v13 adds a patch's planned wear time, v14 puts a medication's name in its identity key, v15 adds a patch's own removal time, v16 adds an injection's subcutaneous flag, v17 turns names into Unicode NFC, v18 records whose end an imported patch has, v19 keeps a plan's earlier revisions, v20 gives each its own day ending) is committed under `app/schemas` and
  is also packaged as an instrumentation-test asset for Room migration
  validation.
- [`DatabaseHolder`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/DatabaseHolder.kt)
  builds the database via `Room.databaseBuilder`, installs a
  `SupportOpenHelperFactory` from SQLCipher's `net.zetetic` artifact,
  and registers `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`,
  `MIGRATION_4_5`, `MIGRATION_5_6`, `MIGRATION_6_7`, `MIGRATION_7_8`,
  `MIGRATION_8_9`, `MIGRATION_9_10`, `MIGRATION_10_11`,
  `MIGRATION_11_12`, `MIGRATION_12_13`, `MIGRATION_13_14`,
  `MIGRATION_14_15`, `MIGRATION_15_16`, `MIGRATION_16_17`,
  `MIGRATION_17_18`, `MIGRATION_18_19`, and `MIGRATION_19_20`.
  No `fallbackToDestructiveMigration`
  is wired — a missing migration crashes loudly in every build, debug
  and release, so silent data loss can't slip through.
- [`DatabasePassphraseProvider`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/DatabasePassphraseProvider.kt)
  produces the SQLCipher passphrase. A 32-byte random passphrase is
  generated on first launch, AES/GCM-encrypted with a key stored in
  the Android Keystore (`MASTER_KEY_ALIAS = "hrt_tracker_database_master_key"`),
  and the resulting ciphertext + IV is persisted to a regular
  `SharedPreferences` file (`hrt_tracker_secure_storage`). The
  passphrase itself never leaves the device. It is made only while no
  database file exists: a lost passphrase or key, or a key that doesn't
  unwrap it, throws `DatabaseKeyUnavailableException` instead of making
  a new one, and the app toasts that the data must be cleared and closes
  (`StartupPreloader.closeOnLostDatabaseKey`).

## Entities

Thirteen `@Entity` classes across seven files. Each blurb names the table,
what one row represents, key non-PK columns, FK relationships, and any
notable invariant.

### `MedicineEntity`

Defined in [`MedicineEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/MedicineEntities.kt).
Annotated `@Entity(tableName = "medicines")` — one row per known
medicine in the catalog (built-in plus user-defined custom) or hidden
external-import medicine, keyed on a UUID. This is the canonical
identity for "what substance, in what package". Most group slots and
log rows reference a row here by
`medicineUuid`; the app's normal write paths create **PATCH_OFF rows
with `medicineUuid = null`** and rely on
`applicationType = PATCH_OFF` for identity. Restore also accepts
compatible backups whose PATCH_OFF rows point at the singleton
medicine UUID. Stores the selection (`selectionKind` plus exactly one
of `medicationKey` for catalog rows or `customMedicationName` /
`customMedicationNameNormalized` for custom rows), the `category`
(estradiol, antiandrogen, etc.), the `preparationType` enum, the
preparation's numeric fields as a flat union of nullable columns
(`strengthMgPerTablet`, `strengthMgPerVial`, `concentrationMgPerMl`,
`vialVolumeMl`, `concentrationPercent`, `sachetWeightGrams`,
`containerWeightGrams`, `patchTotalMg`, `patchReleaseRateMcgPerDay`
— only the subset matching the preparation is populated; import-only
injection/gel preparations reuse `strengthMgPerVial` for their
administered/applied mg payload), an optional
user-set `displayName`, the `displayDoseUnit` the user picked for raw-mass entry
on custom medicines (mg / μg / g; catalog rows stay `MG`), the
`importedFromExternalTracker` flag for imported support medicines, and
the canonical `identityKey` fingerprint used by the repository to
dedupe on find-or-create. Soft-deleted via `archivedAtEpochMillis`.
Indexed
unique on `identityKey`, plus secondary indices on
`archivedAtEpochMillis` and `category`. The `identityKey` index is
the dedup contract: two medicines that hash to the same canonical
string can't both exist, so editing a medicine's preparation
fields or its display name recomputes the key and may collide with an
existing row.

Stock tracking is per-medicine state stored on this same row (added by
`MIGRATION_2_3`): `trackingEnabled` (opt-in flag, default `0`),
`stockUnitsRemaining` (the on-hand count — whole units for pool
preparations, or the count of *sealed* containers for multi-use vials /
gel containers), `stockUnitsLastTotal` (the gauge denominator set at the
last recount), `openContainerAmount` (current mL/g in the open container,
null for pool preparations), `warnAtDaysRemaining` (the per-medicine
low-stock threshold in days, default `14` — this is not a global
setting), and `stockGeneration` (a session token bumped on
enable/disable/recount/clear, but not on plain logging or top-ups). For
container preparations exactly one container stays open while sealed
stock remains — `openContainerAmount ≤ 0` with `stockUnitsRemaining ≥ 1`
is never persisted; `normalizeOpenContainer` heals it on every stock
write and model-read boundary by cracking one sealed container. All
are nullable or carry column defaults so pre-feature rows migrate
cleanly. The domain projection of these fields is `MedicineStock` in
`model/medication/MedicineStockModels.kt`; the runway/state math derived
from them lives in the stock repositories (see
[architecture.md](architecture.md#within-data)).

The PATCH_OFF sentinel — a singleton row with
`identityKey = "P|PATCH_OFF"`, `selectionKind = CATALOG`,
`preparationType = PATCH_OFF`, `category = ESTRADIOL` — is
auto-created the first time any patch medicine is inserted. Current
app-created PATCH_OFF slot/log rows do not FK to it; the row serves
the catalog manager, find-or-create lifecycle, and restore
compatibility. The repository enforces one-row-per-database semantics
by looking up that fixed key before inserting.

External tracker imports create or reuse hidden support medicines with
`importedFromExternalTracker = true`. They are not archived by default;
instead, the repository hides them from user-facing medicine lists and
tracked-stock queries by filtering on the flag. Restore also rejects
imported medicines that carry stock blocks or participate in medication
groups. Import-only medicines use identity keys in the external
namespace (`E|<source>|<applicationType>|<compound>|<doseKey>`) so
they cannot collide with user-created `C|`, `X|`, or `P|` identities.
Only imported medicines may use `IMPORTED_INJECTION` or `IMPORTED_GEL`
preparations. An imported medicine is estradiol or testosterone: an
injection carries an ester of its own hormone, a gel `ESTRADIOL` or
`TESTOSTERONE_GEL`, a patch `ESTRADIOL_PATCH` or `TESTOSTERONE_PATCH`, and
a capsule is oral testosterone undecanoate only.

### `UserProfileEntity`

Defined in [`UserProfileEntity.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/UserProfileEntity.kt).
Annotated `@Entity(tableName = "user_profile")` — a singleton row
keyed on `id = "default"`. Stores
the body-weight inputs that feed PK simulation
(`weightKg`, `weightOriginalValue`, `weightOriginalUnit` — the
original value plus its display unit are kept so the UI can
round-trip the user's chosen unit without re-converting). Updated
timestamp via `updatedAtEpochMillis`. `weightMeasuredAtEpochMillis` is
the weight's date: the time a typed weight was saved, or the time of the
adopted Health Connect reading (see `WeightSyncCoordinator`). It is null
only with no weight, or for a weight saved before dates were kept or
restored from a backup without one, until the next typed or synced weight.
A typed weight stores it equal to `updatedAtEpochMillis`; an adopted
reading's is always earlier than its sync's `updatedAtEpochMillis` (the
read ends at the sync's time, exclusive), and the unit switch moves
`updatedAtEpochMillis` alone, only on a reading. That equality is how
`UserProfile.isHealthConnectReading` tells them apart for the Settings
row's "· Health Connect": any new write that bumps `updatedAtEpochMillis`
on a typed weight without moving its date would credit Health Connect.
It backs the weight sheet's "recorded <date>" text and lets a sync skip the
write when the reading hasn't changed. With sync on, HC's latest
reading dated before now (the read ends at now, exclusive: on Android
14+ connect-client rebuilds each record through the platform's, which
refuses a time after now, so a wider read would turn one future-dated
record into a failed sync; such a reading is read once its time comes)
becomes the weight and its date if valid, rounded to 0.1 in the stored
unit. With no reading before now, or an invalid latest one (under
0.1 kg), the weight and its date stay; only the latest is read. A stored
weight dated after now is treated like any other: a past reading
replaces it, or it stays with its date. Why a sync kept the weight is
`WeightSyncCoordinator.readingProblem`, in memory, not a column:
`NONE_FOUND` with no reading, `INVALID` with an invalid latest one, and
null after a valid reading. Turning sync off keeps the weight and its
date and clears `readingProblem`; turning it on clears it again before the
flag is set, and the sheet reads "Syncing…" until the new sync
(`HealthConnectCapabilityState.syncPending`). With sync on, the unit
switch works only while the weight shown is the last sync's valid
reading (a weight, access, no sync pending or failed, no
`readingProblem`). It stores the weight rounded to 0.1 in the new unit,
with `weightKg` derived from that, as for an adopted reading, so the
backup validator's kg/unit check still holds, and the date kept; nothing
is written if that rounds to 0. It then forces a sync, which rewrites the
row from HC's own value, so the final value never depends on the rounded
one. If that sync fails, the converted value stays until the next one.
Clearing the weight keeps
`weightOriginalUnit`, so a later adopted reading shows in the user's
unit.

### `MedicationGroupEntity`

Defined in [`MedicationGroupEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/MedicationGroupEntities.kt).
Annotated `@Entity(tableName = "medication_groups")` — one row per
medication group, where a group is a set of medications that share
a reminder schedule. Stores `name`,
`colorKey`, `notificationsEnabled`, schedule type / interval / weekly
anchor, `includePastScheduledSlots`, and `dayEndsAtFourAm` (the plan's
own day ending: false ends its day at midnight, true at 04:00 for night
owl; on a plan with records a change of it applies from then on, as any other
change does). Soft-deleted via
`archivedAtEpochMillis` and `archivedAtLocalIso` (both null while
active); the archived-at timestamp also acts as the plan's
slot-generation end cutoff, and is user-selectable — it may be
backdated to an earlier day's end of day instead of the archive
moment. `replacedByGroupUuid` and `recreatedFromGroupUuid` linked a plan
to the one an older build's archive-and-recreate replaced it with. Nothing
reads them now, and no new plan sets them: a save, a backup and the Home
snapshot only carry them.

### `MedicationGroupItemEntity`

Defined in [`MedicationGroupEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/MedicationGroupEntities.kt).
Annotated `@Entity(tableName = "medication_group_items")` — one row
per medication slot in a group. Two foreign keys: to
`medication_groups.uuid` with `ON DELETE CASCADE` (a deleted group
takes its slots with it), and to `medicines.uuid` with
`ON DELETE RESTRICT` (any medicine referenced by a group item, active
or archived, cannot be hard-deleted; repository checks separately
block archiving while active groups still reference it). Indexed on
both `groupUuid` and `medicineUuid`. The slot stores a nullable
`medicineUuid` pointing at the `medicines` row, the
`applicationType` route (oral, sublingual, injection, gel, patch
on/off), `count`, `gelApplicationArea`, and the `DoseInstruction` —
persisted as a
`doseInstructionKind` discriminator plus exactly one of
`tabletFractionNumerator` + `tabletFractionDenominator`, `doseVolumeMl`,
or `doseWeightGrams` (the `WHOLE_UNIT` and `NOOP` kinds carry no
numeric payload). Identity and per-medicine preparation strength used
to be denormalized onto each slot; those now resolve through the
`medicineUuid` FK, while the per-administration dose instruction
remains persisted on the slot. `medicineUuid` is nullable because
normal app-created **PATCH_OFF persisted slots store `null` here**
and rely on `applicationType = PATCH_OFF` for identity; restore also
accepts a UUID pointing at the PATCH_OFF sentinel for compatible
backups. All other persisted slots populate it.

### `MedicationGroupScheduleTimeEntity`

Defined in [`MedicationGroupEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/MedicationGroupEntities.kt).
Annotated `@Entity(tableName = "medication_group_schedule_times")` —
one row per time-of-day a group's schedule fires (`hourOfDay`,
`minuteOfHour`). FK to
`medication_groups.uuid` with `ON DELETE CASCADE` and an index on
`groupUuid`. `effectiveFromLocalIso` is the first moment the slot can
fall on: the plan's start, or later for a plan that hid its past. A
change to a plan with records doesn't use it: that is a revision.

### `MedicationGroupWeeklyDayEntity`

Defined in [`MedicationGroupEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/MedicationGroupEntities.kt).
Annotated `@Entity(tableName = "medication_group_weekly_days")` with
a composite primary key `(groupUuid, dayOfWeek)`; one row per
(group, weekday) selected when
the schedule type is weekly. FK to `medication_groups.uuid` with
`ON DELETE CASCADE`. Joined to `MedicationGroupScheduleTimeEntity` at
query time via `groupUuid` to expand the weekly cross-product into
concrete occurrences.

### `MedicationGroupRevisionEntity`

Defined in [`MedicationGroupEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/MedicationGroupEntities.kt).
Annotated `@Entity(tableName = "medication_group_revisions")` — what a plan
asked for until `untilLocalIso`, when a change took over, in the order of
`position`, with the day ending it had (`dayEndsAtFourAm`, v20). The plan's own rows always hold the latest. Its items and slots
are in `medication_group_revision_items` and
`medication_group_revision_schedule_times`, each the plan's row as it was
with the `revisionUuid` before it: a slot and an item keep their UUIDs
across revisions, so those repeat here. All cascade from the group.

A plan gets one when a change to its days, times, day ending or medications is saved and
it has records or a revision already (`MedicationGroupRepository.saveGroup`).
A name, color or reminders change makes none, and neither does a change to a
plan with no records, which applies to all of it. A second change replaces
the one before it on the same day, while neither has a dose between the two
and none was logged: no dose in the past is added or taken away. Replacing
the group's row deletes everything under it, so every save writes the
revisions back (`upsertGroupWithItems`).

What doses follow is `PlanTimeline`'s to say, on the day of a change too:
what was due before it stays as it was, a dose still to come moves to its
slot's new time, and is overdue if that has passed, and a slot counts once a
day. A change of the day ending is a clean cut instead, as archiving the plan
and making a copy would be: the doses before it stay on their days under the
old ending, those from it on are the new one's, and a slot's on one side say
nothing of its on the other. A record is of the day its dose had then
(`MedicationGroup.dayBoundaryAt`). A dose before 04:00 is of
another day under the other ending, and turning night owl on or off is no reason
for a dose to come at another time. So where all of a plan's are before 04:00 the
change has a `scheduleSinceEpochDay` (`countsFrom`) and weekdays a day earlier or
later, which the editor shows and the save stores as they are. Only a plan every
2 or more days with doses on both sides can't keep them all at their times: there
the editor asks when the next dose is (`NightOwlSheet`). A save that doesn't say
is refused (`MedicationGroupScheduleInput.isNextDoseUnclear`). On
a later revision `scheduleSinceEpochDay` is only what its rhythm counts from: the
plan's start is read from its first (`firstSchedule`). `activeGroupReferenceCount` doesn't count revisions: a medicine only
they ask for can be archived.

### `MedicationLogEntryEntity`

Defined in [`MedicationLogEntryEntity.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/MedicationLogEntryEntity.kt).
Annotated `@Entity(tableName = "medication_log_entries")` — one row
per logged dose. Identity is a nullable `medicineUuid` reference
(no Room FK constraint on this column: the log is intentionally
decoupled from `medicines` so a future hard-delete of a stranded
medicine wouldn't cascade into history; integrity is enforced at the
repository layer instead). Also stores the snapshot category (kept
for fast filtering without joining the medicine row), the
`applicationType` route, `count`, `gelApplicationArea`, the
`DoseInstruction` (same `doseInstructionKind` + value-column scheme
as `MedicationGroupItemEntity`: `tabletFractionNumerator` /
`tabletFractionDenominator`, `doseVolumeMl`, or `doseWeightGrams`),
and `equivalentE2Mg` — the estradiol-equivalent mass precomputed by
`DoseInstructionCalculator` at insert time so PK queries don't
recompute it. For a testosterone medicine it holds the testosterone
equivalent instead (the ester's mass times its molecular-weight ratio).
Nullable whenever the calculator cannot derive a catalog equivalent:
categories other than estradiol and testosterone, custom
medicines, all catalog patches (the simulator reads the
patch preparation directly), and PATCH_OFF. The nullable
`doseAmountDelta` records the signed difference between the actually
administered amount and the scheduled amount (set by the actual-amount
ruler at log time); it is folded into stock deduction and `equivalentE2Mg`
at insert, and null means the dose was taken as planned. The nullable
`patchWearHours` is a PATCH_ON record's planned wear time in hours: a patch
with no removal time of its own counts as removed that long after it went on
(see `patchEnd` in `PatchEnd.kt`, which `resolvePatchWearH` in
`PkSimulationCore.kt` and the screens share; both live in `:shared`).
A record logged for a plan slot copies the plan item's own `patchWearHours`; null keeps the patch on until it
is removed. A removal time saved by hand clears it.
The nullable `isSubcutaneous` (v16) marks an injection given under the
skin; null or false is intramuscular. An import sets it from the source's
route, and plan items carry the same column. The editor shows one
Injection route and the PK model has one curve per ester for both, so the
flag is stored and backed up but changes no estimate.
The nullable PATCH_ON-only `patchRemovedAtEpochMillis` is when the patch was
taken off by hand, never before `appliedAtEpochMillis`; the importer writes it
too, from the removal its source pairs with the patch
(`PatchRemovalPairing.kt`). `patchEndImported` (v18) says whether an imported patch's
end, its wear and removal times or having neither, is the file's; the DAO's two updates
of them set it to false when they change that end. A re-import then follows the file,
except for what it does not have: a removal time set in the app stays when the file gives the
patch none, and a wear time set in the app when the file gives it neither. Null is a patch
imported before v18: an end it has counts as set in the app.
One rule ends every patch (`patchEnd`): at its removal time when it has one, whatever
else is recorded; otherwise at its wear time, or at the first
"Remove patch" (PATCH_OFF) record after it went on when that comes sooner
(on the screens whatever its hormone: those records are all stored as
estradiol; in the estimate, of its compound, recorded or scheduled), else
never. A patch from 1.4.2 has neither a wear time nor a removal time, so it
ends at the next "Remove patch", as it did there. Remove now sets a
patch's removal time, at the start of the minute (as screens read the clock)
but never before it went on, and Confirm (after it came off by its wear time)
sets it to the instant its wear time ran out; both clear its wear time, so it is
no longer removed automatically (Still wearing it, the X on a removed patch's
status row, clears both when the sheet is saved). Remove now
ends that patch alone: a "Remove patch" record ends every patch on at its
time, the one put on just before it included. Wall-clock timing is
`appliedAtEpochMillis` plus `appliedAtTimeZoneId` so backups
round-trip the originating zone.
The slot-fulfillment link is `sourceGroupUuid` / `scheduleTimeUuid` /
`scheduledForIso`, all nullable — a manual dose has no source group.
No FK to `medication_groups` either, so deleting a group does not
cascade into the log; the repository nulls these columns out via
`reclassifyEntriesForDeletedGroup`. The entity declares two secondary
indices. `(category, appliedAtEpochMillis)` serves the
latest/category-bounded log reads and the home snapshot's
latest-antiandrogen lookup (a single-pass `ROW_NUMBER()` window query
that picks the latest entry per `(applicationType, medicineUuid,
sourceGroupUuid, dose instruction)` identity). The primary key remains
`uuid`.
External tracker rows add nullable `importSourceApp` and
`importExternalId` columns. A non-null pair marks an import-owned log,
and the unique `(importSourceApp, importExternalId)` index lets
reimports update the same local row while ordinary user-created rows
keep both fields null.

### `BloodTestPanelEntity`

Defined in [`BloodTestEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/BloodTestEntities.kt).
Annotated `@Entity(tableName = "blood_test_panels")` — one row per
blood-test sitting. Stores
`collectedAtInstantEpochMillis` / `collectedAtTimeZoneId` (when the
draw occurred), free-form `notes`, and the two
`timeSinceLast*DoseMillis` columns that snapshot dose-to-draw offsets
at panel-save time. Indexed on `collectedAtInstantEpochMillis` to
support the chronological panel scan. Imported panels also
store nullable `importSourceApp` and `importPanelKey`; the latter is
the rounded source epoch-millis panel key. The unique
`(importSourceApp, importPanelKey)` index is the panel-level reimport
identity.

### `BloodTestResultEntity`

Defined in [`BloodTestEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/BloodTestEntities.kt).
Annotated `@Entity(tableName = "blood_test_results")` — one row per
analyte result inside a panel. FK to `blood_test_panels.uuid`
(`ON DELETE CASCADE`) and an
optional FK to `custom_blood_analytes.uuid` (`ON DELETE RESTRICT`).
Each row carries either `builtinAnalyteKey` or `customAnalyteUuid`
(never both). Stores `value` and `unitSnapshot` (the user-entered
value and the unit it was entered in) plus `canonicalValue` — the
same value pre-converted to the analyte's canonical unit so trend
queries can sort across panels without re-running conversion. Indexed
on `panelUuid`, on each analyte key, and on three unique composite
indices: `(panelUuid, displayOrder)` enforces per-panel ordering, and
`(panelUuid, builtinAnalyteKey)` plus `(panelUuid, customAnalyteUuid)`
enforce one-row-per-analyte within a panel.
Imported results also carry nullable `importSourceApp` and
`importExternalId`, with a unique `(importSourceApp, importExternalId)`
index. This is the result-level identity used when an imported lab
row moves between imported panels on reimport.

### `CustomBloodAnalyteEntity`

Defined in [`BloodTestEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/BloodTestEntities.kt).
Annotated `@Entity(tableName = "custom_blood_analytes")` — one row
per user-defined analyte not
present in the builtin `BloodTestCatalog`. Stores raw `name` /
`abbreviation` / `unitLabel` alongside their normalized siblings
(lowercased, trimmed) used for the unique
`(normalizedName, normalizedUnitLabel)` index. Soft-deleted via
`archivedAtEpochMillis`. Custom analytes have no canonical-unit
factor, so `BloodTestResultEntity.canonicalValue` for a custom-analyte
row is the raw value (no conversion).

### `E2CalibrationMetadataEntity`

Defined in [`PkCalibrationEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/PkCalibrationEntities.kt).
Annotated `@Entity(tableName = "e2_calibration_metadata")` — optional,
result-owned review state for one built-in E2 or T result. `resultUuid` is
both the primary key and a foreign key to `blood_test_results.uuid`
with `ON DELETE CASCADE`, so deleting a result cannot strand its
disposition. The row stores the `disposition` (`REVIEWED` or `EXCLUDED`) and
`updatedAtEpochMillis`; `AUTO` means "no choice" and is stored as no row. The rule that only built-in E2 and T results may
receive metadata is enforced at the repository boundary. `REVIEWED` records the
user’s acceptance of a result: it leaves the review queue, while the result
remains included with unchanged calibration weights. Acceptance covers one
measurement, so saving a changed value or collection time deletes a `REVIEWED`
row (an `EXCLUDED` row survives edits). The review queue and the result editor
can both reset it to `AUTO`, which deletes the row.

### `TrackedDateEntity`

Defined in [`JournalEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/JournalEntities.kt).
Annotated `@Entity(tableName = "tracked_dates")` — one row per journal
anchor date the user tracks. The primary key is a UUID string. Stores
`name`, the curated `iconKey`, wall-clock `dateIso` (ISO-8601 local
date, no time zone), nullable `paletteKey` (null means the slate
default), nullable `heroBackgroundKey` (null means no hero background;
otherwise a `PrideFlag` enum name or `DATE_COLOR` for the date-color
wash), nullable `pinnedOrder` (null means unpinned; ascending
non-null values are the pinned tray order), and created/updated epoch
millisecond timestamps. Indexed on `pinnedOrder`, which backs the
pinned-tray Flow and lets unpinned rows stay outside the ordered pin
set, and on `dateIso`, which backs the date-ordered tracked-date reads.

### `NoteEntity`

Defined in [`JournalEntities.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/JournalEntities.kt).
Annotated `@Entity(tableName = "notes")` — one row per daily journal
note, keyed by UUID. Stores wall-clock `dateIso`, free-form `text`,
and created/updated epoch millisecond timestamps. The unique index on
`dateIso` is the one-note-per-`LocalDate` invariant: a second row for
the same day is rejected by SQLite, and repository upserts reuse the
existing row's UUID for edits.

### Projection / join data classes

Four `data class` declarations in the same files are not themselves
`@Entity` annotated; they are Room projections or DAO query result
types:

- `MedicationGroupWithItemsEntity` — `@Embedded` group plus
  `@Relation` lists of items, schedule times, and weekly days. Used
  by `MedicationGroupDao` and `HomeDao` to read a group and its
  children in one transaction.
- `BloodTestPanelWithResultsEntity` — `@Embedded` panel plus a
  `@Relation` list of results. Used by `BloodTestDao` for the panel
  detail view.
- `BloodTestTrendPointEntity` — flat projection returned by the
  chart-trend queries. Carries `panelUuid`, `resultUuid`,
  `collectedAtInstantEpochMillis`, `collectedAtTimeZoneId`, `value`,
  `unitSnapshot`, and `canonicalValue`. Not a row class; not joinable.
- `ScheduledEntryEntity` — a log row's `uuid` and `scheduledForIso`,
  read by `MedicationLogDao` when a schedule time moves.

## Medicine identity and dose shape

`MedicineEntity` is a flat union of nullable columns, but the
in-memory model splits cleanly along two axes — defined in
[`MedicineModels.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/model/medication/MedicineModels.kt).

- **`MedicinePreparation`** (sealed) describes what's in the package:
  `Pill`, `Capsule`, `InjectionSingleUseVial`,
  `InjectionMultiUseVial` (GnRH-agonist depot units reuse the fixed-mg
  `InjectionSingleUseVial` representation),
  `GelSachet`, `GelContainer`,
  `ImportedInjection`, `ImportedGel`, and `Patch`
  (the patch carries a `PatchSpecification` of either `TotalMg` or
  `ReleaseRateMcgPerDay`). The `PatchOff` data object is a sentinel
  preparation that lives on the global PATCH_OFF singleton; the PK
  simulator routes patch removals on `applicationType` alone, so it
  carries no numeric data. The imported variants are valid only on
  `importedFromExternalTracker` medicines: `ImportedInjection` stores
  administered compound mg plus the estradiol or testosterone ester, and
  `ImportedGel` stores applied estradiol or testosterone mg, without fabricated vial or sachet
  geometry.
- **`DoseInstruction`** (sealed) describes how much per administration:
  `TabletFraction(numerator, denominator)`, `WholeUnit`,
  `VolumeMl`, `WeightGrams`, `Noop`. Compatibility against a
  preparation type is encoded in
  [`MedicinePreparationForm.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/model/medication/MedicinePreparationForm.kt)
  (e.g., `VolumeMl` is only valid with `INJECTION_MULTI_USE_VIAL`,
  `Noop` only with PATCH_OFF). Group slots and log entries persist
  the discriminator + value columns described in their entity
  sections; the model converts both ways.

Find-or-create dedup uses
[`MedicineIdentityKey`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/model/medication/MedicineIdentityKey.kt),
a canonical-string fingerprint over (selection, preparation type,
preparation fields). Catalog keys take the form
`C|<medicationKey>|<prep-type>|field=value...`, custom keys
`X|<normalized-name>|<prep-type>|field=value...`, and the PATCH_OFF
singleton has the fixed string `P|PATCH_OFF`. Since v14 a medicine with
a display name ends its key in `|name=<normalized name>`
(`MedicineIdentityKey.withDisplayName`), so two brands of one drug and
strength are separate rows. Numeric fields are
serialized via `BigDecimal` at scale 6 with `HALF_UP` rounding and
trailing zeros stripped, so 1.0 mg and 1.000000 mg hash identically.
External-import support medicines use a separate namespace:
`E|<sourceApp>|<applicationType>|<compound>|<doseKey>`. Repository
helpers look up imported identities only among
`importedFromExternalTracker = true` rows, so an import never reuses,
unarchives, or collides with a user-visible medicine that happens to
have the same display dose.

Mass-equivalent dosing — what gets snapshotted into
`equivalentE2Mg` on each log row — is computed by
[`DoseInstructionCalculator`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/model/medication/DoseInstructionCalculator.kt)
from the medicine's preparation plus the dose instruction. It
replaces the per-entry estradiol math that used to live in
`EstradiolEquivalentCalculator` (deleted). Patch release-rate doses
have no scalar mass-equivalent and store `null`.

## Cross-cutting types

Patterns shared across entities:

- **Primary keys are `String` UUIDs** generated at insert time, not
  autoincrementing integers. This keeps IDs stable across exports,
  device migrations, and any future merge logic. The single exception
  is `UserProfileEntity`, which uses a hardcoded `"default"` ID
  because there is at most one row.
- **Soft-delete via `archivedAtEpochMillis`** rather than row
  deletion, so backups and history queries can still surface archived
  rows. Today this is used on `MedicineEntity` (there is no
  per-medicine hard-delete path in `MedicineRepository`;
  `logReferenceCount` locks preparation edits once any log row
  references the medicine, and `activeGroupReferenceCount` blocks
  archiving while any active group still references it — the
  `ON DELETE RESTRICT` FK on `medication_group_items.medicineUuid` is
  the database-side guard rail), `MedicationGroupEntity` (with a
  paired `archivedAtLocalIso` for time-zone-stable display), and
  `CustomBloodAnalyteEntity`. Child rows
  (`MedicationGroupItemEntity`, schedule times, weekly days) are not
  soft-deleted because they cascade-delete with the parent group;
  archival is a parent-row concern.
- **Time is stored as epoch milliseconds plus an optional time-zone
  ID**, not as Room type-converted `Instant`. There is no
  `@TypeConverters` class in `data/local/`. Wall-clock dates and
  times that must survive a time-zone change are stored as ISO-8601
  strings (`scheduledForIso`, `archivedAtLocalIso`,
  `effectiveFromLocalIso`). Enums are stored as their `name()`
  string and parsed in the repository layer via `fromStorageValue`
  helpers on the model enums.
- **Indices are declared explicitly per entity** on the columns that
  back foreign keys and the columns that drive observed Flow queries
  (the panel-by-time scan, the group-items lookup by `groupUuid`).
  Import provenance indices are
  nullable unique composites; SQLite allows multiple ordinary rows
  with null provenance while enforcing one local row for each non-null
  external source/id pair.

## DAOs

Eight DAO interfaces, each backing the entities in its namesake area.

- [`MedicineDao`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/MedicineDao.kt)
  — catalog of `medicines`. Active list and by-UUID observers,
  by-UUID and by-identity-key lookups, targeted updates
  (`updateDisplayName`, `updatePreparationFields`, `archive`,
  `unarchive`), and the two reference-count queries
  (`logReferenceCount`, `activeGroupReferenceCount`) the repository
  uses to lock preparation edits and reject archive attempts while
  active groups still reference the medicine. Stock support adds
  `updateStockFields` / `updateWarnAtDaysRemaining` (the targeted
  mutations behind recount, top-up, and threshold edits) plus
  `getAllActiveTrackedEntities` (the tracking-enabled medicines that
  feed low-stock projection). Also
  exposes `observeMedicineChangeVersion`, a `SELECT COUNT(*)` Flow used as a
  change-only signal: repositories that resolve medicines as a
  separate fetch off a group or log observation join on this so
  display-name / preparation / archive edits propagate without
  needing the primary table to change too. Active/tracked reads filter
  out `importedFromExternalTracker` rows; `getAll()` still returns
  them for backup, and `getImportedByIdentityKey` is the importer-only
  identity lookup.
- [`UserProfileDao`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/UserProfileDao.kt)
  — singleton-row read / observe / upsert for `user_profile`.
- [`MedicationGroupDao`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/MedicationGroupDao.kt)
  — group plus items, schedule times, weekly days and earlier
  revisions, observed
  via Flow as the combined `MedicationGroupWithItemsEntity` projection.
  The `upsertGroupWithItems` `@Transaction` rewrites every child
  table to match the supplied lists in one atomic step, the plan's
  earlier revisions included.
- [`MedicationLogDao`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/MedicationLogDao.kt)
  — log inserts, batch reads by ID, the
  `getLatestEntryByCategoryOnOrBefore` query, the
  `reclassifyEntriesForDeletedGroup` step that nulls out group
  references rather than dropping rows, and the
  `observeScheduledEntriesInWindow` / `getScheduledEntriesInWindow`
  reads that index already-logged scheduled doses for the stock
  runway projection. `getImportedEntry(sourceApp, externalId)` is the
  reimport lookup for provenance-owned logs.
- [`BloodTestDao`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/BloodTestDao.kt)
  — panels, results, and custom analytes; the
  `upsertPanelWithResults` `@Transaction`; the
  `getBuiltinTrendPoints` / `getCustomTrendPoints` per-analyte trend
  projections (no screen reads them yet). Import helpers read
  panels/results by provenance,
  enumerate all imported panels for a source, and delete empty
  imported panels left behind after a moved result.
- [`PkCalibrationDao`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/PkCalibrationDao.kt)
  — result-owned calibration review metadata (`REVIEWED`,
  `EXCLUDED`); read on demand by the calibration repositories, with no
  Flow observers.
- [`JournalDao`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/JournalDao.kt)
  — tracked dates and daily notes. It exposes Flow observers for all
  tracked dates, pinned tracked dates, notes and note counts, plus the
  note for one `LocalDate`; one-shot reads for backup/export and the
  first pinned Home anchor; one-note-per-day upserts;
  `upsertTrackedDate` / `upsertNote`; targeted `updatePinnedOrder` /
  `updateHeroBackground` changes for pin/reorder/hero operations; note
  deletes by date, by a set of dates, or by UUID; and restore
  helpers that bulk insert or delete all journal rows.
- [`HomeDao`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/HomeDao.kt)
  — the composite queries feeding the home screen:
  `observeActiveGroups`, `observeArchivedGroups`,
  `observeScheduleEntries`, `observePatchEntries`,
  `observeLatestAntiandrogenEntriesOnOrBefore` (one row per
  antiandrogen medication signature, picked from the latest applied
  entry on or before the cutoff), and
  `observeLatestEstradiolEntryOnOrBefore`; plus one-shot reads for the
  home rebuild worker's runs, among them `getEstradiolPkEntries`
  (estradiol doses between two bounds, for PK simulation and the
  calibration fit).

## Migration policy

The medicine-identity refactor reset the schema: v29 → v30 was
abandoned mid-flight and the database was collapsed to v1, with
`DatabaseMigrations.kt` deleted entirely. The current chain starts
fresh at v1 and bumps via `Migration` objects declared inline in
[`HrtTrackerDatabase.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/HrtTrackerDatabase.kt).
The chain today is `MIGRATION_1_2` → `MIGRATION_2_3` → `MIGRATION_3_4`
→ `MIGRATION_4_5` → `MIGRATION_5_6` → `MIGRATION_6_7` →
`MIGRATION_7_8` → `MIGRATION_8_9` → `MIGRATION_9_10` → `MIGRATION_10_11`
→ `MIGRATION_11_12` → `MIGRATION_12_13` → `MIGRATION_13_14` →
`MIGRATION_14_15` → `MIGRATION_15_16` → `MIGRATION_16_17` →
`MIGRATION_17_18` → `MIGRATION_18_19` → `MIGRATION_19_20`.
`MIGRATION_1_2` adds the `displayDoseUnit` column to `medicines` with a
`MG` default. `MIGRATION_2_3` adds the stock feature: the six stock
columns on `medicines` (see [`MedicineEntity`](#medicineentity) above),
all with column defaults or nullable, plus two now-abandoned per-log
columns (`stockDeductionUnits`, `stockGeneration`) on
`medication_log_entries`. `MIGRATION_3_4` then table-recreates
`medication_log_entries` to **drop** those two log columns: the design
moved away from per-entry deduction records and delete-time refunds, so
deduction is applied directly to the medicine row and the log table
carries no stock state. (This is why a logged dose is not refunded when
its entry is later edited or deleted — the user re-syncs via Adjust
Stock instead.) `MIGRATION_4_5` adds the nullable `doseAmountDelta`
column to `medication_log_entries` for the actual-amount feature.
`MIGRATION_5_6` adds the `(category, appliedAtEpochMillis)` index that
serves category/latest reads and the latest-antiandrogen home snapshot
query. `MIGRATION_6_7` adds `importedFromExternalTracker` to
`medicines`, import provenance columns to medication logs, blood-test
panels, and blood-test results, and creates unique provenance indices
for medication logs, imported panels, and imported results.
`MIGRATION_7_8` adds the Journal phase-1 tables: `tracked_dates`
with its `pinnedOrder` and `dateIso` indices, and `notes` with its
unique `dateIso` index. `MIGRATION_8_9` adds the nullable
`heroBackgroundKey` column to `tracked_dates`. `MIGRATION_9_10` creates
the empty `e2_calibration_metadata` table. No earlier calibration state
ever shipped, so there is nothing to convert. The instrumentation test
creates the compiler-exported v9 schema, applies `MIGRATION_9_10` through
SQLCipher, validates it against the exported v10 schema, and reopens the
file through Room to exercise the runtime identity hash.
`MIGRATION_10_11` adds the nullable `weightMeasuredAtEpochMillis` to
`user_profile`; every existing weight was typed, so all rows start null
(`Migration10To11Test`).
`MIGRATION_11_12` adds `dayEndsAtFourAm INTEGER NOT NULL DEFAULT 0` to
`medication_groups`, so every existing plan keeps midnight
(`Migration11To12Test`).
`MIGRATION_12_13` adds the nullable `patchWearHours REAL` to
`medication_group_items` and `medication_log_entries`; existing patches have
none and stay on until a removal, as before (`Migration12To13Test`).
`MIGRATION_13_14` puts a named medication's name in its `identityKey`
(`Migration13To14Test`).
`MIGRATION_14_15` adds the nullable `patchRemovedAtEpochMillis INTEGER` to
`medication_log_entries`; no existing record has one, so each patch still ends
at the next "Remove patch" record (`Migration14To15Test`).
`MIGRATION_15_16` adds the nullable `isSubcutaneous INTEGER` to
`medication_log_entries` and `medication_group_items`, for testosterone
support; no existing row has one (`Migration15To16Test`).
`MIGRATION_16_17` turns the names of medicines and custom blood analytes, and
the units of analytes and their results, into Unicode NFC, with the keys they
give. The same visible name in NFC and NFD used to be two rows; the one whose
key changes gets " (1)", or the next free number (`namesInNfc` in `:shared`,
`Migration16To17Test`). Saving and restore do the same, so no such pair comes
back. The key function itself does no NFC: keys in older backups were written
without it, and restore checks them first. It also gives a custom result its
analyte's unit where the two differ only in case.
`MIGRATION_17_18` adds the nullable `patchEndImported INTEGER` to
`medication_log_entries`; it is not known for the patches already there
(`Migration17To18Test`).
Apart from `MIGRATION_3_4`, which recreates the log table, and
`MIGRATION_13_14` and `MIGRATION_16_17`, which rewrite names and keys, these
migrations are additive and do not rewrite existing tables.
The reset
deliberately did not register a `MIGRATION_29_*` shim, and no
`fallbackToDestructiveMigration` is wired in any build flavor: a
pre-refactor database does not migrate, it fails to open at startup
(in debug as well as release). The user has to manually clear app
data or reinstall to recover, so silent data loss is impossible. The
reset predates the public release, so this only affects users who
side-loaded a pre-refactor build during development.
`MIGRATION_18_19` adds the three revision tables, empty: a change to a plan
with records was refused before them (`Migration18To19Test`).
`MIGRATION_19_20` gives each revision its own `dayEndsAtFourAm`, its plan's for
those already there (`Migration19To20Test`).

Cross-version compatibility for exports is the responsibility of the
[backup format](backup-format.md), not of Room migrations alone. The
backup file carries its own version field and validation pass so an
older backup can restore into a newer schema.
