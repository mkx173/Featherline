package com.mkx.hrttracker.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.NoteEntity
import com.mkx.hrttracker.data.local.TrackedDateEntity
import com.mkx.hrttracker.data.repository.BloodTestRepository
import com.mkx.hrttracker.data.repository.JournalRepository
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineRepository
import com.mkx.hrttracker.data.repository.PkCalibrationStorageRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.data.repository.UserProfileRepository
import com.mkx.hrttracker.model.bloodtest.BloodTestPanel
import com.mkx.hrttracker.model.bloodtest.BloodTestResult
import com.mkx.hrttracker.model.bloodtest.BloodTestResultAnalyte
import com.mkx.hrttracker.model.home.DEFAULT_HOME_CARD_ORDER
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupMedication
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.pk.E2CalibrationMetadata
import com.mkx.hrttracker.util.backupFileNameTimestampFormatter
import com.mkx.hrttracker.widget.WidgetAppearanceCodec
import com.mkx.hrttracker.widget.WidgetAppearanceRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupExportService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val databaseHolder: DatabaseHolder,
    private val settingsRepository: SettingsRepository,
    private val userProfileRepository: UserProfileRepository,
    private val medicineRepository: MedicineRepository,
    private val medicationGroupRepository: MedicationGroupRepository,
    private val medicationLogRepository: MedicationLogRepository,
    private val bloodTestRepository: BloodTestRepository,
    private val pkCalibrationStorageRepository: PkCalibrationStorageRepository,
    private val widgetAppearanceRepository: WidgetAppearanceRepository,
    private val journalRepository: JournalRepository,
    private val backupCrypto: BackupCrypto,
    private val keyringCrypto: KeyringCrypto,
    private val backupDevice: BackupDevice = BackupDevice(context),
) {
    // Paths of the prepared backups this process created; see discardAbandonedPreparedBackups.
    private val preparedThisProcess = mutableSetOf<String>()

    // The save dialog's documents being written or deleted now, a backup's or an export's. A cancelled
    // save writes on (see abandonableIo) and deletes its file when it ends, so a second save
    // to the same document waits its turn by failing; the save dialog offers that file again.
    private val documentsBeingWritten = ConcurrentHashMap.newKeySet<Uri>()

    internal suspend fun buildBackupSnapshotJson(
        exportedAt: Instant = Instant.now(),
    ): String = withContext(Dispatchers.IO) {
        BackupSnapshotJsonCodec.encode(buildSnapshot(exportedAt))
    }

    /**
     * Export as JSON: the snapshot, unencrypted, written to [fileUri], the document the save
     * dialog made. Built in memory before the document is opened, and written straight
     * there, never through cacheDir.
     */
    suspend fun writePlainExport(
        fileUri: Uri,
        exportedAt: Instant = Instant.now(),
    ) = writeChosenDocument(
        fileUri,
        build = { BackupSnapshotJsonCodec.encode(buildSnapshot(exportedAt).forPlainExport()).toByteArray(Charsets.UTF_8) },
        write = { bytes, outputStream -> outputStream.write(bytes) },
    )

    /**
     * Writes [fileUri], from a save dialog. The dialog also hands back an existing file the
     * user chose to replace, by the same kind of URI, so only a document the provider states
     * is empty, the dialog's new one, is written. One with contents is refused
     * ([ChosenFileExistsException]); one whose size can't be learned is refused too, as a
     * failed save. Either way it is left as it was. [build] runs before the document is
     * opened, and a failure after the check deletes the document, which was empty or ours.
     */
    private suspend fun <T> writeChosenDocument(
        fileUri: Uri,
        build: suspend () -> T,
        write: (T, OutputStream) -> Unit,
    ) {
        // Refused without touching the document: it is the earlier save's until that ends.
        if (!documentsBeingWritten.add(fileUri)) {
            throw IOException("An earlier save to the chosen file is still being written.")
        }
        try {
            withContext(Dispatchers.IO) {
                when (documentSize(fileUri)) {
                    0L -> Unit
                    null -> throw IOException("The chosen file's size is unknown, so it may not be new.")
                    else -> throw ChosenFileExistsException()
                }
                try {
                    val content = build()
                    // "wt": nothing of an earlier write is left after this one.
                    context.contentResolver.openOutputStream(fileUri, "wt")?.use { outputStream ->
                        write(content, outputStream)
                    } ?: throw IOException("Unable to open the chosen file.")
                } catch (error: Exception) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, fileUri) }
                    throw error
                }
            }
        } finally {
            documentsBeingWritten.remove(fileUri)
        }
    }

    /**
     * Deletes the file of a save that was cancelled while it was still being written. Not one
     * a later save is writing by now. The delete holds the document as a write does, so a save
     * chosen meanwhile is refused; once the cancelled write has landed, its file isn't empty,
     * so a save choosing it is refused as an existing file.
     */
    suspend fun deleteAbandonedExport(fileUri: Uri) {
        if (!documentsBeingWritten.add(fileUri)) return
        try {
            withContext(Dispatchers.IO + NonCancellable) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, fileUri) }
            }
        } finally {
            documentsBeingWritten.remove(fileUri)
        }
    }

    /**
     * A save dialog answered when there was nothing left to write (the process died while it
     * was open): the empty document it made goes, a file the user chose to write over stays.
     */
    suspend fun discardUnwrittenDocument(fileUri: Uri) {
        if (!documentsBeingWritten.add(fileUri)) return
        try {
            withContext(Dispatchers.IO + NonCancellable) {
                if (documentSize(fileUri) == 0L) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, fileUri) }
                }
            }
        } finally {
            documentsBeingWritten.remove(fileUri)
        }
    }

    // The size the provider states, or null where it gives none or can't be asked.
    private fun documentSize(fileUri: Uri): Long? = runCatching {
        context.contentResolver.query(fileUri, arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null, null)
            ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
    }.getOrNull()

    /** Encrypts with the backup master key [mk] (container v4) and embeds [keyringJson]. */
    suspend fun prepareBackupExport(
        mk: ByteArray,
        keyringJson: String,
        exportedAt: Instant = Instant.now(),
    ): PreparedBackupExport = prepareExport(buildBackupFileName(exportedAt)) {
        encryptBackupSnapshot(buildSnapshot(exportedAt), mk, keyringJson, backupCrypto, keyringCrypto)
    }

    /** Encrypts with [password] (container v3): the backup while the new one is off ([NewBackupFlag]). */
    suspend fun prepareBackupExport(
        password: String,
        exportedAt: Instant = Instant.now(),
    ): PreparedBackupExport = prepareExport(buildBackupFileName(exportedAt, extension = LEGACY_BACKUP_FILE_EXTENSION)) {
        val json = buildBackupSnapshotJson(exportedAt).toByteArray(Charsets.UTF_8)
        val passwordChars = password.toCharArray()
        try {
            backupCrypto.encrypt(plaintext = json, password = passwordChars)
        } finally {
            json.fill(0)
            passwordChars.fill(' ')
        }
    }

    private suspend fun prepareExport(
        displayName: String,
        encrypt: suspend () -> ByteArray,
    ): PreparedBackupExport {
        var createdFile: File? = null
        try {
            return withContext(Dispatchers.IO) {
                val payload = encrypt()
                val tempFile = synchronized(preparedThisProcess) {
                    File.createTempFile(
                        PREPARED_BACKUP_FILE_PREFIX,
                        PREPARED_BACKUP_FILE_SUFFIX,
                        context.cacheDir,
                    ).also { file -> preparedThisProcess += file.absolutePath }
                }
                createdFile = tempFile

                try {
                    try {
                        tempFile.outputStream().use { outputStream ->
                            outputStream.write(payload)
                        }
                    } catch (error: Exception) {
                        tempFile.delete()
                        throw error
                    }
                } finally {
                    payload.fill(0)
                }

                PreparedBackupExport(
                    displayName = displayName,
                    tempFilePath = tempFile.absolutePath,
                )
            }
        } catch (error: CancellationException) {
            // Cancelled once the file was written, the caller never gets it to delete.
            createdFile?.delete()
            throw error
        }
    }

    /**
     * Backup to file: the prepared backup copied into [fileUri], the document the save
     * dialog made. The dialog's grant lasts for this write.
     */
    suspend fun exportPreparedBackup(
        fileUri: Uri,
        preparedBackupExport: PreparedBackupExport,
    ) {
        try {
            writeChosenDocument(
                fileUri,
                // A prepared file that is gone fails here, before the document is opened.
                build = {
                    File(preparedBackupExport.tempFilePath).also {
                        if (!it.exists()) throw IOException("Prepared backup payload is no longer available.")
                    }
                },
                write = { tempFile, outputStream -> tempFile.inputStream().use { it.copyTo(outputStream) } },
            )
        } finally {
            discardPreparedBackup(preparedBackupExport)
        }
    }

    // NonCancellable: a cancelled caller's finally, such as exportPreparedBackup's, still deletes.
    suspend fun discardPreparedBackup(
        preparedBackupExport: PreparedBackupExport,
    ) = withContext(Dispatchers.IO + NonCancellable) {
        File(preparedBackupExport.tempFilePath).delete()
    }

    /**
     * Deletes the prepared backups an earlier process left, such as one whose process died
     * while the save dialog was open. One this process prepared is still an export's,
     * waiting for the picker or being written, or already deleted.
     */
    suspend fun discardAbandonedPreparedBackups(): Unit = withContext(Dispatchers.IO) {
        synchronized(preparedThisProcess) {
            context.cacheDir.listFiles { file ->
                file.name.startsWith(PREPARED_BACKUP_FILE_PREFIX) &&
                        file.name.endsWith(PREPARED_BACKUP_FILE_SUFFIX) &&
                        file.absolutePath !in preparedThisProcess
            }?.forEach(File::delete)
        }
    }

    internal suspend fun buildSnapshot(
        exportedAt: Instant,
    ): BackupSnapshot {
        val settings = settingsRepository.getCurrentSettings()
        val onboardingCompleted = settingsRepository.onboardingCompleted.first()
        val pkCalibrationIntroSeen = settingsRepository.pkCalibrationIntroSeen.first()
        val stockNudgeEnabled = settingsRepository.stockNudgeEnabledFlow.first()
        val stockNudgeUserEnabled = settingsRepository.stockNudgeUserEnabledFlow.first()
        val homeCardLayout = settingsRepository.homeCardLayoutFlow.first()
        // Export must not snapshot Default while un-migrated legacy values still exist
        // (the fire-and-forget startup migration may have failed); idempotent, so
        // awaiting it here is safe — same pattern as WidgetConfigActivity. Let a
        // migration failure propagate and fail the whole export: with the store left
        // unseeded, currentEffective(null) reads Default, so swallowing the failure
        // would silently bake Default over the user's real (still-legacy) widget
        // settings — worse than a failed export the user can retry.
        widgetAppearanceRepository.migrateFromLegacySettingsIfNeeded()
        val defaultAppearance = widgetAppearanceRepository.currentEffective(null)
        // Before the transaction: the first id() writes it to prefs.
        val deviceName = backupDevice.name()
        val deviceId = backupDevice.id()
        val appVersion = backupDevice.appVersion()
        // Every Room read in one transaction. A writer committing between two of them,
        // such as an import adding a medicine and its doses after the medicines were read,
        // would leave doses the backup has no medicine for, and restore rejects that file.
        // ponytail: Room's compat mode has only write transactions, so writers wait for
        // these reads (not the encryption after them).
        return databaseHolder.withTransaction {
            val userProfile = userProfileRepository.getCurrentProfile()
            // Pulled before groups/logs so the importer can build its valid-medicine
            // set up front and reject any item or log that references a row absent
            // from this list.
            val medicines = medicineRepository.getAll()
            val medicationGroups = medicationGroupRepository.getGroups()
            val medicationLogs = medicationLogRepository.getEntries()
            val customBloodAnalytes = bloodTestRepository.getCustomAnalytes()
            val bloodTestPanels = bloodTestRepository.getPanels()
            val calibrationMetadataByResultId = pkCalibrationStorageRepository.getAllMetadata()
                .associateBy { metadata -> metadata.resultId }
            val trackedDates = journalRepository.getTrackedDateEntities()
            val notes = journalRepository.getNoteEntities()

            BackupSnapshot(
                exportedAtEpochMillis = exportedAt.toEpochMilli(),
                deviceName = deviceName,
                deviceId = deviceId,
                appVersion = appVersion,
                app = BackupAppSnapshot(
                    packageName = BACKUP_APP_PACKAGE_NAME,
                ),
                settings = BackupSettingsSnapshot(
                    darkModeOption = settings.darkModeOption.name,
                    adaptiveColorEnabled = settings.adaptiveColorEnabled,
                    pureBlackEnabled = settings.pureBlackEnabled,
                    hazeBlurEnabled = settings.hazeBlurEnabled,
                    classicNavigationBarEnabled = settings.classicNavigationBarEnabled,
                    remindersEnabled = settings.remindersEnabled,
                    reminderRepeatCount = settings.reminderRepeats.count,
                    reminderRepeatIntervalMinutes = settings.reminderRepeats.intervalMinutes,
                    healthConnectWeightSyncEnabled = settings.healthConnectWeightSyncEnabled,
                    showArchivedGroupRecords = settings.showArchivedGroupRecords,
                    hideReferenceRanges = settings.hideReferenceRanges,
                    // Do not include screenLockProtectionEnabled; app-lock protection stays local.
                    // Restore keeps these two local as well; older versions need them to read the file.
                    appLockGracePeriodOption = settings.appLockGracePeriodOption.name,
                    hideScreenContentEnabled = settings.hideScreenContentEnabled,
                    onboardingCompleted = onboardingCompleted,
                    pkCalibrationIntroSeen = pkCalibrationIntroSeen,
                    appLanguageOption = if (settings.appLanguageFollowsSystem) {
                        FOLLOW_SYSTEM_APP_LANGUAGE
                    } else {
                        settings.appLanguageOption.name
                    },
                    homeE2DisplayUnit = settings.homeE2DisplayUnit.storageValue,
                    homeTDisplayUnit = settings.homeTDisplayUnit.storageValue,
                    hrtMode = settings.hrtMode.name,
                    homeE2ChartWindow = settings.homeE2ChartWindowOption.name,
                    calibrationDefaultUnits = settings.calibrationDefaultUnits.entries
                        .associate { (analyteKey, unitKey) ->
                            analyteKey.storageValue to unitKey.storageValue
                        },
                    lastSeenTimeZoneId = settings.lastSeenTimeZoneId,
                    hideMedicationDetails = settings.hideMedicationDetails,
                    // legacy mirrors for forward-compat readers:
                    // Mirrors must stay derived from defaultAppearance — never set independently.
                    widgetContentScale = defaultAppearance.contentScale,
                    widgetBackgroundAlpha = defaultAppearance.backgroundAlpha,
                    widgetDarkModeOption = defaultAppearance.darkMode.name,
                    widgetAppearance = WidgetAppearanceCodec.encode(defaultAppearance),
                    groupNameCounter = settings.groupNameCounter,
                    firstDayOfWeekOption = settings.firstDayOfWeekOption.name,
                    stockNudgeEnabled = stockNudgeEnabled,
                    stockNudgeUserEnabled = stockNudgeUserEnabled,
                    homeCardOrder = homeCardLayout.order.map { it.name },
                    // Stable hidden serialization: default-order filtered by membership, so
                    // exports are deterministic regardless of Set iteration order.
                    homeCardHidden = DEFAULT_HOME_CARD_ORDER.filter { it in homeCardLayout.hidden }
                        .map { it.name },
                ),
                userProfile = BackupUserProfileSnapshot(
                    weightKg = userProfile.weightKg,
                    weightOriginalValue = userProfile.weightOriginalValue,
                    weightOriginalUnit = userProfile.weightOriginalUnit.name,
                    updatedAtEpochMillis = userProfile.updatedAt?.toEpochMilli(),
                    weightMeasuredAtEpochMillis = userProfile.weightMeasuredAt?.toEpochMilli(),
                ),
                medicines = medicines.map { medicine -> medicine.toBackupSnapshot() },
                medicationGroups = medicationGroups.map { group -> group.toBackupSnapshot() },
                medicationLogs = medicationLogs.map { entry -> entry.toBackupSnapshot() },
                customBloodAnalytes = customBloodAnalytes.map { analyte ->
                    BackupCustomBloodAnalyteSnapshot(
                        uuid = analyte.uuid.toString(),
                        abbreviation = analyte.abbreviation,
                        name = analyte.name,
                        unitLabel = analyte.unitLabel,
                        createdAtEpochMillis = analyte.createdAt.toEpochMilli(),
                        updatedAtEpochMillis = analyte.updatedAt.toEpochMilli(),
                        archivedAtEpochMillis = analyte.archivedAt?.toEpochMilli(),
                    )
                },
                bloodTestPanels = bloodTestPanels.map { panel ->
                    panel.toBackupSnapshot(calibrationMetadataByResultId)
                },
                trackedDates = trackedDates.map { trackedDate -> trackedDate.toBackupSnapshot() },
                notes = notes.map { note -> note.toBackupSnapshot() },
            )
        }
    }

    private fun Medicine.toBackupSnapshot(): BackupMedicineSnapshot {
        val storageFields = preparation.toBackupStorageFields()
        return BackupMedicineSnapshot(
            uuid = uuid.toString(),
            selectionKind = selection.kind.name,
            // PATCH_OFF singleton reuses the CATALOG selectionKind for storage
            // (kind is CATALOG) but has no medicationKey / customName; the
            // preparationType PATCH_OFF marker rebuilds the PatchOff selection
            // on restore. Mirrors MedicineEntityMappers.toEntity.
            medicationKey = when {
                preparation is MedicinePreparation.ImportedInjection -> preparation.ester.name
                preparation is MedicinePreparation.ImportedGel -> when (category) {
                    MedicationCategory.TESTOSTERONE -> MedicationKey.TESTOSTERONE_GEL.name
                    else -> MedicationKey.ESTRADIOL.name
                }
                else -> when (val currentSelection = selection) {
                    is MedicineSelection.Catalog -> currentSelection.medicationKey.name
                    is MedicineSelection.Custom -> null
                    is MedicineSelection.PatchOff -> null
                }
            },
            customMedicationName = when (val currentSelection = selection) {
                is MedicineSelection.Catalog -> null
                is MedicineSelection.Custom -> currentSelection.medicationName
                is MedicineSelection.PatchOff -> null
            },
            customMedicationNameNormalized = when (val currentSelection = selection) {
                is MedicineSelection.Catalog -> null
                is MedicineSelection.Custom -> currentSelection.normalizedMedicationName
                is MedicineSelection.PatchOff -> null
            },
            category = category.name,
            preparationType = storageFields.preparationType,
            strengthMgPerTablet = storageFields.strengthMgPerTablet,
            strengthMgPerVial = storageFields.strengthMgPerVial,
            concentrationMgPerMl = storageFields.concentrationMgPerMl,
            vialVolumeMl = storageFields.vialVolumeMl,
            concentrationPercent = storageFields.concentrationPercent,
            sachetWeightGrams = storageFields.sachetWeightGrams,
            containerWeightGrams = storageFields.containerWeightGrams,
            patchTotalMg = storageFields.patchTotalMg,
            patchReleaseRateMcgPerDay = storageFields.patchReleaseRateMcgPerDay,
            displayName = displayName,
            identityKey = identityKey,
            createdAtEpochMillis = createdAt.toEpochMilli(),
            updatedAtEpochMillis = updatedAt.toEpochMilli(),
            archivedAtEpochMillis = archivedAt?.toEpochMilli(),
            displayDoseUnit = displayDoseUnit.name,
            importedFromExternalTracker = importedFromExternalTracker,
            stock = if (stock.trackingEnabled) {
                BackupMedicineStockSnapshot(
                    trackingEnabled = true,
                    unitsRemaining = stock.unitsRemaining,
                    unitsLastTotal = stock.unitsLastTotal,
                    openContainerAmount = stock.openContainerAmount,
                    warnAtDaysRemaining = stock.warnAtDaysRemaining,
                    stockGeneration = stock.generation,
                )
            } else {
                null
            },
        )
    }

    private fun MedicationGroup.toBackupSnapshot(): BackupMedicationGroupSnapshot {
        return BackupMedicationGroupSnapshot(
            uuid = uuid.toString(),
            name = name,
            colorKey = colorKey.name,
            notificationsEnabled = notificationsEnabled,
            schedule = schedule.toBackupSnapshot(),
            medications = medications.map { medication -> medication.toBackupSnapshot() },
            createdAtEpochMillis = createdAt.toEpochMilli(),
            updatedAtEpochMillis = updatedAt.toEpochMilli(),
            archivedAtEpochMillis = archivedAt?.toEpochMilli(),
            archivedAtLocalIso = archivedAtLocal?.toString(),
            includePastScheduledSlots = includePastScheduledSlots,
            replacedByGroupUuid = replacedByGroupUuid?.toString(),
            recreatedFromGroupUuid = recreatedFromGroupUuid?.toString(),
            dayEndsAtFourAm = schedule.dayBoundary.endsAtFourAm,
            earlierRevisions = earlierRevisions.map { earlier ->
                BackupPlanRevisionSnapshot(
                    untilLocalIso = earlier.until.toString(),
                    schedule = earlier.schedule.toBackupSnapshot(),
                    medications = earlier.medications.map { medication -> medication.toBackupSnapshot() },
                    dayEndsAtFourAm = earlier.schedule.dayBoundary.endsAtFourAm,
                )
            },
        )
    }

    private fun MedicationGroupSchedule.toBackupSnapshot() = BackupMedicationGroupScheduleSnapshot(
        type = type.name,
        interval = interval,
        sinceEpochDay = since.toEpochDay(),
        weeklyDaysOfWeek = weeklyDaysOfWeek
            .map { dayOfWeek -> dayOfWeek.value }
            .sorted(),
        times = timeSlots.map { slot ->
            BackupMedicationGroupScheduleTimeSnapshot(
                uuid = slot.uuid.toString(),
                hourOfDay = slot.time.hour,
                minuteOfHour = slot.time.minute,
                effectiveFromLocalIso = slot.effectiveFrom.toString(),
            )
        },
    )

    private fun MedicationGroupMedication.toBackupSnapshot(): BackupMedicationGroupItemSnapshot {
        val instructionFields = doseInstruction.toBackupFields()
        return BackupMedicationGroupItemSnapshot(
            uuid = uuid.toString(),
            count = count,
            medicineUuid = medicineUuid?.toString(),
            applicationType = applicationType.name,
            doseInstructionKind = instructionFields.kind,
            tabletFractionNumerator = instructionFields.tabletFractionNumerator,
            tabletFractionDenominator = instructionFields.tabletFractionDenominator,
            doseVolumeMl = instructionFields.doseVolumeMl,
            doseWeightGrams = instructionFields.doseWeightGrams,
            gelApplicationArea = "DEFAULT",
            patchWearHours = patchWearHours,
            isSubcutaneous = isSubcutaneous,
        )
    }

    private fun MedicationLogEntry.toBackupSnapshot(): BackupMedicationLogSnapshot {
        val instructionFields = doseInstruction.toBackupFields()
        return BackupMedicationLogSnapshot(
            uuid = uuid.toString(),
            category = category.name,
            medicineUuid = medicineUuid?.toString(),
            applicationType = applicationType.name,
            doseInstructionKind = instructionFields.kind,
            tabletFractionNumerator = instructionFields.tabletFractionNumerator,
            tabletFractionDenominator = instructionFields.tabletFractionDenominator,
            doseVolumeMl = instructionFields.doseVolumeMl,
            doseWeightGrams = instructionFields.doseWeightGrams,
            gelApplicationArea = "DEFAULT",
            equivalentE2Mg = equivalentE2Mg,
            doseAmountDelta = doseAmountDelta,
            patchWearHours = patchWearHours,
            sourceGroupUuid = sourceGroupUuid?.toString(),
            scheduleTimeUuid = scheduleTimeUuid?.toString(),
            appliedAtEpochMillis = appliedAt.toEpochMilli(),
            appliedAtTimeZoneId = appliedAtTimeZoneId,
            scheduledForIso = scheduledFor?.toString(),
            count = count,
            importSourceApp = importSourceApp,
            importExternalId = importExternalId,
            patchRemovedAtEpochMillis = patchRemovedAt?.toEpochMilli(),
            isSubcutaneous = isSubcutaneous,
            patchEndImported = patchEndImported,
        )
    }

    private fun DoseInstruction.toBackupFields(): BackupDoseInstructionFields {
        return BackupDoseInstructionFields(
            kind = kind.name,
            tabletFractionNumerator = (this as? DoseInstruction.TabletFraction)?.numerator,
            tabletFractionDenominator = (this as? DoseInstruction.TabletFraction)?.denominator,
            doseVolumeMl = (this as? DoseInstruction.VolumeMl)?.valueMl,
            doseWeightGrams = (this as? DoseInstruction.WeightGrams)?.valueGrams,
        )
    }

    private fun MedicinePreparation.toBackupStorageFields(): BackupMedicineStorageFields {
        return when (this) {
            is MedicinePreparation.Pill -> BackupMedicineStorageFields(
                preparationType = type.name,
                strengthMgPerTablet = strengthMgPerTablet,
            )

            is MedicinePreparation.Capsule -> BackupMedicineStorageFields(
                preparationType = type.name,
                strengthMgPerTablet = strengthMgPerCapsule,
            )

            is MedicinePreparation.InjectionSingleUseVial -> BackupMedicineStorageFields(
                preparationType = type.name,
                strengthMgPerVial = strengthMgPerVial,
            )

            is MedicinePreparation.InjectionMultiUseVial -> BackupMedicineStorageFields(
                preparationType = type.name,
                concentrationMgPerMl = concentrationMgPerMl,
                vialVolumeMl = vialVolumeMl,
            )

            is MedicinePreparation.GelSachet -> BackupMedicineStorageFields(
                preparationType = type.name,
                concentrationPercent = concentrationPercent,
                sachetWeightGrams = sachetWeightGrams,
            )

            is MedicinePreparation.GelContainer -> BackupMedicineStorageFields(
                preparationType = type.name,
                concentrationPercent = concentrationPercent,
                containerWeightGrams = containerWeightGrams,
            )

            is MedicinePreparation.ImportedInjection -> BackupMedicineStorageFields(
                preparationType = type.name,
                strengthMgPerVial = administeredMg,
            )

            is MedicinePreparation.ImportedGel -> BackupMedicineStorageFields(
                preparationType = type.name,
                strengthMgPerVial = appliedEstradiolMg,
            )

            is MedicinePreparation.Patch -> when (val currentSpecification = specification) {
                is MedicinePreparation.PatchSpecification.TotalMg -> BackupMedicineStorageFields(
                    preparationType = type.name,
                    patchTotalMg = currentSpecification.valueMg,
                )

                is MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay -> BackupMedicineStorageFields(
                    preparationType = type.name,
                    patchReleaseRateMcgPerDay = currentSpecification.valueMcgPerDay,
                )
            }

            // No numeric columns; the preparationType marker is the whole payload.
            is MedicinePreparation.PatchOff -> BackupMedicineStorageFields(
                preparationType = type.name,
            )
        }
    }

    private fun BloodTestPanel.toBackupSnapshot(
        calibrationMetadataByResultId: Map<UUID, E2CalibrationMetadata>,
    ): BackupBloodTestPanelSnapshot {
        return BackupBloodTestPanelSnapshot(
            uuid = uuid.toString(),
            collectedAtInstantEpochMillis = collectedAt.toEpochMilli(),
            collectedAtTimeZoneId = collectedAtTimeZoneId,
            notes = notes,
            timeSinceLastEstradiolDoseMillis = timeSinceLastEstradiolDoseMillis,
            timeSinceLastTestosteroneDoseMillis = timeSinceLastTestosteroneDoseMillis,
            createdAtEpochMillis = createdAt.toEpochMilli(),
            updatedAtEpochMillis = updatedAt.toEpochMilli(),
            importSourceApp = importSourceApp,
            importPanelKey = importPanelKey,
            results = results.map { result ->
                result.toBackupSnapshot(calibrationMetadataByResultId[result.uuid])
            },
        )
    }

    private fun BloodTestResult.toBackupSnapshot(
        calibrationMetadata: E2CalibrationMetadata?,
    ): BackupBloodTestResultSnapshot {
        return BackupBloodTestResultSnapshot(
            uuid = uuid.toString(),
            createdAtEpochMillis = createdAt.toEpochMilli(),
            displayOrder = displayOrder,
            builtinAnalyteKey = (analyte as? BloodTestResultAnalyte.Builtin)?.key?.storageValue,
            customAnalyteUuid = (analyte as? BloodTestResultAnalyte.Custom)?.uuid?.toString(),
            value = value,
            unitSnapshot = unitSnapshot,
            canonicalValue = canonicalValue,
            importSourceApp = importSourceApp,
            importExternalId = importExternalId,
            calibrationDisposition = calibrationMetadata?.disposition?.name,
            calibrationMetadataUpdatedAtEpochMillis =
                calibrationMetadata?.updatedAt?.toEpochMilli(),
        )
    }

    private fun TrackedDateEntity.toBackupSnapshot(): BackupTrackedDateSnapshot {
        return BackupTrackedDateSnapshot(
            uuid = uuid,
            name = name,
            iconKey = iconKey,
            dateIso = dateIso,
            paletteKey = paletteKey,
            heroBackgroundKey = heroBackgroundKey,
            pinnedOrder = pinnedOrder,
            createdAtEpochMillis = createdAtEpochMillis,
            updatedAtEpochMillis = updatedAtEpochMillis,
        )
    }

    private fun NoteEntity.toBackupSnapshot(): BackupNoteSnapshot {
        return BackupNoteSnapshot(
            uuid = uuid,
            dateIso = dateIso,
            text = text,
            createdAtEpochMillis = createdAtEpochMillis,
            updatedAtEpochMillis = updatedAtEpochMillis,
        )
    }

    companion object {
        internal fun buildBackupFileName(
            exportedAt: Instant,
            zoneId: ZoneId = ZoneId.systemDefault(),
            extension: String = BACKUP_FILE_EXTENSION,
        ): String {
            val timestamp = backupFileNameTimestampFormatter().format(exportedAt.atZone(zoneId))
            return "featherline-backup-$timestamp$extension"
        }

        // What new files are named with; the legacy one, a password backup's. Restore checks neither name nor type (the
        // picker offers */* and the magic decides), so v1.4.2's ".hrtbackup"
        // files open as they always did.
        internal const val BACKUP_FILE_EXTENSION = ".flbackup"
        internal const val LEGACY_BACKUP_FILE_EXTENSION = ".hrtbackup"
        internal const val BACKUP_MIME_TYPE = "application/octet-stream"
        private const val PREPARED_BACKUP_FILE_PREFIX = "prepared-backup-"
        private const val PREPARED_BACKUP_FILE_SUFFIX = ".tmp"
    }
}

/** The save dialog handed back a file that already has contents: nothing was written. */
class ChosenFileExistsException : IOException("The chosen file already exists.")

data class PreparedBackupExport(
    val displayName: String,
    val tempFilePath: String,
)

private data class BackupDoseInstructionFields(
    val kind: String,
    val tabletFractionNumerator: Int?,
    val tabletFractionDenominator: Int?,
    val doseVolumeMl: Double?,
    val doseWeightGrams: Double?,
)

private data class BackupMedicineStorageFields(
    val preparationType: String,
    val strengthMgPerTablet: Double? = null,
    val strengthMgPerVial: Double? = null,
    val concentrationMgPerMl: Double? = null,
    val vialVolumeMl: Double? = null,
    val concentrationPercent: Double? = null,
    val sachetWeightGrams: Double? = null,
    val containerWeightGrams: Double? = null,
    val patchTotalMg: Double? = null,
    val patchReleaseRateMcgPerDay: Double? = null,
)
