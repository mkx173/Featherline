package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.model.home.DEFAULT_HOME_CARD_ORDER
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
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

@JsonClass(generateAdapter = true)
data class BackupAppSnapshot(
    val packageName: String,
)

@JsonClass(generateAdapter = true)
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
    val homeTDisplayUnit: String = "ng_dl",
    val hrtMode: String = "FEMINIZING",
    val homeE2ChartWindow: String = "SEVEN_DAYS",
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
    val homeCardOrder: List<String> = DEFAULT_HOME_CARD_ORDER.map { it.name },
    val homeCardHidden: List<String> = emptyList(),
)


@JsonClass(generateAdapter = true)
data class BackupUserProfileSnapshot(
    val weightKg: Double?,
    val weightOriginalValue: Double?,
    val weightOriginalUnit: String,
    val updatedAtEpochMillis: Long? = null,
    // Additive (no snapshot version bump): a backup without it restores null,
    // an undated weight until the next typed or synced one.
    val weightMeasuredAtEpochMillis: Long? = null,
)

@JsonClass(generateAdapter = true)
data class BackupMedicineStockSnapshot(
    val trackingEnabled: Boolean,
    val unitsRemaining: Double?,
    val unitsLastTotal: Double?,
    val openContainerAmount: Double?,
    val warnAtDaysRemaining: Int,
    val stockGeneration: Long,
)

@JsonClass(generateAdapter = true)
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
    // Added in v9: mg per actuation for GEL_ACTUATION preparations.
    val gelMgPerActuation: Double? = null,
)

@JsonClass(generateAdapter = true)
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
)

@JsonClass(generateAdapter = true)
data class BackupMedicationGroupScheduleSnapshot(
    val type: String,
    val interval: Int,
    val sinceEpochDay: Long,
    val weeklyDaysOfWeek: List<Int>,
    val times: List<BackupMedicationGroupScheduleTimeSnapshot>,
)

@JsonClass(generateAdapter = true)
data class BackupMedicationGroupScheduleTimeSnapshot(
    val hourOfDay: Int,
    val minuteOfHour: Int,
    val uuid: String? = null,
    val effectiveFromLocalIso: String? = null,
)

@JsonClass(generateAdapter = true)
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
    // Added in v9: INJECTION SC flag (null/false = IM) and ORAL fasted flag (null/false = fed).
    val isSubcutaneous: Boolean? = null,
    val isOralFasted: Boolean? = null,
)

@JsonClass(generateAdapter = true)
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
    // Added in v9: INJECTION SC flag (null/false = IM) and ORAL fasted flag (null/false = fed).
    val isSubcutaneous: Boolean? = null,
    val isOralFasted: Boolean? = null,
)

@JsonClass(generateAdapter = true)
data class BackupCustomBloodAnalyteSnapshot(
    val uuid: String,
    val abbreviation: String,
    val name: String,
    val unitLabel: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val archivedAtEpochMillis: Long?,
)

@JsonClass(generateAdapter = true)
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

@JsonClass(generateAdapter = true)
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

@JsonClass(generateAdapter = true)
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

@JsonClass(generateAdapter = true)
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
// The 8→9 bump adds the GEL_ACTUATION preparationType enum value (and its
// nullable gelMgPerActuation field) plus nullable isSubcutaneous / isOralFasted
// modifiers on plan items and log entries. Older apps coerce unknown
// preparationType strings to PILL on restore, which would misclassify metered
// gel pumps — non-additive, hence the bump.
const val CURRENT_BACKUP_SNAPSHOT_VERSION = 9

// The app language follows the phone's. Builds before it fall back to the phone's language
// mapped to a supported one, as for any language name they don't know.
const val FOLLOW_SYSTEM_APP_LANGUAGE = "FOLLOW_SYSTEM"

// Stable logical app identity for backups. Do not derive this from
// Context.packageName: build variants may add an install suffix, but their
// backups must remain portable across release/debug app versions.
const val BACKUP_APP_PACKAGE_NAME = "com.mkx.hrttracker"
