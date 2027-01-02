package com.mkx.hrttracker.data.backup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.mkx.hrttracker.data.importer.ExternalTrackerSourceApp
import com.mkx.hrttracker.data.local.BloodTestPanelEntity
import com.mkx.hrttracker.data.local.BloodTestResultEntity
import com.mkx.hrttracker.data.local.CustomBloodAnalyteEntity
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.E2CalibrationMetadataEntity
import com.mkx.hrttracker.data.local.MedicationGroupEntity
import com.mkx.hrttracker.data.local.MedicationGroupItemEntity
import com.mkx.hrttracker.data.local.MedicationGroupScheduleTimeEntity
import com.mkx.hrttracker.data.local.MedicationGroupWeeklyDayEntity
import com.mkx.hrttracker.data.local.MedicationLogEntryEntity
import com.mkx.hrttracker.data.local.MedicineEntity
import com.mkx.hrttracker.data.local.NoteEntity
import com.mkx.hrttracker.data.local.StoredAnalyteName
import com.mkx.hrttracker.data.local.StoredMedicineName
import com.mkx.hrttracker.data.local.TrackedDateEntity
import com.mkx.hrttracker.data.local.UserProfileEntity
import com.mkx.hrttracker.data.local.namesInNfc
import com.mkx.hrttracker.data.local.normalizeAnalyteField
import com.mkx.hrttracker.data.repository.CalibratedAnalyteKeys
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.data.repository.decrementDenominatorOnCrack
import com.mkx.hrttracker.data.repository.normalizeOpenContainer
import com.mkx.hrttracker.healthconnect.HealthConnectCapabilityReconciler
import com.mkx.hrttracker.model.bloodtest.AllowedAnalyteUnit
import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.home.HomeCardLayout
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.DoseInstructionKind
import com.mkx.hrttracker.model.medication.IMPORTED_INJECTION_ESTER_KEYS
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.isValidPatchRemoval
import com.mkx.hrttracker.model.medication.isValidPatchWearHours
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGelApplicationArea
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationSelectionKind
import com.mkx.hrttracker.model.medication.MedicineDisplayDoseUnit
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicinePreparationType
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.isCompatibleWith
import com.mkx.hrttracker.model.medication.normalizeCustomMedicationName
import com.mkx.hrttracker.model.personalization.WeightUnit
import com.mkx.hrttracker.model.pk.E2CalibrationDisposition
import com.mkx.hrttracker.model.pk.HomeE2ChartWindowOption
import com.mkx.hrttracker.model.settings.AppLanguageOption
import com.mkx.hrttracker.model.settings.DarkModeOption
import com.mkx.hrttracker.model.settings.FirstDayOfWeekOption
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.reminder.ReminderCapabilityReconciler
import com.mkx.hrttracker.shared.toNfc
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import com.mkx.hrttracker.widget.WidgetAppearance
import com.mkx.hrttracker.widget.WidgetAppearanceCodec
import com.mkx.hrttracker.widget.WidgetAppearanceRepository
import com.mkx.hrttracker.widget.legacyWidgetAppearance
import com.mkx.hrttracker.data.local.MedicationGroupRevisionScheduleTimeEntity
import com.mkx.hrttracker.data.local.MedicationGroupRevisionWithItemsEntity
import com.mkx.hrttracker.data.repository.revisionEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class IncompatibleBackupFileException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/** How a restore that replaced the data went; one that didn't throws instead. */
enum class BackupRestoreOutcome {
    RESTORED,

    /** The data is restored, but a setting, the widget appearance or a reminder step failed. */
    FOLLOW_UP_FAILED,
}

@Singleton
class BackupRestoreService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val databaseHolder: DatabaseHolder,
    private val settingsRepository: SettingsRepository,
    private val homeSnapshotRepository: HomeSnapshotRepository,
    private val medicationReminderScheduler: MedicationReminderScheduler,
    private val reminderCapabilityReconciler: ReminderCapabilityReconciler,
    private val widgetAppearanceRepository: WidgetAppearanceRepository,
    private val backupCrypto: BackupCrypto,
    private val healthConnectCapabilityReconciler: HealthConnectCapabilityReconciler,
    private val diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
) {
    /**
     * Reads the backup file into memory once so callers can validate and
     * later decrypt it without re-opening the URI. ContentResolver temporary
     * read grants (SAF OpenDocument) can lapse between the picker callback
     * and password dialog confirmation, which caused intermittent
     * "decrypt failed / wrong password" errors on first restore attempts.
     */
    suspend fun loadEncryptedBackupBytes(
        fileUri: Uri,
    ): ByteArray = withContext(Dispatchers.IO) {
        readEncryptedBackupBytes(fileUri)
    }

    suspend fun validateBackupBytes(
        encryptedBytes: ByteArray,
    ) = withContext(Dispatchers.IO) {
        diagnosticsLogger.info(
            TAG,
            "validate_backup_start bytes=${encryptedBytes.size} " +
                    "header=${encryptedBytes.headerPreviewHex()}",
        )
        try {
            backupCrypto.validateEncryptedBackupContainer(encryptedBytes)
            diagnosticsLogger.info(
                TAG,
                "validate_backup_ok bytes=${encryptedBytes.size}",
            )
        } catch (error: IllegalArgumentException) {
            diagnosticsLogger.warning(
                TAG,
                "validate_backup_incompatible bytes=${encryptedBytes.size} " +
                        "header=${encryptedBytes.headerPreviewHex()} reason=${error.message}",
                error,
            )
            // It says it is a backup, but its header doesn't hold together: damaged, not another file.
            if (BackupEnvelope.hasMagic(encryptedBytes)) throw DamagedBackupFileException(error)
            throw IncompatibleBackupFileException(
                message = error.message ?: "Selected file is not a compatible backup.",
                cause = error,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            // Non-IllegalArgument failures (e.g. a malformed buffer that
            // underflows past the size guards) surface to the user as a
            // generic "restore failed" rather than "incompatible", so log
            // them distinctly to tell the two paths apart while debugging.
            diagnosticsLogger.warning(
                TAG,
                "validate_backup_unexpected_error bytes=${encryptedBytes.size} " +
                        "header=${encryptedBytes.headerPreviewHex()}",
                error,
            )
            throw error
        }
    }

    /**
     * The keyring JSON of a container v4 file, exactly as peeked: untrusted
     * until [restoreBackupBytes] with its MK passes the payload tag. Null for a
     * v2/v3 file, which restores with a password instead.
     */
    suspend fun peekRestoreKeyring(
        encryptedBytes: ByteArray,
    ): String? = withContext(Dispatchers.IO) {
        if (backupCrypto.peekContainerVersion(encryptedBytes) != BackupCrypto.KEY_BACKUP_CONTAINER_VERSION) {
            return@withContext null
        }
        // Every exported v4 file has a keyring; one without is reserved for a later format.
        backupCrypto.peekKeyring(encryptedBytes)
            ?: throw IncompatibleBackupFileException("Backup file has no keyring.")
    }

    suspend fun restoreBackupBytes(
        encryptedBytes: ByteArray,
        password: String,
    ): BackupRestoreOutcome = withContext(Dispatchers.IO) {
        logRestoreStart(encryptedBytes)
        val passwordChars = password.toCharArray()
        // Nothing is written until the mutation below, so running out of heap before it
        // only fails this restore; decryption and decoding hold the most memory.
        val json = try {
            backupCrypto.decryptSnapshotJson(
                encryptedBytes = encryptedBytes,
                password = passwordChars,
            )
        } catch (error: OutOfMemoryError) {
            throw tooLargeForTheHeap("restore_backup_decrypt", error)
        } finally {
            passwordChars.fill(' ')
        }
        restoreSnapshot(validateSnapshotJson(json))
    }

    /** Container v4, under the backup master key [mk]; the caller zeroes it. */
    suspend fun restoreBackupBytes(
        encryptedBytes: ByteArray,
        mk: ByteArray,
    ): BackupRestoreOutcome = withContext(Dispatchers.IO) {
        logRestoreStart(encryptedBytes)
        // The MK is known right (mkCheck or the recovery slot passed), so a
        // payload that fails its tag or decompression is a damaged file.
        val json = try {
            val plaintext = backupCrypto.decryptWithKey(encryptedBytes = encryptedBytes, key = mk)
            try {
                plaintext.toString(Charsets.UTF_8)
            } finally {
                plaintext.fill(0)
            }
        } catch (error: OutOfMemoryError) {
            throw tooLargeForTheHeap("restore_backup_decrypt", error)
        } catch (error: IOException) {
            throw DamagedBackupFileException(error)
        }
        restoreSnapshot(validateSnapshotJson(json))
    }

    /**
     * Which device made a container v4 file and when, read under the [mk] the
     * unlock produced; writes nothing. Null for a backup that doesn't say
     * (made before 1.7b, or not readable as a snapshot: the restore says why).
     * A payload that fails its tag is [DamagedBackupFileException], as at restore.
     */
    suspend fun peekBackupDetails(
        encryptedBytes: ByteArray,
        mk: ByteArray,
    ): BackupDetails? = withContext(Dispatchers.IO) {
        val plaintext = try {
            backupCrypto.decryptWithKey(encryptedBytes = encryptedBytes, key = mk)
        } catch (error: OutOfMemoryError) {
            throw tooLargeForTheHeap("restore_backup_peek", error)
        } catch (error: IOException) {
            throw DamagedBackupFileException(error)
        }
        try {
            runCatching { BackupSnapshotJsonCodec.peekDetails(plaintext.toString(Charsets.UTF_8)) }
                .getOrNull()
                ?.takeIf { it.deviceName != null || it.deviceId != null }
        } finally {
            plaintext.fill(0)
        }
    }

    /**
     * The picked file's name as its provider gives it; null where it gives none, or fails
     * to: the name is only shown, and a provider that can't say it may still serve the file.
     */
    suspend fun documentDisplayName(fileUri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(fileUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val nameColumnIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameColumnIndex >= 0 && cursor.moveToFirst()) cursor.getString(nameColumnIndex) else null
            }
        }.getOrNull()
    }

    private fun logRestoreStart(encryptedBytes: ByteArray) {
        diagnosticsLogger.info(
            TAG,
            "restore_backup_start bytes=${encryptedBytes.size} " +
                    "expectedBackupPackage=$BACKUP_APP_PACKAGE_NAME installedPackage=${context.packageName}",
        )
    }

    /**
     * Decodes [json] and validates it as a restore would, writing nothing. Throws
     * [NewerBackupVersionException], [IllegalArgumentException] for a snapshot this app
     * refuses, or [IOException] for one it can't decode. Restore and the scheduled
     * backup's verify step share it.
     */
    internal fun validateSnapshotJson(json: String): ValidatedBackupSnapshot {
        // The snapshot decode + structural validation below throws
        // IllegalArgumentException (via require) for anything it considers
        // malformed; the UI maps every such failure to the generic
        // "incompatible backup" toast, hiding which specific invariant
        // tripped. Log the exact reason so a successfully-exported file that
        // is still rejected can be traced to its failing require().
        return try {
            val snapshotVersion = BackupSnapshotJsonCodec.peekSnapshotVersion(json)
                ?: throw IOException("Unable to decode the selected backup file.")
            diagnosticsLogger.info(
                TAG,
                "restore_backup_decrypted snapshotVersion=$snapshotVersion",
            )
            if (snapshotVersion > CURRENT_BACKUP_SNAPSHOT_VERSION) {
                throw NewerBackupVersionException("Backup snapshot version $snapshotVersion is newer.")
            }
            require(snapshotVersion >= MIN_SUPPORTED_BACKUP_SNAPSHOT_VERSION) {
                "Unsupported backup snapshot version: $snapshotVersion."
            }
            val snapshot = BackupSnapshotJsonCodec.decode(json)
                ?: throw IOException("Unable to decode the selected backup file.")
            snapshot.toValidatedSnapshot(expectedPackageName = BACKUP_APP_PACKAGE_NAME).also {
                diagnosticsLogger.info(TAG, "restore_backup_validated_ok")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: IllegalArgumentException) {
            diagnosticsLogger.warning(
                TAG,
                "restore_backup_rejected_as_incompatible reason=${error.message}",
                error,
            )
            throw error
        } catch (error: OutOfMemoryError) {
            throw tooLargeForTheHeap("restore_backup_decode", error)
        }
    }

    /**
     * Featherline JSON import: a plain export that [validateSnapshotJson] passed replaces the
     * data as a backup's restore does, with the same commit and follow-ups.
     */
    internal suspend fun restoreValidatedSnapshot(
        validatedSnapshot: ValidatedBackupSnapshot,
    ): BackupRestoreOutcome = withContext(Dispatchers.IO) {
        restoreSnapshot(validatedSnapshot)
    }

    // Restore's commit and its follow-ups, shared by a backup and a Featherline JSON import.
    private suspend fun restoreSnapshot(validatedSnapshot: ValidatedBackupSnapshot): BackupRestoreOutcome {

        // Reminders on screen stay for rescheduleAll below to reconcile with the
        // restored data: one still due stays, the rest go or are refreshed.
        // Past the commit the data is restored, so a failure from there on is a
        // failed follow-up, not a failed restore.
        var followUpFailed = false
        homeSnapshotRepository.runHomeDataMutation {
            // Startup reconciles if the process dies before rescheduleAll does. Null when the
            // mark can't be stored, and the restore goes ahead: a cold start runs a full pass anyway.
            // The gate is NonCancellable, so a CancellationException is the store's own failure too.
            val reconcileMark = try {
                medicationReminderScheduler.markReconcilePending()
            } catch (error: Exception) {
                diagnosticsLogger.warning(TAG, "restore_reconcile_mark_failed", error)
                null
            }
            try {
                databaseHolder.runTransaction { database ->
                    // Delete order: logs and group items (children) before medicines
                    // (parents) so the medicines table can be wiped without
                    // tripping the RESTRICT foreign-key constraint.
                    database.medicationLogDao().deleteAllEntries()
                    database.medicationGroupDao().deleteAllGroups()
                    database.medicineDao().deleteAll()
                    // Review metadata is durable user data restored below.
                    database.pkCalibrationDao().deleteAllMetadata()
                    database.bloodTestDao().deleteAllResults()
                    database.bloodTestDao().deleteAllPanels()
                    database.bloodTestDao().deleteAllCustomAnalytes()
                    database.userProfileDao().deleteProfile()
                    database.journalDao().deleteAllNotes()
                    database.journalDao().deleteAllTrackedDates()

                    if (validatedSnapshot.customBloodAnalytes.isNotEmpty()) {
                        database.bloodTestDao()
                            .insertCustomAnalytes(validatedSnapshot.customBloodAnalytes)
                    }
                    if (validatedSnapshot.bloodTestPanels.isNotEmpty()) {
                        database.bloodTestDao().insertPanels(validatedSnapshot.bloodTestPanels)
                    }
                    if (validatedSnapshot.bloodTestResults.isNotEmpty()) {
                        database.bloodTestDao().insertResults(validatedSnapshot.bloodTestResults)
                    }
                    if (validatedSnapshot.e2CalibrationMetadata.isNotEmpty()) {
                        database.pkCalibrationDao()
                            .insertMetadata(validatedSnapshot.e2CalibrationMetadata)
                    }
                    // Medicines must be written before any group item or log that
                    // references them; RESTRICT foreign keys would otherwise
                    // reject the insert. The validator already proved that every
                    // referenced medicineUuid is present in this list.
                    if (validatedSnapshot.medicines.isNotEmpty()) {
                        database.medicineDao().insertAll(validatedSnapshot.medicines)
                    }
                    if (validatedSnapshot.medicationGroups.isNotEmpty()) {
                        database.medicationGroupDao().insertGroups(validatedSnapshot.medicationGroups)
                    }
                    if (validatedSnapshot.medicationGroupItems.isNotEmpty()) {
                        database.medicationGroupDao()
                            .insertItems(validatedSnapshot.medicationGroupItems)
                    }
                    if (validatedSnapshot.medicationGroupScheduleTimes.isNotEmpty()) {
                        database.medicationGroupDao()
                            .insertScheduleTimes(validatedSnapshot.medicationGroupScheduleTimes)
                    }
                    if (validatedSnapshot.medicationGroupWeeklyDays.isNotEmpty()) {
                        database.medicationGroupDao()
                            .insertWeeklyDays(validatedSnapshot.medicationGroupWeeklyDays)
                    }
                    database.medicationGroupDao()
                        .insertRevisionsWithItems(validatedSnapshot.medicationGroupRevisions)
                    if (validatedSnapshot.medicationLogs.isNotEmpty()) {
                        database.medicationLogDao().insertEntries(validatedSnapshot.medicationLogs)
                    }
                    if (validatedSnapshot.trackedDates.isNotEmpty()) {
                        database.journalDao().insertTrackedDates(validatedSnapshot.trackedDates)
                    }
                    if (validatedSnapshot.notes.isNotEmpty()) {
                        database.journalDao().insertNotes(validatedSnapshot.notes)
                    }
                    database.userProfileDao().upsertProfile(validatedSnapshot.userProfile)
                }

                // Inside the mutation so its rebuild reads the restored chart
                // window option; nothing else rebuilds on an option write.
                try {
                    settingsRepository.restoreSettings(
                        darkModeOption = validatedSnapshot.settings.darkModeOption,
                        adaptiveColorEnabled = validatedSnapshot.settings.adaptiveColorEnabled,
                        pureBlackEnabled = validatedSnapshot.settings.pureBlackEnabled,
                        hazeBlurEnabled = validatedSnapshot.settings.hazeBlurEnabled,
                        classicNavigationBarEnabled = validatedSnapshot.settings.classicNavigationBarEnabled,
                        remindersEnabled = validatedSnapshot.settings.remindersEnabled,
                        reminderRepeats = validatedSnapshot.settings.reminderRepeats,
                        healthConnectWeightSyncEnabled =
                            validatedSnapshot.settings.healthConnectWeightSyncEnabled,
                        showArchivedGroupRecords = validatedSnapshot.settings.showArchivedGroupRecords,
                        hideReferenceRanges = validatedSnapshot.settings.hideReferenceRanges,
                        pkCalibrationIntroSeen = validatedSnapshot.settings.pkCalibrationIntroSeen,
                        appLanguageOption = validatedSnapshot.settings.appLanguageOption,
                        calibrationDefaultUnits = validatedSnapshot.settings.calibrationDefaultUnits,
                        homeE2DisplayUnit = validatedSnapshot.settings.homeE2DisplayUnit,
                        homeTDisplayUnit = validatedSnapshot.settings.homeTDisplayUnit,
                        hrtMode = validatedSnapshot.settings.hrtMode,
                        homeE2ChartWindowOption = validatedSnapshot.settings.homeE2ChartWindowOption,
                        lastSeenTimeZoneId = validatedSnapshot.settings.lastSeenTimeZoneId,
                        hideMedicationDetails = validatedSnapshot.settings.hideMedicationDetails,
                        groupNameCounter = validatedSnapshot.settings.groupNameCounter,
                        firstDayOfWeekOption = validatedSnapshot.settings.firstDayOfWeekOption,
                        stockNudgeEnabled = validatedSnapshot.settings.stockNudgeEnabled,
                        stockNudgeUserEnabled = validatedSnapshot.settings.stockNudgeUserEnabled,
                        homeCardLayout = validatedSnapshot.settings.homeCardLayout,
                    )
                } catch (error: Throwable) {
                    // The gate is NonCancellable, so a CancellationException is the write's
                    // own failure; rethrown, it would skip the follow-ups and report nothing.
                    followUpFailed = true
                    diagnosticsLogger.warning(TAG, "restore_settings_apply_failed", error)
                }
            } finally {
                // Committed or rolled back, before rescheduleAll below, so it may settle the mark.
                reconcileMark?.committed()
            }
        }

        // Past the commit, a cancel (the restore runs on viewModelScope) must not skip
        // these: restored plans would get no alarms until the next cold start. So a CancellationException in here is a step's own failure, not
        // the caller's, and is caught like any other; rethrown, it would skip the rest.
        withContext(NonCancellable) {
            // Restore REPLACES the default appearance wholesale, including hue, saturation
            // and balance from the backup (or Defaults via the legacy mirror for
            // pre-customization backups). appWidgetIds are not stable across devices,
            // so only the default entry travels in the backup.
            //
            // Validation already hard-failed any malformed appearance payload before
            // the commit above; only the DataStore IO apply here is best-effort, so a
            // write failure must not sink an otherwise-successful restore.
            try {
                widgetAppearanceRepository.setDefault(
                    validatedSnapshot.settings.widgetAppearance
                        ?: legacyWidgetAppearance(
                            contentScale = validatedSnapshot.settings.widgetContentScale,
                            backgroundAlpha = validatedSnapshot.settings.widgetBackgroundAlpha,
                            darkMode = validatedSnapshot.settings.widgetDarkModeOption,
                        )
                )
            } catch (error: Throwable) {
                followUpFailed = true
                diagnosticsLogger.warning(
                    TAG,
                    "restore_widget_appearance_apply_failed",
                    error,
                )
            }

            // Skips were of this phone's doses; before the pass, so it arms a restored dose's
            // remaining alerts. Lost to a death before it, a skip only keeps a dose quiet.
            try {
                medicationReminderScheduler.clearSkips()
            } catch (error: Throwable) {
                followUpFailed = true
                diagnosticsLogger.warning(
                    TAG,
                    "restore_skip_clear_failed",
                    error,
                )
            }
            // Reminder rescheduling is a best-effort side effect — the data is
            // already committed. Surfacing a failure here as a generic
            // exception caused "restore failed" toasts even when the user's
            // data had been restored successfully. The reconcile marked above
            // stays pending, so startup runs it on the next app launch.
            // Through the capability reconcile: a restored switch on, on a phone without
            // notification access, is turned off (B11). And every reminder on screen is
            // reposted, so none keeps the old language or Hide medication details (B3).
            try {
                reminderCapabilityReconciler.reconcile(
                    reason = "backup_restore",
                    forceReschedule = true,
                    repostShown = true,
                )
            } catch (error: Throwable) {
                followUpFailed = true
                diagnosticsLogger.warning(
                    TAG,
                    "restore_reminder_reschedule_failed",
                    error,
                )
            }
            // The app is already in the foreground, so a restored sync flag would
            // otherwise wait for the next onStart. Fire-and-forget; it never throws.
            // The restored weight must give way to HC's, however recent the last sync.
            healthConnectCapabilityReconciler.requestReconcile("backup_restore", sync = true)
        }
        return if (followUpFailed) BackupRestoreOutcome.FOLLOW_UP_FAILED else BackupRestoreOutcome.RESTORED
    }

    private companion object {
        private const val TAG = "BackupRestoreService"
    }

    private fun readEncryptedBackupBytes(
        fileUri: Uri,
    ): ByteArray {
        // Read once with the temporary grant from the SAF picker — no
        // persistable permission needed. (Persisting here without ever
        // releasing would leak document grants on every restore attempt
        // and could eventually hit the system's per-app grant cap.)
        //
        // Bound the read: a mis-selected or hostile file (e.g. a multi-gigabyte
        // video) would otherwise be pulled fully into memory by readBytes()
        // before any structural size limit applies, OOMing the restore.
        return try {
            context.contentResolver.openInputStream(fileUri)
                ?.use { inputStream ->
                    readBoundedBytes(
                        inputStream = inputStream,
                        maxBytes = MAX_ENCRYPTED_BACKUP_BYTES,
                        acceptsPrefix = BackupEnvelope::hasMagic,
                        prefixLength = BackupEnvelope.MAGIC_BYTES.size,
                    )
                }
                ?: throw IOException("Unable to open the selected backup file.")
        } catch (error: OutOfMemoryError) {
            // The cap bounds the file, not the heap: the buffer grows by doubling and is
            // copied once more at the end. ponytail: validation isn't caught; it copies
            // less than this read held.
            throw tooLargeForTheHeap("load_backup", error)
        }
    }

    // The buffers that ran out are garbage once the error unwinds, so the app carries on.
    // A plain IOException: the file may be fine, this device just can't hold it.
    private fun tooLargeForTheHeap(
        step: String,
        error: OutOfMemoryError,
    ): IOException {
        diagnosticsLogger.warning(TAG, "${step}_out_of_memory", error)
        return IOException("Selected backup file is too large to restore on this device.", error)
    }
}

/**
 * Reads [inputStream] fully but rejects input larger than [maxBytes] without
 * first buffering the whole stream, so an oversized selection cannot exhaust
 * memory before the size limit applies. Input whose first [prefixLength] bytes
 * [acceptsPrefix] refuses is rejected after reading only those, so a file of
 * another kind isn't buffered at all.
 *
 * Throws [IncompatibleBackupFileException] for input that isn't a backup, and a
 * plain [IOException] for one over the cap, which the app can't restore.
 */
// The encrypted container is a gzip-compressed JSON snapshot whose
// uncompressed size BackupEnvelope already caps at 128 MiB. This upper
// bound on the on-disk container leaves headroom while still rejecting
// an absurd file before it is pulled into memory.
internal const val MAX_ENCRYPTED_BACKUP_BYTES = 192L * 1024L * 1024L

internal fun readBoundedBytes(
    inputStream: InputStream,
    maxBytes: Long,
    acceptsPrefix: (ByteArray) -> Boolean = { true },
    prefixLength: Int = 0,
): ByteArray {
    val prefix = ByteArray(prefixLength)
    var prefixRead = 0
    while (prefixRead < prefix.size) {
        val bytesRead = inputStream.read(prefix, prefixRead, prefix.size - prefixRead)
        if (bytesRead == -1) break
        prefixRead += bytesRead
    }
    if (!acceptsPrefix(prefix.copyOf(prefixRead))) {
        throw IncompatibleBackupFileException("Selected file is not a backup.")
    }
    val buffer = ByteArrayOutputStream()
    // The whole prefix and its full size, though the stream may have ended before it: right
    // only because the one caller's acceptsPrefix (BackupEnvelope::hasMagic) refuses a short
    // prefix above. A caller whose predicate accepts one would get zeros appended here.
    buffer.write(prefix)
    val chunk = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = prefix.size.toLong()
    while (true) {
        val bytesRead = inputStream.read(chunk)
        if (bytesRead == -1) break
        total += bytesRead
        if (total > maxBytes) {
            throw IOException("Selected backup file exceeds the maximum supported size.")
        }
        buffer.write(chunk, 0, bytesRead)
    }
    return buffer.toByteArray()
}

internal fun BackupSnapshot.toValidatedSnapshot(
    expectedPackageName: String,
): ValidatedBackupSnapshot {
    require(snapshotVersion in MIN_SUPPORTED_BACKUP_SNAPSHOT_VERSION..CURRENT_BACKUP_SNAPSHOT_VERSION) {
        "Unsupported backup snapshot version: $snapshotVersion."
    }
    require(app.packageName == expectedPackageName) {
        "Backup file was created for ${app.packageName}, not $expectedPackageName."
    }

    val validatedSettings = settings.toValidatedSettings()
    val validatedUserProfile = userProfile.toValidatedEntity(exportedAtEpochMillis)
    val customAnalytesByUuid = linkedMapOf<String, CustomBloodAnalyteEntity>()
    val normalizedCustomPairs = mutableSetOf<Pair<String, String>>()
    customBloodAnalytes.forEach { analyte ->
        val entity = analyte.toValidatedEntity()
        require(customAnalytesByUuid.put(entity.uuid, entity) == null) {
            "Duplicate custom analyte UUID ${entity.uuid} in backup."
        }
        require(normalizedCustomPairs.add(entity.normalizedName to entity.normalizedUnitLabel)) {
            "Duplicate custom analyte name/unit pair in backup."
        }
    }

    // pinnedOrder is only a sort key, not a uniqueness invariant: its index is
    // non-unique and observePinnedTrackedDates breaks ties deterministically
    // (dateIso, createdAtEpochMillis, uuid). Pin-on-create assigns max+1, but a
    // future reorder/unpin can legitimately leave two rows sharing an order, so
    // rejecting duplicates here would make the app's own export un-restorable.
    // Tolerate duplicate orders; only the UUID primary key must be unique.
    val trackedDateEntities = mutableListOf<TrackedDateEntity>()
    val seenTrackedDateUuids = mutableSetOf<String>()
    trackedDates.forEach { trackedDate ->
        val entity = trackedDate.toValidatedEntity()
        require(seenTrackedDateUuids.add(entity.uuid)) {
            "Duplicate tracked date UUID ${entity.uuid} in backup."
        }
        trackedDateEntities += entity
    }

    val noteEntities = mutableListOf<NoteEntity>()
    val seenNoteUuids = mutableSetOf<String>()
    val seenNoteDates = mutableSetOf<String>()
    notes.forEach { note ->
        val entity = note.toValidatedEntity()
        require(seenNoteUuids.add(entity.uuid)) {
            "Duplicate note UUID ${entity.uuid} in backup."
        }
        require(seenNoteDates.add(entity.dateIso)) {
            "Duplicate note date ${entity.dateIso} in backup."
        }
        noteEntities += entity
    }

    // Validate medicines before any item/log so the FK-validation set is
    // known up front. Restored medicines preserve their original UUIDs so
    // foreign keys from items and logs land on the right rows.
    val medicineEntities = mutableListOf<MedicineEntity>()
    val seenMedicineUuids = mutableSetOf<String>()
    val seenMedicineIdentityKeys = mutableSetOf<String>()
    medicines.forEach { medicine ->
        val entity = medicine.toValidatedEntity()
        require(seenMedicineUuids.add(entity.uuid)) {
            "Duplicate medicine UUID ${entity.uuid} in backup."
        }
        require(seenMedicineIdentityKeys.add(entity.identityKey)) {
            "Duplicate medicine identity ${entity.identityKey} in backup."
        }
        medicineEntities += entity
    }
    // Only now, with the file's own names and keys checked as they were written.
    val medicineNamesByUuid = namesInNfc(medicineEntities.map { entity ->
        StoredMedicineName(
            uuid = entity.uuid,
            createdAtEpochMillis = entity.createdAtEpochMillis,
            customName = entity.customMedicationName,
            displayName = entity.displayName,
            identityKey = entity.identityKey,
        )
    }).associateBy(StoredMedicineName::uuid)
    medicineEntities.replaceAll { entity ->
        val names = medicineNamesByUuid[entity.uuid] ?: return@replaceAll entity
        entity.copy(
            customMedicationName = names.customName,
            customMedicationNameNormalized = names.customName?.let(::normalizeCustomMedicationName),
            displayName = names.displayName,
            identityKey = names.identityKey,
        )
    }
    val medicineEntitiesByUuid = medicineEntities.associateBy(MedicineEntity::uuid)
    val medicinePreparationTypesByUuid = medicineEntitiesByUuid.mapValues { (_, entity) ->
        requireEnumName<MedicinePreparationType>(
            entity.preparationType,
            "medicine ${entity.uuid} preparation type",
        )
    }

    val groupEntities = mutableListOf<MedicationGroupEntity>()
    val groupItemEntities = mutableListOf<MedicationGroupItemEntity>()
    val groupScheduleTimeEntities = mutableListOf<MedicationGroupScheduleTimeEntity>()
    val groupWeeklyDayEntities = mutableListOf<MedicationGroupWeeklyDayEntity>()
    val groupRevisions = mutableListOf<MedicationGroupRevisionWithItemsEntity>()
    val seenGroupUuids = mutableSetOf<String>()
    // A slot and an item keep their IDs across their plan's revisions, and are no other plan's.
    val itemGroupByUuid = mutableMapOf<String, String>()
    val scheduleTimeGroupByUuid = mutableMapOf<String, String>()
    val zoneId = ZoneId.systemDefault()

    /** The schedule's type and weekdays, once it is one that the app can read. */
    fun validated(
        group: BackupMedicationGroupSnapshot,
        schedule: BackupMedicationGroupScheduleSnapshot,
        medications: List<BackupMedicationGroupItemSnapshot>,
    ): Pair<MedicationGroupScheduleType, List<Int>> {
        val scheduleType = requireEnumName<MedicationGroupScheduleType>(
            schedule.type,
            "medication group schedule type",
        )
        require(medications.isNotEmpty()) {
            "Medication group ${group.uuid} must contain at least one medication."
        }
        require(schedule.interval > 0) {
            "Medication group ${group.uuid} must have a positive schedule interval."
        }
        // The start date picker offers 1900 to 2100, and every other writer takes today (the
        // device clock) or an existing start.
        require(schedule.sinceEpochDay in BackupDates.start.toEpochDay()..BackupDates.endInclusive.toEpochDay()) {
            "Medication group ${group.uuid} has an impossible start date."
        }
        require(schedule.times.isNotEmpty()) {
            "Medication group ${group.uuid} must contain at least one schedule time."
        }

        val weeklyDays = schedule.weeklyDaysOfWeek.distinct().sorted()
        when (scheduleType) {
            MedicationGroupScheduleType.DAILY -> require(weeklyDays.isEmpty()) {
                "Daily medication groups must not include weekly days."
            }

            MedicationGroupScheduleType.WEEKLY -> require(weeklyDays.isNotEmpty()) {
                "Weekly medication groups must include at least one weekday."
            }
        }
        weeklyDays.forEach { dayOfWeek ->
            DayOfWeek.of(dayOfWeek)
        }
        return scheduleType to weeklyDays
    }

    fun slotsOf(
        group: BackupMedicationGroupSnapshot,
        groupUuid: String,
        schedule: BackupMedicationGroupScheduleSnapshot,
    ): List<MedicationGroupScheduleTimeEntity> {
        val seenHere = mutableSetOf<String>()
        return schedule.times.mapIndexed { index, time ->
            val scheduleTimeUuid = time.uuid
                ?.parseUuid("medication group schedule time UUID")
                ?.toString()
                ?: UUID.randomUUID().toString()
            require(seenHere.add(scheduleTimeUuid) && scheduleTimeGroupByUuid.getOrPut(scheduleTimeUuid) { groupUuid } == groupUuid) {
                "Duplicate medication group schedule time UUID $scheduleTimeUuid in backup."
            }
            // An impossible time fails every read of the plan, so Home never loads.
            require(time.hourOfDay in 0..23 && time.minuteOfHour in 0..59) {
                "Medication group ${group.uuid} has an impossible dose time."
            }
            val effectiveFromLocalIso = (
                time.effectiveFromLocalIso?.let(LocalDateTime::parse)
                    ?: if (group.includePastScheduledSlots) {
                        LocalDate.ofEpochDay(schedule.sinceEpochDay).atStartOfDay()
                    } else {
                        Instant.ofEpochMilli(group.createdAtEpochMillis).atZone(zoneId).toLocalDateTime()
                    }
                ).requireBackupDate("medication group ${group.uuid} slot start").toString()
            MedicationGroupScheduleTimeEntity(
                uuid = scheduleTimeUuid,
                groupUuid = groupUuid,
                sortOrder = index,
                hourOfDay = time.hourOfDay,
                minuteOfHour = time.minuteOfHour,
                effectiveFromLocalIso = effectiveFromLocalIso,
            )
        }
    }

    fun itemsOf(
        group: BackupMedicationGroupSnapshot,
        groupUuid: String,
        medications: List<BackupMedicationGroupItemSnapshot>,
        isLatest: Boolean,
    ): List<MedicationGroupItemEntity> {
        // Rows of one signature (MedicationSignature) add up to one dose; past Int.MAX the sum
        // wraps, and Home throws while Plan, Batch Add and the reminder pass never return.
        val countTotalsBySignature = mutableMapOf<List<Any?>, Long>()
        val seenHere = mutableSetOf<String>()
        return medications.mapIndexed { index, medication ->
            val itemUuid = medication.uuid.parseUuid("medication group item UUID").toString()
            require(seenHere.add(itemUuid) && itemGroupByUuid.getOrPut(itemUuid) { groupUuid } == groupUuid) {
                "Duplicate medication group item UUID $itemUuid in backup."
            }
            require(medication.count > 0) {
                "Medication group item ${medication.uuid} must have a positive count."
            }
            val validatedMedication = medication.toValidatedItemData(
                fieldPrefix = "medication group item ${medication.uuid}",
                medicinePreparationTypesByUuid = medicinePreparationTypesByUuid,
            )
            val signatureKey = if (validatedMedication.applicationType == MedicationApplicationType.PATCH_OFF) {
                listOf(MedicationApplicationType.PATCH_OFF)
            } else {
                with(validatedMedication) {
                    listOf(
                        medicineUuid,
                        applicationType,
                        doseInstructionKind,
                        tabletFractionNumerator,
                        tabletFractionDenominator,
                        doseVolumeMl,
                        doseWeightGrams,
                    )
                }
            }
            val countTotal = countTotalsBySignature.getOrDefault(signatureKey, 0L) + medication.count
            require(countTotal <= Int.MAX_VALUE) {
                "Medication group ${group.uuid} has a dose count past ${Int.MAX_VALUE}."
            }
            countTotalsBySignature[signatureKey] = countTotal
            if (validatedMedication.medicineUuid != null) {
                val referenced = medicineEntitiesByUuid[validatedMedication.medicineUuid]
                require(referenced?.importedFromExternalTracker != true) {
                    "Medication group item ${medication.uuid} references imported medicine " +
                            "${validatedMedication.medicineUuid}."
                }
            }
            // Active groups must not reference archived medicines — the active
            // catalog would otherwise show an archived row that cannot be
            // re-selected without unarchiving. Skip the check for PATCH_OFF
            // (medicineUuid == null) and for groups that are themselves
            // archived (history-only).
            // What an active group asked for before a change is history too.
            if (
                isLatest &&
                group.archivedAtEpochMillis == null &&
                validatedMedication.medicineUuid != null
            ) {
                val referenced = medicineEntitiesByUuid[validatedMedication.medicineUuid]
                require(referenced?.archivedAtEpochMillis == null) {
                    "Active medication group ${group.uuid} references archived medicine " +
                            "${validatedMedication.medicineUuid}."
                }
            }
            MedicationGroupItemEntity(
                uuid = itemUuid,
                groupUuid = groupUuid,
                sortOrder = index,
                count = medication.count,
                medicineUuid = validatedMedication.medicineUuid,
                applicationType = validatedMedication.applicationType.name,
                doseInstructionKind = validatedMedication.doseInstructionKind.name,
                tabletFractionNumerator = validatedMedication.tabletFractionNumerator,
                tabletFractionDenominator = validatedMedication.tabletFractionDenominator,
                doseVolumeMl = validatedMedication.doseVolumeMl,
                doseWeightGrams = validatedMedication.doseWeightGrams,
                gelApplicationArea = validatedMedication.gelApplicationArea.name,
                patchWearHours = medication.patchWearHours.requireValidPatchWear(
                    validatedMedication.applicationType,
                    "medication group item $itemUuid",
                ),
                isSubcutaneous = medication.isSubcutaneous,
            )
        }
    }

    // Two slots at one time are one dose, as the editor has it (PlanTimeline): kept as the first,
    // from the earlier start, with the other's records. Only a hand-edited file holds them.
    val keptSlotUuids = mutableMapOf<String, String>()
    fun List<MedicationGroupScheduleTimeEntity>.onePerTime() =
        groupBy { slot -> slot.hourOfDay to slot.minuteOfHour }.map { (_, slots) ->
            slots.drop(1).forEach { slot -> keptSlotUuids[slot.uuid] = slots.first().uuid }
            slots.first().copy(
                effectiveFromLocalIso = slots.minOf { slot -> LocalDateTime.parse(slot.effectiveFromLocalIso) }.toString(),
            )
        }

    medicationGroups.forEach { group ->
        val groupUuid = group.uuid.parseUuid("medication group UUID").toString()
        require(seenGroupUuids.add(groupUuid)) {
            "Duplicate medication group UUID $groupUuid in backup."
        }
        val colorKey = requireEnumName<MedicationGroupColorKey>(
            group.colorKey,
            "medication group color",
        )
        require(group.name.trim().isNotEmpty()) {
            "Medication group name must not be blank."
        }
        val (scheduleType, weeklyDays) = validated(group, group.schedule, group.medications)
        val archivedAtLocalIso = (
            group.archivedAtLocalIso?.let(LocalDateTime::parse)
                ?: group.archivedAtEpochMillis?.let { archivedAtEpochMillis ->
                    Instant.ofEpochMilli(archivedAtEpochMillis).atZone(zoneId).toLocalDateTime()
                }
            )?.requireBackupDate("medication group ${group.uuid} archive time")?.toString()
        val replacedByGroupUuid = group.replacedByGroupUuid
            ?.parseUuid("medication group replaced-by UUID")
            ?.toString()
        val recreatedFromGroupUuid = group.recreatedFromGroupUuid
            ?.parseUuid("medication group recreated-from UUID")
            ?.toString()

        groupEntities += MedicationGroupEntity(
            uuid = groupUuid,
            name = group.name.trim(),
            colorKey = colorKey.name,
            notificationsEnabled = group.notificationsEnabled,
            scheduleType = scheduleType.name,
            scheduleInterval = group.schedule.interval,
            scheduleSinceEpochDay = group.schedule.sinceEpochDay,
            createdAtEpochMillis = group.createdAtEpochMillis,
            updatedAtEpochMillis = group.updatedAtEpochMillis,
            archivedAtEpochMillis = group.archivedAtEpochMillis,
            archivedAtLocalIso = archivedAtLocalIso,
            includePastScheduledSlots = group.includePastScheduledSlots,
            replacedByGroupUuid = replacedByGroupUuid,
            recreatedFromGroupUuid = recreatedFromGroupUuid,
            dayEndsAtFourAm = group.dayEndsAtFourAm,
        )
        groupScheduleTimeEntities += slotsOf(group, groupUuid, group.schedule).onePerTime()
        groupWeeklyDayEntities += weeklyDays.map { dayOfWeek ->
            MedicationGroupWeeklyDayEntity(
                groupUuid = groupUuid,
                dayOfWeek = DayOfWeek.of(dayOfWeek).value,
            )
        }
        groupItemEntities += itemsOf(group, groupUuid, group.medications, isLatest = true)
        groupRevisions += group.earlierRevisions.mapIndexed { index, earlier ->
            val (earlierType, earlierWeeklyDays) = validated(group, earlier.schedule, earlier.medications)
            revisionEntity(
                groupUuid = groupUuid,
                position = index,
                until = LocalDateTime.parse(earlier.untilLocalIso)
                    .requireBackupDate("medication group ${group.uuid} change time"),
                scheduleType = earlierType.name,
                scheduleInterval = earlier.schedule.interval,
                scheduleSinceEpochDay = earlier.schedule.sinceEpochDay,
                weeklyDays = earlierWeeklyDays,
                dayEndsAtFourAm = earlier.dayEndsAtFourAm ?: group.dayEndsAtFourAm,
                items = itemsOf(group, groupUuid, earlier.medications, isLatest = false),
                scheduleTimes = slotsOf(group, groupUuid, earlier.schedule).onePerTime(),
            )
        }
    }

    val validGroupUuids = groupEntities.mapTo(mutableSetOf(), MedicationGroupEntity::uuid)
    val changedGroupUuids = groupRevisions.mapTo(mutableSetOf()) { it.revision.groupUuid }
    val slotUuids = (groupScheduleTimeEntities + groupRevisions.flatMap { it.scheduleTimes.map(MedicationGroupRevisionScheduleTimeEntity::scheduleTime) })
        .mapTo(mutableSetOf(), MedicationGroupScheduleTimeEntity::uuid)
    val logEntities = mutableListOf<MedicationLogEntryEntity>()
    val seenLogUuids = mutableSetOf<String>()
    val seenLogImportKeys = mutableSetOf<Pair<String, String>>()
    medicationLogs.forEach { log ->
        val logUuid = log.uuid.parseUuid("medication log UUID").toString()
        require(seenLogUuids.add(logUuid)) {
            "Duplicate medication log UUID $logUuid in backup."
        }
        val logImportKey = validateImportPair(
            sourceApp = log.importSourceApp,
            externalId = log.importExternalId,
            label = "medication log ${log.uuid}",
        )
        if (logImportKey != null) {
            require(seenLogImportKeys.add(logImportKey)) {
                "Duplicate medication log import provenance ${logImportKey.first}/${logImportKey.second}."
            }
        }
        require(log.count > 0) {
            "Medication log ${log.uuid} must have a positive count."
        }
        requireZoneId(log.appliedAtTimeZoneId, "medication log time zone")
        val sourceGroupUuid =
            log.sourceGroupUuid?.parseUuid("medication log source group UUID")?.toString()
        if (sourceGroupUuid != null) {
            require(sourceGroupUuid in validGroupUuids) {
                "Grouped medication logs must reference a restored medication group."
            }
        }
        val validatedMedication = log.toValidatedLogData(
            fieldPrefix = "medication log ${log.uuid}",
            medicinePreparationTypesByUuid = medicinePreparationTypesByUuid,
        )
        if (logImportKey != null) {
            val medicineUuid = validatedMedication.medicineUuid
            if (medicineUuid == null) {
                require(validatedMedication.applicationType == MedicationApplicationType.PATCH_OFF) {
                    "Imported medication log ${log.uuid} without a medicine must be PATCH_OFF."
                }
            } else {
                require(medicineEntitiesByUuid[medicineUuid]?.importedFromExternalTracker == true) {
                    "Imported medication log ${log.uuid} must reference an imported medicine."
                }
            }
        }
        val scheduledForIso = log.scheduledForIso?.let { value ->
            LocalDateTime.parse(value).requireBackupDate("medication log ${log.uuid} dose time")
            value
        }
        val scheduledFor = scheduledForIso?.let(LocalDateTime::parse)
        val scheduleTimeUuid = log.scheduleTimeUuid
            ?.parseUuid("medication log schedule time UUID")
            ?.toString()
        val resolvedScheduleTimeUuid = scheduleTimeUuid ?: if (
            sourceGroupUuid != null &&
            scheduledFor != null &&
            // Which slot had that time then, only the time says (PlanTimeline.isFor).
            sourceGroupUuid !in changedGroupUuids
        ) {
            groupScheduleTimeEntities
                .filter { scheduleTime ->
                    scheduleTime.groupUuid == sourceGroupUuid &&
                            scheduleTime.hourOfDay == scheduledFor.hour &&
                            scheduleTime.minuteOfHour == scheduledFor.minute
                }
                .singleOrNull()
                ?.uuid
        } else {
            null
        }
        if (scheduleTimeUuid != null) {
            require(
                sourceGroupUuid != null &&
                        scheduledFor != null &&
                        scheduleTimeGroupByUuid[scheduleTimeUuid] == sourceGroupUuid
            ) {
                "Medication log ${log.uuid} references a schedule time outside its source group."
            }
        }
        log.equivalentE2Mg?.requirePositiveFinite("medication log estradiol-equivalent dose")
        logEntities += MedicationLogEntryEntity(
            uuid = logUuid,
            category = validatedMedication.category.name,
            medicineUuid = validatedMedication.medicineUuid,
            applicationType = validatedMedication.applicationType.name,
            doseInstructionKind = validatedMedication.doseInstructionKind.name,
            tabletFractionNumerator = validatedMedication.tabletFractionNumerator,
            tabletFractionDenominator = validatedMedication.tabletFractionDenominator,
            doseVolumeMl = validatedMedication.doseVolumeMl,
            doseWeightGrams = validatedMedication.doseWeightGrams,
            equivalentE2Mg = log.equivalentE2Mg,
            doseAmountDelta = log.doseAmountDelta,
            patchWearHours = log.patchWearHours.requireValidPatchWear(
                validatedMedication.applicationType,
                "medication log ${log.uuid}",
            ),
            sourceGroupUuid = sourceGroupUuid,
            scheduleTimeUuid = resolvedScheduleTimeUuid?.let { uuid ->
                if (uuid in slotUuids) uuid else keptSlotUuids.getValue(uuid)
            },
            appliedAtEpochMillis = log.appliedAtEpochMillis,
            appliedAtTimeZoneId = log.appliedAtTimeZoneId,
            scheduledForIso = scheduledForIso,
            count = log.count,
            gelApplicationArea = validatedMedication.gelApplicationArea.name,
            importSourceApp = logImportKey?.first,
            importExternalId = logImportKey?.second,
            patchRemovedAtEpochMillis = log.patchRemovedAtEpochMillis?.also { removedAt ->
                require(
                    isValidPatchRemoval(
                        validatedMedication.applicationType,
                        Instant.ofEpochMilli(log.appliedAtEpochMillis),
                        Instant.ofEpochMilli(removedAt),
                    )
                ) { "Medication log ${log.uuid} has an invalid patch removal time." }
            },
            isSubcutaneous = log.isSubcutaneous,
            patchEndImported = log.patchEndImported.takeIf {
                logImportKey != null && validatedMedication.applicationType == MedicationApplicationType.PATCH_ON
            },
        )
    }

    val panelEntities = mutableListOf<BloodTestPanelEntity>()
    val resultEntities = mutableListOf<BloodTestResultEntity>()
    val calibrationMetadataEntities = mutableListOf<E2CalibrationMetadataEntity>()
    val seenPanelUuids = mutableSetOf<String>()
    val seenResultUuids = mutableSetOf<String>()
    val seenPanelImportKeys = mutableSetOf<Pair<String, Long>>()
    val seenResultImportKeys = mutableSetOf<Pair<String, String>>()
    bloodTestPanels.forEach { panel ->
        val panelUuid = panel.uuid.parseUuid("blood test panel UUID").toString()
        require(seenPanelUuids.add(panelUuid)) {
            "Duplicate blood test panel UUID $panelUuid in backup."
        }
        val panelImportKey = validatePanelImportPair(
            sourceApp = panel.importSourceApp,
            panelKey = panel.importPanelKey,
            label = "blood test panel ${panel.uuid}",
        )
        if (panelImportKey != null) {
            require(seenPanelImportKeys.add(panelImportKey)) {
                "Duplicate blood test panel import provenance ${panelImportKey.first}/${panelImportKey.second}."
            }
        }
        requireZoneId(panel.collectedAtTimeZoneId, "blood test panel time zone")
        require(panel.results.isNotEmpty()) {
            "Blood test panel ${panel.uuid} must contain at least one result."
        }
        panelEntities += BloodTestPanelEntity(
            uuid = panelUuid,
            collectedAtInstantEpochMillis = panel.collectedAtInstantEpochMillis,
            collectedAtTimeZoneId = panel.collectedAtTimeZoneId,
            notes = panel.notes?.trim()?.takeUnless(String::isEmpty),
            timeSinceLastEstradiolDoseMillis = panel.timeSinceLastEstradiolDoseMillis,
            timeSinceLastTestosteroneDoseMillis = panel.timeSinceLastTestosteroneDoseMillis,
            createdAtEpochMillis = panel.createdAtEpochMillis,
            updatedAtEpochMillis = panel.updatedAtEpochMillis,
            importSourceApp = panelImportKey?.first,
            importPanelKey = panelImportKey?.second,
        )

        val seenBuiltinAnalytes = mutableSetOf<String>()
        val seenCustomAnalytes = mutableSetOf<String>()
        panel.results.forEach { result ->
            val resultUuid = result.uuid.parseUuid("blood test result UUID").toString()
            require(seenResultUuids.add(resultUuid)) {
                "Duplicate blood test result UUID $resultUuid in backup."
            }
            val resultImportKey = validateImportPair(
                sourceApp = result.importSourceApp,
                externalId = result.importExternalId,
                label = "blood test result ${result.uuid}",
            )
            if (resultImportKey != null) {
                require(seenResultImportKeys.add(resultImportKey)) {
                    "Duplicate blood test result import provenance ${resultImportKey.first}/${resultImportKey.second}."
                }
            }
            require(result.value.isFinite()) {
                "Blood test result ${result.uuid} value must be finite."
            }
            require(result.canonicalValue.isFinite()) {
                "Blood test result ${result.uuid} canonical value must be finite."
            }
            val hasBuiltinAnalyte = result.builtinAnalyteKey != null
            val hasCustomAnalyte = result.customAnalyteUuid != null
            require(hasBuiltinAnalyte xor hasCustomAnalyte) {
                "Blood test result ${result.uuid} must reference exactly one analyte."
            }

            val builtinAnalyteKey = if (hasBuiltinAnalyte) {
                val analyteKey =
                    checkNotNull(BloodAnalyteKey.fromStorageValue(result.builtinAnalyteKey)) {
                        "Unsupported built-in blood analyte key ${result.builtinAnalyteKey}."
                    }
                val unitKey = checkNotNull(BloodUnitKey.fromStorageValue(result.unitSnapshot)) {
                    "Unsupported built-in blood unit ${result.unitSnapshot}."
                }
                val choice = AllowedAnalyteUnit.of(analyteKey, unitKey)
                require(seenBuiltinAnalytes.add(choice.analyte.storageValue)) {
                    "Blood test panel ${panel.uuid} contains duplicate built-in analyte ${choice.analyte.storageValue}."
                }
                val expectedCanonicalValue = BloodTestCatalog.toCanonical(
                    analyteKey = choice.analyte,
                    value = result.value,
                    unit = choice.unit,
                )
                require(closeEnough(expectedCanonicalValue, result.canonicalValue)) {
                    "Blood test result ${result.uuid} has an inconsistent canonical value."
                }
                analyteKey
            } else {
                val customAnalyteUuid = result.customAnalyteUuid
                    .parseUuid("blood test custom analyte UUID")
                    .toString()
                val customAnalyte = checkNotNull(customAnalytesByUuid[customAnalyteUuid]) {
                    "Blood test result ${result.uuid} references a missing custom analyte."
                }
                require(seenCustomAnalytes.add(customAnalyteUuid)) {
                    "Blood test panel ${panel.uuid} contains duplicate custom analyte $customAnalyteUuid."
                }
                // Up to case: before 1.6.0, adding an archived analyte again could change its unit's.
                require(
                    normalizeAnalyteField(result.unitSnapshot.toNfc()) ==
                        normalizeAnalyteField(customAnalyte.unitLabel.toNfc())
                ) {
                    "Blood test result ${result.uuid} has a unit that does not match its custom analyte."
                }
                require(closeEnough(result.value, result.canonicalValue)) {
                    "Custom blood test result ${result.uuid} must store its canonical value unchanged."
                }
                null
            }

            resultEntities += BloodTestResultEntity(
                uuid = resultUuid,
                panelUuid = panelUuid,
                createdAtEpochMillis = result.createdAtEpochMillis,
                displayOrder = result.displayOrder,
                builtinAnalyteKey = result.builtinAnalyteKey,
                customAnalyteUuid = result.customAnalyteUuid,
                value = result.value,
                unitSnapshot = customAnalytesByUuid[result.customAnalyteUuid]?.unitLabel?.toNfc()
                    ?: result.unitSnapshot,
                canonicalValue = result.canonicalValue,
                importSourceApp = resultImportKey?.first,
                importExternalId = resultImportKey?.second,
            )
            result.toValidatedCalibrationMetadata(
                resultUuid = resultUuid,
                isCalibratedAnalyte = builtinAnalyteKey in CalibratedAnalyteKeys,
            )?.let(calibrationMetadataEntities::add)
        }
    }

    val analyteNamesByUuid = namesInNfc(customAnalytesByUuid.values.map { entity ->
        StoredAnalyteName(
            uuid = entity.uuid,
            createdAtEpochMillis = entity.createdAtEpochMillis,
            name = entity.name,
            unitLabel = entity.unitLabel,
            normalizedName = entity.normalizedName,
            normalizedUnitLabel = entity.normalizedUnitLabel,
        )
    }).associateBy(StoredAnalyteName::uuid)
    val customAnalyteEntities = customAnalytesByUuid.values.map { entity ->
        val names = analyteNamesByUuid[entity.uuid] ?: return@map entity
        entity.copy(
            name = names.name,
            unitLabel = names.unitLabel,
            normalizedName = names.normalizedName,
            normalizedUnitLabel = names.normalizedUnitLabel,
        )
    }

    return ValidatedBackupSnapshot(
        settings = validatedSettings,
        userProfile = validatedUserProfile,
        medicines = medicineEntities,
        medicationGroups = groupEntities,
        medicationGroupItems = groupItemEntities,
        medicationGroupScheduleTimes = groupScheduleTimeEntities,
        medicationGroupWeeklyDays = groupWeeklyDayEntities,
        medicationGroupRevisions = groupRevisions,
        medicationLogs = logEntities,
        customBloodAnalytes = customAnalyteEntities,
        bloodTestPanels = panelEntities,
        bloodTestResults = resultEntities,
        e2CalibrationMetadata = calibrationMetadataEntities,
        trackedDates = trackedDateEntities,
        notes = noteEntities,
    )
}

private fun BackupBloodTestResultSnapshot.toValidatedCalibrationMetadata(
    resultUuid: String,
    isCalibratedAnalyte: Boolean,
): E2CalibrationMetadataEntity? {
    if (calibrationDisposition == null && calibrationMetadataUpdatedAtEpochMillis == null) {
        return null
    }
    require(isCalibratedAnalyte) {
        "Calibration metadata may only reference a built-in E2 or T result: $resultUuid."
    }
    // "ACCEPTED" was a pre-release disposition (the removed Keep-outlier
    // action); it reads as AUTO instead of aborting the whole restore.
    // AUTO means "no choice", so it restores as no row.
    val disposition = when (calibrationDisposition) {
        "ACCEPTED" -> return null
        else -> runCatching {
            E2CalibrationDisposition.valueOf(checkNotNull(calibrationDisposition))
        }.getOrElse {
            throw IllegalArgumentException(
                "Unsupported calibration disposition $calibrationDisposition for result $resultUuid."
            )
        }
    }
    val updatedAtEpochMillis = calibrationMetadataUpdatedAtEpochMillis
        ?: throw IllegalArgumentException(
            "Calibration metadata for result $resultUuid is missing updatedAt."
        )
    if (disposition == E2CalibrationDisposition.AUTO) return null
    return E2CalibrationMetadataEntity(
        resultUuid = resultUuid,
        disposition = disposition.name,
        updatedAtEpochMillis = updatedAtEpochMillis,
    )
}

private const val MIN_SUPPORTED_BACKUP_SNAPSHOT_VERSION = 2

/**
 * Years 0001 to 9999, for the plan dates the reminder pass and the unbounded dose lists step
 * from (start, slot start, archive time), where one far beyond them stops every reminder or
 * crashes Home at each launch, and for a dose's slot time and note and anchor dates, which are
 * read as instants. No writer puts these outside them: the date pickers offer 1900 to 2100,
 * other dates are the clock or an existing one, and a slot time is one of the plan's doses.
 * A dose's and a lab's own time are not bounded: an import by an older build can have stored
 * one far out, and the app must restore its own backups.
 */
private val BackupDates = LocalDate.of(1, 1, 1)..LocalDate.of(9999, 12, 31)

private fun LocalDateTime.requireBackupDate(fieldName: String): LocalDateTime = also {
    require(toLocalDate() in BackupDates) { "Impossible $fieldName $this in backup." }
}

private fun BackupSettingsSnapshot.toValidatedSettings(): ValidatedBackupSettings {
    val darkModeOption = requireEnumName<DarkModeOption>(
        darkModeOption,
        "dark mode option",
    )
    val widgetDarkModeOption = requireEnumName<DarkModeOption>(
        widgetDarkModeOption,
        "widget dark mode option",
    )
    // The grace period and hide screen content stay local, so they aren't validated: a grace
    // option from a newer version doesn't reject the backup.
    // Null follows the system: FOLLOW_SYSTEM_APP_LANGUAGE, and a name from another version (a
    // language added in a later release) instead of rejecting the whole backup: a stale language
    // choice is harmless, the medical data behind it is not.
    val appLanguageOption = enumValues<AppLanguageOption>()
        .firstOrNull { entry -> entry.name == appLanguageOption }
    val firstDayOfWeekOption = requireEnumName<FirstDayOfWeekOption>(
        firstDayOfWeekOption,
        "first day of week option",
    )
    val calibrationDefaultUnits =
        calibrationDefaultUnits.map { (analyteStorageValue, unitStorageValue) ->
            val analyteKey = checkNotNull(BloodAnalyteKey.fromStorageValue(analyteStorageValue)) {
                "Unsupported calibration analyte key $analyteStorageValue."
            }
            val unitKey = checkNotNull(BloodUnitKey.fromStorageValue(unitStorageValue)) {
                "Unsupported calibration unit key $unitStorageValue."
            }
            AllowedAnalyteUnit.of(analyteKey, unitKey)
        }.toSet()
    val homeE2DisplayUnitKey = checkNotNull(BloodUnitKey.fromStorageValue(homeE2DisplayUnit)) {
        "Unsupported home E2 display unit key $homeE2DisplayUnit."
    }
    val homeE2Choice = AllowedAnalyteUnit.of(BloodAnalyteKey.E2, homeE2DisplayUnitKey)
    val homeTChoice = homeTDisplayUnit?.let { stored ->
        val unit = BloodUnitKey.fromStorageValue(stored)
            ?.takeIf { unit -> BloodTestCatalog.isUnitAllowed(BloodAnalyteKey.T, unit) }
            ?: BloodTestCatalog.canonicalUnitFor(BloodAnalyteKey.T)
        AllowedAnalyteUnit.of(BloodAnalyteKey.T, unit)
    }
    val resolvedHrtMode = hrtMode?.let(HrtMode::fromStorageValue)
    val homeE2ChartWindowOption = requireEnumName<HomeE2ChartWindowOption>(
        homeE2ChartWindow,
        "home E2 chart window",
    )
    val widgetAppearance = widgetAppearance?.let { encoded ->
        WidgetAppearanceCodec.decode(encoded)
            ?: throw IllegalArgumentException("Invalid widget appearance payload.")
    }

    val homeCardLayout = HomeCardLayout.decode(homeCardOrder, homeCardHidden)
    // Both or neither: a backup from before repeats has neither, and keeps the device's.
    val reminderRepeats = if (reminderRepeatCount == null && reminderRepeatIntervalMinutes == null) {
        null
    } else {
        ReminderRepeats(
            count = requireNotNull(reminderRepeatCount) { "Reminder repeat count is missing." },
            intervalMinutes = requireNotNull(reminderRepeatIntervalMinutes) {
                "Reminder repeat interval is missing."
            },
        )
            // An interval under 15, from an earlier build, as 15: harmless, as a stale language is.
            .withShortIntervalRaised()
            .also { repeats -> require(repeats.isValid()) { "Unsupported reminder repeats $repeats." } }
    }

    return ValidatedBackupSettings(
        darkModeOption = darkModeOption,
        adaptiveColorEnabled = adaptiveColorEnabled,
        pureBlackEnabled = pureBlackEnabled,
        hazeBlurEnabled = hazeBlurEnabled,
        classicNavigationBarEnabled = classicNavigationBarEnabled,
        remindersEnabled = remindersEnabled,
        reminderRepeats = reminderRepeats,
        healthConnectWeightSyncEnabled = healthConnectWeightSyncEnabled,
        showArchivedGroupRecords = showArchivedGroupRecords,
        hideReferenceRanges = hideReferenceRanges,
        onboardingCompleted = onboardingCompleted,
        pkCalibrationIntroSeen = pkCalibrationIntroSeen,
        appLanguageOption = appLanguageOption,
        calibrationDefaultUnits = calibrationDefaultUnits,
        homeE2DisplayUnit = homeE2Choice,
        homeTDisplayUnit = homeTChoice,
        hrtMode = resolvedHrtMode,
        homeE2ChartWindowOption = homeE2ChartWindowOption,
        lastSeenTimeZoneId = lastSeenTimeZoneId,
        hideMedicationDetails = hideMedicationDetails,
        widgetContentScale = widgetContentScale.requireFiniteIn(0.5f..1.5f, "widget content scale"),
        widgetBackgroundAlpha = widgetBackgroundAlpha.requireFiniteIn(
            0.5f..1f,
            "widget background opacity"
        ),
        widgetDarkModeOption = widgetDarkModeOption,
        widgetAppearance = widgetAppearance,
        groupNameCounter = groupNameCounter,
        firstDayOfWeekOption = firstDayOfWeekOption,
        stockNudgeEnabled = stockNudgeEnabled,
        stockNudgeUserEnabled = stockNudgeUserEnabled,
        homeCardLayout = homeCardLayout,
    )
}

private fun BackupUserProfileSnapshot.toValidatedEntity(
    restoredAtEpochMillis: Long,
): UserProfileEntity {
    require((weightKg == null) == (weightOriginalValue == null)) {
        "Backup user profile must either include both stored weight values or neither."
    }
    if (weightKg == null) {
        // Like clearWeight: no weight, but the unit stays for the next Health
        // Connect reading. Only a preference here, so an unknown one falls
        // back instead of failing the restore, as before the unit was kept.
        return UserProfileEntity(
            weightKg = null,
            weightOriginalValue = null,
            weightOriginalUnit = WeightUnit.fromStorageValue(weightOriginalUnit).name,
            updatedAtEpochMillis = updatedAtEpochMillis ?: restoredAtEpochMillis,
            weightMeasuredAtEpochMillis = null,
        )
    }

    val weightUnit = requireEnumName<WeightUnit>(
        weightOriginalUnit,
        "weight unit",
    )
    val resolvedWeightKg = weightKg.requirePositiveFinite("stored weight")
    val resolvedOriginalValue = weightOriginalValue.requirePositiveFinite("original weight")
    require(closeEnough(weightUnit.toKg(resolvedOriginalValue), resolvedWeightKg)) {
        "Backup user profile weight is inconsistent with its stored unit."
    }

    return UserProfileEntity(
        weightKg = resolvedWeightKg,
        weightOriginalValue = resolvedOriginalValue,
        weightOriginalUnit = weightUnit.name,
        updatedAtEpochMillis = updatedAtEpochMillis ?: restoredAtEpochMillis,
        weightMeasuredAtEpochMillis = weightMeasuredAtEpochMillis,
    )
}

private fun BackupCustomBloodAnalyteSnapshot.toValidatedEntity(): CustomBloodAnalyteEntity {
    val analyteUuid = uuid.parseUuid("custom blood analyte UUID").toString()
    val abbreviation = abbreviation.trim()
    require(abbreviation.isNotEmpty()) {
        "Custom analyte abbreviation must not be blank."
    }
    val normalizedName = normalizeCustomField(name, "custom analyte name")
    val normalizedUnitLabel = normalizeCustomField(unitLabel, "custom analyte unit")
    return CustomBloodAnalyteEntity(
        uuid = analyteUuid,
        abbreviation = abbreviation,
        name = name.trim(),
        normalizedName = normalizedName,
        unitLabel = unitLabel.trim(),
        normalizedUnitLabel = normalizedUnitLabel,
        createdAtEpochMillis = createdAtEpochMillis,
        updatedAtEpochMillis = updatedAtEpochMillis,
        archivedAtEpochMillis = archivedAtEpochMillis,
    )
}

private fun BackupTrackedDateSnapshot.toValidatedEntity(): TrackedDateEntity {
    val trackedDateUuid = uuid.parseUuid("tracked date UUID").toString()
    val normalizedName = name.trim()
    require(normalizedName.isNotEmpty()) {
        "Tracked date name must not be blank."
    }
    val normalizedDateIso = dateIso.parseLocalDateIso("tracked date dateIso")
    // pinnedOrder is appended as max+1 (>= 0) on the write path; a negative value
    // would sort ahead of every legitimate pin and silently steal the hero slot.
    require(pinnedOrder.let { it == null || it >= 0 }) {
        "Tracked date $trackedDateUuid pinnedOrder must not be negative."
    }
    // iconKey, paletteKey, and heroBackgroundKey are stored as-is rather than
    // rejected: all have graceful read-time fallbacks, so a forward-compatible
    // backup carrying a key this build does not know yet restores intact
    // instead of failing the whole import.
    return TrackedDateEntity(
        uuid = trackedDateUuid,
        name = normalizedName,
        iconKey = iconKey,
        dateIso = normalizedDateIso,
        paletteKey = paletteKey,
        heroBackgroundKey = heroBackgroundKey,
        pinnedOrder = pinnedOrder,
        createdAtEpochMillis = createdAtEpochMillis,
        // Raised like a medicine's; see BackupMedicineSnapshot.toValidatedEntity.
        updatedAtEpochMillis = maxOf(updatedAtEpochMillis, createdAtEpochMillis),
    )
}

private fun BackupNoteSnapshot.toValidatedEntity(): NoteEntity {
    val noteUuid = uuid.parseUuid("note UUID").toString()
    val normalizedDateIso = dateIso.parseLocalDateIso("note dateIso")
    // Trim and reject blank like every other restored free-text field; a note row
    // whose body is empty carries no content and the write path never creates one.
    val normalizedText = text.trim()
    require(normalizedText.isNotEmpty()) {
        "Note $noteUuid text must not be blank."
    }
    return NoteEntity(
        uuid = noteUuid,
        dateIso = normalizedDateIso,
        text = normalizedText,
        createdAtEpochMillis = createdAtEpochMillis,
        // Raised like a medicine's; see BackupMedicineSnapshot.toValidatedEntity.
        updatedAtEpochMillis = maxOf(updatedAtEpochMillis, createdAtEpochMillis),
    )
}

private fun BackupMedicineSnapshot.toValidatedEntity(): MedicineEntity {
    val medicineUuid = uuid.parseUuid("medicine UUID").toString()
    val selectionKind = requireEnumName<MedicationSelectionKind>(
        selectionKind,
        "medicine selection kind",
    )
    val category = requireEnumName<MedicationCategory>(
        category,
        "medicine category",
    )
    val preparationType = requireEnumName<MedicinePreparationType>(
        preparationType,
        "medicine preparation type",
    )
    val isImportedOnlyPreparation =
        preparationType == MedicinePreparationType.IMPORTED_INJECTION ||
                preparationType == MedicinePreparationType.IMPORTED_GEL
    if (!importedFromExternalTracker) {
        require(!isImportedOnlyPreparation) {
            "Import-only preparation $preparationType for medicine $uuid requires importedFromExternalTracker."
        }
    } else {
        require(identityKey.startsWith("E|")) {
            "Imported external medicine $uuid identityKey must start with E|."
        }
        // The imported-medicine stock invariants are enforced once below in
        // validateImportedMedicineInvariants(), which runs on this same path.
    }

    val resolvedSelection: MedicineSelection = when {
        // PATCH_OFF preparation always implies the singleton selection,
        // regardless of stored selectionKind. The singleton is keyed by its
        // identityKey alone; medicationKey / customName must be empty.
        preparationType == MedicinePreparationType.PATCH_OFF -> {
            require(medicationKey == null) {
                "PATCH_OFF medicine $uuid must not carry a catalog medicationKey."
            }
            require(customMedicationName == null && customMedicationNameNormalized == null) {
                "PATCH_OFF medicine $uuid must not carry a custom medication name."
            }
            require(category == MedicationCategory.ESTRADIOL) {
                "PATCH_OFF medicine $uuid must be in the ESTRADIOL category."
            }
            MedicineSelection.PatchOff
        }

        isImportedOnlyPreparation -> {
            require(selectionKind == MedicationSelectionKind.CUSTOM) {
                "Import-only medicine $uuid must use CUSTOM selectionKind."
            }
            val name = customMedicationName
                ?.trim()
                ?.takeUnless(String::isEmpty)
                ?: throw IllegalArgumentException(
                    "Import-only medicine $uuid must include External tracker custom medication name."
                )
            require(name == "External tracker") {
                "Import-only medicine $uuid must use External tracker custom medication name."
            }
            val storedNormalized = customMedicationNameNormalized
                ?.takeUnless(String::isBlank)
                ?: throw IllegalArgumentException(
                    "Import-only medicine $uuid must include its normalized custom medication name."
                )
            require(storedNormalized == normalizeCustomMedicationName(name)) {
                "Import-only medicine $uuid normalized name does not match External tracker."
            }
            MedicineSelection.Custom(medicationName = name)
        }

        selectionKind == MedicationSelectionKind.CATALOG -> {
            require(customMedicationName == null && customMedicationNameNormalized == null) {
                "Catalog medicine $uuid must not carry a custom name."
            }
            val key = checkNotNull(MedicationKey.fromStorageValue(medicationKey)) {
                "Unsupported catalog medication key $medicationKey for medicine $uuid."
            }
            require(key.category == category) {
                "Catalog medicine $uuid medication key $key does not match category $category."
            }
            MedicineSelection.Catalog(medicationKey = key)
        }

        else -> {
            require(medicationKey == null) {
                "Custom medicine $uuid must not carry a catalog medication key."
            }
            val name = customMedicationName
                ?.trim()
                ?.takeUnless(String::isEmpty)
                ?: throw IllegalArgumentException(
                    "Custom medicine $uuid must include a non-blank custom medication name."
                )
            val expectedNormalized = normalizeCustomMedicationName(name)
            val storedNormalized = customMedicationNameNormalized
                ?.takeUnless(String::isBlank)
                ?: throw IllegalArgumentException(
                    "Custom medicine $uuid must include its normalized custom medication name."
                )
            require(storedNormalized == expectedNormalized) {
                "Custom medicine $uuid normalized name $storedNormalized does not match $expectedNormalized."
            }
            MedicineSelection.Custom(medicationName = name)
        }
    }

    val resolvedPreparation = preparationType.toValidatedPreparation(
        medicineUuid = medicineUuid,
        medicationKey = medicationKey,
        strengthMgPerTablet = strengthMgPerTablet,
        strengthMgPerVial = strengthMgPerVial,
        concentrationMgPerMl = concentrationMgPerMl,
        vialVolumeMl = vialVolumeMl,
        concentrationPercent = concentrationPercent,
        sachetWeightGrams = sachetWeightGrams,
        containerWeightGrams = containerWeightGrams,
        patchTotalMg = patchTotalMg,
        patchReleaseRateMcgPerDay = patchReleaseRateMcgPerDay,
    )

    // Without the name: what a backup made before a named medication's name was part of its key
    // (issue 121) carries. Either is accepted, and the current one is stored.
    val unnamedIdentityKey = when (resolvedSelection) {
        is MedicineSelection.Catalog ->
            MedicineIdentityKey.catalog(resolvedSelection.medicationKey, resolvedPreparation)

        is MedicineSelection.Custom ->
            MedicineIdentityKey.custom(resolvedSelection.medicationName, resolvedPreparation)

        is MedicineSelection.PatchOff -> MedicineIdentityKey.patchOff()
    }
    val expectedIdentityKey = if (resolvedSelection is MedicineSelection.PatchOff) {
        unnamedIdentityKey
    } else {
        MedicineIdentityKey.withDisplayName(unnamedIdentityKey, displayName)
    }
    if (!importedFromExternalTracker) {
        require(identityKey == expectedIdentityKey || identityKey == unnamedIdentityKey) {
            "Medicine $uuid identityKey does not match its selection and preparation."
        }
    } else {
        // sourceApp and route live only inside the E| key, so it cannot be
        // recomputed in full here; verify the dose-key segment, which IS
        // derivable from the preparation, so a tampered backup cannot bind a
        // dose to a medicine whose key claims a different dose.
        require(
            identityKey.substringAfterLast("|") ==
                MedicineIdentityKey.importedDoseKey(resolvedPreparation)
        ) {
            "Imported medicine $uuid dose key does not match its preparation."
        }
    }

    validateImportedMedicineInvariants(
        medicineUuid = uuid,
        importedFromExternalTracker = importedFromExternalTracker,
        selectionKind = selectionKind,
        category = category,
        preparationType = preparationType,
        medicationKey = medicationKey,
        stock = stock,
    )

    require(createdAtEpochMillis >= 0) {
        "Medicine $uuid createdAt must not be negative."
    }
    // A row edited or archived after the wall clock was set back has updatedAt or archivedAt
    // before createdAt. The app writes such rows itself, so restore raises them to createdAt
    // instead of refusing every later backup. Nothing reads the order of the three.

    // Heal legacy/degenerate stock rows on restore so imported containers land
    // canonical (no empty open with sealed stock remaining). Operates on the
    // backup DTO via the shared normalizeOpenContainer primitive, since the
    // model-typed MedicineStock.normalizedFor helper does not fit this type.
    val rawStock = stock
    val normalizedStock = if (rawStock?.trackingEnabled == true) {
        val capacity = when (preparationType) {
            MedicinePreparationType.INJECTION_MULTI_USE_VIAL -> vialVolumeMl
            MedicinePreparationType.GEL_CONTAINER -> containerWeightGrams
            else -> null
        }
        if (capacity != null) {
            val sealed = rawStock.unitsRemaining?.takeIf { it.isFinite() } ?: 0.0
            val (normalizedOpen, normalizedSealed) = normalizeOpenContainer(
                open = rawStock.openContainerAmount,
                sealed = sealed,
                capacity = capacity,
            )
            rawStock.copy(
                unitsRemaining = normalizedSealed,
                openContainerAmount = normalizedOpen,
                unitsLastTotal = decrementDenominatorOnCrack(
                    lastTotal = rawStock.unitsLastTotal,
                    cracked = normalizedSealed != sealed,
                ),
            )
        } else {
            rawStock
        }
    } else {
        rawStock
    }

    return MedicineEntity(
        uuid = medicineUuid,
        selectionKind = selectionKind.name,
        medicationKey = when {
            preparationType == MedicinePreparationType.IMPORTED_INJECTION ||
                    preparationType == MedicinePreparationType.IMPORTED_GEL -> medicationKey

            else -> when (resolvedSelection) {
                is MedicineSelection.Catalog -> resolvedSelection.medicationKey.name
                is MedicineSelection.Custom -> null
                is MedicineSelection.PatchOff -> null
            }
        },
        customMedicationName = (resolvedSelection as? MedicineSelection.Custom)?.medicationName,
        customMedicationNameNormalized = (resolvedSelection as? MedicineSelection.Custom)
            ?.normalizedMedicationName,
        category = category.name,
        preparationType = preparationType.name,
        strengthMgPerTablet = strengthMgPerTablet,
        strengthMgPerVial = strengthMgPerVial,
        concentrationMgPerMl = concentrationMgPerMl,
        vialVolumeMl = vialVolumeMl,
        concentrationPercent = concentrationPercent,
        sachetWeightGrams = sachetWeightGrams,
        containerWeightGrams = containerWeightGrams,
        patchTotalMg = patchTotalMg,
        patchReleaseRateMcgPerDay = patchReleaseRateMcgPerDay,
        displayName = displayName?.takeUnless(String::isBlank),
        identityKey = if (importedFromExternalTracker) identityKey else expectedIdentityKey,
        createdAtEpochMillis = createdAtEpochMillis,
        updatedAtEpochMillis = maxOf(updatedAtEpochMillis, createdAtEpochMillis),
        archivedAtEpochMillis = archivedAtEpochMillis?.coerceAtLeast(createdAtEpochMillis),
        // Backups exported before this column existed simply omit it; default
        // to MG (matches both pre-picker behavior and the model default).
        displayDoseUnit = MedicineDisplayDoseUnit.fromStorageValue(displayDoseUnit).name,
        trackingEnabled = normalizedStock?.trackingEnabled ?: false,
        stockUnitsRemaining = normalizedStock?.unitsRemaining,
        stockUnitsLastTotal = normalizedStock?.unitsLastTotal,
        openContainerAmount = normalizedStock?.openContainerAmount,
        warnAtDaysRemaining = normalizedStock?.warnAtDaysRemaining ?: 14,
        stockGeneration = normalizedStock?.stockGeneration ?: 0L,
        importedFromExternalTracker = importedFromExternalTracker,
    )
}

private fun validateImportedMedicineInvariants(
    medicineUuid: String,
    importedFromExternalTracker: Boolean,
    selectionKind: MedicationSelectionKind,
    category: MedicationCategory,
    preparationType: MedicinePreparationType,
    medicationKey: String?,
    stock: BackupMedicineStockSnapshot?,
) {
    if (!importedFromExternalTracker) return

    require(stock?.trackingEnabled != true) {
        "Imported external medicines cannot track stock."
    }
    require(stock == null) {
        "Imported external medicines cannot include stock blocks."
    }
    val key = MedicationKey.fromStorageValue(medicationKey)
    when (preparationType) {
        MedicinePreparationType.IMPORTED_INJECTION -> {
            require(selectionKind == MedicationSelectionKind.CUSTOM) {
                "Imported injection medicine $medicineUuid must use CUSTOM selectionKind."
            }
            require(
                category == MedicationCategory.ESTRADIOL ||
                    category == MedicationCategory.TESTOSTERONE,
            ) {
                "Imported injection medicine $medicineUuid must be in the ESTRADIOL or TESTOSTERONE category."
            }
            require(key in IMPORTED_INJECTION_ESTER_KEYS && key?.category == category) {
                "Imported injection medicine $medicineUuid has unsupported ester medicationKey " +
                    "$medicationKey for category $category."
            }
        }

        MedicinePreparationType.IMPORTED_GEL -> {
            require(selectionKind == MedicationSelectionKind.CUSTOM) {
                "Imported gel medicine $medicineUuid must use CUSTOM selectionKind."
            }
            val isSupportedEstradiolGel =
                category == MedicationCategory.ESTRADIOL && key == MedicationKey.ESTRADIOL
            val isSupportedTestosteroneGel =
                category == MedicationCategory.TESTOSTERONE && key == MedicationKey.TESTOSTERONE_GEL
            require(isSupportedEstradiolGel || isSupportedTestosteroneGel) {
                "Imported gel medicine $medicineUuid has unsupported category/key combination " +
                    "$category/$medicationKey."
            }
        }

        // A drug the catalog has not got, under its own name (since v10).
        MedicinePreparationType.PILL if selectionKind == MedicationSelectionKind.CUSTOM -> {
            require(category == MedicationCategory.CUSTOM) {
                "Imported custom medicine $medicineUuid must be in the CUSTOM category."
            }
        }

        MedicinePreparationType.INJECTION_SINGLE_USE_VIAL -> {
            require(
                selectionKind == MedicationSelectionKind.CATALOG &&
                    category == MedicationCategory.GNRH_AGONIST &&
                    key?.category == category,
            ) {
                "Imported depot injection medicine $medicineUuid has unsupported category/key combination " +
                    "$category/$medicationKey."
            }
        }

        MedicinePreparationType.PILL -> {
            require(selectionKind == MedicationSelectionKind.CATALOG) {
                "Imported pill medicine $medicineUuid must use CATALOG selectionKind."
            }
            val isSupportedEstradiolPill =
                category == MedicationCategory.ESTRADIOL &&
                        key in IMPORTED_ESTRADIOL_PILL_KEYS
            val isSupportedAntiandrogenPill =
                category == MedicationCategory.ANTIANDROGEN &&
                        key in IMPORTED_ANTIANDROGEN_PILL_KEYS
            val isSupportedSermPill =
                category == MedicationCategory.SERM && key == MedicationKey.RALOXIFENE
            require(isSupportedEstradiolPill || isSupportedAntiandrogenPill || isSupportedSermPill) {
                "Imported pill medicine $medicineUuid has unsupported category/key combination " +
                        "$category/$medicationKey."
            }
        }

        MedicinePreparationType.CAPSULE -> {
            require(selectionKind == MedicationSelectionKind.CATALOG) {
                "Imported capsule medicine $medicineUuid must use CATALOG selectionKind."
            }
            val isSupportedTestosteroneCapsule =
                category == MedicationCategory.TESTOSTERONE &&
                    key == MedicationKey.TESTOSTERONE_UNDECYLATE
            val isSupportedAntiandrogenCapsule =
                category == MedicationCategory.ANTIANDROGEN && key == MedicationKey.DUTASTERIDE
            require(isSupportedTestosteroneCapsule || isSupportedAntiandrogenCapsule) {
                "Imported capsule medicine $medicineUuid has unsupported category/key combination " +
                    "$category/$medicationKey."
            }
        }

        MedicinePreparationType.PATCH -> {
            require(selectionKind == MedicationSelectionKind.CATALOG) {
                "Imported patch medicine $medicineUuid must use CATALOG selectionKind."
            }
            val isSupportedEstradiolPatch =
                category == MedicationCategory.ESTRADIOL && key == MedicationKey.ESTRADIOL_PATCH
            val isSupportedTestosteronePatch =
                category == MedicationCategory.TESTOSTERONE && key == MedicationKey.TESTOSTERONE_PATCH
            require(isSupportedEstradiolPatch || isSupportedTestosteronePatch) {
                "Imported patch medicine $medicineUuid has unsupported category/key combination " +
                    "$category/$medicationKey."
            }
        }

        else -> throw IllegalArgumentException(
            "Imported external medicine $medicineUuid has unsupported preparation $preparationType."
        )
    }
}

private fun MedicinePreparationType.toValidatedPreparation(
    medicineUuid: String,
    medicationKey: String?,
    strengthMgPerTablet: Double?,
    strengthMgPerVial: Double?,
    concentrationMgPerMl: Double?,
    vialVolumeMl: Double?,
    concentrationPercent: Double?,
    sachetWeightGrams: Double?,
    containerWeightGrams: Double?,
    patchTotalMg: Double?,
    patchReleaseRateMcgPerDay: Double?,
): MedicinePreparation {
    fun requireFieldsOnly(vararg requiredNames: String) {
        val required = requiredNames.toSet()
        val fields = listOf(
            "strengthMgPerTablet" to strengthMgPerTablet,
            "strengthMgPerVial" to strengthMgPerVial,
            "concentrationMgPerMl" to concentrationMgPerMl,
            "vialVolumeMl" to vialVolumeMl,
            "concentrationPercent" to concentrationPercent,
            "sachetWeightGrams" to sachetWeightGrams,
            "containerWeightGrams" to containerWeightGrams,
            "patchTotalMg" to patchTotalMg,
            "patchReleaseRateMcgPerDay" to patchReleaseRateMcgPerDay,
        )
        fields.forEach { (name, value) ->
            if (name in required) {
                require(value != null) {
                    "Medicine $medicineUuid $this is missing $name."
                }
            } else {
                require(value == null) {
                    "Medicine $medicineUuid $this has unexpected $name."
                }
            }
        }
    }
    return when (this) {
        MedicinePreparationType.PILL -> {
            requireFieldsOnly("strengthMgPerTablet")
            MedicinePreparation.Pill(strengthMgPerTablet = checkNotNull(strengthMgPerTablet))
        }

        MedicinePreparationType.CAPSULE -> {
            requireFieldsOnly("strengthMgPerTablet")
            MedicinePreparation.Capsule(strengthMgPerCapsule = checkNotNull(strengthMgPerTablet))
        }

        MedicinePreparationType.INJECTION_SINGLE_USE_VIAL -> {
            requireFieldsOnly("strengthMgPerVial")
            MedicinePreparation.InjectionSingleUseVial(
                strengthMgPerVial = checkNotNull(strengthMgPerVial)
            )
        }

        MedicinePreparationType.INJECTION_MULTI_USE_VIAL -> {
            requireFieldsOnly("concentrationMgPerMl", "vialVolumeMl")
            MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = checkNotNull(concentrationMgPerMl),
                vialVolumeMl = checkNotNull(vialVolumeMl),
            )
        }

        MedicinePreparationType.GEL_SACHET -> {
            requireFieldsOnly("concentrationPercent", "sachetWeightGrams")
            MedicinePreparation.GelSachet(
                concentrationPercent = checkNotNull(concentrationPercent),
                sachetWeightGrams = checkNotNull(sachetWeightGrams),
            )
        }

        MedicinePreparationType.GEL_CONTAINER -> {
            requireFieldsOnly("concentrationPercent", "containerWeightGrams")
            MedicinePreparation.GelContainer(
                concentrationPercent = checkNotNull(concentrationPercent),
                containerWeightGrams = checkNotNull(containerWeightGrams),
            )
        }

        MedicinePreparationType.IMPORTED_INJECTION -> {
            requireFieldsOnly("strengthMgPerVial")
            val ester = checkNotNull(MedicationKey.fromStorageValue(medicationKey)) {
                "Imported injection medicine $medicineUuid is missing ester medicationKey."
            }
            MedicinePreparation.ImportedInjection(
                administeredMg = checkNotNull(strengthMgPerVial),
                ester = ester,
            )
        }

        MedicinePreparationType.IMPORTED_GEL -> {
            requireFieldsOnly("strengthMgPerVial")
            require(
                medicationKey == MedicationKey.ESTRADIOL.name ||
                    medicationKey == MedicationKey.TESTOSTERONE_GEL.name,
            ) {
                "Imported gel medicine $medicineUuid must carry ESTRADIOL or TESTOSTERONE_GEL medicationKey."
            }
            MedicinePreparation.ImportedGel(
                appliedEstradiolMg = checkNotNull(strengthMgPerVial),
            )
        }

        MedicinePreparationType.PATCH -> {
            val patchFields = listOfNotNull(patchTotalMg, patchReleaseRateMcgPerDay)
            require(patchFields.size == 1) {
                "Medicine $medicineUuid PATCH must specify exactly one of patchTotalMg or patchReleaseRateMcgPerDay."
            }
            // No other preparation field may be set.
            require(strengthMgPerTablet == null) {
                "Medicine $medicineUuid PATCH has unexpected strengthMgPerTablet."
            }
            require(strengthMgPerVial == null) {
                "Medicine $medicineUuid PATCH has unexpected strengthMgPerVial."
            }
            require(concentrationMgPerMl == null && vialVolumeMl == null) {
                "Medicine $medicineUuid PATCH has unexpected injection fields."
            }
            require(
                concentrationPercent == null &&
                    sachetWeightGrams == null &&
                    containerWeightGrams == null,
            ) {
                "Medicine $medicineUuid PATCH has unexpected gel fields."
            }
            MedicinePreparation.Patch(
                specification = patchTotalMg?.let(MedicinePreparation.PatchSpecification::TotalMg)
                    ?: MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(
                        valueMcgPerDay = checkNotNull(patchReleaseRateMcgPerDay)
                    )
            )
        }

        MedicinePreparationType.PATCH_OFF -> {
            requireFieldsOnly()
            MedicinePreparation.PatchOff
        }
    }
}

private fun BackupMedicationGroupItemSnapshot.toValidatedItemData(
    fieldPrefix: String,
    medicinePreparationTypesByUuid: Map<String, MedicinePreparationType>,
): ValidatedMedicationData {
    return ValidatedMedicationData.fromSnapshot(
        category = null,
        medicineUuidValue = medicineUuid,
        applicationTypeValue = applicationType,
        doseInstructionKindValue = doseInstructionKind,
        tabletFractionNumerator = tabletFractionNumerator,
        tabletFractionDenominator = tabletFractionDenominator,
        doseVolumeMl = doseVolumeMl,
        doseWeightGrams = doseWeightGrams,
        gelApplicationAreaValue = gelApplicationArea,
        fieldPrefix = fieldPrefix,
        medicinePreparationTypesByUuid = medicinePreparationTypesByUuid,
    )
}

private fun BackupMedicationLogSnapshot.toValidatedLogData(
    fieldPrefix: String,
    medicinePreparationTypesByUuid: Map<String, MedicinePreparationType>,
): ValidatedMedicationData {
    return ValidatedMedicationData.fromSnapshot(
        category = category,
        medicineUuidValue = medicineUuid,
        applicationTypeValue = applicationType,
        doseInstructionKindValue = doseInstructionKind,
        tabletFractionNumerator = tabletFractionNumerator,
        tabletFractionDenominator = tabletFractionDenominator,
        doseVolumeMl = doseVolumeMl,
        doseWeightGrams = doseWeightGrams,
        gelApplicationAreaValue = gelApplicationArea,
        fieldPrefix = fieldPrefix,
        medicinePreparationTypesByUuid = medicinePreparationTypesByUuid,
    )
}

internal data class ValidatedBackupSnapshot(
    val settings: ValidatedBackupSettings,
    val userProfile: UserProfileEntity,
    val medicines: List<MedicineEntity>,
    val medicationGroups: List<MedicationGroupEntity>,
    val medicationGroupItems: List<MedicationGroupItemEntity>,
    val medicationGroupScheduleTimes: List<MedicationGroupScheduleTimeEntity>,
    val medicationGroupWeeklyDays: List<MedicationGroupWeeklyDayEntity>,
    val medicationGroupRevisions: List<MedicationGroupRevisionWithItemsEntity>,
    val medicationLogs: List<MedicationLogEntryEntity>,
    val customBloodAnalytes: List<CustomBloodAnalyteEntity>,
    val bloodTestPanels: List<BloodTestPanelEntity>,
    val bloodTestResults: List<BloodTestResultEntity>,
    val e2CalibrationMetadata: List<E2CalibrationMetadataEntity>,
    val trackedDates: List<TrackedDateEntity>,
    val notes: List<NoteEntity>,
)

internal data class ValidatedBackupSettings(
    val darkModeOption: DarkModeOption,
    val adaptiveColorEnabled: Boolean,
    val pureBlackEnabled: Boolean,
    val hazeBlurEnabled: Boolean,
    val classicNavigationBarEnabled: Boolean,
    val remindersEnabled: Boolean,
    val reminderRepeats: ReminderRepeats?,
    val healthConnectWeightSyncEnabled: Boolean?,
    val showArchivedGroupRecords: Boolean,
    val hideReferenceRanges: Boolean,
    val onboardingCompleted: Boolean,
    val pkCalibrationIntroSeen: Boolean,
    val appLanguageOption: AppLanguageOption?,
    val calibrationDefaultUnits: Set<AllowedAnalyteUnit>,
    val homeE2DisplayUnit: AllowedAnalyteUnit,
    // Null when the backup predates 1.6: the restore keeps the device's setting.
    val homeTDisplayUnit: AllowedAnalyteUnit? = null,
    val hrtMode: HrtMode? = null,
    val homeE2ChartWindowOption: HomeE2ChartWindowOption,
    val lastSeenTimeZoneId: String?,
    val hideMedicationDetails: Boolean,
    val widgetContentScale: Float,
    val widgetBackgroundAlpha: Float,
    val widgetDarkModeOption: DarkModeOption,
    val widgetAppearance: WidgetAppearance?,
    val groupNameCounter: Int,
    val firstDayOfWeekOption: FirstDayOfWeekOption,
    val stockNudgeEnabled: Boolean,
    val stockNudgeUserEnabled: Boolean,
    val homeCardLayout: HomeCardLayout,
)

private data class ValidatedMedicationData(
    // For group items the category is computed from the referenced medicine
    // (or defaulted for PATCH_OFF), so the item path passes `null` to the
    // factory. Log entries carry their own historical category and must
    // surface it verbatim.
    val category: MedicationCategory,
    val medicineUuid: String?,
    val applicationType: MedicationApplicationType,
    val doseInstructionKind: DoseInstructionKind,
    val tabletFractionNumerator: Int?,
    val tabletFractionDenominator: Int?,
    val doseVolumeMl: Double?,
    val doseWeightGrams: Double?,
    val gelApplicationArea: MedicationGelApplicationArea,
) {
    companion object {
        fun fromSnapshot(
            category: String?,
            medicineUuidValue: String?,
            applicationTypeValue: String,
            doseInstructionKindValue: String,
            tabletFractionNumerator: Int?,
            tabletFractionDenominator: Int?,
            doseVolumeMl: Double?,
            doseWeightGrams: Double?,
            gelApplicationAreaValue: String,
            fieldPrefix: String,
            medicinePreparationTypesByUuid: Map<String, MedicinePreparationType>,
        ): ValidatedMedicationData {
            val applicationType = requireEnumName<MedicationApplicationType>(
                applicationTypeValue,
                "$fieldPrefix application type",
            )
            val doseInstructionKind = requireEnumName<DoseInstructionKind>(
                doseInstructionKindValue,
                "$fieldPrefix dose instruction kind",
            )
            val gelApplicationArea = requireEnumName<MedicationGelApplicationArea>(
                gelApplicationAreaValue,
                "$fieldPrefix gel application area",
            )

            val resolvedMedicineUuid = if (medicineUuidValue != null) {
                val parsed = medicineUuidValue.parseUuid("$fieldPrefix medicine UUID").toString()
                require(parsed in medicinePreparationTypesByUuid) {
                    "$fieldPrefix references a missing medicine $parsed."
                }
                parsed
            } else {
                require(applicationType == MedicationApplicationType.PATCH_OFF) {
                    "$fieldPrefix has no medicine but is not a patch-off."
                }
                null
            }
            val preparationType = resolvedMedicineUuid?.let(medicinePreparationTypesByUuid::get)

            val resolvedCategory: MedicationCategory = if (category != null) {
                requireEnumName(category, "$fieldPrefix category")
            } else {
                // Group items derive their category from the referenced
                // medicine; PATCH_OFF falls back to ESTRADIOL because the
                // catalog only ships the estradiol patch.
                MedicationCategory.ESTRADIOL
            }

            // Dose-instruction shape must match its kind. Reject orphaned
            // numerator/denominator/volume/weight so a backup can't
            // smuggle inconsistent state past validation.
            val doseInstruction = when (doseInstructionKind) {
                DoseInstructionKind.TABLET_FRACTION -> {
                    val numerator = tabletFractionNumerator
                        ?: throw IllegalArgumentException(
                            "$fieldPrefix TABLET_FRACTION must provide tabletFractionNumerator."
                        )
                    val denominator = tabletFractionDenominator
                        ?: throw IllegalArgumentException(
                            "$fieldPrefix TABLET_FRACTION must provide tabletFractionDenominator."
                        )
                    require(numerator > 0 && denominator > 0) {
                        "$fieldPrefix TABLET_FRACTION must have positive numerator and denominator."
                    }
                    require(doseVolumeMl == null && doseWeightGrams == null) {
                        "$fieldPrefix TABLET_FRACTION must not carry volume or weight."
                    }
                    DoseInstruction.TabletFraction(
                        numerator = numerator,
                        denominator = denominator,
                    )
                }

                DoseInstructionKind.WHOLE_UNIT -> {
                    require(
                        tabletFractionNumerator == null &&
                                tabletFractionDenominator == null &&
                                doseVolumeMl == null &&
                                doseWeightGrams == null
                    ) {
                        "$fieldPrefix WHOLE_UNIT must not carry tablet fraction or volume/weight fields."
                    }
                    DoseInstruction.WholeUnit
                }

                DoseInstructionKind.VOLUME_ML -> {
                    val volumeMl = doseVolumeMl.requirePositiveFinite("$fieldPrefix dose volume")
                    require(
                        tabletFractionNumerator == null &&
                                tabletFractionDenominator == null &&
                                doseWeightGrams == null
                    ) {
                        "$fieldPrefix VOLUME_ML must not carry tablet fraction or weight."
                    }
                    DoseInstruction.VolumeMl(volumeMl)
                }

                DoseInstructionKind.WEIGHT_GRAMS -> {
                    val weightGrams =
                        doseWeightGrams.requirePositiveFinite("$fieldPrefix dose weight")
                    require(
                        tabletFractionNumerator == null &&
                                tabletFractionDenominator == null &&
                                doseVolumeMl == null
                    ) {
                        "$fieldPrefix WEIGHT_GRAMS must not carry tablet fraction or volume."
                    }
                    DoseInstruction.WeightGrams(weightGrams)
                }

                DoseInstructionKind.NOOP -> {
                    require(applicationType == MedicationApplicationType.PATCH_OFF) {
                        "$fieldPrefix NOOP dose instruction is only valid for PATCH_OFF."
                    }
                    require(
                        tabletFractionNumerator == null &&
                                tabletFractionDenominator == null &&
                                doseVolumeMl == null &&
                                doseWeightGrams == null
                    ) {
                        "$fieldPrefix NOOP must not carry dose fields."
                    }
                    DoseInstruction.Noop
                }
            }
            val normalizedDoseInstruction = if (
                preparationType == MedicinePreparationType.PILL &&
                doseInstruction == DoseInstruction.WholeUnit
            ) {
                DoseInstruction.TabletFraction(numerator = 1, denominator = 1)
            } else {
                doseInstruction
            }
            val normalizedDoseFields = normalizedDoseInstruction.toBackupStorageFields()

            require(applicationType.isCompatibleWith(preparationType)) {
                "$fieldPrefix applicationType=$applicationType is not compatible with preparation=$preparationType."
            }
            require(normalizedDoseInstruction.isCompatibleWith(preparationType)) {
                "$fieldPrefix doseInstruction=${normalizedDoseInstruction.kind} " +
                        "is not compatible with preparation=$preparationType."
            }

            if (applicationType != MedicationApplicationType.GEL) {
                require(gelApplicationArea == MedicationGelApplicationArea.DEFAULT) {
                    "$fieldPrefix gel application area is only valid for gel medications."
                }
            }

            return ValidatedMedicationData(
                category = resolvedCategory,
                medicineUuid = resolvedMedicineUuid,
                applicationType = applicationType,
                doseInstructionKind = normalizedDoseFields.doseInstructionKind,
                tabletFractionNumerator = normalizedDoseFields.tabletFractionNumerator,
                tabletFractionDenominator = normalizedDoseFields.tabletFractionDenominator,
                doseVolumeMl = normalizedDoseFields.doseVolumeMl,
                doseWeightGrams = normalizedDoseFields.doseWeightGrams,
                gelApplicationArea = gelApplicationArea,
            )
        }
    }
}

private fun DoseInstruction.toBackupStorageFields(): BackupDoseInstructionStorageFields {
    return BackupDoseInstructionStorageFields(
        doseInstructionKind = kind,
        tabletFractionNumerator = (this as? DoseInstruction.TabletFraction)?.numerator,
        tabletFractionDenominator = (this as? DoseInstruction.TabletFraction)?.denominator,
        doseVolumeMl = (this as? DoseInstruction.VolumeMl)?.valueMl,
        doseWeightGrams = (this as? DoseInstruction.WeightGrams)?.valueGrams,
    )
}

private data class BackupDoseInstructionStorageFields(
    val doseInstructionKind: DoseInstructionKind,
    val tabletFractionNumerator: Int?,
    val tabletFractionDenominator: Int?,
    val doseVolumeMl: Double?,
    val doseWeightGrams: Double?,
)

// Renders the leading container bytes (magic + version + format flags) as
// hex so a backup wrongly rejected as incompatible can be diagnosed from a
// log line alone: a wrong/missing magic, an unexpected version byte, or a
// truncated file all become visible here. Stops well short of the
// ciphertext, so no decrypted user data is logged.
private fun ByteArray.headerPreviewHex(byteCount: Int = 40): String {
    if (isEmpty()) return "<empty>"
    return take(byteCount).joinToString(separator = " ") { byte ->
        "%02x".format(byte)
    }
}

private inline fun <reified T : Enum<T>> requireEnumName(
    value: String,
    fieldName: String,
): T {
    return enumValues<T>().firstOrNull { entry -> entry.name == value }
        ?: throw IllegalArgumentException("Unsupported $fieldName: $value.")
}

private fun String?.parseUuid(fieldName: String): UUID {
    return runCatching { UUID.fromString(requireNotNull(this)) }
        .getOrElse { throw IllegalArgumentException("Invalid $fieldName.", it) }
}

private fun String.parseLocalDateIso(fieldName: String): String {
    val date = runCatching { LocalDate.parse(this) }
        .getOrElse { throw IllegalArgumentException("Invalid $fieldName.", it) }
    return date.atStartOfDay().requireBackupDate(fieldName).toLocalDate().toString()
}

private fun validateImportPair(
    sourceApp: String?,
    externalId: String?,
    label: String,
): Pair<String, String>? {
    require((sourceApp == null) == (externalId == null)) {
        "$label import provenance must be either fully set or fully absent."
    }
    if (sourceApp == null) return null
    require(sourceApp in ExternalTrackerSourceApp.storageValues) {
        "$label has unsupported import source $sourceApp."
    }
    require(!externalId.isNullOrBlank()) {
        "$label import external ID must not be blank."
    }
    return sourceApp to externalId
}

private fun validatePanelImportPair(
    sourceApp: String?,
    panelKey: Long?,
    label: String,
): Pair<String, Long>? {
    require((sourceApp == null) == (panelKey == null)) {
        "$label import provenance must be either fully set or fully absent."
    }
    if (sourceApp == null) return null
    require(sourceApp in ExternalTrackerSourceApp.storageValues) {
        "$label has unsupported import source $sourceApp."
    }
    return sourceApp to checkNotNull(panelKey)
}

private fun requireZoneId(
    value: String,
    fieldName: String,
): String {
    return ZoneId.of(value).id.also {
        require(it == value) { "Invalid $fieldName: $value." }
    }
}

private fun Double?.requirePositiveFinite(fieldName: String): Double {
    require(this != null && isFinite() && this > 0.0) {
        "$fieldName must be a positive finite number."
    }
    return this
}

private fun Float.requireFiniteIn(
    range: ClosedFloatingPointRange<Float>,
    fieldName: String,
): Float {
    require(isFinite() && this in range) {
        "$fieldName must be finite and between ${range.start} and ${range.endInclusive}."
    }
    return this
}

private fun normalizeCustomField(
    value: String,
    fieldName: String,
): String {
    require(value.isNotBlank()) { "$fieldName must not be blank." }
    return normalizeAnalyteField(value)
}

private fun closeEnough(
    expected: Double,
    actual: Double,
    epsilon: Double = 1e-6,
): Boolean {
    return abs(expected - actual) <= epsilon
}

private val IMPORTED_ESTRADIOL_PILL_KEYS = setOf(
    MedicationKey.ESTRADIOL,
    MedicationKey.ESTRADIOL_VALERATE,
)

private val IMPORTED_ANTIANDROGEN_PILL_KEYS = setOf(
    MedicationKey.CYPROTERONE_ACETATE,
    MedicationKey.SPIRONOLACTONE,
    MedicationKey.BICALUTAMIDE,
    MedicationKey.FINASTERIDE,
)

private fun Double?.requireValidPatchWear(applicationType: MedicationApplicationType, owner: String): Double? {
    require(isValidPatchWearHours(applicationType, this)) { "$owner has an invalid patch wear time." }
    return this
}
