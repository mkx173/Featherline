package com.mkx.hrttracker.data.importer

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.data.backup.BackupSnapshotJsonCodec
import com.mkx.hrttracker.data.backup.exportServiceFor
import com.mkx.hrttracker.data.backup.toValidatedSnapshot
import com.mkx.hrttracker.data.local.BloodTestPanelEntity
import com.mkx.hrttracker.data.local.BloodTestResultEntity
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.local.MedicationLogEntryEntity
import com.mkx.hrttracker.data.local.MedicineEntity
import com.mkx.hrttracker.data.repository.BloodTestRepository
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.toEntity
import com.mkx.hrttracker.data.repository.toMedicationLogEntryModel
import com.mkx.hrttracker.data.repository.toMedicineModelStrict
import com.mkx.hrttracker.model.medication.DoseInstructionKind
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.firstRemovalAfter
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.testCustomMedicine
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalImportServiceTest {
    private val databaseHolder: DatabaseHolder = mockk()
    private val homeSnapshotRepository: HomeSnapshotRepository = mockk()
    private val diagnosticsLogger: AppDiagnosticsLogger = mockk(relaxed = true)

    private lateinit var database: HrtTrackerDatabase
    private lateinit var service: ExternalImportService

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            HrtTrackerDatabase::class.java,
        )
            .allowMainThreadQueries()
            .build()

        every { databaseHolder.get() } returns database
        coEvery {
            databaseHolder.withTransaction<ExternalImportCommitResult>(any())
        } coAnswers {
            database.withTransaction {
                firstArg<suspend (HrtTrackerDatabase) -> ExternalImportCommitResult>()
                    .invoke(database)
            }
        }
        coEvery {
            homeSnapshotRepository.runHomeDataMutation<ExternalImportCommitResult>(any())
        } coAnswers {
            firstArg<suspend () -> ExternalImportCommitResult>().invoke()
        }

        service = ExternalImportService(
            parser = ExternalImportParser(),
            databaseHolder = databaseHolder,
            homeSnapshotRepository = homeSnapshotRepository,
            diagnosticsLogger = diagnosticsLogger,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun firstImportCreatesImportedMedicinesAndRowsWithProvenance() = runTest {
        val preview = service.buildPreview(
            json = transmtfJson(
                events = """
                    { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                """.trimIndent(),
                labs = """
                    { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 120 }
                """.trimIndent(),
            ),
            now = NOW,
        )

        assertEquals(1, preview.medicationRowsToCreate)
        assertEquals(0, preview.medicationRowsToUpdate)
        assertEquals(1, preview.labRowsToCreate)
        assertEquals(0, preview.labRowsToUpdate)
        assertEquals(1, preview.importedMedicinesToCreate.size)
        assertEquals(emptyList<ImportedMedicineIdentity>(), preview.importedMedicinesToReuse)
        assertEquals(emptyList<MedicationLogEntryEntity>(), database.medicationLogDao().getEntries())

        val result = service.commit(preview, now = NOW)

        assertEquals(1, result.medicationRowsCreated)
        assertEquals(0, result.medicationRowsUpdated)
        assertEquals(1, result.labRowsCreated)
        assertEquals(0, result.labRowsUpdated)
        assertEquals(1, result.importedMedicinesCreated)
        assertEquals(0, result.importedMedicinesReused)

        val importedMedicine = database.medicineDao().getAll().single { medicine ->
            medicine.importedFromExternalTracker
        }
        assertEquals("E|transmtf|ORAL|ESTRADIOL|mg:2", importedMedicine.identityKey)
        assertEquals("CATALOG", importedMedicine.selectionKind)
        assertEquals("ESTRADIOL", importedMedicine.medicationKey)
        assertNull(importedMedicine.archivedAtEpochMillis)
        assertEquals("MG", importedMedicine.displayDoseUnit)

        val log = database.medicationLogDao().getImportedEntry("transmtf", "dose-a")
        checkNotNull(log)
        assertEquals(importedMedicine.uuid, log.medicineUuid)
        assertEquals("transmtf", log.importSourceApp)
        assertEquals("dose-a", log.importExternalId)
        assertEquals(null, log.sourceGroupUuid)
        assertEquals(null, log.scheduleTimeUuid)
        assertEquals(null, log.scheduledForIso)
        assertEquals(1, log.count)
        assertEquals(3_600_000L, log.appliedAtEpochMillis)

        val panel = database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L)
        checkNotNull(panel)
        assertEquals("transmtf", panel.panel.importSourceApp)
        assertEquals(7_200_000L, panel.panel.importPanelKey)
        assertEquals(1, panel.results.size)
        assertEquals("transmtf", panel.results.single().importSourceApp)
        assertEquals("lab-a", panel.results.single().importExternalId)
        assertEquals("e2", panel.results.single().builtinAnalyteKey)
    }

    @Test
    fun commitLogsImportedMedicineCounts() = runTest {
        val preview = service.buildPreview(
            json = transmtfJson(
                events = """
                    { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                """.trimIndent(),
                labs = "",
            ),
            now = NOW,
        )

        service.commit(preview = preview, now = NOW)

        verify {
            diagnosticsLogger.info(
                "ExternalImportService",
                match { message ->
                    message.contains("external_import_committed_medicines") &&
                        message.contains("created=1") &&
                        message.contains("reused=0")
                },
            )
        }
    }

    @Test
    fun importSkipsUnsupportedTransmtfE2LabUnitAndCommitsValidRows() = runTest {
        val preview = service.buildPreview(
            json = transmtfJson(
                events = """
                    { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                """.trimIndent(),
                labs = """
                    { "id": "lab-good", "timeH": 2, "unit": "pg/ml", "value": 120 },
                    { "id": "lab-bad", "timeH": 3, "unit": "ng/ml", "value": 0.12 }
                """.trimIndent(),
            ),
            now = NOW,
        )

        assertEquals(1, preview.medicationRowsToCreate)
        assertEquals(1, preview.labRowsToCreate)
        assertEquals(listOf(ExternalImportWarningReason.AMBIGUOUS_LAB_UNIT), preview.warningReasons())

        val result = service.commit(preview, now = NOW)

        assertEquals(1, result.medicationRowsCreated)
        assertEquals(1, result.labRowsCreated)
        assertEquals(listOf(ExternalImportWarningReason.AMBIGUOUS_LAB_UNIT), result.warningReasons())
        assertEquals(1, database.medicationLogDao().getEntries().size)
        assertEquals(1, database.bloodTestDao().getPanels().flatMap { panel -> panel.results }.size)
        assertNull(database.bloodTestDao().getImportedResult("transmtf", "lab-bad"))
    }

    @Test
    fun buildPreviewLogsSkippedWarningsWithRowDetailsForDebugDiagnostics() = runTest {
        service.buildPreview(
            json = transmtfJson(
                events = """
                    { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                """.trimIndent(),
                labs = """
                    { "id": "lab-good", "timeH": 2, "unit": "pg/ml", "value": 120 },
                    { "id": "lab-bad", "timeH": 3, "unit": "ng/ml", "value": 0.12 }
                """.trimIndent(),
            ),
            now = NOW,
        )

        verify {
            diagnosticsLogger.warning(
                "ExternalImportService",
                match { message ->
                    message.contains("external_import_skipped_row") &&
                            message.contains("reason=AMBIGUOUS_LAB_UNIT") &&
                            message.contains("externalId=lab-bad") &&
                            message.contains("rowIndex=1") &&
                            message.contains("Skipped lab row with ambiguous analyte unit.")
                },
                null,
            )
        }
    }

    @Test
    fun buildPreviewPerformsNoWritesAcrossImportedTables() = runTest {
        val existingMedicine = testMedicine(
            uuid = UUID.fromString("00000000-0000-0000-0000-000000000001"),
            key = MedicationKey.ESTRADIOL,
            preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
        ).toEntity()
        val existingLog = MedicationLogEntryEntity(
            uuid = "00000000-0000-0000-0000-000000000002",
            category = MedicationCategory.ESTRADIOL.name,
            medicineUuid = null,
            applicationType = MedicationApplicationType.PATCH_OFF.name,
            doseInstructionKind = DoseInstructionKind.NOOP.name,
            tabletFractionNumerator = null,
            tabletFractionDenominator = null,
            doseVolumeMl = null,
            doseWeightGrams = null,
            equivalentE2Mg = null,
            sourceGroupUuid = null,
            appliedAtEpochMillis = 1_000L,
            appliedAtTimeZoneId = ZoneId.systemDefault().id,
        )
        val existingPanel = BloodTestPanelEntity(
            uuid = "00000000-0000-0000-0000-000000000003",
            collectedAtInstantEpochMillis = 2_000L,
            collectedAtTimeZoneId = ZoneId.systemDefault().id,
            notes = "manual",
            timeSinceLastEstradiolDoseMillis = null,
            timeSinceLastTestosteroneDoseMillis = null,
            createdAtEpochMillis = 2_000L,
            updatedAtEpochMillis = 2_000L,
        )
        val existingResult = BloodTestResultEntity(
            uuid = "00000000-0000-0000-0000-000000000004",
            panelUuid = existingPanel.uuid,
            createdAtEpochMillis = 2_000L,
            displayOrder = 0,
            builtinAnalyteKey = "e2",
            customAnalyteUuid = null,
            value = 95.0,
            unitSnapshot = "pg_ml",
            canonicalValue = 95.0,
        )
        database.medicineDao().insert(existingMedicine)
        database.medicationLogDao().insertEntry(existingLog)
        database.bloodTestDao().insertPanel(existingPanel)
        database.bloodTestDao().insertResults(listOf(existingResult))

        val preview = service.buildPreview(
            json = transmtfJson(
                events = """
                    { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                """.trimIndent(),
                labs = """
                    { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 120 }
                """.trimIndent(),
            ),
            now = NOW,
        )

        assertEquals(1, preview.medicationRowsToCreate)
        assertEquals(1, preview.labRowsToCreate)
        assertEquals(listOf(existingMedicine), database.medicineDao().getAll())
        assertEquals(listOf(existingLog), database.medicationLogDao().getEntries())
        val panels = database.bloodTestDao().getPanels()
        assertEquals(listOf(existingPanel), panels.map { panel -> panel.panel })
        assertEquals(listOf(existingResult), panels.flatMap { panel -> panel.results })
    }

    @Test
    fun secondImportWithSameExternalIdsUpdatesExistingRowsAndKeepsMissingRows() = runTest {
        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = """
                        { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 },
                        { "id": "dose-b", "timeH": 2, "route": "oral", "ester": "E2", "doseMG": 1 }
                    """.trimIndent(),
                    labs = """
                        { "id": "lab-a", "timeH": 3, "unit": "pg/ml", "value": 120 },
                        { "id": "lab-b", "timeH": 4, "unit": "pg/ml", "value": 140 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )
        val originalDoseA = checkNotNull(database.medicationLogDao().getImportedEntry("transmtf", "dose-a"))
        val originalLabA = checkNotNull(database.bloodTestDao().getImportedResult("transmtf", "lab-a"))

        val preview = service.buildPreview(
            transmtfJson(
                events = """
                    { "id": "dose-a", "timeH": 5, "route": "oral", "ester": "E2", "doseMG": 1 }
                """.trimIndent(),
                labs = """
                    { "id": "lab-a", "timeH": 3, "unit": "pg/ml", "value": 200 }
                """.trimIndent(),
            ),
            now = NOW.plusSeconds(60),
        )

        assertEquals(0, preview.medicationRowsToCreate)
        assertEquals(1, preview.medicationRowsToUpdate)
        assertEquals(0, preview.labRowsToCreate)
        assertEquals(1, preview.labRowsToUpdate)

        val result = service.commit(preview, now = NOW.plusSeconds(60))

        assertEquals(0, result.medicationRowsCreated)
        assertEquals(1, result.medicationRowsUpdated)
        assertEquals(0, result.labRowsCreated)
        assertEquals(1, result.labRowsUpdated)

        val updatedDoseA = checkNotNull(database.medicationLogDao().getImportedEntry("transmtf", "dose-a"))
        assertEquals(originalDoseA.uuid, updatedDoseA.uuid)
        assertEquals(18_000_000L, updatedDoseA.appliedAtEpochMillis)
        assertNotEquals(originalDoseA.medicineUuid, updatedDoseA.medicineUuid)
        assertEquals(2, database.medicationLogDao().getEntries().size)
        assertTrue(
            database.medicationLogDao().getEntries().any { entry ->
                entry.importExternalId == "dose-b"
            }
        )

        val updatedLabA = checkNotNull(database.bloodTestDao().getImportedResult("transmtf", "lab-a"))
        assertEquals(originalLabA.uuid, updatedLabA.uuid)
        assertEquals(200.0, updatedLabA.value, 1e-9)
        assertEquals(2, database.bloodTestDao().getPanels().sumOf { panel -> panel.results.size })
        assertTrue(
            database.bloodTestDao().getPanels()
                .flatMap { panel -> panel.results }
                .any { resultEntity -> resultEntity.importExternalId == "lab-b" }
        )
    }

    @Test
    fun labOnlyExportsKeepTheirSourceWithoutDoseFields() = runTest {
        // All three write v2 metadata. HRT Recorder also writes doseTemplates, like Oyama.
        val lab = """{ "id": "lab", "timeH": 491100, "concValue": 180, "unit": "pg/ml" }"""
        val common = """
            "meta": { "version": 2, "exportedAt": "2026-12-12T03:00:00.000Z" },
            "weight": 60, "events": [], "labResults": [$lab]
        """.trimIndent()
        val exports = mapOf(
            ImportSource.TRANSMTF to """{ $common, "gelProducts": [] }""",
            ImportSource.OYAMA to """
                { $common, "mode": "transfem", "doseTemplates": [], "modes": {
                    "transfem": { "events": [], "labResults": [$lab], "doseTemplates": [] },
                    "transmasc": { "events": [], "labResults": [], "doseTemplates": [] }
                } }
            """.trimIndent(),
            ImportSource.HRT_RECORDER to """
                { $common, "doseTemplates": [], "medicationPlans": [], "planDoseRecords": [], "pillBottles": [],
                  "hrtRecorder": { "platform": "android-native", "version": "2.1.24", "versionCode": 124 } }
            """.trimIndent(),
        )
        for ((source, json) in exports) {
            val preview = service.buildPreview(json, now = NOW, source = source)
            assertEquals(source.app, preview.parseResult.sourceApp)
            assertTrue(preview.warnings.isEmpty())
            assertEquals(1, preview.labRowsToCreate)
            assertEquals(1, service.commit(preview, now = NOW).labRowsCreated)
        }
        val results = database.bloodTestDao().getPanels().flatMap { it.results }
        assertEquals(setOf("transmtf", "oyama", "nomtf"), results.map { it.importSourceApp }.toSet())
    }

    @Test
    fun fullTransmtfExportRecognizesRowsFromRepairedDownloads() = runTest {
        val meta = """{ "version": 2, "exportedAt": "2026-12-12T03:00:00.000Z", "repaired": true }"""
        val dose = """{ "id": "dose", "route": "oral", "timeH": 491000, "doseMG": 2, "ester": "EV", "weightKG": 60, "extras": {} }"""
        val lab = """{ "id": "lab", "timeH": 491100, "concValue": 550, "unit": "pmol/l" }"""
        for (json in listOf(
            """{ "meta": $meta, "weight": 60, "events": [$dose] }""",
            """{ "meta": $meta, "labResults": [$lab] }""",
        )) {
            val preview = service.buildPreview(json, now = NOW, source = ImportSource.TRANSMTF)
            service.commit(preview, now = NOW)
        }

        val full = """
            { "meta": { "version": 2, "exportedAt": "2026-12-12T03:05:00.000Z" },
              "weight": 60, "events": [$dose], "labResults": [$lab], "gelProducts": [] }
        """.trimIndent()
        val preview = service.buildPreview(full, now = NOW, source = ImportSource.TRANSMTF)
        assertEquals(1, preview.medicationRowsUnchanged)
        assertEquals(1, preview.labRowsUnchanged)
        val result = service.commit(preview, now = NOW)
        assertEquals(0, result.medicationRowsCreated)
        assertEquals(0, result.labRowsCreated)
        assertEquals(1, database.medicationLogDao().getEntries().size)
        assertEquals(1, database.bloodTestDao().getPanels().sumOf { it.results.size })
    }

    @Test
    fun reimportingIdenticalExportReportsEveryRowAsUnchanged() = runTest {
        // A user who re-imports the same export expects to see that nothing
        // actually changed, rather than an alarming "everything updated" — so an
        // identical re-import must tally as unchanged, never created or updated.
        val json = transmtfJson(
            events = """
                { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
            """.trimIndent(),
            labs = """
                { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 120 }
            """.trimIndent(),
        )
        service.commit(service.buildPreview(json, now = NOW), now = NOW)

        val preview = service.buildPreview(json, now = NOW.plusSeconds(60))

        assertEquals(0, preview.medicationRowsToCreate)
        assertEquals(0, preview.medicationRowsToUpdate)
        assertEquals(1, preview.medicationRowsUnchanged)
        assertEquals(0, preview.labRowsToCreate)
        assertEquals(0, preview.labRowsToUpdate)
        assertEquals(1, preview.labRowsUnchanged)

        val result = service.commit(preview, now = NOW.plusSeconds(60))

        // Commit replays the same classification, so its tally must match the
        // preview the user approved — never silently disagree.
        assertEquals(0, result.medicationRowsCreated)
        assertEquals(0, result.medicationRowsUpdated)
        assertEquals(1, result.medicationRowsUnchanged)
        assertEquals(0, result.labRowsCreated)
        assertEquals(0, result.labRowsUpdated)
        assertEquals(1, result.labRowsUnchanged)
    }

    @Test
    fun aStoredKeyOfAnotherDoseIsNotGivenItsDoses() = runTest {
        fun json(doseMg: Int) = transmtfJson(
            events = """
                { "id": "dose-$doseMg", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": $doseMg }
            """.trimIndent(),
            labs = "",
        )
        service.commit(service.buildPreview(json(2), now = NOW), now = NOW)
        val row = database.medicineDao().getAll().single()
        database.medicineDao().insertAll(listOf(row.copy(identityKey = row.identityKey.replace("mg:2", "mg:4"))))

        val preview = service.buildPreview(json(4), now = NOW)
        val failure = runCatching { service.commit(preview, now = NOW) }.exceptionOrNull()

        assertTrue("$failure", failure is IllegalStateException)
        assertEquals(1, database.medicationLogDao().getEntries().size)
    }

    @Test
    fun aStoredKeyNamingAnotherDrugIsNotGivenItsDoses() = runTest {
        // One route per form: a pill keeps its drug in the selection, an injection in its ester.
        for ((route, stored, incoming) in listOf(
            Triple("oral", "EV", "E2"),
            Triple("injection", "EV", "EC"),
        )) {
            database.clearAllTables()
            fun json(ester: String) = transmtfJson(
                events = """
                    { "id": "dose-$ester", "timeH": 1, "route": "$route", "ester": "$ester", "doseMG": 2 }
                """.trimIndent(),
                labs = "",
            )
            val incomingKey = service.buildPreview(json(incoming), now = NOW)
                .importedMedicinesToCreate.single().identityKey
            service.commit(service.buildPreview(json(stored), now = NOW), now = NOW)
            val row = database.medicineDao().getAll().single()
            database.medicineDao().insertAll(listOf(row.copy(identityKey = incomingKey)))

            val preview = service.buildPreview(json(incoming), now = NOW)
            val failure = runCatching { service.commit(preview, now = NOW) }.exceptionOrNull()

            assertTrue("$route: $failure", failure is IllegalStateException)
            assertEquals(1, database.medicationLogDao().getEntries().size)
        }
    }

    @Test
    fun reimportingIdenticalExportRewritesNothingInLabTables() = runTest {
        // "Unchanged" must mean the DB is actually untouched. Bumping a panel's
        // updatedAtEpochMillis or REPLACE-rewriting byte-identical result rows on
        // a no-op re-import dirties the data and fires spurious home/widget
        // recomputes despite the user being told nothing changed.
        val json = transmtfJson(
            events = """
                { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
            """.trimIndent(),
            labs = """
                { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 120 },
                { "id": "lab-b", "timeH": 3, "unit": "pg/ml", "value": 140 }
            """.trimIndent(),
        )
        service.commit(service.buildPreview(json, now = NOW), now = NOW)
        val panelsAfterFirstImport = database.bloodTestDao().getPanels()

        // Re-import the same export with a strictly later clock: a correct no-op
        // commit must not let that newer timestamp leak into any stored row.
        service.commit(service.buildPreview(json, now = NOW.plusSeconds(60)), now = NOW.plusSeconds(60))

        val panelsAfterSecondImport = database.bloodTestDao().getPanels()
        assertEquals(
            panelsAfterFirstImport.map { panel -> panel.panel },
            panelsAfterSecondImport.map { panel -> panel.panel },
        )
        assertEquals(
            panelsAfterFirstImport.flatMap { panel -> panel.results },
            panelsAfterSecondImport.flatMap { panel -> panel.results },
        )
    }

    @Test
    fun reimportTalliesCreatedUpdatedAndUnchangedRowsIndependently() = runTest {
        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = """
                        { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 },
                        { "id": "dose-b", "timeH": 2, "route": "oral", "ester": "E2", "doseMG": 1 }
                    """.trimIndent(),
                    labs = """
                        { "id": "lab-a", "timeH": 3, "unit": "pg/ml", "value": 120 },
                        { "id": "lab-b", "timeH": 4, "unit": "pg/ml", "value": 140 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )

        // dose-a / lab-a are byte-identical (unchanged); dose-b moves in time and
        // lab-b changes value (updated); dose-c / lab-c are brand new (created).
        val preview = service.buildPreview(
            transmtfJson(
                events = """
                    { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 },
                    { "id": "dose-b", "timeH": 5, "route": "oral", "ester": "E2", "doseMG": 1 },
                    { "id": "dose-c", "timeH": 6, "route": "oral", "ester": "E2", "doseMG": 2 }
                """.trimIndent(),
                labs = """
                    { "id": "lab-a", "timeH": 3, "unit": "pg/ml", "value": 120 },
                    { "id": "lab-b", "timeH": 4, "unit": "pg/ml", "value": 160 },
                    { "id": "lab-c", "timeH": 7, "unit": "pg/ml", "value": 100 }
                """.trimIndent(),
            ),
            now = NOW.plusSeconds(60),
        )

        assertEquals(1, preview.medicationRowsToCreate)
        assertEquals(1, preview.medicationRowsToUpdate)
        assertEquals(1, preview.medicationRowsUnchanged)
        assertEquals(1, preview.labRowsToCreate)
        assertEquals(1, preview.labRowsToUpdate)
        assertEquals(1, preview.labRowsUnchanged)

        val result = service.commit(preview, now = NOW.plusSeconds(60))

        assertEquals(1, result.medicationRowsCreated)
        assertEquals(1, result.medicationRowsUpdated)
        assertEquals(1, result.medicationRowsUnchanged)
        assertEquals(1, result.labRowsCreated)
        assertEquals(1, result.labRowsUpdated)
        assertEquals(1, result.labRowsUnchanged)
    }

    @Test
    fun deletingImportedRowsAllowsLaterReimportToRecreateThem() = runTest {
        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = """
                        { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                    """.trimIndent(),
                    labs = """
                        { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 120 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )
        val originalLog = checkNotNull(database.medicationLogDao().getImportedEntry("transmtf", "dose-a"))
        val originalPanel = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L))
        val originalResult = originalPanel.results.single()

        database.medicationLogDao().deleteEntries(listOf(originalLog.uuid))
        database.bloodTestDao().deletePanel(originalPanel.panel.uuid)

        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = """
                        { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                    """.trimIndent(),
                    labs = """
                        { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 120 }
                    """.trimIndent(),
                )
            ),
            now = NOW.plusSeconds(60),
        )

        val recreatedLog = checkNotNull(database.medicationLogDao().getImportedEntry("transmtf", "dose-a"))
        val recreatedPanel = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L))
        val recreatedResult = recreatedPanel.results.single()
        assertNotEquals(originalLog.uuid, recreatedLog.uuid)
        assertNotEquals(originalPanel.panel.uuid, recreatedPanel.panel.uuid)
        assertNotEquals(originalResult.uuid, recreatedResult.uuid)
        assertEquals("dose-a", recreatedLog.importExternalId)
        assertEquals("lab-a", recreatedResult.importExternalId)
    }

    @Test
    fun reimportPreservesUserOwnedResultInImportedPanelWhenAnalyteConflicts() = runTest {
        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = "",
                    labs = """
                        { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 120 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )
        val importedPanel = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L))
        val userOwnedResult = BloodTestResultEntity(
            uuid = "00000000-0000-0000-0000-000000000150",
            panelUuid = importedPanel.panel.uuid,
            createdAtEpochMillis = NOW.plusSeconds(30).toEpochMilli(),
            displayOrder = 0,
            builtinAnalyteKey = "e2",
            customAnalyteUuid = null,
            value = 999.0,
            unitSnapshot = "pg_ml",
            canonicalValue = 999.0,
            importSourceApp = null,
            importExternalId = null,
        )
        database.bloodTestDao().deleteResultsForPanel(importedPanel.panel.uuid)
        database.bloodTestDao().insertResults(listOf(userOwnedResult))

        val preview = service.buildPreview(
            transmtfJson(
                events = "",
                labs = """
                    { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 125 }
                """.trimIndent(),
            ),
            now = NOW.plusSeconds(60),
        )

        assertEquals(0, preview.labRowsToCreate)
        assertEquals(0, preview.labRowsToUpdate)
        assertEquals(listOf(ExternalImportWarningReason.LAB_USER_CONFLICT), preview.warningReasons())
        assertEquals(listOf("lab-a"), preview.warnings.map { warning -> warning.externalId })

        val result = service.commit(preview, now = NOW.plusSeconds(60))

        assertEquals(0, result.labRowsCreated)
        assertEquals(0, result.labRowsUpdated)
        assertEquals(listOf(ExternalImportWarningReason.LAB_USER_CONFLICT), result.warningReasons())
        val panels = database.bloodTestDao().getPanels()
        assertEquals(1, panels.size)
        assertEquals(importedPanel.panel.uuid, panels.single().panel.uuid)
        assertEquals(listOf(userOwnedResult), panels.single().results)
        assertNull(database.bloodTestDao().getImportedResult("transmtf", "lab-a"))
    }

    @Test
    fun changedLabTimeIntoConflictingImportedPanelLeavesOldImportedResultAndWarns() = runTest {
        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = "",
                    labs = """
                        { "id": "lab-a", "timeH": 1, "unit": "pg/ml", "value": 120 },
                        { "id": "lab-b", "timeH": 2, "unit": "pg/ml", "value": 140 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )
        val oldPanel = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 3_600_000L))
        val oldImportedResult = oldPanel.results.single()
        val targetPanel = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L))
        val userOwnedResult = BloodTestResultEntity(
            uuid = "00000000-0000-0000-0000-000000000151",
            panelUuid = targetPanel.panel.uuid,
            createdAtEpochMillis = NOW.plusSeconds(30).toEpochMilli(),
            displayOrder = 0,
            builtinAnalyteKey = "e2",
            customAnalyteUuid = null,
            value = 999.0,
            unitSnapshot = "pg_ml",
            canonicalValue = 999.0,
            importSourceApp = null,
            importExternalId = null,
        )
        database.bloodTestDao().deleteResultsForPanel(targetPanel.panel.uuid)
        database.bloodTestDao().insertResults(listOf(userOwnedResult))

        val preview = service.buildPreview(
            transmtfJson(
                events = "",
                labs = """
                    { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 125 }
                """.trimIndent(),
            ),
            now = NOW.plusSeconds(60),
        )

        assertEquals(0, preview.labRowsToCreate)
        assertEquals(0, preview.labRowsToUpdate)
        assertEquals(listOf(ExternalImportWarningReason.LAB_USER_CONFLICT), preview.warningReasons())
        assertEquals(listOf("lab-a"), preview.warnings.map { warning -> warning.externalId })

        val result = service.commit(preview, now = NOW.plusSeconds(60))

        assertEquals(0, result.labRowsCreated)
        assertEquals(0, result.labRowsUpdated)
        assertEquals(listOf(ExternalImportWarningReason.LAB_USER_CONFLICT), result.warningReasons())

        val unchangedImportedResult = checkNotNull(database.bloodTestDao().getImportedResult("transmtf", "lab-a"))
        assertEquals(oldImportedResult.uuid, unchangedImportedResult.uuid)
        assertEquals(oldPanel.panel.uuid, unchangedImportedResult.panelUuid)
        assertEquals(120.0, unchangedImportedResult.value, 1e-9)

        val targetPanelAfterImport = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L))
        assertEquals(listOf(userOwnedResult), targetPanelAfterImport.results)
        assertNull(database.bloodTestDao().getImportedResult("transmtf", "lab-b"))
        val allResults = database.bloodTestDao().getPanels().flatMap { panel -> panel.results }
        assertEquals(setOf(oldImportedResult.uuid, userOwnedResult.uuid), allResults.map { result -> result.uuid }.toSet())
    }

    @Test
    fun reimportUpdatingImportedPanelPreservesUserOwnedResultForDifferentAnalyte() = runTest {
        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = "",
                    labs = """
                        { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 120 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )
        val importedPanel = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L))
        val importedResult = importedPanel.results.single()
        // The user adds a result for a *different* analyte (testosterone) to the
        // imported panel, keeping the imported e2 result alongside it.
        val userOwnedResult = BloodTestResultEntity(
            uuid = "00000000-0000-0000-0000-000000000152",
            panelUuid = importedPanel.panel.uuid,
            createdAtEpochMillis = NOW.plusSeconds(30).toEpochMilli(),
            displayOrder = 1,
            builtinAnalyteKey = "t",
            customAnalyteUuid = null,
            value = 5.0,
            unitSnapshot = "ng_ml",
            canonicalValue = 5.0,
            importSourceApp = null,
            importExternalId = null,
        )
        database.bloodTestDao().insertResults(listOf(userOwnedResult))

        // Re-importing lab-a updates the e2 result. It is not a user conflict
        // (different analyte), so the panel is upserted — the panel REPLACE must
        // not cascade-delete the user's testosterone result.
        val preview = service.buildPreview(
            transmtfJson(
                events = "",
                labs = """
                    { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 125 }
                """.trimIndent(),
            ),
            now = NOW.plusSeconds(60),
        )

        assertEquals(0, preview.labRowsToCreate)
        assertEquals(1, preview.labRowsToUpdate)
        assertEquals(emptyList<ExternalImportWarningReason>(), preview.warningReasons())

        val result = service.commit(preview, now = NOW.plusSeconds(60))

        assertEquals(0, result.labRowsCreated)
        assertEquals(1, result.labRowsUpdated)

        val panelAfter = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L))
        assertEquals(2, panelAfter.results.size)
        // The user-owned testosterone result survives untouched.
        assertEquals(userOwnedResult, panelAfter.results.single { row -> row.importSourceApp == null })
        // The imported e2 result is updated in place (same row, new value).
        val updatedImported = panelAfter.results.single { row -> row.importExternalId == "lab-a" }
        assertEquals(importedResult.uuid, updatedImported.uuid)
        assertEquals(125.0, updatedImported.value, 1e-9)
    }

    @Test
    fun patchRemovalBecomesThePatchsRemovalTimeAndNoRecord() = runTest {
        val preview = service.buildPreview(
            transmtfJson(
                events = """
                    { "id": "patch-on", "timeH": 10, "route": "patchApply", "ester": "E2", "doseMG": 0,
                      "extras": { "releaseRateUGPerDay": 100 } },
                    { "id": "patch-remove", "timeH": 12, "route": "patchRemove", "ester": "E2", "doseMG": 0 },
                    { "id": "stray-remove", "timeH": 5, "route": "patchRemove", "ester": "E2", "doseMG": 0 }
                """.trimIndent(),
                labs = "",
            ),
            now = NOW,
        )
        assertEquals(1, preview.medicationRowsToCreate)
        assertEquals(0, preview.medicationRowsToRemove)
        assertEquals(
            listOf(ExternalImportWarningMessageKey.PATCH_REMOVAL_UNPAIRED to "stray-remove"),
            preview.warnings.map { it.messageKey to it.externalId },
        )

        val result = service.commit(preview, now = NOW)

        assertEquals(1, result.medicationRowsCreated)
        assertEquals(0, result.medicationRowsRemoved)
        val log = database.medicationLogDao().getEntries().single()
        assertEquals("patch-on", log.importExternalId)
        assertEquals(MedicationApplicationType.PATCH_ON.name, log.applicationType)
        assertEquals(12 * 3_600_000L, log.patchRemovedAtEpochMillis)
    }

    @Test
    fun correctedRemovalUpdatesTheSamePatchForEachSource() = runTest {
        fun exports(offHour: Int): Map<ImportSource, String> {
            val on = """"id":"on","route":"patchApply","timeH":100,"ester":"E2","doseMG":1"""
            val off = """"id":"off","route":"patchRemove","timeH":$offHour,"ester":"E2","doseMG":0"""
            return mapOf(
                ImportSource.TRANSMTF to """
                    {"gelProducts":[], "events":[
                      {$on,"extras":{"patchInstanceId":42}}, {$off,"extras":{"patchRemovalFor":"42"}}
                    ]}
                """.trimIndent(),
                ImportSource.OYAMA to """
                    {"modes":{"transfem":{"events":[
                      {$on,"extras":{"patchWearH":84}}, {$off}
                    ]}}}
                """.trimIndent(),
                ImportSource.HRT_RECORDER to """
                    {"hrtRecorder":{"platform":"android-native"}, "events":[
                      {$on,"category":"estradiol","compound":"E2"}, {$off,"category":"estradiol","compound":"E2"}
                    ]}
                """.trimIndent(),
            )
        }

        val dao = database.medicationLogDao()
        for ((source, json) in exports(180)) {
            service.commit(service.buildPreview(json, now = NOW, source = source), now = NOW)
        }
        // The revised time is later than Oyama's planned end at hour 184.
        for ((source, json) in exports(200)) {
            val storedSource = checkNotNull(source.app).storageValue
            val original = checkNotNull(dao.getImportedEntry(storedSource, "on"))
            assertEquals(180 * 3_600_000L, original.patchRemovedAtEpochMillis)
            val preview = service.buildPreview(json, now = NOW, source = source)
            assertEquals(1, preview.medicationRowsToUpdate)
            assertEquals(1, service.commit(preview, now = NOW).medicationRowsUpdated)
            val corrected = checkNotNull(dao.getImportedEntry(storedSource, "on"))
            assertEquals(original.copy(patchRemovedAtEpochMillis = 200 * 3_600_000L), corrected)
        }
        assertEquals(3, dao.getEntries().size)
    }

    @Test
    fun reImportGivesPatchesTheirOwnRemovalAndDeletesOnlyTheirImportedRemovalRecords() = runTest {
        val json = transmtfJson(
            events = """
                { "id": "patch-on", "timeH": 10, "route": "patchApply", "ester": "E2", "doseMG": 0,
                  "extras": { "releaseRateUGPerDay": 100 } },
                { "id": "patch-remove", "timeH": 12, "route": "patchRemove", "ester": "E2", "doseMG": 0 }
            """.trimIndent(),
            labs = "",
        )
        service.commit(service.buildPreview(json, now = NOW), now = NOW)
        // As an import made in 1.4.2 left it: a patch with no end of its own and a "Remove patch" record.
        val dao = database.medicationLogDao()
        val patch = dao.getImportedEntry("transmtf", "patch-on")!!
        dao.insertEntry(patch.copy(patchRemovedAtEpochMillis = null))
        fun removalRecord(uuid: String, sourceApp: String?, externalId: String?) = MedicationLogEntryEntity(
            uuid = uuid,
            category = MedicationCategory.ESTRADIOL.name,
            medicineUuid = null,
            applicationType = MedicationApplicationType.PATCH_OFF.name,
            doseInstructionKind = DoseInstructionKind.NOOP.name,
            tabletFractionNumerator = null,
            tabletFractionDenominator = null,
            doseVolumeMl = null,
            doseWeightGrams = null,
            equivalentE2Mg = null,
            sourceGroupUuid = null,
            appliedAtEpochMillis = 12 * 3_600_000L,
            appliedAtTimeZoneId = ZoneId.systemDefault().id,
            importSourceApp = sourceApp,
            importExternalId = externalId,
        )
        val imported = removalRecord("00000000-0000-0000-0000-000000000301", "transmtf", "patch-remove")
        val users = removalRecord("00000000-0000-0000-0000-000000000302", null, null)
        val otherSource = removalRecord("00000000-0000-0000-0000-000000000303", "oyama", "patch-remove")
        dao.insertEntries(listOf(imported, users, otherSource))

        val preview = service.buildPreview(json, now = NOW)
        assertEquals(0, preview.medicationRowsToCreate)
        assertEquals(1, preview.medicationRowsToUpdate)
        assertEquals(0, preview.medicationRowsUnchanged)
        assertEquals(1, preview.medicationRowsToRemove)

        val result = service.commit(preview, now = NOW)

        assertEquals(0, result.medicationRowsCreated)
        assertEquals(1, result.medicationRowsUpdated)
        assertEquals(1, result.medicationRowsRemoved)
        val converted = dao.getImportedEntry("transmtf", "patch-on")!!
        assertEquals(patch.uuid, converted.uuid)
        assertEquals(12 * 3_600_000L, converted.patchRemovedAtEpochMillis)
        assertEquals(
            setOf(patch.uuid, users.uuid, otherSource.uuid),
            dao.getEntries().map { it.uuid }.toSet(),
        )

        // Once more: nothing left to change or delete.
        val again = service.buildPreview(json, now = NOW)
        assertEquals(1, again.medicationRowsUnchanged)
        assertEquals(0, again.medicationRowsToUpdate)
        assertEquals(0, again.medicationRowsToRemove)
    }

    @Test
    fun reImportLeavesAPatchEndedByTheUsersOwnRemovePatchRecord() = runTest {
        // The file has the patch still on; its removal was logged in the app afterwards.
        val json = transmtfJson(
            events = """
                { "id": "patch-on", "timeH": 10, "route": "patchApply", "ester": "E2", "doseMG": 0,
                  "extras": { "releaseRateUGPerDay": 100 } }
            """.trimIndent(),
            labs = "",
        )
        service.commit(service.buildPreview(json, now = NOW), now = NOW)
        val dao = database.medicationLogDao()
        val users = MedicationLogEntryEntity(
            uuid = "00000000-0000-0000-0000-000000000321",
            category = MedicationCategory.ESTRADIOL.name,
            medicineUuid = null,
            applicationType = MedicationApplicationType.PATCH_OFF.name,
            doseInstructionKind = DoseInstructionKind.NOOP.name,
            tabletFractionNumerator = null,
            tabletFractionDenominator = null,
            doseVolumeMl = null,
            doseWeightGrams = null,
            equivalentE2Mg = null,
            sourceGroupUuid = null,
            appliedAtEpochMillis = 12 * 3_600_000L,
            appliedAtTimeZoneId = ZoneId.systemDefault().id,
        )
        dao.insertEntry(users)

        val preview = service.buildPreview(json, now = NOW)
        assertEquals(1, preview.medicationRowsUnchanged)
        assertEquals(0, preview.medicationRowsToRemove)
        service.commit(preview, now = NOW)

        // No end of its own, as the file has it: the user's record, the first "Remove patch" after
        // it, still ends it.
        val patch = dao.getImportedEntry("transmtf", "patch-on")!!
        assertEquals(null, patch.patchRemovedAtEpochMillis)
        assertEquals(null, patch.patchWearHours)
        val removals = dao.getEntries().filter { it.applicationType == MedicationApplicationType.PATCH_OFF.name }
        assertEquals(
            users,
            firstRemovalAfter(Instant.ofEpochMilli(patch.appliedAtEpochMillis), removals) { removal ->
                Instant.ofEpochMilli(removal.appliedAtEpochMillis)
            },
        )
    }

    @Test
    fun reImportKeepsAWearTimeSetInTheAppWhenTheFileHasNoEnd() = runTest {
        val json = transmtfJson(
            events = """
                { "id": "patch-on", "timeH": 10, "route": "patchApply", "ester": "E2", "doseMG": 0,
                  "extras": { "releaseRateUGPerDay": 100 } }
            """.trimIndent(),
            labs = "",
        )
        service.commit(service.buildPreview(json, now = NOW), now = NOW)
        // Remove automatically, after 72 hours.
        val dao = database.medicationLogDao()
        val timed = dao.getImportedEntry("transmtf", "patch-on")!!.copy(patchWearHours = 72.0)
        dao.insertEntry(timed)

        val same = service.buildPreview(json, now = NOW)
        assertEquals(1, same.medicationRowsUnchanged)
        assertEquals(0, same.medicationRowsToUpdate)
        service.commit(same, now = NOW)
        assertEquals(timed, dao.getImportedEntry("transmtf", "patch-on"))
    }

    @Test
    fun reImportKeepsARemovalSetInTheAppWhenTheFileHasNone() = runTest {
        fun json(removal: String) = transmtfJson(
            events = """
                { "id": "patch-on", "timeH": 10, "route": "patchApply", "ester": "E2", "doseMG": 0,
                  "extras": { "releaseRateUGPerDay": 100 } }$removal
            """.trimIndent(),
            labs = "",
        )
        service.commit(service.buildPreview(json(""), now = NOW), now = NOW)
        // Remove now, at 12:00.
        val dao = database.medicationLogDao()
        val removed = dao.getImportedEntry("transmtf", "patch-on")!!.copy(patchRemovedAtEpochMillis = 12 * 3_600_000L)
        dao.insertEntry(removed)

        // The same file again: nothing to change, and the removal stays.
        val same = service.buildPreview(json(""), now = NOW)
        assertEquals(1, same.medicationRowsUnchanged)
        assertEquals(0, same.medicationRowsToUpdate)
        service.commit(same, now = NOW)
        assertEquals(removed, dao.getImportedEntry("transmtf", "patch-on"))

        // A file that names its removal wins.
        val named = service.buildPreview(
            json(""",
                { "id": "patch-remove", "timeH": 14, "route": "patchRemove", "ester": "E2", "doseMG": 0 }"""),
            now = NOW,
        )
        assertEquals(1, named.medicationRowsToUpdate)
        service.commit(named, now = NOW)
        assertEquals(14 * 3_600_000L, dao.getImportedEntry("transmtf", "patch-on")!!.patchRemovedAtEpochMillis)
    }

    @Test
    fun reImportKeepsAnImportedRemovalRecordThatStillEndsAHandLoggedPatch() = runTest {
        val json = transmtfJson(
            events = """
                { "id": "patch-on", "timeH": 10, "route": "patchApply", "ester": "E2", "doseMG": 0,
                  "extras": { "releaseRateUGPerDay": 100 } },
                { "id": "patch-remove", "timeH": 12, "route": "patchRemove", "ester": "E2", "doseMG": 0 }
            """.trimIndent(),
            labs = "",
        )
        service.commit(service.buildPreview(json, now = NOW), now = NOW)
        // As an import made in 1.4.2 left it, beside a patch logged by hand at 11:00
        // whose first later "Remove patch" is the imported one at 12:00.
        val dao = database.medicationLogDao()
        val patch = dao.getImportedEntry("transmtf", "patch-on")!!
        dao.insertEntry(patch.copy(patchRemovedAtEpochMillis = null))
        val handLogged = patch.copy(
            uuid = "00000000-0000-0000-0000-000000000311",
            appliedAtEpochMillis = 11 * 3_600_000L,
            importSourceApp = null,
            importExternalId = null,
            patchRemovedAtEpochMillis = null,
        )
        val imported = MedicationLogEntryEntity(
            uuid = "00000000-0000-0000-0000-000000000312",
            category = MedicationCategory.ESTRADIOL.name,
            medicineUuid = null,
            applicationType = MedicationApplicationType.PATCH_OFF.name,
            doseInstructionKind = DoseInstructionKind.NOOP.name,
            tabletFractionNumerator = null,
            tabletFractionDenominator = null,
            doseVolumeMl = null,
            doseWeightGrams = null,
            equivalentE2Mg = null,
            sourceGroupUuid = null,
            appliedAtEpochMillis = 12 * 3_600_000L,
            appliedAtTimeZoneId = ZoneId.systemDefault().id,
            importSourceApp = "transmtf",
            importExternalId = "patch-remove",
        )
        dao.insertEntries(listOf(handLogged, imported))

        val preview = service.buildPreview(json, now = NOW)
        assertEquals(1, preview.medicationRowsToUpdate)
        assertEquals(0, preview.medicationRowsToRemove)

        val result = service.commit(preview, now = NOW)

        assertEquals(1, result.medicationRowsUpdated)
        assertEquals(preview.medicationRowsToRemove, result.medicationRowsRemoved)
        assertEquals(12 * 3_600_000L, dao.getImportedEntry("transmtf", "patch-on")!!.patchRemovedAtEpochMillis)
        // The hand-logged patch still ends at 12:00.
        val firstRemovalAfterIt = dao.getEntries()
            .filter { it.applicationType == MedicationApplicationType.PATCH_OFF.name }
            .filter { it.appliedAtEpochMillis > handLogged.appliedAtEpochMillis }
            .minBy { it.appliedAtEpochMillis }
        assertEquals(imported, firstRemovalAfterIt)
        assertEquals(handLogged, dao.getEntry(handLogged.uuid))
    }

    @Test
    fun sameExternalIdsFromDifferentSourceAppsStaySeparateAndUpdateBySource() = runTest {
        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = """
                        { "id": "shared-dose", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                    """.trimIndent(),
                    labs = """
                        { "id": "shared-lab", "timeH": 2, "unit": "pg/ml", "value": 120 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )
        service.commit(
            service.buildPreview(
                oyamaJson(
                    events = """
                        { "id": "shared-dose", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                    """.trimIndent(),
                    labs = """
                        { "id": "shared-lab", "timeH": 2, "unit": "pg/ml", "value": 140 }
                    """.trimIndent(),
                )
            ),
            now = NOW.plusSeconds(60),
        )

        assertEquals(
            setOf("transmtf", "oyama"),
            database.medicationLogDao().getEntries().map { entry -> entry.importSourceApp }.toSet(),
        )
        assertEquals(
            setOf("E|transmtf|ORAL|ESTRADIOL|mg:2", "E|oyama|ORAL|ESTRADIOL|mg:2"),
            database.medicineDao().getAll()
                .filter { medicine -> medicine.importedFromExternalTracker }
                .map { medicine -> medicine.identityKey }
                .toSet(),
        )
        assertEquals(
            setOf("transmtf", "oyama"),
            database.bloodTestDao().getPanels().map { panel -> panel.panel.importSourceApp }.toSet(),
        )
        assertEquals(
            mapOf("transmtf" to 120.0, "oyama" to 140.0),
            database.bloodTestDao().getPanels()
                .flatMap { panel -> panel.results }
                .associate { result -> checkNotNull(result.importSourceApp) to result.value },
        )

        service.commit(
            service.buildPreview(
                oyamaJson(
                    events = """
                        { "id": "shared-dose", "timeH": 3, "route": "oral", "ester": "E2", "doseMG": 2 }
                    """.trimIndent(),
                    labs = """
                        { "id": "shared-lab", "timeH": 2, "unit": "pg/ml", "value": 180 }
                    """.trimIndent(),
                )
            ),
            now = NOW.plusSeconds(120),
        )

        val transmtfLog = checkNotNull(database.medicationLogDao().getImportedEntry("transmtf", "shared-dose"))
        val oyamaLog = checkNotNull(database.medicationLogDao().getImportedEntry("oyama", "shared-dose"))
        assertEquals(3_600_000L, transmtfLog.appliedAtEpochMillis)
        assertEquals(10_800_000L, oyamaLog.appliedAtEpochMillis)

        val resultValuesBySource = database.bloodTestDao().getPanels()
            .flatMap { panel -> panel.results }
            .associate { result -> checkNotNull(result.importSourceApp) to result.value }
        assertEquals(120.0, resultValuesBySource["transmtf"] ?: 0.0, 1e-9)
        assertEquals(180.0, resultValuesBySource["oyama"] ?: 0.0, 1e-9)
    }

    @Test
    fun importedMedicineIdentitiesDoNotCollideWithNormalCatalogOrCustomMedicines() = runTest {
        database.medicineDao().insert(
            testMedicine(
                uuid = UUID.fromString("00000000-0000-0000-0000-000000000101"),
                key = MedicationKey.ESTRADIOL,
                preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
            ).toEntity()
        )
        database.medicineDao().insert(
            testCustomMedicine(
                uuid = UUID.fromString("00000000-0000-0000-0000-000000000102"),
                medicationName = "External tracker",
                category = MedicationCategory.ESTRADIOL,
                preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
            ).toEntity()
        )

        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = """
                        { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                    """.trimIndent(),
                    labs = "",
                )
            ),
            now = NOW,
        )

        val medicines = database.medicineDao().getAll()
        assertEquals(3, medicines.size)
        assertEquals(1, medicines.count { medicine -> medicine.importedFromExternalTracker })
        assertTrue(medicines.any { medicine -> medicine.identityKey.startsWith("C|ESTRADIOL|PILL") })
        assertTrue(medicines.any { medicine -> medicine.identityKey.startsWith("X|external tracker|PILL") })
        assertTrue(medicines.any { medicine -> medicine.identityKey == "E|transmtf|ORAL|ESTRADIOL|mg:2" })
    }

    @Test
    fun userCreatedRowsAtSameTimestampAreNeverOverwritten() = runTest {
        val userPanelUuid = UUID.fromString("00000000-0000-0000-0000-000000000201")
        val userResultUuid = UUID.fromString("00000000-0000-0000-0000-000000000202")
        database.medicationLogDao().insertEntry(
            MedicationLogEntryEntity(
                uuid = "00000000-0000-0000-0000-000000000203",
                category = MedicationCategory.ESTRADIOL.name,
                medicineUuid = null,
                applicationType = MedicationApplicationType.PATCH_OFF.name,
                doseInstructionKind = DoseInstructionKind.NOOP.name,
                tabletFractionNumerator = null,
                tabletFractionDenominator = null,
                doseVolumeMl = null,
                doseWeightGrams = null,
                equivalentE2Mg = null,
                sourceGroupUuid = null,
                appliedAtEpochMillis = 3_600_000L,
                appliedAtTimeZoneId = ZoneId.systemDefault().id,
            )
        )
        database.bloodTestDao().insertPanel(
            BloodTestPanelEntity(
                uuid = userPanelUuid.toString(),
                collectedAtInstantEpochMillis = 7_200_000L,
                collectedAtTimeZoneId = ZoneId.systemDefault().id,
                notes = "user panel",
                timeSinceLastEstradiolDoseMillis = null,
                timeSinceLastTestosteroneDoseMillis = null,
                createdAtEpochMillis = 1L,
                updatedAtEpochMillis = 1L,
            )
        )
        database.bloodTestDao().insertResults(
            listOf(
                BloodTestResultEntity(
                    uuid = userResultUuid.toString(),
                    panelUuid = userPanelUuid.toString(),
                    createdAtEpochMillis = 1L,
                    displayOrder = 0,
                    builtinAnalyteKey = "e2",
                    customAnalyteUuid = null,
                    value = 90.0,
                    unitSnapshot = "pg_ml",
                    canonicalValue = 90.0,
                )
            )
        )

        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = """
                        { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                    """.trimIndent(),
                    labs = """
                        { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 120 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )

        val logsAtSameTime = database.medicationLogDao().getEntries()
            .filter { entry -> entry.appliedAtEpochMillis == 3_600_000L }
        assertEquals(2, logsAtSameTime.size)
        assertEquals(1, logsAtSameTime.count { entry -> entry.importSourceApp == null })
        assertEquals(1, logsAtSameTime.count { entry -> entry.importSourceApp == "transmtf" })

        val panelsAtSameTime = database.bloodTestDao().getPanels()
            .filter { panel -> panel.panel.collectedAtInstantEpochMillis == 7_200_000L }
        assertEquals(2, panelsAtSameTime.size)
        assertEquals(1, panelsAtSameTime.count { panel -> panel.panel.importSourceApp == null })
        assertEquals(1, panelsAtSameTime.count { panel -> panel.panel.importSourceApp == "transmtf" })
        assertTrue(
            panelsAtSameTime.single { panel -> panel.panel.uuid == userPanelUuid.toString() }
                .results.single().importSourceApp == null
        )
    }

    @Test
    fun labsTwentyMinutesApartCreateDistinctPanels() = runTest {
        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = "",
                    labs = """
                        { "id": "lab-a", "timeH": 1, "unit": "pg/ml", "value": 120 },
                        { "id": "lab-b", "timeH": 1.333333333333, "unit": "pg/ml", "value": 140 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )

        val importedPanels = database.bloodTestDao().getImportedPanels("transmtf")
        assertEquals(2, importedPanels.size)
        assertEquals(
            setOf(3_600_000L, 4_800_000L),
            importedPanels.map { panel -> panel.panel.importPanelKey }.toSet(),
        )
        assertEquals(2, importedPanels.sumOf { panel -> panel.results.size })
    }

    @Test
    fun changedLabTimeMovesResultToNewImportedPanelAndDeletesVacatedPanel() = runTest {
        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = "",
                    labs = """
                        { "id": "lab-a", "timeH": 1, "unit": "pg/ml", "value": 120 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )
        val oldPanel = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 3_600_000L))
        val originalResult = oldPanel.results.single()

        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = "",
                    labs = """
                        { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 120 }
                    """.trimIndent(),
                )
            ),
            now = NOW.plusSeconds(60),
        )

        assertNull(database.bloodTestDao().getImportedPanel("transmtf", 3_600_000L))
        val newPanel = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L))
        assertNotEquals(oldPanel.panel.uuid, newPanel.panel.uuid)
        assertEquals(originalResult.uuid, newPanel.results.single().uuid)
        assertEquals(newPanel.panel.uuid, newPanel.results.single().panelUuid)
    }

    @Test
    fun newLabExternalIdAtSameInstantAndAnalyteIsRejectedToPreservePriorImportedResult() = runTest {
        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = "",
                    labs = """
                        { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 120 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )
        val originalPanel = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L))
        val originalResult = originalPanel.results.single()

        val preview = service.buildPreview(
            transmtfJson(
                events = "",
                labs = """
                    { "id": "lab-b", "timeH": 2, "unit": "pg/ml", "value": 140 }
                """.trimIndent(),
            ),
            now = NOW.plusSeconds(60),
        )

        // A different external ID for the same panel/analyte would overwrite the
        // existing imported reading, so the incoming row is rejected (skipped with
        // a warning) instead — the prior reading is never silently destroyed.
        assertEquals(0, preview.labRowsToCreate)
        assertEquals(0, preview.labRowsToUpdate)
        assertTrue(
            preview.warnings.any { warning ->
                warning.reason == ExternalImportWarningReason.LAB_ANALYTE_CONFLICT &&
                        warning.externalId == "lab-b"
            }
        )

        val result = service.commit(preview, now = NOW.plusSeconds(60))

        assertEquals(0, result.labRowsCreated)
        assertEquals(0, result.labRowsUpdated)
        // The incoming row was not imported; the prior reading is untouched.
        assertNull(database.bloodTestDao().getImportedResult("transmtf", "lab-b"))
        val panelAfter = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L))
        assertEquals(listOf(originalResult), panelAfter.results)
    }

    @Test
    fun movedLabResultOntoAnotherImportedAnalyteSlotIsRejectedNotEvicted() = runTest {
        // lab-a at timeH 1 (panel 3_600_000), lab-b at timeH 2 (panel 7_200_000),
        // both E2.
        service.commit(
            service.buildPreview(
                transmtfJson(
                    events = "",
                    labs = """
                        { "id": "lab-a", "timeH": 1, "unit": "pg/ml", "value": 100 },
                        { "id": "lab-b", "timeH": 2, "unit": "pg/ml", "value": 200 }
                    """.trimIndent(),
                )
            ),
            now = NOW,
        )

        // Re-export moves lab-a to timeH 2 — the panel slot already held by lab-b
        // (a different reading) for the same analyte. The move is rejected so
        // lab-b is not evicted and lab-a stays at its prior panel/value.
        val preview = service.buildPreview(
            transmtfJson(
                events = "",
                labs = """
                    { "id": "lab-a", "timeH": 2, "unit": "pg/ml", "value": 110 }
                """.trimIndent(),
            ),
            now = NOW.plusSeconds(60),
        )

        assertEquals(0, preview.labRowsToCreate)
        assertEquals(0, preview.labRowsToUpdate)
        assertTrue(
            preview.warnings.any { warning ->
                warning.reason == ExternalImportWarningReason.LAB_ANALYTE_CONFLICT &&
                        warning.externalId == "lab-a"
            }
        )

        service.commit(preview, now = NOW.plusSeconds(60))

        // Both readings survive, each on its original panel and value.
        val preservedA = checkNotNull(database.bloodTestDao().getImportedResult("transmtf", "lab-a"))
        assertEquals(100.0, preservedA.value, 1e-9)
        val panelA = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 3_600_000L))
        assertEquals(listOf(preservedA), panelA.results)
        val preservedB = checkNotNull(database.bloodTestDao().getImportedResult("transmtf", "lab-b"))
        assertEquals(200.0, preservedB.value, 1e-9)
        val panelB = checkNotNull(database.bloodTestDao().getImportedPanel("transmtf", 7_200_000L))
        assertEquals(listOf(preservedB), panelB.results)
    }

    @Test
    fun transactionFailureLeavesNoPartialImportedWrites() = runTest {
        val conflictingIdentity = "E|transmtf|ORAL|ESTRADIOL|mg:2"
        database.medicineDao().insert(
            malformedNormalMedicineWithIdentity(
                uuid = "00000000-0000-0000-0000-000000000301",
                identityKey = conflictingIdentity,
            )
        )

        val preview = service.buildPreview(
            transmtfJson(
                events = """
                    { "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 1 },
                    { "id": "dose-b", "timeH": 2, "route": "oral", "ester": "E2", "doseMG": 2 }
                """.trimIndent(),
                labs = """
                    { "id": "lab-a", "timeH": 3, "unit": "pg/ml", "value": 120 }
                """.trimIndent(),
            ),
            now = NOW,
        )

        val failure = runCatching { service.commit(preview, now = NOW) }.exceptionOrNull()

        checkNotNull(failure)
        assertEquals(
            listOf(conflictingIdentity),
            database.medicineDao().getAll().map { medicine -> medicine.identityKey },
        )
        assertEquals(emptyList<MedicationLogEntryEntity>(), database.medicationLogDao().getEntries())
        assertEquals(emptyList<BloodTestPanelEntity>(), database.bloodTestDao().getPanels().map { panel -> panel.panel })
    }

    @Test
    fun commitsTestosteroneInjectionsGelPatchAndOralTuWithTheRouteFlag() = runTest {
        val preview = service.buildPreview(
            oyamaJson(
                events = """
                    { "id": "tc-sc", "timeH": 10, "route": "sc", "ester": "TC", "doseMG": 60, "extras": {} },
                    { "id": "t-gel", "timeH": 20, "route": "gel", "ester": "T", "doseMG": 40.5, "extras": {} },
                    { "id": "t-on", "timeH": 30, "route": "patchApply", "ester": "T", "doseMG": 0, "extras": { "releaseRateUGPerDay": 4000, "patchWearH": 24 } },
                    { "id": "t-off", "timeH": 54, "route": "patchRemove", "ester": "T", "doseMG": 0, "extras": {} },
                    { "id": "tu-oral", "timeH": 60, "route": "oral", "ester": "TU", "doseMG": 225, "extras": {} }
                """.trimIndent(),
                labs = "",
            ),
            now = NOW,
        )

        val result = service.commit(preview, now = NOW)
        assertEquals(emptyList<ExternalImportWarningReason>(), result.warningReasons())

        val entries = database.medicationLogDao().getEntries().associateBy { it.importExternalId }
        assertEquals(setOf("tc-sc", "t-gel", "t-on", "tu-oral"), entries.keys)
        assertEquals("TESTOSTERONE", entries.getValue("tc-sc").category)
        assertEquals(true, entries.getValue("tc-sc").isSubcutaneous)
        assertEquals("TESTOSTERONE", entries.getValue("t-gel").category)
        assertEquals(54 * 3_600_000L, entries.getValue("t-on").patchRemovedAtEpochMillis)
        assertEquals("TESTOSTERONE", entries.getValue("tu-oral").category)
    }

    @Test
    fun reimportingOyamaDoseWithCorrectedTimestampUpdatesExistingTLabInterval() = runTest {
        val initialJson = oyamaJson(
            events = """{ "id": "tc-1", "timeH": 10, "route": "injection", "ester": "TC", "doseMG": 100, "extras": {} }""",
            labs = """{ "id": "t-lab-1", "timeH": 100, "unit": "ng/dl", "concValue": 550 }""",
        )
        service.commit(service.buildPreview(initialJson, now = NOW), now = NOW)

        val initialPanel = checkNotNull(database.bloodTestDao().getImportedPanel("oyama", 100L * 3_600_000L))
        assertEquals(90L * 3_600_000L, initialPanel.panel.timeSinceLastTestosteroneDoseMillis)

        // Correct dose timestamp from 10h to 20h while keeping the lab row unchanged.
        val correctedJson = oyamaJson(
            events = """{ "id": "tc-1", "timeH": 20, "route": "injection", "ester": "TC", "doseMG": 100, "extras": {} }""",
            labs = """{ "id": "t-lab-1", "timeH": 100, "unit": "ng/dl", "concValue": 550 }""",
        )
        service.commit(
            service.buildPreview(correctedJson, now = NOW.plusSeconds(60)),
            now = NOW.plusSeconds(60),
        )

        val updatedPanel = checkNotNull(database.bloodTestDao().getImportedPanel("oyama", 100L * 3_600_000L))
        assertEquals(80L * 3_600_000L, updatedPanel.panel.timeSinceLastTestosteroneDoseMillis)

        // Move dose after the lab so no prior T dose exists; interval should clear to null.
        val afterLabJson = oyamaJson(
            events = """{ "id": "tc-1", "timeH": 120, "route": "injection", "ester": "TC", "doseMG": 100, "extras": {} }""",
            labs = """{ "id": "t-lab-1", "timeH": 100, "unit": "ng/dl", "concValue": 550 }""",
        )
        service.commit(
            service.buildPreview(afterLabJson, now = NOW.plusSeconds(120)),
            now = NOW.plusSeconds(120),
        )

        val clearedPanel = checkNotNull(database.bloodTestDao().getImportedPanel("oyama", 100L * 3_600_000L))
        assertNull(clearedPanel.panel.timeSinceLastTestosteroneDoseMillis)
    }

    @Test
    fun latestEntryByCategoryOnOrBefore_excludesPatchOffRecords() = runTest {
        val patchOn = MedicationLogEntryEntity(
            uuid = "00000000-0000-0000-0000-000000000901",
            category = "ESTRADIOL",
            medicineUuid = null,
            applicationType = "PATCH_ON",
            doseInstructionKind = "WHOLE_UNIT",
            tabletFractionNumerator = null,
            tabletFractionDenominator = null,
            doseVolumeMl = null,
            doseWeightGrams = null,
            equivalentE2Mg = null,
            sourceGroupUuid = null,
            scheduleTimeUuid = null,
            appliedAtEpochMillis = 10L * 3_600_000L,
            appliedAtTimeZoneId = "UTC",
            scheduledForIso = null,
            count = 1,
            gelApplicationArea = "DEFAULT",
            doseAmountDelta = null,
        )
        val patchOff = patchOn.copy(
            uuid = "00000000-0000-0000-0000-000000000902",
            applicationType = "PATCH_OFF",
            doseInstructionKind = "NOOP",
            appliedAtEpochMillis = 20L * 3_600_000L,
        )
        database.medicationLogDao().insertEntries(listOf(patchOn, patchOff))

        val latest = database.medicationLogDao().getLatestEntryByCategoryOnOrBefore(
            category = "ESTRADIOL",
            onOrBeforeEpochMillis = 30L * 3_600_000L,
        )
        assertEquals(patchOn.uuid, latest?.uuid)
    }

    @Test
    fun otherDrugsCommitAndAreReusedWhateverTheCaseOfACustomName() = runTest {
        fun json(name: String) = oyamaJson(
            events = """
                { "id": "custom", "timeH": 1, "route": "oral", "ester": "CUSTOM", "customName": "$name", "doseMG": 2 },
                { "id": "leup", "timeH": 2, "route": "injection", "ester": "LEUP", "doseMG": 3.75 }
            """,
            labs = "",
        )
        service.commit(service.buildPreview(json("Dienogest"), NOW), NOW)
        val medicines = database.medicineDao().getAll().map { it.toMedicineModelStrict() }
        assertEquals(setOf("CUSTOM", "GNRH_AGONIST"), medicines.map { it.category.name }.toSet())

        val again = service.commit(service.buildPreview(json("dienogest"), NOW), NOW)
        assertEquals(2, again.medicationRowsUnchanged)
        assertEquals(2, again.importedMedicinesReused)
    }

    @Test
    fun aBackupOfImportedKiraRecordsRestores() = runTest {
        val kira = """
            {
              "format": "kira-hrt", "version": 1,
              "events": [
                { "id": "oral", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2, "recorded_tz": "Asia/Tokyo" },
                { "id": "p4", "timeH": 2, "route": "oral", "ester": "P4", "doseMG": 100 },
                { "id": "on", "timeH": 3, "route": "patchApply", "ester": "E2", "doseMG": 0, "extras": { "releaseRateUGPerDay": 50 } },
                { "id": "off", "timeH": 9, "route": "patchRemove", "ester": "E2", "doseMG": 0, "extras": { "patchRemovalFor": "on" } }
              ],
              "labResults": [
                { "id": "draw", "timeH": 4, "concValue": 120, "unit": "pg/ml", "analyte": "E2", "prolactin": 9, "recorded_tz": "Asia/Tokyo" }
              ]
            }
        """.trimIndent()
        service.commit(service.buildPreview(kira, NOW, ImportSource.KIRA), NOW)

        val medicines = database.medicineDao().getAll().map { it.toMedicineModelStrict() }
        val logs = database.medicationLogDao().getEntries()
        val panels = BloodTestRepository(databaseHolder, mockk(), homeSnapshotRepository).getPanels()
        assertEquals(3, logs.size)
        assertEquals(2, panels.single().results.size)
        val json = exportServiceFor(
            medicines = medicines,
            logs = logs.map { log -> log.toMedicationLogEntryModel(medicines.associateBy { it.uuid.toString() }) },
            panels = panels,
        ).buildBackupSnapshotJson(NOW)

        val restored = requireNotNull(BackupSnapshotJsonCodec.decode(json)).toValidatedSnapshot("com.mkx.hrttracker")
        assertEquals(logs.toSet(), restored.medicationLogs.toSet())
        assertEquals("Asia/Tokyo", restored.medicationLogs.single { it.importExternalId == "oral" }.appliedAtTimeZoneId)
        assertEquals("kira", restored.bloodTestPanels.single().importSourceApp)
        assertEquals("Asia/Tokyo", restored.bloodTestPanels.single().collectedAtTimeZoneId)
        assertEquals(setOf("draw", "draw#prolactin"), restored.bloodTestResults.map { it.importExternalId }.toSet())
    }

    @Test
    fun previewCountsNewRecordsAlreadyImportedFromTheSiblingSource() = runTest {
        val events = """{ "id": "dose-a", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }"""
        val lab = """{ "id": "lab-a", "timeH": 2, "unit": "pg/ml", "concValue": 120 }"""
        val oyama = oyamaJson(events, lab)
        val kira = """{ "format": "kira-hrt", "version": 1, "events": [$events], "labResults": [$lab] }"""

        val first = service.buildPreview(oyama, NOW)
        assertNull(first.overlap)
        service.commit(first, NOW)

        val fromKira = service.buildPreview(kira, NOW)
        assertEquals(ExternalImportOverlap("hrt.mahiro.uk", 2), fromKira.overlap)
        service.commit(fromKira, NOW)
        // Both are in now: importing either again adds nothing.
        assertNull(service.buildPreview(kira, NOW).overlap)
        assertNull(service.buildPreview(oyama, NOW).overlap)
    }

    @Test
    fun overlapLeavesOutALabAPanelConflictSkips() = runTest {
        fun lab(id: String) = """{ "id": "$id", "timeH": 2, "unit": "pg/ml", "concValue": 120 }"""
        service.commit(service.buildPreview(oyamaJson("", lab("lab-a")), NOW), NOW)
        service.commit(service.buildPreview(kiraLabJson(lab("lab-b")), NOW), NOW)

        // Kira's panel at that time holds lab-b, so lab-a is not created.
        val preview = service.buildPreview(kiraLabJson(lab("lab-a")), NOW)
        assertEquals(0, preview.labRowsToCreate)
        assertEquals(listOf(ExternalImportWarningReason.LAB_ANALYTE_CONFLICT), preview.warningReasons())
        assertNull(preview.overlap)
    }

    @Test
    fun overlapComparesTheIdsTheTrackersGave() = runTest {
        // Kira's row makes "draw##lh" and, for its LH, "draw##lh#lh"; only the first is Oyama's row.
        val lab = """{ "id": "draw#lh", "timeH": 2, "unit": "pg/ml", "concValue": 120, "lh": 1 }"""
        val expectedFromKira = ExternalImportOverlap("hrt.mahiro.uk", 1)

        service.commit(service.buildPreview(oyamaJson("", lab), NOW), NOW)
        val kira = service.buildPreview(kiraLabJson(lab), NOW)
        assertEquals(2, kira.labRowsToCreate)
        assertEquals(expectedFromKira, kira.overlap)

        database.clearAllTables()
        service.commit(kira, NOW)
        assertEquals(ExternalImportOverlap("Kira HRT Tracker", 1), service.buildPreview(oyamaJson("", lab), NOW).overlap)
        // An Oyama row named as Kira's LH is stored is another record.
        assertNull(service.buildPreview(oyamaJson("", lab.replace("draw#lh", "draw##lh#lh")), NOW).overlap)
    }

    @Test
    fun aKiraTestEditedIntoAnotherLeavesNoOldReading() = runTest {
        importKiraLabs(kiraMonitoring("draw", """"lh": 5"""), kiraMonitoring("other", """"prolactin": 9""", timeH = 9))

        val toFsh = importKiraLabs(kiraMonitoring("draw", """"fsh": 6"""))
        assertEquals(listOf(1, 0, 1), listOf(toFsh.labRowsCreated, toFsh.labRowsUpdated, toFsh.labRowsRemoved))
        // "other" is not in the file, so it stays.
        assertEquals(setOf("fsh" to 6.0, "prl" to 9.0), storedKiraLabs())

        // The time moves with the edit: the emptied panel goes too.
        importKiraLabs(kiraMonitoring("draw", """"lh": 7""", timeH = 3))
        assertEquals(setOf("lh" to 7.0, "prl" to 9.0), storedKiraLabs())
        assertEquals(2, database.bloodTestDao().getImportedPanels("kira").size)

        // ALT is not imported, and the file then has no lab of ours.
        val toAlt = importKiraLabs(kiraMonitoring("draw", """"alt": 20""", timeH = 3))
        assertEquals(1, toAlt.labRowsRemoved)
        assertEquals(setOf("prl" to 9.0), storedKiraLabs())
    }

    @Test
    fun aKiraTestMovedToANewRecordIsNoConflictWithItsOldReading() = runTest {
        importKiraLabs(kiraMonitoring("draw", """"prolactin": 9"""))

        // Adding LH in Kira's form: LH takes the record, prolactin gets one of its own.
        val result = importKiraLabs(
            kiraMonitoring("draw", """"lh": 5"""), kiraMonitoring("new", """"prolactin": 10"""),
        )
        assertEquals(emptyList<ExternalImportWarningReason>(), result.warningReasons())
        assertEquals(setOf("lh" to 5.0, "prl" to 10.0), storedKiraLabs())
    }

    @Test
    fun aSkippedLabLeavesItsPanelsTimeZone() = runTest {
        importKiraLabs(kiraHormone("e2", "E2", "pg/ml"), kiraHormone("t", "T", "ng/dl"))

        val result = importKiraLabs(
            kiraHormone("t", "T", "ng/dl"), kiraHormone("another", "E2", "pg/ml", zone = "Pacific/Chatham"),
        )
        assertEquals(listOf(ExternalImportWarningReason.LAB_ANALYTE_CONFLICT), result.warningReasons())
        assertEquals(1, result.labRowsUnchanged)
        assertEquals("Asia/Tokyo", kiraPanel().collectedAtTimeZoneId)
    }

    @Test
    fun aChangeOfThePanelsTimeAloneCountsAsAnUpdate() = runTest {
        importKiraLabs(kiraHormone("e2", "E2", "pg/ml"))

        val moved = kiraHormone("e2", "E2", "pg/ml", zone = "Pacific/Chatham")
        val result = importKiraLabs(moved)
        assertEquals(1 to 0, result.labRowsUpdated to result.labRowsUnchanged)
        assertEquals("Pacific/Chatham", kiraPanel().collectedAtTimeZoneId)

        val again = importKiraLabs(moved)
        assertEquals(0 to 1, again.labRowsUpdated to again.labRowsUnchanged)

        // A date edited in the app keeps the panel's import key, and goes back to the file's.
        val panel = kiraPanel()
        database.bloodTestDao().upsertPanel(panel.copy(collectedAtInstantEpochMillis = 1))
        assertEquals(1, importKiraLabs(moved).labRowsUpdated)
        assertEquals(panel.collectedAtInstantEpochMillis, kiraPanel().collectedAtInstantEpochMillis)
    }

    /** Imports, and checks the review said what the import did. */
    private suspend fun importKiraLabs(vararg labs: String): ExternalImportCommitResult {
        val preview = service.buildPreview(kiraLabJson(labs.joinToString()), NOW, ImportSource.KIRA)
        val result = service.commit(preview, NOW)
        assertEquals(
            listOf(preview.labRowsToCreate, preview.labRowsToUpdate, preview.labRowsUnchanged, preview.labRowsToRemove),
            listOf(result.labRowsCreated, result.labRowsUpdated, result.labRowsUnchanged, result.labRowsRemoved),
        )
        return result
    }

    private fun kiraMonitoring(id: String, test: String, timeH: Int = 2) =
        """{ "id": "$id", "timeH": $timeH, "unit": "pmol/l", "concValue": 0, "monitoringOnly": true, $test }"""

    private fun kiraHormone(id: String, analyte: String, unit: String, zone: String = "Asia/Tokyo") =
        """{ "id": "$id", "timeH": 2, "unit": "$unit", "concValue": 100, "analyte": "$analyte", "recorded_tz": "$zone" }"""

    private suspend fun storedKiraLabs() =
        database.bloodTestDao().getImportedResults("kira").map { it.builtinAnalyteKey to it.value }.toSet()

    private suspend fun kiraPanel() = database.bloodTestDao().getImportedPanels("kira").single().panel

    private fun kiraLabJson(labs: String) = """{ "format": "kira-hrt", "version": 1, "labResults": [$labs] }"""

    private fun transmtfJson(
        events: String,
        labs: String,
    ): String {
        return """
            {
              "version": "2026.1",
              "gelProducts": [],
              "events": [${events.trim()}],
              "labResults": [${labs.trim()}]
            }
        """.trimIndent()
    }

    private fun oyamaJson(
        events: String,
        labs: String,
    ): String {
        return """
            {
              "doseTemplates": [],
              "events": [${events.trim()}],
              "labResults": [${labs.trim()}]
            }
        """.trimIndent()
    }

    private fun malformedNormalMedicineWithIdentity(
        uuid: String,
        identityKey: String,
    ): MedicineEntity {
        return MedicineEntity(
            uuid = uuid,
            selectionKind = "CATALOG",
            medicationKey = "ESTRADIOL",
            customMedicationName = null,
            customMedicationNameNormalized = null,
            category = "ESTRADIOL",
            preparationType = "PILL",
            strengthMgPerTablet = 2.0,
            strengthMgPerVial = null,
            concentrationMgPerMl = null,
            vialVolumeMl = null,
            concentrationPercent = null,
            sachetWeightGrams = null,
            containerWeightGrams = null,
            patchTotalMg = null,
            patchReleaseRateMcgPerDay = null,
            displayName = null,
            identityKey = identityKey,
            createdAtEpochMillis = NOW.toEpochMilli(),
            updatedAtEpochMillis = NOW.toEpochMilli(),
            archivedAtEpochMillis = null,
            importedFromExternalTracker = false,
        )
    }

    private fun ExternalImportPreview.warningReasons(): List<ExternalImportWarningReason> {
        return warnings.map(ExternalImportWarning::reason)
    }

    private fun ExternalImportCommitResult.warningReasons(): List<ExternalImportWarningReason> {
        return warnings.map(ExternalImportWarning::reason)
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-06-01T00:00:00Z")
    }
}
