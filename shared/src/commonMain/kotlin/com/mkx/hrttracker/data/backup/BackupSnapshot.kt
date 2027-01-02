@file:UseSerializers(
    SnapshotBoolean::class,
    SnapshotInt::class,
    SnapshotLong::class,
    SnapshotFloat::class,
    SnapshotDouble::class,
    SnapshotString::class,
)

package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.model.home.DEFAULT_HOME_CARD_ORDER
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

@Serializable
data class BackupSnapshot(
    val snapshotVersion: Int = CURRENT_BACKUP_SNAPSHOT_VERSION,
    val exportedAtEpochMillis: Long,
    // Which device made the backup, for the restore sheet once the file is
    // unlocked: the user-set device name, a random id per install
    // ([BackupDeviceId]) and the app's versionName (versionCode). Display and
    // tie-break only, nothing restores from them, so no version bump. Null in
    // backups from before they were written.
    val deviceName: String? = null,
    val deviceId: String? = null,
    val appVersion: String? = null,
    val app: BackupAppSnapshot,
    val settings: BackupSettingsSnapshot,
    val userProfile: BackupUserProfileSnapshot,
    // Medicines are written before groups/logs so the restore path can build
    // its FK-validation set before mapping any item or log referencing one.
    val medicines: List<BackupMedicineSnapshot>,
    val medicationGroups: List<BackupMedicationGroupSnapshot>,
    val medicationLogs: List<BackupMedicationLogSnapshot>,
    val customBloodAnalytes: List<BackupCustomBloodAnalyteSnapshot>,
    val bloodTestPanels: List<BackupBloodTestPanelSnapshot>,
    val trackedDates: List<BackupTrackedDateSnapshot> = emptyList(),
    val notes: List<BackupNoteSnapshot> = emptyList(),
)

@Serializable
data class BackupAppSnapshot(
    val packageName: String,
)

@Serializable
data class BackupSettingsSnapshot(
    val darkModeOption: String,
    val adaptiveColorEnabled: Boolean,
    val pureBlackEnabled: Boolean = false,
    val hazeBlurEnabled: Boolean = true,
    val classicNavigationBarEnabled: Boolean = false,
    val remindersEnabled: Boolean,
    // Both null in a backup from before reminder repeats: the restore keeps the device's setting.
    val reminderRepeatCount: Int? = null,
    val reminderRepeatIntervalMinutes: Int? = null,
    // Null in a backup from before weight sync: the restore keeps the device's setting.
    val healthConnectWeightSyncEnabled: Boolean? = null,
    val showArchivedGroupRecords: Boolean = true,
    val hideReferenceRanges: Boolean = false,
    // Local only: restore never reads them. Written for older versions, which need them to
    // read a backup; null in a plain JSON export, which leaves them out.
    val appLockGracePeriodOption: String? = null,
    val hideScreenContentEnabled: Boolean? = null,
    val onboardingCompleted: Boolean,
    val pkCalibrationIntroSeen: Boolean = false,
    // An AppLanguageOption name, or FOLLOW_SYSTEM_APP_LANGUAGE.
    val appLanguageOption: String,
    val homeE2DisplayUnit: String = "pg_ml",
    // Absent in backups made before 1.5: null keeps the device's own setting.
    val homeTDisplayUnit: String? = null,
    val hrtMode: String? = null,
    val homeE2ChartWindow: String = "SEVEN_DAYS",
    @Serializable(SnapshotStringMap::class)
    val calibrationDefaultUnits: Map<String, String>,
    val lastSeenTimeZoneId: String? = null,
    val hideMedicationDetails: Boolean = false,
    val widgetContentScale: Float = 1.0f,
    val widgetBackgroundAlpha: Float = 1.0f,
    val widgetDarkModeOption: String = "FOLLOW_SYSTEM",
    // Encoded WidgetAppearanceCodec string for the DEFAULT appearance entry. When
    // present it wins over the three legacy widget* fields above, which remain only
    // so pre-customization backups keep restoring (and old app versions can still
    // read new backups' scale/alpha/darkMode).
    val widgetAppearance: String? = null,
    val groupNameCounter: Int = 0,
    val firstDayOfWeekOption: String = "FOLLOW_SYSTEM",
    val stockNudgeEnabled: Boolean = true,
    val stockNudgeUserEnabled: Boolean = false,
    @Serializable(SnapshotCardNames::class)
    val homeCardOrder: List<String> = DEFAULT_HOME_CARD_ORDER.map { it.name },
    @Serializable(SnapshotCardNames::class)
    val homeCardHidden: List<String> = emptyList(),
)


@Serializable
data class BackupUserProfileSnapshot(
    val weightKg: Double?,
    val weightOriginalValue: Double?,
    val weightOriginalUnit: String,
    val updatedAtEpochMillis: Long? = null,
    // Additive (no snapshot version bump): a backup without it restores null,
    // an undated weight until the next typed or synced one.
    val weightMeasuredAtEpochMillis: Long? = null,
)

@Serializable
data class BackupMedicineStockSnapshot(
    val trackingEnabled: Boolean,
    val unitsRemaining: Double?,
    val unitsLastTotal: Double?,
    val openContainerAmount: Double?,
    val warnAtDaysRemaining: Int,
    val stockGeneration: Long,
)

@Serializable
data class BackupMedicineSnapshot(
    val uuid: String,
    val selectionKind: String,
    val medicationKey: String?,
    val customMedicationName: String?,
    val customMedicationNameNormalized: String?,
    val category: String,
    val preparationType: String,
    // Dual-purpose: holds per-tablet mg for PILL and per-capsule mg for
    // CAPSULE. Reusing the field avoids a backup-schema rename; the encode
    // path picks the right source via MedicinePreparation.toStorageFields.
    val strengthMgPerTablet: Double?,
    val strengthMgPerVial: Double?,
    val concentrationMgPerMl: Double?,
    val vialVolumeMl: Double?,
    val concentrationPercent: Double?,
    val sachetWeightGrams: Double?,
    val containerWeightGrams: Double?,
    val patchTotalMg: Double?,
    val patchReleaseRateMcgPerDay: Double?,
    val displayName: String?,
    val identityKey: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val archivedAtEpochMillis: Long?,
    // Optional for backwards compatibility — backups exported before the
    // picker existed simply default to "MG" on restore.
    val displayDoseUnit: String? = null,
    val importedFromExternalTracker: Boolean = false,
    val stock: BackupMedicineStockSnapshot? = null,
)

@Serializable
data class BackupMedicationGroupSnapshot(
    val uuid: String,
    val name: String,
    val colorKey: String,
    val notificationsEnabled: Boolean,
    val schedule: BackupMedicationGroupScheduleSnapshot,
    val medications: List<BackupMedicationGroupItemSnapshot>,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val archivedAtEpochMillis: Long?,
    val archivedAtLocalIso: String? = null,
    val includePastScheduledSlots: Boolean = true,
    val replacedByGroupUuid: String? = null,
    val recreatedFromGroupUuid: String? = null,
    // Added in v8: the plan's own day ending (night owl). A backup without it
    // restores the plan at midnight, as it was before the setting existed.
    val dayEndsAtFourAm: Boolean = false,
    // Added in v10: what the plan asked for before its changes, oldest first. `schedule` and
    // `medications` are the latest. A slot and an item keep their UUIDs across them. Left out
    // when empty, as for a plan that never changed.
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val earlierRevisions: List<BackupPlanRevisionSnapshot> = emptyList(),
)

@Serializable
data class BackupPlanRevisionSnapshot(
    /** The local moment a change took over from it. */
    val untilLocalIso: String,
    val schedule: BackupMedicationGroupScheduleSnapshot,
    val medications: List<BackupMedicationGroupItemSnapshot>,
    /** Its own day ending, as the plan's `dayEndsAtFourAm`. Null, from before a change could set it: the plan's. */
    val dayEndsAtFourAm: Boolean? = null,
)

@Serializable
data class BackupMedicationGroupScheduleSnapshot(
    val type: String,
    val interval: Int,
    val sinceEpochDay: Long,
    val weeklyDaysOfWeek: List<Int>,
    val times: List<BackupMedicationGroupScheduleTimeSnapshot>,
)

@Serializable
data class BackupMedicationGroupScheduleTimeSnapshot(
    val hourOfDay: Int,
    val minuteOfHour: Int,
    val uuid: String? = null,
    val effectiveFromLocalIso: String? = null,
)

@Serializable
data class BackupMedicationGroupItemSnapshot(
    val uuid: String,
    val count: Int,
    // Nullable per PATCH_OFF cross-cutting rule: only patch-off slots may omit
    // their medicine reference. Every other application type carries a valid
    // medicineUuid present in the same backup's `medicines` collection.
    val medicineUuid: String?,
    val applicationType: String,
    val doseInstructionKind: String,
    val tabletFractionNumerator: Int?,
    val tabletFractionDenominator: Int?,
    val doseVolumeMl: Double?,
    val doseWeightGrams: Double?,
    val gelApplicationArea: String,
    // PATCH_ON only: hours each patch stays on. Null = until a PATCH_OFF.
    val patchWearHours: Double? = null,
    // Added in v9: the INJECTION SC flag (null or false = IM).
    val isSubcutaneous: Boolean? = null,
)

@Serializable
data class BackupMedicationLogSnapshot(
    val uuid: String,
    // Logs preserve the historical category so we still know how to classify
    // them even if the referenced medicine is later archived or recategorised.
    val category: String,
    // Nullable per PATCH_OFF cross-cutting rule: patch-off logs alone may omit
    // a medicine reference. Restore validation rejects any other null.
    val medicineUuid: String?,
    val applicationType: String,
    val doseInstructionKind: String,
    val tabletFractionNumerator: Int?,
    val tabletFractionDenominator: Int?,
    val doseVolumeMl: Double?,
    val doseWeightGrams: Double?,
    val gelApplicationArea: String,
    // Snapshotted PK input — null for PATCH_OFF and for custom medicines whose
    // estradiol equivalence is unknown.
    val equivalentE2Mg: Double?,
    val doseAmountDelta: Double? = null,
    // PATCH_ON only: hours the patch stays on. Null = until a PATCH_OFF.
    val patchWearHours: Double? = null,
    val sourceGroupUuid: String?,
    val scheduleTimeUuid: String? = null,
    val appliedAtEpochMillis: Long,
    val appliedAtTimeZoneId: String,
    val scheduledForIso: String?,
    val count: Int,
    val importSourceApp: String? = null,
    val importExternalId: String? = null,
    // Added in v8, PATCH_ON only: when the patch was taken off by hand, no earlier than
    // appliedAtEpochMillis. Absent (a backup made before it) means it has none.
    val patchRemovedAtEpochMillis: Long? = null,
    // Added in v9: the INJECTION SC flag (null or false = IM).
    val isSubcutaneous: Boolean? = null,
    // Added in v10, an imported PATCH_ON only: whether its end is the imported file's or was set in
    // the app. Absent = not known.
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val patchEndImported: Boolean? = null,
)

@Serializable
data class BackupCustomBloodAnalyteSnapshot(
    val uuid: String,
    val abbreviation: String,
    val name: String,
    val unitLabel: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val archivedAtEpochMillis: Long?,
)

@Serializable
data class BackupBloodTestPanelSnapshot(
    val uuid: String,
    val collectedAtInstantEpochMillis: Long,
    val collectedAtTimeZoneId: String,
    val notes: String?,
    val timeSinceLastEstradiolDoseMillis: Long?,
    val timeSinceLastTestosteroneDoseMillis: Long?,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val importSourceApp: String? = null,
    val importPanelKey: Long? = null,
    val results: List<BackupBloodTestResultSnapshot>,
)

@Serializable
data class BackupBloodTestResultSnapshot(
    val uuid: String,
    val createdAtEpochMillis: Long,
    val displayOrder: Int,
    val builtinAnalyteKey: String?,
    val customAnalyteUuid: String?,
    val value: Double,
    val unitSnapshot: String,
    val canonicalValue: Double,
    val importSourceApp: String? = null,
    val importExternalId: String? = null,
    val calibrationDisposition: String? = null,
    val calibrationMetadataUpdatedAtEpochMillis: Long? = null,
)

@Serializable
data class BackupTrackedDateSnapshot(
    val uuid: String,
    val name: String,
    val iconKey: String,
    val dateIso: String,
    val paletteKey: String?,
    val heroBackgroundKey: String? = null,
    val pinnedOrder: Int?,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
)

@Serializable
data class BackupNoteSnapshot(
    val uuid: String,
    val dateIso: String,
    val text: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
)

// Bump this when a schema change isn't safely readable by an older app —
// e.g., a new REQUIRED field, a removed field that something downstream still
// dereferences, or a semantic change to an existing field. Nullable optional
// fields usually don't require a bump; missing values fall through their
// defaults on restore. Examples include BackupMedicineSnapshot.displayDoseUnit,
// BackupMedicationLogSnapshot.doseAmountDelta, and
// BackupSettingsSnapshot.widgetAppearance. Defaulted top-level lists such as
// trackedDates and notes are also additive: absent keys default to emptyList()
// on restore, and older apps ignore the unknown keys.
// BackupSnapshot.deviceName, deviceId and appVersion are display only, so
// they never needed one.
//
// The 2→3 bump added the CAPSULE preparationType enum value. Older apps
// coerce unknown preparationType strings to PILL on restore, which would
// silently misclassify capsules — non-additive, hence the bump.
//
// The 3→4 bump pairs with the WidgetAppearanceCodec v3→v4 bump (bidirectional balance):
// a v4 appearance string inside a backup decodes to null on a v3-era app, which hard-fails
// the entire restore, so the version gate must reject the newer backup cleanly instead
// (see WidgetAppearanceCodec's coupling note).
//
// The 4→5 bump added IMPORTED_INJECTION and IMPORTED_GEL preparationType enum
// values. Older apps coerce unknown preparationType strings to PILL on restore,
// which would silently misclassify imported medicines.
//
// The 5→6 bump added BackupTrackedDateSnapshot.heroBackgroundKey so journal
// hero backgrounds are included in the backup compatibility gate alongside
// local Room persistence.
//
// The 6→7 bump added durable E2 calibration review metadata (an explicit
// exclusion per result). Although the new result fields are nullable so
// v2–v6 backups remain readable, a pre-v7 app would ignore them and silently
// lose explicit exclusions.
//
// The 7→8 bump added BackupMedicationGroupSnapshot.dayEndsAtFourAm (a plan's
// own night owl day ending). A pre-v8 app would ignore it and silently move a
// night owl plan's doses before 04:00 to the next day. The same unreleased bump
// carries patchWearHours on plan items and records: a pre-v8 app would drop it and
// keep timed patches on until a removal.
//
// v8 also carries patchRemovedAtEpochMillis on records, without a bump: v8 was never released
// (1.4.2 shipped v7), so no app reads v8 without it. A backup without it restores patches that
// end at the next PATCH_OFF record, as they did.
//
// The 8→9 bump adds the nullable isSubcutaneous modifier on plan
// items and log entries for testosterone support.
//
// The 9→10 bump lets imported medicines be finasteride, dutasteride,
// raloxifene, a GnRH agonist or a custom medication, and records come from Kira HRT Tracker;
// a pre-v10 app refuses the whole backup over one of them, without saying it needs an update.
// v10 also carries patchEndImported on records, left out where it is null, and earlierRevisions on
// plans, left out where it is empty.
const val CURRENT_BACKUP_SNAPSHOT_VERSION = 10

// The app language follows the phone's. Builds before it fall back to the phone's language
// mapped to a supported one, as for any language name they don't know.
const val FOLLOW_SYSTEM_APP_LANGUAGE = "FOLLOW_SYSTEM"

// Stable logical app identity for backups. Do not derive this from
// Context.packageName: build variants may add an install suffix, but their
// backups must remain portable across release/debug app versions.
const val BACKUP_APP_PACKAGE_NAME = "com.mkx.hrttracker"
