package com.mkx.hrttracker.data.importer

import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.DoseInstructionCalculator
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import kotlin.math.round

class ExternalImportParserTest {
    private val parser = ExternalImportParser()

    @Test
    fun detectsTransmtfCurrentObjectWithGelProducts() {
        val result = parser.parse(
            """
            {
              "version": "2026.1",
              "exportedAt": "2026-06-01T00:00:00Z",
              "gelProducts": [{ "id": "estrogel" }],
              "events": [
                {
                  "id": "gel-a",
                  "timeH": 12.5,
                  "route": "gel",
                  "ester": "E2",
                  "doseMG": 0.75,
                  "extras": {
                    "product": "Oestrogel",
                    "site": "left arm",
                    "area": "upper",
                    "wash": "6h"
                  }
                }
              ],
              "labResults": [
                { "id": "lab-a", "timeH": 18, "unit": "pg/ml", "value": 150 }
              ]
            }
            """.trimIndent()
        )

        assertEquals(ExternalTrackerSourceApp.TRANSMTF, result.sourceApp)
        assertEquals("2026.1", result.exportVersion)
        assertEquals("2026-06-01T00:00:00Z", result.exportedAt)
        assertEquals(1, result.medicationDoses.size)
        assertEquals(1, result.labResults.size)
        assertEquals(listOf(ExternalImportWarningReason.GEL_APPLICATION_SITE_IGNORED), result.warningReasons())
        assertEquals(emptyList<ExternalImportWarning>(), result.warnings.skippedRows())

        val dose = result.medicationDoses.single()
        assertEquals("gel-a", dose.provenance.externalId)
        assertEquals(MedicationApplicationType.GEL, dose.applicationType)
        assertEquals(MedicationCategory.ESTRADIOL, dose.category)
        assertIs<MedicinePreparation.ImportedGel>(dose.medicineIdentity!!.preparation)
        assertEquals("E|transmtf|GEL|ESTRADIOL|mg:0.75", dose.medicineIdentity.identityKey)

        val lab = result.labResults.single()
        assertEquals(BloodAnalyteKey.E2, lab.analyteKey)
        assertEquals(BloodUnitKey.PG_ML, lab.unitKey)
    }

    @Test
    fun numericExternalIdsStringifyWithoutTrailingDecimalPoint() {
        // Moshi decodes every JSON number as Double, so a numeric id must render
        // as "1042"/"2048", not "1042.0"/"2048.0" — otherwise the dedup key on
        // (importSourceApp, importExternalId) is corrupted and re-imports of the
        // same row no longer match.
        val result = parser.parse(
            """
            {
              "gelProducts": [{ "id": "estrogel" }],
              "events": [
                { "id": 1042, "timeH": 12.5, "route": "gel", "ester": "E2", "doseMG": 0.75 }
              ],
              "labResults": [
                { "id": 2048, "timeH": 18, "unit": "pg/ml", "value": 150 }
              ]
            }
            """.trimIndent()
        )

        assertEquals("1042", result.medicationDoses.single().provenance.externalId)
        assertEquals("2048", result.labResults.single().provenance.externalId)
    }

    @Test
    fun booleanExternalIdIsRejectedRatherThanStringifiedToTrueOrFalse() {
        // A JSON boolean is never a valid external id. Stringifying {"id": true}
        // to "true" would store a meaningless provenance id and, worse, collide
        // in the (importSourceApp, importExternalId) dedup set with any row
        // legitimately keyed "true" — silently dropping a real row. Such a row
        // must be skipped as missing an id, not imported with id "true"/"false".
        val result = parser.parse(
            """
            {
              "gelProducts": [{ "id": "estrogel" }],
              "events": [
                { "id": true, "timeH": 12.5, "route": "gel", "ester": "E2", "doseMG": 0.75 }
              ],
              "labResults": [
                { "id": false, "timeH": 18, "unit": "pg/ml", "value": 150 }
              ]
            }
            """.trimIndent()
        )

        assertTrue(result.medicationDoses.isEmpty())
        assertTrue(result.labResults.isEmpty())
        assertTrue(
            ExternalImportWarningReason.MISSING_EXTERNAL_ID in result.warningReasons()
        )
    }

    @Test
    fun detectsOyamaNestedModesAndImportsTransfemDataWhenActiveModeIsTransmasc() {
        val result = parser.parse(
            """
            {
              "mode": "transmasc",
              "modes": {
                "transfem": {
                  "events": [
                    { "id": "tf-dose", "timeH": 2, "route": "oral", "ester": "EV", "doseMG": 2 }
                  ],
                  "labResults": [
                    { "id": "tf-e2", "timeH": 4, "unit": "pmol/l", "value": 367.1 }
                  ]
                },
                "transmasc": {
                  "events": [
                    { "id": "tm-dose", "timeH": 3, "route": "oral", "ester": "T", "doseMG": 20 }
                  ],
                  "labResults": [
                    { "id": "tm-t", "timeH": 4, "unit": "ng/dl", "value": 42 }
                  ]
                }
              }
            }
            """.trimIndent()
        )

        assertEquals(ExternalTrackerSourceApp.OYAMA, result.sourceApp)
        assertEquals(1, result.medicationDoses.size)
        assertEquals(2, result.labResults.size)
        assertEquals(listOf(ExternalImportWarningReason.UNSUPPORTED_COMPOUND), result.warningReasons())
        assertEquals(listOf("tm-dose"), result.warnings.map { it.externalId })

        val dose = result.medicationDoses.single()
        assertEquals("tf-dose", dose.provenance.externalId)
        assertEquals(MedicationApplicationType.ORAL, dose.applicationType)
        assertEquals(MedicineSelection.Catalog(MedicationKey.ESTRADIOL_VALERATE), dose.medicineIdentity!!.selection)
        assertEquals(BloodAnalyteKey.E2, result.labResults[0].analyteKey)
        assertEquals(BloodAnalyteKey.T, result.labResults[1].analyteKey)
    }

    @Test
    fun oyamaLabPanelWithBothHormonesImportsBothInEitherMode() {
        // Oyama's lab form saves an estradiol and a testosterone value into the active mode.
        val panel = """
            { "id": "e2", "timeH": 4, "unit": "pg/ml", "concValue": 98 },
            { "id": "t", "timeH": 4, "unit": "ng/dl", "concValue": 450 }
        """.trimIndent()
        for (mode in listOf("transfem", "transmasc")) {
            val nested = parser.parse(
                """{ "mode": "$mode", "modes": { "$mode": { "events": [], "labResults": [$panel] } } }""",
            )
            assertEquals(ExternalTrackerSourceApp.OYAMA, nested.sourceApp)
            assertEquals(
                mode,
                listOf(BloodAnalyteKey.E2 to 98.0, BloodAnalyteKey.T to 450.0),
                nested.labResults.map { lab -> lab.analyteKey to lab.value },
            )
            assertTrue(mode, nested.warnings.isEmpty())
        }
    }

    @Test
    fun conflictingDoseUnitsCannotBeMistakenForTransmtf() {
        val row = """{"id":"a","route":"oral","timeH":1,"category":"antiAndrogen","compound":"E2","ester":"E2","doseMG":50}"""
        assertFatal("""{"gelProducts":[],"events":[$row]}""", "invalid")
        assertFatal("""{"hrtRecorder":{"platform":"android-native"},"gelProducts":[],"events":[$row]}""", "invalid")
    }

    @Test
    fun aPickedSource_readsItsOwnShape_andRefusesAnyOther() {
        val noMtf = """{ "hrtRecorder": { "platform": "android-native" }, "events": [] }"""
        val flatEster = """{ "events": [{ "id": "f", "timeH": 3, "route": "injection", "ester": "EV", "doseMG": 5 }] }"""
        assertEquals(ExternalTrackerSourceApp.NOMTF, parser.parse(noMtf, ImportSource.HRT_RECORDER).sourceApp)
        for ((json, source) in listOf(
            flatEster to ImportSource.TRANSMTF,
            """{ "doseTemplates": [], "events": [] }""" to ImportSource.OYAMA,
            """{ "data": $noMtf }""" to ImportSource.HRT_RECORDER,
            noMtf to ImportSource.TRANSMTF,
            flatEster to ImportSource.OYAMA,
            // A shape no source has.
            """{ "events": [{ "id": "x", "timeH": 1 }] }""" to ImportSource.HRT_RECORDER,
        )) {
            val error = assertThrows(WrongImportSourceException::class.java) { parser.parse(json, source) }
            assertEquals(source, error.source)
        }
    }

    // Based on Oyama's buildExportPayloadFromStorage and complete bundle (v1.6.0),
    // Transmtf's SettingsPage and ExportModal (1.3.0, 8c9abdd), and HRT Recorder's
    // buildBackupJson (v2.1.24, 55e9075). Optional settings are omitted.
    @Test
    fun everySourcesCurrentExport_isRecognized_andRefusedUnderAnyOtherPick() {
        val oyamaE2 = """{ "id": "o-ev", "route": "injection", "timeH": 491000, "doseMG": 5, "ester": "EV", "extras": { "concentrationMGmL": 10 }, "updatedAt": 1765500000000 }"""
        val oyamaLab = """{ "id": "o-e2", "timeH": 491100, "concValue": 180, "unit": "pg/ml", "assay": "lcms", "updatedAt": 1765500000000 }"""
        val oyamaT = """{ "id": "o-t", "route": "injection", "timeH": 491000, "doseMG": 100, "ester": "TC", "extras": {} }"""
        // The transmasc plan editor can log patches even though the dose menu omits them.
        val oyamaPatch = """{ "id": "o-patch", "route": "patchApply", "timeH": 491200, "doseMG": 0, "ester": "T", "extras": { "releaseRateUGPerDay": 100, "patchWearH": 84 } }"""
        val deletions = """{ "events": {}, "labResults": {}, "doseTemplates": {} }"""
        // Active mode transmasc: the flat v1 mirror holds the T dose, and the importer reads both modes once.
        val oyamaRecords = """
            {
              "meta": { "version": 2, "exportedAt": "2026-12-12T03:00:00.000Z" },
              "mode": "transmasc", "weight": 60, "weightUpdatedAt": 1765500000000, "birthYear": 1999,
              "modes": {
                "transfem": { "events": [$oyamaE2], "labResults": [$oyamaLab], "doseTemplates": [], "deletions": $deletions },
                "transmasc": { "events": [$oyamaT, $oyamaPatch], "labResults": [], "doseTemplates": [], "deletions": $deletions }
              },
              "events": [$oyamaT, $oyamaPatch], "labResults": [], "doseTemplates": [], "pkParams": null
            }
        """.trimIndent()
        val oyamaComplete = """
            {
              "format": "oyama-hrt-complete-backup", "formatVersion": 1,
              "createdAt": "2026-12-12T03:00:00.000Z", "mode": "transfem",
              "modes": {
                "transfem": { "events": [$oyamaE2], "labResults": [$oyamaLab], "doseTemplates": [], "deletions": $deletions, "quickDoses": [], "supplies": [], "plan": [] },
                "transmasc": { "events": [], "labResults": [], "doseTemplates": [], "deletions": $deletions, "quickDoses": [], "supplies": [], "plan": [] }
              },
              "weight": 60, "pkParams": null,
              "calibration": { "method": "ekf", "historyMode": "forward" },
              "preferences": { "hrt-lang": "zh" }
            }
        """.trimIndent()
        val transmtfBody = """
            "weight": 60,
            "events": [{ "id": "t-gel", "route": "gel", "timeH": 491000, "doseMG": 1.5, "ester": "E2", "weightKG": 60, "extras": { "gelProductId": 1, "areaCM2": 750 } }],
            "labResults": [{ "id": "t-e2", "timeH": 491100, "concValue": 550, "unit": "pmol/l" }],
            "gelProducts": []
        """.trimIndent()
        val transmtfFile = """{ "meta": { "version": 2, "exportedAt": "2026-12-12T03:00:00.000Z" }, $transmtfBody }"""
        val transmtfCopy = "{ $transmtfBody }"
        val hrtRecorder = """
            {
              "meta": { "version": 2, "exportedAt": "2026-12-12T03:00:00Z" },
              "weight": 60.0,
              "events": [{ "id": "n-ev", "category": "estradiol", "route": "injection", "timeH": 491000.0, "doseMG": 5.0, "ester": "EV", "compound": "EV", "extras": { "concentrationMGmL": 10.0 } }],
              "labResults": [{ "id": "n-e2", "timeH": 491100.0, "concValue": 180.0, "unit": "pg/ml" }],
              "medicationPlans": [], "planDoseRecords": [], "pillBottles": [], "doseTemplates": [],
              "hrtRecorder": { "platform": "android-native", "author": "南盺", "version": "2.1.22", "versionCode": 122 }
            }
        """.trimIndent()

        // Kira 2.7.3: Oyama's shape, its own format name and appState; labs name their hormone.
        val kiraLab = """{ "id": "k-e2", "timeH": 491100, "concValue": 180, "unit": "pg/ml", "analyte": "E2" }"""
        val kiraEvents = """{ "id": "k-ev", "route": "oral", "timeH": 491000, "doseMG": 2, "ester": "EV", "extras": {} }"""
        val kira = """
            {
              "format": "kira-hrt", "meta": { "version": 3, "exportedAt": "2026-12-29T03:00:00.000Z" },
              "mode": "transfem", "weight": 60,
              "modes": {
                "transfem": { "events": [$kiraEvents], "labResults": [$kiraLab], "doseTemplates": [], "quickDoses": [], "journal": [], "deletions": $deletions },
                "transmasc": { "events": [], "labResults": [], "doseTemplates": [], "quickDoses": [], "journal": [], "deletions": $deletions }
              },
              "events": [$kiraEvents], "labResults": [$kiraLab], "doseTemplates": [], "pkParams": null,
              "appState": { "modes": {}, "settings": {} }
            }
        """.trimIndent()
        val kiraBeforeFormat = kira.replace(""""format": "kira-hrt",""", "")
        assertFatal(kiraBeforeFormat, "unknown")
        // Kira reads flat transfers, but only exports full backups.
        val kiraFlat = """{ "format": "kira-hrt", "version": 1, "events": [$kiraEvents], "labResults": [$kiraLab], "weight": 62 }"""

        assertFatal(kiraFlat, "Kira")
        val externalPicks =
            listOf(ImportSource.TRANSMTF, ImportSource.OYAMA, ImportSource.KIRA, ImportSource.HRT_RECORDER)
        for ((json, pick, expectedDoses) in listOf(
            Triple(oyamaRecords, ImportSource.OYAMA, 3),
            Triple(oyamaComplete, ImportSource.OYAMA, 1),
            Triple(kira, ImportSource.KIRA, 1),
            Triple(transmtfFile, ImportSource.TRANSMTF, 1),
            Triple(transmtfCopy, ImportSource.TRANSMTF, 1),
            Triple(hrtRecorder, ImportSource.HRT_RECORDER, 1),
        )) {
            assertEquals(json, pick.app, parser.parse(json).sourceApp)
            val result = parser.parse(json, pick)
            assertEquals(json, pick.app, result.sourceApp)
            assertEquals(json, emptyList<ExternalImportWarningReason>(), result.warningReasons())
            assertEquals(json, expectedDoses, result.medicationDoses.size)
            assertEquals(json, 1, result.labResults.size)
            for (other in externalPicks - pick) {
                assertThrows(json, WrongImportSourceException::class.java) { parser.parse(json, other) }
            }
        }

        // hrt.mahiro.uk's encrypted download: refused whichever source is picked.
        val oyamaEncrypted = """{ "encrypted": true, "v": 2, "suite": "aes-256-gcm", "iv": "AAAA", "salt": "AAAA", "iter": 600000, "data": "AAAA" }"""
        for (pick in externalPicks) {
            assertThrows(ExternalImportFatalException::class.java) { parser.parse(oyamaEncrypted, pick) }
        }
    }

    @Test
    fun transmtfRepairedCopyRecognizedWithOnlyLabsOrOnlyEvents() {
        // buildRepairedBackup omits every section that has no surviving rows.
        val meta = """{ "version": 2, "exportedAt": "2026-12-12T03:00:00.000Z", "repaired": true }"""
        val lab = """{ "id": "lab", "timeH": 491100, "concValue": 550, "unit": "pmol/l" }"""
        val dose = """{ "id": "dose", "route": "oral", "timeH": 491000, "doseMG": 2, "ester": "EV", "weightKG": 60, "extras": {} }"""
        val labsOnly = """{ "meta": $meta, "labResults": [$lab] }"""
        val eventsOnly = """{ "meta": $meta, "weight": 60, "events": [$dose] }"""

        for (json in listOf(labsOnly, eventsOnly)) {
            val result = parser.parse(json, ImportSource.TRANSMTF)
            assertEquals(ExternalTrackerSourceApp.TRANSMTF, result.sourceApp)
            assertTrue(result.warnings.isEmpty())
            assertThrows(WrongImportSourceException::class.java) { parser.parse(json, ImportSource.OYAMA) }
            assertThrows(WrongImportSourceException::class.java) { parser.parse(json, ImportSource.HRT_RECORDER) }
        }
        assertEquals("lab", parser.parse(labsOnly).labResults.single().provenance.externalId)
        assertEquals("dose", parser.parse(eventsOnly).medicationDoses.single().provenance.externalId)
    }

    @Test
    fun repairedMarkerRequiresV2AndAnExportedSection() {
        for (json in listOf(
            """{ "meta": { "version": 2, "repaired": true } }""",
            """{ "meta": { "version": 2, "repaired": "true" }, "labResults": [{}] }""",
            """{ "meta": { "version": 2 }, "labResults": [{}] }""",
            """{ "meta": { "version": 3, "repaired": true }, "labResults": [{}] }""",
        )) {
            assertThrows(WrongImportSourceException::class.java) { parser.parse(json, ImportSource.TRANSMTF) }
        }
    }

    @Test
    fun rejectsEncryptedOyamaUnknownShapeAndBareArray() {
        assertFatal("""{ "encrypted": true, "mode": "transfem" }""", "encrypted")
        assertFatal("""{ "events": [{ "id": "x", "timeH": 1 }] }""", "unknown")
        assertFatal("""[{ "id": "x" }]""", "top-level object")
    }

    @Test
    fun encryptedFlagRejectsTruthyOrNonBooleanButAcceptsExplicitFalse() {
        // A truthy or non-boolean flag must be treated as encrypted and rejected,
        // so an encrypted payload can never slip past as plaintext just because
        // the flag arrived as a string or number rather than a boolean true.
        assertFatal("""{ "encrypted": "yes", "mode": "transfem" }""", "encrypted")
        assertFatal("""{ "encrypted": "true", "mode": "transfem" }""", "encrypted")
        assertFatal("""{ "encrypted": 1, "mode": "transfem" }""", "encrypted")
        assertFatal("""{ "encrypted": 0, "mode": "transfem" }""", "encrypted")

        // Only an explicit boolean false or the string "false" is recognized as
        // "not encrypted"; the export then parses normally.
        fun oyamaBody(encrypted: String) =
            """
            {
              "encrypted": $encrypted,
              "mode": "transfem",
              "modes": {
                "transfem": {
                  "events": [
                    { "id": "tf-dose", "timeH": 2, "route": "oral", "ester": "EV", "doseMG": 2 }
                  ],
                  "labResults": []
                }
              }
            }
            """.trimIndent()

        assertEquals(ExternalTrackerSourceApp.OYAMA, parser.parse(oyamaBody("false")).sourceApp)
        assertEquals(ExternalTrackerSourceApp.OYAMA, parser.parse(oyamaBody("\"false\"")).sourceApp)
    }

    @Test
    fun noMtfAntiandrogenClassificationAndRecordOnlySkipsHappenBeforeCompoundMapping() {
        val result = parser.parse(
            """
            {
              "hrtRecorder": { "platform": "android-native" },
              "events": [
                {
                  "id": "cpa-dose",
                  "timeH": 1,
                  "route": "oral",
                  "category": "cpa",
                  "compound": "E2",
                  "doseMG": 12.5
                },
                {
                  "id": "finasteride",
                  "timeH": 2,
                  "route": "oral",
                  "recordOnlyMedication": "finasteride",
                  "compound": "E2",
                  "doseMG": 1
                },
                {
                  "id": "dutasteride",
                  "timeH": 3,
                  "route": "oral",
                  "category": "antiAndrogen",
                  "compound": "dutasteride",
                  "doseMG": 0.5
                }
              ]
            }
            """.trimIndent()
        )

        assertEquals(
            listOf(
                "cpa-dose" to MedicineSelection.Catalog(MedicationKey.CYPROTERONE_ACETATE),
                "finasteride" to MedicineSelection.Catalog(MedicationKey.FINASTERIDE),
                "dutasteride" to MedicineSelection.Catalog(MedicationKey.DUTASTERIDE),
            ),
            result.medicationDoses.map { it.provenance.externalId to it.medicineIdentity!!.selection },
        )
        assertEquals(MedicationCategory.ANTIANDROGEN, result.medicationDoses.first().category)
        assertEquals(emptyList<ExternalImportWarningReason>(), result.warningReasons())
    }

    @Test
    fun patchReleaseRateUsesRateIdentityAndPatchTotalUsesTotalMgIdentity() {
        val result = parser.parse(
            """
            {
              "gelProducts": [],
              "events": [
                {
                  "id": "patch-rate",
                  "timeH": 10,
                  "route": "patchApply",
                  "ester": "E2",
                  "doseMG": 0,
                  "extras": { "releaseRateUGPerDay": 100 }
                },
                {
                  "id": "patch-total",
                  "timeH": 11,
                  "route": "patchApply",
                  "ester": "E2",
                  "doseMG": 3.2
                },
                {
                  "id": "patch-remove",
                  "timeH": 12,
                  "route": "patchRemove",
                  "ester": "E2",
                  "doseMG": 0
                }
              ]
            }
            """.trimIndent()
        )

        // The removal names no patch, as in data from before hrt.transmtf.com's F22: it ends both.
        assertEquals(2, result.medicationDoses.size)
        assertEquals(setOf("patch-remove"), result.pairedPatchRemovalExternalIds)
        val rate = result.medicationDoses[0]
        val ratePatch = assertIs<MedicinePreparation.Patch>(rate.medicineIdentity!!.preparation)
        assertIs<MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay>(ratePatch.specification)
        assertEquals("E|transmtf|PATCH_ON|ESTRADIOL_PATCH|rate:100", rate.medicineIdentity.identityKey)

        val total = result.medicationDoses[1]
        val totalPatch = assertIs<MedicinePreparation.Patch>(total.medicineIdentity!!.preparation)
        assertIs<MedicinePreparation.PatchSpecification.TotalMg>(totalPatch.specification)
        assertEquals("E|transmtf|PATCH_ON|ESTRADIOL_PATCH|totalmg:3.2", total.medicineIdentity.identityKey)

        assertEquals(listOf(12 * HOUR_MS, 12 * HOUR_MS), result.medicationDoses.map { it.patchRemovedAtEpochMillis })
    }

    @Test
    fun gelExtrasDoNotSplitIdentity() {
        val result = parser.parse(
            """
            {
              "gelProducts": [{ "id": "gel" }],
              "events": [
                {
                  "id": "gel-left",
                  "timeH": 1,
                  "route": "gel",
                  "ester": "E2",
                  "doseMG": 1.5,
                  "extras": { "product": "A", "site": "left arm", "area": "wide", "wash": "4h" }
                },
                {
                  "id": "gel-right",
                  "timeH": 2,
                  "route": "gel",
                  "ester": "E2",
                  "doseMG": 1.500,
                  "extras": { "product": "B", "site": "right thigh", "area": "small", "wash": "8h" }
                }
              ]
            }
            """.trimIndent()
        )

        assertEquals(2, result.medicationDoses.size)
        assertEquals(
            result.medicationDoses[0].medicineIdentity!!.identityKey,
            result.medicationDoses[1].medicineIdentity!!.identityKey,
        )
        assertIs<MedicinePreparation.ImportedGel>(result.medicationDoses[0].medicineIdentity!!.preparation)
        assertEquals(
            listOf(
                ExternalImportWarningReason.GEL_APPLICATION_SITE_IGNORED,
                ExternalImportWarningReason.GEL_APPLICATION_SITE_IGNORED,
            ),
            result.warningReasons(),
        )
        assertEquals(emptyList<ExternalImportWarning>(), result.warnings.skippedRows())
    }

    @Test
    fun noMtfSkipsValerateGelAndBothPatchFormsWithoutSubstitutingEstradiol() {
        val active = 2.0 * 272.38 / 356.50
        val parsed = parser.parse(
            """
            { "meta": {"version":2}, "hrtRecorder":{"platform":"android-native"}, "events":[
              {"id":"gel","category":"estradiol","route":"gel","timeH":1,"compound":"EV","doseMG":$active},
              {"id":"total","category":"estradiol","route":"patchApply","timeH":2,"compound":"EV","doseMG":$active},
              {"id":"rate","category":"estradiol","route":"patchApply","timeH":3,"compound":"EV","doseMG":0.0764,
               "extras":{"releaseRateUGPerDay":100}},
              {"id":"off","category":"estradiol","route":"patchRemove","timeH":10,"compound":"EV","doseMG":0}
            ], "labResults":[] }
            """.trimIndent(),
            ImportSource.HRT_RECORDER,
        )
        assertTrue(parsed.medicationDoses.isEmpty())
        assertEquals(
            listOf("gel", "total", "rate", "off"),
            parsed.warnings.skippedRows().map { it.externalId },
        )
        assertEquals(
            List(3) { ExternalImportWarningMessageKey.ESTROGEN_UNSUPPORTED_ROUTE_COMPOUND } +
                ExternalImportWarningMessageKey.PATCH_REMOVAL_UNPAIRED,
            parsed.warnings.map { it.messageKey },
        )
    }

    @Test
    fun noMtfReconstructsEachEsterDoseAndSkipsInjectionsTheAppDoesNotHave() {
        val masses = mapOf("EV" to 356.50, "EB" to 376.50, "EC" to 396.58, "EN" to 384.56, "EU" to 440.66,
            "TC" to 412.61, "TE" to 400.59, "TU" to 456.70, "EPP" to 404.55, "E2" to 272.38)
        val rows = masses.entries.joinToString { (ester, mass) ->
            val testosterone = ester.startsWith("T")
            val category = if (testosterone) "testosterone" else "estradiol"
            val active = 5.0 * (if (testosterone) 288.42 else 272.38) / mass
            """{"id":"$ester","route":"injection","timeH":1,"doseMG":$active,"category":"$category","compound":"$ester"}"""
        }
        val parsed = parser.parse("""{"hrtRecorder":{"platform":"android-native"},"events":[$rows]}""")
        assertEquals(listOf("EPP", "E2"), parsed.warnings.skippedRows().map { it.externalId })
        assertEquals(masses.keys - setOf("EPP", "E2"), parsed.medicationDoses.map { it.provenance.externalId }.toSet())
        parsed.medicationDoses.forEach {
            val dose = assertIs<MedicinePreparation.ImportedInjection>(it.medicineIdentity!!.preparation)
            assertEquals(5.0, dose.administeredMg, 1e-9)
        }
    }

    @Test
    fun kiraOralTuKeepsCompoundMgAndUnsupportedRoutesAreSkipped() {
        val parsed = parser.parse(
            kiraJson(
                events = """{"id":"e","timeH":1,"route":"pellet","ester":"E2","doseMG":50}""",
                transmascEvents = """
                    {"id":"tu","timeH":1,"route":"oral","ester":"TU","doseMG":80},
                    {"id":"t","timeH":2,"route":"pellet","ester":"T","doseMG":450},
                    {"id":"nasal","timeH":3,"route":"nasal","ester":"T","doseMG":11}
                """,
            ),
        )
        assertEquals(MedicinePreparation.Capsule(80.0), parsed.medicationDoses.single().medicineIdentity!!.preparation)
        assertEquals(listOf("e", "t", "nasal"), parsed.warnings.map { it.externalId })
    }

    @Test
    fun noMtfInjectionComesBackAsTheTypedMgOfEster() {
        val result = parser.parse(
            """
            {
              "hrtRecorder": { "platform": "android-native" },
              "events": [
                { "id": "n-inj", "timeH": 1, "route": "injection", "compound": "EV", "doseMG": 3.820196353436185 }
              ]
            }
            """.trimIndent()
        )

        val dose = result.medicationDoses.single()
        val injection = assertIs<MedicinePreparation.ImportedInjection>(dose.medicineIdentity!!.preparation)
        // What it writes for "EV 5 mg": 5 × 272.38 / 356.50, by its own molar masses.
        assertEquals(5.0, injection.administeredMg, 1e-9)
        assertEquals(3.820196353436185, dose.equivalentE2Mg!!, 1e-9)
        assertTrue(dose.medicineIdentity!!.identityKey.endsWith("|mg:5"))
    }

    @Test
    fun subHourTimeHDuplicateExternalIdsAndMalformedRowsAreRowLevelWarnings() {
        val result = parser.parse(
            """
            {
              "gelProducts": [],
              "events": [
                { "id": "ok", "timeH": 1.25, "route": "oral", "ester": "E2", "doseMG": 2 },
                { "id": "ok", "timeH": 2, "route": "oral", "ester": "E2", "doseMG": 2 },
                { "id": "", "timeH": 3, "route": "oral", "ester": "E2", "doseMG": 2 },
                { "timeH": 4, "route": "oral", "ester": "E2", "doseMG": 2 },
                { "id": "bad-time", "timeH": "soon", "route": "oral", "ester": "E2", "doseMG": 2 },
                { "id": "bad-dose", "timeH": 5, "route": "oral", "ester": "E2", "doseMG": -1 }
              ],
              "labResults": [
                { "id": "lab-ok", "timeH": 2.5, "unit": "pg/ml", "value": 120 },
                { "id": "lab-bad", "timeH": 3, "unit": "pg/ml", "value": "high" }
              ]
            }
            """.trimIndent()
        )

        assertEquals(1, result.medicationDoses.size)
        assertEquals(round(1.25 * 3_600_000.0).toLong(), result.medicationDoses.single().appliedAtEpochMillis)
        assertNull(result.medicationDoses.single().appliedAtTimeZoneId)
        assertEquals(1, result.labResults.size)
        assertEquals(round(2.5 * 3_600_000.0).toLong(), result.labResults.single().collectedAtEpochMillis)
        assertEquals(
            listOf(
                ExternalImportWarningReason.DUPLICATE_EXTERNAL_ID,
                ExternalImportWarningReason.MISSING_EXTERNAL_ID,
                ExternalImportWarningReason.MISSING_EXTERNAL_ID,
                ExternalImportWarningReason.MALFORMED_ROW,
                ExternalImportWarningReason.MALFORMED_ROW,
                ExternalImportWarningReason.MALFORMED_ROW,
            ),
            result.warningReasons(),
        )
    }

    // A time in seconds or milliseconds read as hours, or one far before year 1 or after 9999:
    // skipped as an invalid time, so the app never stores a date it can't keep.
    @Test
    fun timeHOutsideYears1To9999IsSkippedAsAnInvalidTime() {
        val outOfRange = listOf("1.8e9", "1.8e12", "-2e7", "7.1e7")
        val events = outOfRange.mapIndexed { index, timeH ->
            """{ "id": "dose-$index", "timeH": $timeH, "route": "oral", "ester": "E2", "doseMG": 2 }"""
        }
        val labs = outOfRange.mapIndexed { index, timeH ->
            """{ "id": "lab-$index", "timeH": $timeH, "unit": "pg/ml", "value": 120 }"""
        }
        val result = parser.parse(
            """
            {
              "gelProducts": [],
              "events": [
                { "id": "ok", "timeH": 490000, "route": "oral", "ester": "E2", "doseMG": 2 },
                ${events.joinToString(",\n")}
              ],
              "labResults": [
                { "id": "lab-ok", "timeH": 490000, "unit": "pg/ml", "value": 120 },
                ${labs.joinToString(",\n")}
              ]
            }
            """.trimIndent()
        )

        assertEquals(listOf(round(490000 * 3_600_000.0).toLong()), result.medicationDoses.map { it.appliedAtEpochMillis })
        assertEquals(listOf(round(490000 * 3_600_000.0).toLong()), result.labResults.map { it.collectedAtEpochMillis })
        assertEquals(List(8) { ExternalImportWarningReason.MALFORMED_ROW }, result.warningReasons())
    }

    @Test
    fun skipsUnsupportedEstrogenCompoundsAndTestosteroneDoseRows() {
        val result = parser.parse(
            """
            {
              "gelProducts": [],
              "events": [
                { "id": "eu", "timeH": 1, "route": "oral", "ester": "EU", "doseMG": 2 },
                { "id": "epp", "timeH": 2, "route": "oral", "ester": "EPP", "doseMG": 2 },
                { "id": "t", "timeH": 3, "route": "oral", "ester": "T", "doseMG": 20 },
                { "id": "te", "timeH": 4, "route": "injection", "ester": "TE", "doseMG": 100 },
                { "id": "mpa", "timeH": 5, "route": "oral", "ester": "MPA", "doseMG": 5 }
              ]
            }
            """.trimIndent()
        )

        assertTrue(result.medicationDoses.isEmpty())
        assertEquals(
            listOf(
                ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
            ),
            result.warningReasons(),
        )
        assertEquals(
            listOf(
                ExternalImportWarningMessageKey.ESTROGEN_UNSUPPORTED_ROUTE_COMPOUND,
                ExternalImportWarningMessageKey.ESTROGEN_UNSUPPORTED_COMPOUND,
                ExternalImportWarningMessageKey.TESTOSTERONE_MEDICATION_ROW,
                ExternalImportWarningMessageKey.TESTOSTERONE_MEDICATION_ROW,
                ExternalImportWarningMessageKey.UNSUPPORTED_MEDICATION,
            ),
            result.warnings.map { warning -> warning.messageKey },
        )
    }

    @Test
    fun mapsLabUnitsAndSkipsAmbiguousNoMtfUnits() {
        val result = parser.parse(
            """
            {
              "hrtRecorder": { "platform": "android-native" },
              "labResults": [
                { "id": "e2-a", "timeH": 10, "unit": "pg/ml", "value": 125 },
                { "id": "e2-b", "timeH": 10, "unit": "pmol/l", "value": 450 },
                { "id": "ambiguous", "timeH": 11, "unit": "ng/dl", "value": 42 }
              ],
              "events": [
                { "id": "dose", "timeH": 1, "route": "oral", "compound": "E2", "doseMG": 2 }
              ]
            }
            """.trimIndent()
        )

        // Two estradiol results at one time are two records.
        assertEquals(
            listOf(
                Triple("e2-a", BloodAnalyteKey.E2, BloodUnitKey.PG_ML),
                Triple("e2-b", BloodAnalyteKey.E2, BloodUnitKey.PMOL_L),
            ),
            result.labResults.map { Triple(it.provenance.externalId, it.analyteKey, it.unitKey) },
        )
        assertEquals(listOf(ExternalImportWarningReason.AMBIGUOUS_LAB_UNIT), result.warningReasons())
    }

    @Test
    fun transmtfE2LabsSkipUnitsOutsideExternalImportMapping() {
        val result = parser.parse(
            """
            {
              "gelProducts": [],
              "events": [
                { "id": "dose", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
              ],
              "labResults": [
                { "id": "e2-good", "timeH": 2, "unit": "pg/ml", "value": 125 },
                { "id": "e2-bad-ngml", "timeH": 3, "unit": "ng/ml", "value": 0.12 },
                { "id": "e2-bad-miul", "timeH": 4, "unit": "miu/l", "value": 100 }
              ]
            }
            """.trimIndent()
        )

        assertEquals(listOf("dose"), result.medicationDoses.map { dose -> dose.provenance.externalId })
        assertEquals(listOf("e2-good"), result.labResults.map { lab -> lab.provenance.externalId })
        assertEquals(BloodAnalyteKey.E2, result.labResults.single().analyteKey)
        assertEquals(BloodUnitKey.PG_ML, result.labResults.single().unitKey)
        assertEquals(
            listOf(
                ExternalImportWarningReason.AMBIGUOUS_LAB_UNIT,
                ExternalImportWarningReason.AMBIGUOUS_LAB_UNIT,
            ),
            result.warningReasons(),
        )
    }

    @Test
    fun transmtfAndOyamaUseCompoundDoseButNoMtfUsesActiveEquivalentDose() {
        val transmtf = parser.parse(
            """
            {
              "gelProducts": [],
              "events": [
                { "id": "t-inj", "timeH": 1, "route": "injection", "ester": "EV", "doseMG": 5 }
              ]
            }
            """.trimIndent()
        ).medicationDoses.single()
        val oyama = parser.parse(
            """
            { "modes": { "transfem": {
              "events": [
                { "id": "o-inj", "timeH": 1, "route": "injection", "ester": "EV", "doseMG": 5 }
              ]
            } } }
            """.trimIndent()
        ).medicationDoses.single()
        val noMtf = parser.parse(
            """
            {
              "hrtRecorder": { "platform": "android-native" },
              "events": [
                { "id": "n-inj", "timeH": 1, "route": "injection", "compound": "EV", "doseMG": 5 }
              ]
            }
            """.trimIndent()
        ).medicationDoses.single()
        val ratio = requireNotNull(
            DoseInstructionCalculator.e2EquivalenceRatio(MedicationKey.ESTRADIOL_VALERATE)
        )

        assertEquals(5.0, assertIs<MedicinePreparation.ImportedInjection>(transmtf.medicineIdentity!!.preparation).administeredMg, 1e-9)
        assertEquals(5.0 * ratio, transmtf.equivalentE2Mg!!, 1e-9)
        assertEquals(5.0, assertIs<MedicinePreparation.ImportedInjection>(oyama.medicineIdentity!!.preparation).administeredMg, 1e-9)
        assertEquals(5.0 * ratio, oyama.equivalentE2Mg!!, 1e-9)
        assertEquals(5.0 * 356.50 / 272.38, assertIs<MedicinePreparation.ImportedInjection>(noMtf.medicineIdentity!!.preparation).administeredMg, 1e-9)
        assertEquals(5.0, noMtf.equivalentE2Mg!!, 1e-9)
    }

    @Test
    fun transmtfAndOyamaImportEstradiolUndecylateInjections() {
        val inputs = listOf(
            """
            {
              "gelProducts": [],
              "events": [
                { "id": "t-eu", "timeH": 1, "route": "injection", "ester": "EU", "doseMG": 100 }
              ]
            }
            """.trimIndent(),
            """
            { "modes": { "transfem": {
              "events": [
                { "id": "o-eu", "timeH": 1, "route": "injection", "ester": "EU", "doseMG": 100 }
              ]
            } } }
            """.trimIndent(),
        )
        val ratio = requireNotNull(
            DoseInstructionCalculator.e2EquivalenceRatio(MedicationKey.ESTRADIOL_UNDECYLATE)
        )

        inputs.forEach { input ->
            val dose = parser.parse(input).medicationDoses.single()
            val injection = assertIs<MedicinePreparation.ImportedInjection>(
                dose.medicineIdentity!!.preparation
            )
            assertEquals(MedicationKey.ESTRADIOL_UNDECYLATE, injection.ester)
            assertEquals(100.0, injection.administeredMg, 1e-9)
            assertEquals(100.0 * ratio, dose.equivalentE2Mg!!, 1e-9)
        }
    }

    @Test
    fun mapsInjectionAndGelToImportedPreparationsAndCanonicalizesNumericIdentity() {
        val result = parser.parse(
            """
            {
              "gelProducts": [{ "id": "gel" }],
              "events": [
                { "id": "inj-a", "timeH": 1, "route": "injection", "ester": "EV", "doseMG": 5 },
                { "id": "inj-b", "timeH": 2, "route": "injection", "ester": "EV", "doseMG": 5.0 },
                { "id": "inj-c", "timeH": 3, "route": "injection", "ester": "EV", "doseMG": 5.000 },
                { "id": "gel-a", "timeH": 4, "route": "gel", "ester": "E2", "doseMG": 0.75 }
              ]
            }
            """.trimIndent()
        )

        val injectionIdentities = result.medicationDoses.take(3).map { dose ->
            assertIs<MedicinePreparation.ImportedInjection>(dose.medicineIdentity!!.preparation)
            dose.medicineIdentity.identityKey
        }
        assertEquals(1, injectionIdentities.toSet().size)
        assertEquals("E|transmtf|INJECTION|ESTRADIOL_VALERATE|mg:5", injectionIdentities.first())
        assertIs<MedicinePreparation.ImportedGel>(result.medicationDoses.last().medicineIdentity!!.preparation)
    }

    @Test
    fun oyamaNestedModesImportsBothModesOnce() {
        val result = parser.parse(
            """
            {
              "mode": "transmasc",
              "modes": {
                "transfem": {
                  "events": [
                    { "id": "tf-e2", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 2 }
                  ]
                },
                "transmasc": {
                  "events": [
                    { "id": "tm-e2", "timeH": 2, "route": "oral", "ester": "E2", "doseMG": 3 }
                  ]
                }
              }
            }
            """.trimIndent()
        )

        assertEquals(ExternalTrackerSourceApp.OYAMA, result.sourceApp)
        assertEquals(listOf("tf-e2", "tm-e2"), result.medicationDoses.map { dose -> dose.provenance.externalId })
        assertEquals(emptyList<ExternalImportWarningReason>(), result.warningReasons())
    }

    @Test
    fun oyamaNestedLabsUseTheHormoneUnits() {
        val result = parser.parse(
            """
            {
              "modes": {
                "transfem": {
                  "labResults": [
                    { "id": "tf-e2", "timeH": 1, "unit": "pg/ml", "value": 120 }
                  ]
                },
                "transmasc": {
                  "labResults": [
                    { "id": "tm-t", "timeH": 2, "unit": "ng/dl", "value": 450 }
                  ]
                }
              }
            }
            """.trimIndent()
        )

        assertEquals(
            listOf("tf-e2", "tm-t"),
            result.labResults.map { lab -> lab.provenance.externalId },
        )
        assertEquals(listOf(BloodAnalyteKey.E2, BloodAnalyteKey.T), result.labResults.map { lab -> lab.analyteKey })
        assertEquals(emptyList<ExternalImportWarningReason>(), result.warningReasons())
    }

    @Test
    fun noMtfRecordOnlyDrugsImport() {
        val result = parser.parse(
            """
            {
              "hrtRecorder": { "platform": "android-native" },
              "events": [
                { "id": "spiro", "timeH": 1, "route": "oral", "recordOnlyMedication": "spironolactone", "doseMG": 100 },
                { "id": "bica", "timeH": 2, "route": "oral", "recordOnlyMedication": "bicalutamide", "doseMG": 50 },
                { "id": "cpa", "timeH": 3, "route": "oral", "recordOnlyMedication": "cpa", "doseMG": 12.5 },
                { "id": "fin", "timeH": 4, "route": "oral", "recordOnlyMedication": "finasteride", "doseMG": 1 },
                { "id": "dut", "timeH": 5, "route": "oral", "recordOnlyMedication": "dutasteride", "doseMG": 0.5 }
              ]
            }
            """.trimIndent()
        )

        assertEquals(
            listOf("spiro", "bica", "cpa", "fin", "dut"),
            result.medicationDoses.map { dose -> dose.provenance.externalId },
        )
        assertEquals(
            listOf(
                MedicineSelection.Catalog(MedicationKey.SPIRONOLACTONE),
                MedicineSelection.Catalog(MedicationKey.BICALUTAMIDE),
                MedicineSelection.Catalog(MedicationKey.CYPROTERONE_ACETATE),
                MedicineSelection.Catalog(MedicationKey.FINASTERIDE),
                MedicineSelection.Catalog(MedicationKey.DUTASTERIDE),
            ),
            result.medicationDoses.map { dose -> dose.medicineIdentity!!.selection },
        )
        // As the same drugs from Oyama come in.
        assertEquals(
            listOf(MedicinePreparation.Pill(1.0), MedicinePreparation.Capsule(0.5)),
            result.medicationDoses.takeLast(2).map { dose -> dose.medicineIdentity!!.preparation },
        )
        assertEquals(emptyList<ExternalImportWarningReason>(), result.warningReasons())
    }

    @Test
    fun unsupportedNoMtfAntiandrogenCompoundsSkip() {
        val result = parser.parse(
            """
            {
              "hrtRecorder": { "platform": "android-native" },
              "events": [
                {
                  "id": "unknown-aa",
                  "timeH": 1,
                  "route": "oral",
                  "category": "antiAndrogen",
                  "compound": "mystery blocker",
                  "doseMG": 10
                }
              ]
            }
            """.trimIndent()
        )

        assertEquals(emptyList<ExternalImportCandidate.MedicationDose>(), result.medicationDoses)
        assertEquals(listOf(ExternalImportWarningReason.UNSUPPORTED_COMPOUND), result.warningReasons())
    }

    @Test
    fun labRowsCanUseConcValue() {
        val result = parser.parse(
            """
            {
              "gelProducts": [],
              "labResults": [
                { "id": "conc-lab", "timeH": 1, "unit": "pg/ml", "concValue": 123.4 }
              ]
            }
            """.trimIndent()
        )

        assertEquals(1, result.labResults.size)
        assertEquals("conc-lab", result.labResults.single().provenance.externalId)
        assertEquals(123.4, result.labResults.single().value, 1e-9)
        assertEquals(emptyList<ExternalImportWarningReason>(), result.warningReasons())
    }

    @Test
    fun exportMetadataCanComeFromMetaObject() {
        val rootMetaResult = parser.parse(
            """
            {
              "meta": {
                "version": 2,
                "exportedAt": "2026-06-10T00:00:00Z"
              },
              "gelProducts": [],
              "events": [
                { "id": "dose", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 1 }
              ]
            }
            """.trimIndent()
        )
        assertEquals("2", rootMetaResult.exportVersion)
        assertEquals("2026-06-10T00:00:00Z", rootMetaResult.exportedAt)
    }

    @Test
    fun nonObjectMedicationAndLabRowsAddMalformedWarnings() {
        val result = parser.parse(
            """
            {
              "gelProducts": [],
              "events": [
                "not a dose row",
                { "id": "dose", "timeH": 1, "route": "oral", "ester": "E2", "doseMG": 1 }
              ],
              "labResults": [
                42,
                { "id": "lab", "timeH": 2, "unit": "pg/ml", "value": 100 }
              ]
            }
            """.trimIndent()
        )

        assertEquals(listOf("dose"), result.medicationDoses.map { dose -> dose.provenance.externalId })
        assertEquals(listOf("lab"), result.labResults.map { lab -> lab.provenance.externalId })
        assertEquals(
            listOf(
                ExternalImportWarningReason.MALFORMED_ROW,
                ExternalImportWarningReason.MALFORMED_ROW,
            ),
            result.warningReasons(),
        )
        assertEquals(listOf(0, 0), result.warnings.map { warning -> warning.rowIndex })
    }

    @Test
    fun noMtfTestosteroneAndUnknownCategoriesSkipBeforeCompoundMapping() {
        val testosterone = parser.parse(
            """
            {
              "hrtRecorder": { "platform": "android-native" },
              "events": [
                {
                  "id": "t-row",
                  "timeH": 1,
                  "route": "oral",
                  "category": "testosterone",
                  "compound": "E2",
                  "doseMG": 2
                }
              ]
            }
            """.trimIndent()
        )
        val unknown = parser.parse(
            """
            {
              "hrtRecorder": { "platform": "android-native" },
              "events": [
                {
                  "id": "unknown-category",
                  "timeH": 1,
                  "route": "oral",
                  "category": "vitamins",
                  "compound": "E2",
                  "doseMG": 2
                }
              ]
            }
            """.trimIndent()
        )

        assertEquals(emptyList<ExternalImportCandidate.MedicationDose>(), testosterone.medicationDoses)
        assertEquals(listOf(ExternalImportWarningReason.UNSUPPORTED_CATEGORY), testosterone.warningReasons())
        assertEquals(emptyList<ExternalImportCandidate.MedicationDose>(), unknown.medicationDoses)
        assertEquals(listOf(ExternalImportWarningReason.UNSUPPORTED_CATEGORY), unknown.warningReasons())
    }

    @Test
    fun transmtfAndOyamaSupportedAntiandrogensImportAndUnsupportedSkip() {
        val transmtf = parser.parse(
            """
            {
              "gelProducts": [],
              "events": [
                { "id": "cpa", "timeH": 1, "route": "oral", "ester": "CPA", "doseMG": 12.5 },
                { "id": "bica", "timeH": 2, "route": "oral", "ester": "bicalutamide", "doseMG": 50 },
                { "id": "fin", "timeH": 3, "route": "oral", "ester": "finasteride", "doseMG": 1 }
              ]
            }
            """.trimIndent()
        )
        val oyama = parser.parse(
            """
            { "modes": { "transfem": {
              "events": [
                { "id": "oyama-cpa", "timeH": 1, "route": "oral", "ester": "CPA", "doseMG": 10 },
                { "id": "oyama-bica", "timeH": 2, "route": "oral", "ester": "BICA", "doseMG": 50 },
                { "id": "oyama-spiro", "timeH": 3, "route": "oral", "ester": "SPIRO", "doseMG": 100 }
              ]
            } } }
            """.trimIndent()
        )

        assertEquals(listOf("cpa", "bica"), transmtf.medicationDoses.map { dose -> dose.provenance.externalId })
        assertEquals(
            listOf(
                MedicineSelection.Catalog(MedicationKey.CYPROTERONE_ACETATE),
                MedicineSelection.Catalog(MedicationKey.BICALUTAMIDE),
            ),
            transmtf.medicationDoses.map { dose -> dose.medicineIdentity!!.selection },
        )
        assertTrue(transmtf.medicationDoses.all { dose -> dose.category == MedicationCategory.ANTIANDROGEN })
        assertEquals(listOf(ExternalImportWarningReason.UNSUPPORTED_COMPOUND), transmtf.warningReasons())

        assertEquals(
            listOf("oyama-cpa", "oyama-bica", "oyama-spiro"),
            oyama.medicationDoses.map { dose -> dose.provenance.externalId },
        )
        assertEquals(
            listOf(
                MedicineSelection.Catalog(MedicationKey.CYPROTERONE_ACETATE),
                MedicineSelection.Catalog(MedicationKey.BICALUTAMIDE),
                MedicineSelection.Catalog(MedicationKey.SPIRONOLACTONE),
            ),
            oyama.medicationDoses.map { dose -> dose.medicineIdentity!!.selection },
        )
        assertTrue(oyama.medicationDoses.all { dose -> dose.category == MedicationCategory.ANTIANDROGEN })
        assertEquals(emptyList<ExternalImportWarning>(), oyama.warnings)
    }

    @Test
    fun estrogenRouteCompoundCompatibilityIsEnforced() {
        val result = parser.parse(
            """
            {
              "gelProducts": [],
              "events": [
                { "id": "oral-ec", "timeH": 1, "route": "oral", "ester": "EC", "doseMG": 2 },
                { "id": "oral-en", "timeH": 2, "route": "sublingual", "ester": "EN", "doseMG": 2 },
                { "id": "inj-ec", "timeH": 3, "route": "injection", "ester": "EC", "doseMG": 5 },
                { "id": "gel-ev", "timeH": 4, "route": "gel", "ester": "EV", "doseMG": 1 },
                {
                  "id": "patch-ev",
                  "timeH": 5,
                  "route": "patchApply",
                  "ester": "EV",
                  "doseMG": 0,
                  "extras": { "releaseRateUGPerDay": 100 }
                }
              ]
            }
            """.trimIndent()
        )

        assertEquals(listOf("inj-ec"), result.medicationDoses.map { dose -> dose.provenance.externalId })
        assertEquals(MedicationApplicationType.INJECTION, result.medicationDoses.single().applicationType)
        assertEquals(
            MedicineSelection.Custom("External tracker"),
            result.medicationDoses.single().medicineIdentity!!.selection,
        )
        assertEquals(
            listOf(
                ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
                ExternalImportWarningReason.UNSUPPORTED_COMPOUND,
            ),
            result.warningReasons(),
        )
        assertEquals(
            listOf(
                ExternalImportWarningMessageKey.ESTROGEN_UNSUPPORTED_ROUTE_COMPOUND,
                ExternalImportWarningMessageKey.ESTROGEN_UNSUPPORTED_ROUTE_COMPOUND,
                ExternalImportWarningMessageKey.ESTROGEN_UNSUPPORTED_ROUTE_COMPOUND,
                ExternalImportWarningMessageKey.ESTROGEN_UNSUPPORTED_ROUTE_COMPOUND,
            ),
            result.warnings.map(ExternalImportWarning::messageKey),
        )
    }

    @Test
    fun oyamaTransmascTestosteroneLabSupportsNgMl() {
        val result = parser.parse(
            """
            {
              "modes": {
                "transmasc": {
                  "labResults": [
                    { "id": "t-ng-ml", "timeH": 1, "unit": "ng/ml", "value": 5.2 }
                  ]
                }
              }
            }
            """.trimIndent()
        )

        assertEquals(1, result.labResults.size)
        assertEquals("t-ng-ml", result.labResults.single().provenance.externalId)
        assertEquals(BloodAnalyteKey.T, result.labResults.single().analyteKey)
        assertEquals(BloodUnitKey.NG_ML, result.labResults.single().unitKey)
        assertEquals(emptyList<ExternalImportWarningReason>(), result.warningReasons())
    }

    @Test
    fun rejectsBrokenSectionsAndUnsupportedVersionsBeforeReadingAnyRows() {
        for (json in listOf(
            """{"gelProducts":[],"events":{},"labResults":[]}""",
            """{"gelProducts":[],"meta":{"version":1},"events":[]}""",
            """{"hrtRecorder":true,"events":[]}""",
            """{"hrtRecorder":{"platform":"android-native"},"meta":{"version":1},"events":[]}""",
            """{"modes":null,"events":[]}""",
            """{"modes":{"maintenance":{"events":[]}}}""",
            """{"modes":{"transfem":{"events":[]},"transmasc":{"labResults":false}},"events":[]}""",
            """{"mode":"transmasc","modes":{"transfem":{"events":[]}}}""",
            """{"format":"kira-hrt","version":"1","events":[]}""",
            """{"format":"kira-hrt","meta":{"version":2},"modes":{"transfem":{"events":[]}}}""",
            """{"format":"kira-hrt","meta":{"version":3},"modes":[],"events":[]}""",
        )) {
            assertThrows(json, ExternalImportFatalException::class.java) { parser.parse(json) }
        }
    }

    private fun ExternalImportParseResult.warningReasons(): List<ExternalImportWarningReason> {
        return warnings.map { warning -> warning.reason }
    }

    private fun assertFatal(json: String, messagePart: String) {
        val error = assertThrows(ExternalImportFatalException::class.java) {
            parser.parse(json)
        }
        assertNotNull(error.message)
        assertTrue(error.message!!.contains(messagePart, ignoreCase = true))
    }

    private inline fun <reified T> assertIs(value: Any?): T {
        assertTrue("Expected ${T::class.java.name}, got ${value?.javaClass?.name}", value is T)
        return value as T
    }

    @Test
    fun oyamaCompleteBundleCarriesPatchWearTime() {
        val result = parser.parse(
            """
            {
              "format": "oyama-hrt-complete-backup",
              "formatVersion": 1,
              "createdAt": "2026-12-07T10:00:00.000Z",
              "mode": "transfem",
              "modes": {
                "transfem": {
                  "events": [
                    {"id": "on", "route": "patchApply", "timeH": 490000, "doseMG": 0, "ester": "E2",
                     "extras": {"releaseRateUGPerDay": 100, "patchWearH": 84}},
                    {"id": "bad", "route": "patchApply", "timeH": 490100, "doseMG": 0, "ester": "E2",
                     "extras": {"releaseRateUGPerDay": 100, "patchWearH": -3}},
                    {"id": "endless", "route": "patchApply", "timeH": 490200, "doseMG": 0, "ester": "E2",
                     "extras": {"releaseRateUGPerDay": 100, "patchWearH": 1e300}},
                    {"id": "off", "route": "patchRemove", "timeH": 490084, "doseMG": 0, "ester": "E2", "extras": {}}
                  ],
                  "labResults": []
                },
                "transmasc": {"events": [], "labResults": []}
              }
            }
            """.trimIndent(),
        )

        assertEquals(ExternalTrackerSourceApp.OYAMA, result.sourceApp)
        assertEquals("1", result.exportVersion)
        assertEquals("2026-12-07T10:00:00.000Z", result.exportedAt)
        val wearById = result.medicationDoses.associate { it.provenance.externalId to it.patchWearHours }
        assertEquals(mapOf("on" to 84.0, "bad" to null, "endless" to null), wearById)
        assertEquals(490084 * HOUR_MS, result.medicationDoses.first().patchRemovedAtEpochMillis)
    }

    @Test
    fun oyamaCompleteBundleOfAnotherFormatVersionIsRefused() {
        assertFatal(
            """{"format": "oyama-hrt-complete-backup", "formatVersion": 2, "mode": "transfem", "modes": {}}""",
            "formatVersion",
        )
    }

    @Test
    fun oyamaRemovalsBecomeTheRemovalTimesOfThePatchesTheSitePairsThemWith() {
        fun patchOn(id: String, timeH: Int) =
            """{"id": "$id", "route": "patchApply", "timeH": $timeH, "doseMG": 0, "ester": "E2",
               "extras": {"releaseRateUGPerDay": 100, "patchWearH": 84}}"""
        fun patchOff(id: String, timeH: Int) =
            """{"id": "$id", "route": "patchRemove", "timeH": $timeH, "doseMG": 0, "ester": "E2", "extras": {}}"""
        val events = listOf(
            // Taken off 6 h late, inside the 24 h grace.
            patchOn("grace", 1_000), patchOff("grace-off", 1_090),
            // Taken off 116 h late, the newest patch.
            patchOn("overwear", 2_000), patchOff("overwear-off", 2_200),
            // 316 h late, past the 240 h limit: the removal ends nothing, the wear time ends it.
            patchOn("too-late", 3_000), patchOff("too-late-off", 3_400),
            // Taken off early.
            patchOn("early", 4_000), patchOff("early-off", 4_050),
            // A new patch on before the old one comes off: the removal goes to the old one only.
            patchOn("old", 5_000), patchOn("new", 5_084), patchOff("old-off", 5_090),
        ).joinToString(",\n")
        val result = parser.parse(
            """{"mode": "transfem", "modes": {"transfem": {"events": [$events], "labResults": []}}}""",
        )

        assertEquals(
            listOf(MedicationApplicationType.PATCH_ON),
            result.medicationDoses.map { it.applicationType }.distinct(),
        )
        assertEquals(
            mapOf(
                "grace" to 1_090 * HOUR_MS,
                "overwear" to 2_200 * HOUR_MS,
                "too-late" to null,
                "early" to 4_050 * HOUR_MS,
                "old" to 5_090 * HOUR_MS,
                "new" to null,
            ),
            result.medicationDoses.associate { it.provenance.externalId to it.patchRemovedAtEpochMillis },
        )
        // The wear time stays the site's plan: the removal time ends the patch.
        assertEquals(setOf(84.0), result.medicationDoses.map { it.patchWearHours }.toSet())
        assertEquals(
            setOf("grace-off", "overwear-off", "early-off", "old-off"),
            result.pairedPatchRemovalExternalIds,
        )
        val skipped = result.warnings.single()
        assertEquals(ExternalImportWarningReason.MALFORMED_ROW, skipped.reason)
        assertEquals(ExternalImportWarningMessageKey.PATCH_REMOVAL_UNPAIRED, skipped.messageKey)
        assertEquals("too-late-off", skipped.externalId)
        assertEquals(5, skipped.rowIndex)
    }

    @Test
    fun oyamaPatchBoundariesMatchTheOneHourMinimumAndGraceAndOverwearLimits() {
        fun paired(at: Double, newer: Boolean = false): String? {
            val second = if (newer) """,{"id":"b","route":"patchApply","timeH":80,"ester":"E2","doseMG":1}""" else ""
            val file = """
                {"meta":{"version":2},"modes":{"transfem":{"events":[
                  {"id":"off","route":"patchRemove","timeH":$at,"ester":"E2","doseMG":0},
                  {"id":"a","route":"patchApply","timeH":0,"ester":"E2","doseMG":1,"extras":{"patchWearH":84}}
                  $second
                ]},"transmasc":{"events":[]}}}
            """.trimIndent()
            return parser.parse(file, ImportSource.OYAMA).medicationDoses
                .singleOrNull { it.patchRemovedAtEpochMillis != null }?.provenance?.externalId
        }
        assertNull(paired(0.99))
        assertEquals("a", paired(1.0))
        assertEquals("a", paired(108.0, newer = true))
        assertEquals("b", paired(108.01, newer = true))
        assertEquals("a", paired(324.0))
        assertNull(paired(324.01))
    }

    @Test
    fun oyamaTestosteronePatchPairsWithItsRemoval() {
        val result = parser.parse(
            """
            {"mode": "transfem", "modes": {"transfem": {"events": [
              {"id": "t-on", "route": "patchApply", "timeH": 100, "doseMG": 0, "ester": "T",
               "extras": {"releaseRateUGPerDay": 4000, "patchWearH": 24}},
              {"id": "t-off", "route": "patchRemove", "timeH": 124, "doseMG": 0, "ester": "T", "extras": {}}
            ], "labResults": []}}}
            """.trimIndent(),
        )

        val dose = result.medicationDoses.single()
        assertEquals(MedicationCategory.TESTOSTERONE, dose.category)
        assertEquals(124 * HOUR_MS, dose.patchRemovedAtEpochMillis)
        assertEquals(setOf("t-off"), result.pairedPatchRemovalExternalIds)
        assertEquals(emptyList<ExternalImportWarning>(), result.warnings)
    }

    @Test
    fun oyamaImportsTestosteroneInjectionsGelAndPlanPatchesOnly() {
        val result = parser.parse(
            """
            {
              "mode": "transmasc",
              "modes": {
                "transmasc": {
                  "events": [
                    {"id": "tc-im", "route": "injection", "timeH": 10, "ester": "TC", "doseMG": 100, "extras": {}},
                    {"id": "tc-sc", "route": "sc", "timeH": 20, "ester": "TC", "doseMG": 50, "extras": {}},
                    {"id": "t-sc", "route": "sc", "timeH": 30, "ester": "T", "doseMG": 50, "extras": {}},
                    {"id": "tu-im", "route": "injection", "timeH": 40, "ester": "TU", "doseMG": 1000, "extras": {}},
                    {"id": "t-gel", "route": "gel", "timeH": 50, "ester": "T", "doseMG": 40.5, "extras": {}},
                    {"id": "t-on", "route": "patchApply", "timeH": 60, "ester": "T", "doseMG": 0, "extras": {"releaseRateUGPerDay": 4000, "patchWearH": 24}},
                    {"id": "t-off", "route": "patchRemove", "timeH": 84, "ester": "T", "doseMG": 0, "extras": {}},
                    {"id": "tu-oral", "route": "oral", "timeH": 90, "ester": "TU", "doseMG": 225, "extras": {}},
                    {"id": "t-nasal", "route": "nasal", "timeH": 110, "ester": "T", "doseMG": 11, "extras": {}},
                    {"id": "t-pellet", "route": "pellet", "timeH": 120, "ester": "T", "doseMG": 75, "extras": {}}
                  ],
                  "labResults": []
                }
              }
            }
            """.trimIndent(),
        )

        val byId = result.medicationDoses.associateBy { it.provenance.externalId }
        assertEquals(setOf("tc-im", "tu-im", "t-gel", "t-on"), byId.keys)
        assertEquals(false, byId.getValue("tc-im").isSubcutaneous)
        assertEquals(MedicationCategory.TESTOSTERONE, byId.getValue("t-gel").category)
        assertEquals(84 * HOUR_MS, byId.getValue("t-on").patchRemovedAtEpochMillis)
        assertEquals(setOf("t-off"), result.pairedPatchRemovalExternalIds)
        assertEquals(
            listOf("tc-sc", "t-sc", "tu-oral", "t-nasal", "t-pellet"),
            result.warnings.map { it.externalId },
        )
    }

    @Test
    fun oyamaOtherDrugsImportAsCatalogOrCustomMedications() {
        fun row(id: String, route: String, ester: String, dose: Double, more: String = "") =
            """{ "id": "$id", "route": "$route", "timeH": 491000, "doseMG": $dose, "ester": "$ester", "extras": {}$more }"""
        val transfem = listOf(
            row("rlx", "oral", "RLX", 60.0), row("leup", "injection", "LEUP", 3.75),
            row("trip", "injection", "TRIP", 11.25), row("mpa", "oral", "MPA", 5.0), row("p4", "oral", "P4", 100.0),
            // "e" and a combining acute, stored as one character.
            row("custom", "oral", "CUSTOM", 2.0, """, "customName": " Die\u0301no\ngest " """),
            row("custom-inj", "injection", "CUSTOM", 2.0, """, "customName": "Dienogest" """),
            row("custom-unnamed", "oral", "CUSTOM", 2.0),
            row("mpa-zero", "oral", "MPA", 0.0),
        )
        val transmasc = listOf(row("ana", "oral", "ANA", 1.0), row("let", "oral", "LET", 2.5), row("exe", "oral", "EXE", 25.0))
        val result = parser.parse(
            """
            {
              "format": "oyama-hrt-complete-backup", "formatVersion": 1, "mode": "transfem",
              "modes": {
                "transfem": { "events": [${transfem.joinToString()}], "labResults": [] },
                "transmasc": { "events": [${transmasc.joinToString()}], "labResults": [] }
              }
            }
            """.trimIndent(),
            ImportSource.OYAMA,
        )

        val byId = result.medicationDoses.associate { it.provenance.externalId to it.medicineIdentity!! }
        fun custom(name: String, mg: Double) = MedicineSelection.Custom(name) to MedicinePreparation.Pill(mg)
        assertEquals(
            mapOf(
                "rlx" to (MedicineSelection.Catalog(MedicationKey.RALOXIFENE) to MedicinePreparation.Pill(60.0)),
                "leup" to (MedicineSelection.Catalog(MedicationKey.LEUPRORELIN) to MedicinePreparation.InjectionSingleUseVial(3.75)),
                "trip" to (MedicineSelection.Catalog(MedicationKey.TRIPTORELIN) to MedicinePreparation.InjectionSingleUseVial(11.25)),
                "mpa" to custom("Medroxyprogesterone acetate", 5.0),
                "p4" to custom("Progesterone", 100.0),
                "custom" to custom("Di\u00e9no gest", 2.0),
                "ana" to custom("Anastrozole", 1.0),
                "let" to custom("Letrozole", 2.5),
                "exe" to custom("Exemestane", 25.0),
            ),
            byId.mapValues { (_, identity) -> identity.selection to identity.preparation },
        )
        assertEquals("E|oyama|INJECTION|LEUPRORELIN|vial:3.75", byId.getValue("leup").identityKey)
        assertEquals("E|oyama|ORAL|CUSTOM:di\u00e9no gest|mg:2", byId.getValue("custom").identityKey)
        assertTrue(result.medicationDoses.all { it.equivalentE2Mg == null })
        assertEquals(
            listOf(
                "custom-inj" to ExternalImportWarningMessageKey.MEDICATION_UNSUPPORTED_ROUTE,
                "custom-unnamed" to ExternalImportWarningMessageKey.UNSUPPORTED_MEDICATION,
                "mpa-zero" to ExternalImportWarningMessageKey.MEDICATION_INVALID_DOSE,
            ),
            result.warnings.map { it.externalId to it.messageKey },
        )
    }

    @Test
    fun kiraDrugsAndGelSites() {
        fun row(id: String, route: String, ester: String, dose: Double, extras: String = "{}") =
            """{ "id": "$id", "route": "$route", "timeH": 491000, "doseMG": $dose, "ester": "$ester", "extras": $extras }"""
        val result = parser.parse(
            kiraJson(
                listOf(
                    row("bical", "oral", "BICAL", 25.0), row("fin", "oral", "FIN", 1.0), row("dut", "oral", "DUT", 0.5),
                    row("ralox", "oral", "RALOX", 60.0), row("net", "oral", "NET", 5.0),
                    row("abdomen", "gel", "E2", 1.5, """{ "gelSite": 3 }"""),
                    row("scrotal", "gel", "E2", 1.5, """{ "gelSite": 2 }"""),
                    // Kira's GnRH record names neither the drug nor a dose.
                    row("gnrh", "injection", "GNRH", 0.0),
                ).joinToString(),
            ),
            ImportSource.KIRA,
        )

        val byId = result.medicationDoses.associate { it.provenance.externalId to it.medicineIdentity!! }
        assertEquals(setOf("bical", "fin", "dut", "ralox", "net", "abdomen", "scrotal"), byId.keys)
        assertEquals(MedicineSelection.Catalog(MedicationKey.BICALUTAMIDE), byId.getValue("bical").selection)
        assertEquals(MedicineSelection.Catalog(MedicationKey.FINASTERIDE), byId.getValue("fin").selection)
        assertEquals(MedicineSelection.Catalog(MedicationKey.DUTASTERIDE), byId.getValue("dut").selection)
        assertEquals(MedicinePreparation.Capsule(0.5), byId.getValue("dut").preparation)
        assertEquals(MedicineSelection.Custom("Norethisterone"), byId.getValue("net").selection)
        assertEquals(
            listOf(
                "scrotal" to ExternalImportWarningMessageKey.GEL_APPLICATION_SITE_IGNORED,
                "gnrh" to ExternalImportWarningMessageKey.UNSUPPORTED_MEDICATION,
            ),
            result.warnings.map { it.externalId to it.messageKey },
        )
    }

    @Test
    fun kiraLabsGoByTheNamedHormoneAndBringTheOtherTests() {
        val labs = """
            { "id": "t", "timeH": 1, "concValue": 500, "unit": "ng/dl", "analyte": "T" },
            { "id": "t-as-e2-unit", "timeH": 2, "concValue": 300, "unit": "pg/ml", "analyte": "T" },
            { "id": "unknown", "timeH": 3, "concValue": 90, "unit": "pg/ml", "analyte": "unknown" },
            { "id": "legacy", "timeH": 4, "concValue": 400, "unit": "pmol/l" },
            { "id": "mon", "timeH": 5, "concValue": 0, "unit": "pg/ml", "monitoringOnly": true, "prolactin": 14, "lh": 0.3, "fsh": 0.5 },
            { "id": "both", "timeH": 6, "concValue": 120, "unit": "pg/ml", "analyte": "E2", "prolactin": 9, "alt": 20 }
        """.trimIndent()
        val result = parser.parse(kiraJson(events = "", labs = labs), ImportSource.KIRA)

        assertEquals(
            listOf(
                Triple("t", BloodAnalyteKey.T, 500.0),
                Triple("legacy", BloodAnalyteKey.E2, 400.0),
                Triple("mon#prolactin", BloodAnalyteKey.PRL, 14.0),
                Triple("mon#lh", BloodAnalyteKey.LH, 0.3),
                Triple("mon#fsh", BloodAnalyteKey.FSH, 0.5),
                Triple("both", BloodAnalyteKey.E2, 120.0),
                Triple("both#prolactin", BloodAnalyteKey.PRL, 9.0),
            ),
            result.labResults.map { Triple(it.provenance.externalId, it.analyteKey, it.value) },
        )
        assertEquals(
            listOf(
                "both" to ExternalImportWarningMessageKey.LAB_UNSUPPORTED_TEST,
                "t-as-e2-unit" to ExternalImportWarningMessageKey.LAB_AMBIGUOUS_ANALYTE_UNIT,
                "unknown" to ExternalImportWarningMessageKey.LAB_AMBIGUOUS_ANALYTE_UNIT,
            ),
            result.warnings.map { it.externalId to it.messageKey },
        )
    }

    @Test
    fun kiraLabNamingATestInAnotherTestsUnitIsSkipped() {
        val labs = listOf("E2", "lh", "fsh", "prolactin").mapIndexed { i, name ->
            """{ "id": "$name", "timeH": $i, "concValue": 5, "unit": "pg/ml", "analyte": "$name" }"""
        }.joinToString()
        val result = parser.parse(kiraJson(events = "", labs = labs), ImportSource.KIRA)

        assertEquals(listOf("E2"), result.labResults.map { it.provenance.externalId })
        assertEquals(
            listOf("lh", "fsh", "prolactin").map { it to ExternalImportWarningReason.AMBIGUOUS_LAB_UNIT },
            result.warnings.map { it.externalId to it.reason },
        )
    }

    @Test
    fun kiraLabRowsNameTheTestsTheyNoLongerHold() {
        fun mon(id: String, timeH: String, test: String) =
            """{ "id": "$id", "timeH": $timeH, "concValue": 0, "unit": "pg/ml", "monitoringOnly": true, $test }"""
        val labs = listOf(
            """{ "id": "e2", "timeH": 1, "concValue": 100, "unit": "pg/ml", "analyte": "E2", "lh": 1, "fsh": 1 }""",
            mon("mon", "2", """"alt": 20, "lh": "unreadable" """),
            // One id twice, a test each.
            mon("twice", "3", """"lh": 1 """),
            mon("twice", "3", """"fsh": 1 """),
            mon("no-time", "null", """"lh": 1 """),
        ).joinToString()
        val result = parser.parse(kiraJson(events = "", labs = labs), ImportSource.KIRA)

        assertEquals(
            setOf("e2#prolactin", "mon", "mon#prolactin", "mon#fsh", "twice", "twice#prolactin"),
            result.droppedLabExternalIds,
        )
    }

    @Test
    fun kiraRecordsKeepTheTimeZoneTheyWereMadeIn() {
        // A zone neither test host is in, so the device's cannot pass for it.
        val zone = "Pacific/Chatham"
        fun dose(id: String, more: String) =
            """{ "id": "$id", "route": "oral", "timeH": 1, "doseMG": 2, "ester": "E2", "extras": {}$more }"""
        val events = listOf(
            dose("zoned", """, "recorded_tz": "$zone" """), dose("bad", """, "recorded_tz": "Not/AZone" """), dose("none", ""),
        ).joinToString()
        val labs = """{ "id": "draw", "timeH": 2, "concValue": 100, "unit": "pg/ml", "analyte": "E2", "lh": 1, "recorded_tz": "$zone" }"""
        val result = parser.parse(kiraJson(events, labs), ImportSource.KIRA)

        assertEquals(listOf(zone, null, null), result.medicationDoses.map { it.appliedAtTimeZoneId })
        assertEquals(listOf(zone, zone), result.labResults.map { it.collectedAtTimeZoneId })
    }

    @Test
    fun kiraTestIdsNeverEqualAnIdOfTheFile() {
        val labs = """
            { "id": "draw", "timeH": 1, "concValue": 100, "unit": "pg/ml", "analyte": "E2", "lh": 1 },
            { "id": "draw#lh", "timeH": 2, "concValue": 200, "unit": "pg/ml", "analyte": "E2", "lh": 2 },
            { "id": "draw##lh", "timeH": 3, "concValue": 300, "unit": "pg/ml", "analyte": "E2" }
        """.trimIndent()
        val result = parser.parse(kiraJson(events = "", labs = labs), ImportSource.KIRA)

        assertTrue(result.warnings.isEmpty())
        assertEquals(listOf(100.0, 1.0, 200.0, 2.0, 300.0), result.labResults.map { it.value })
        assertEquals(5, result.labResults.map { it.provenance.externalId }.toSet().size)
    }

    @Test
    fun kiraRemovalEndsThePatchItNames_elseTheOldestStillWithinItsWearTime() {
        fun on(id: String, timeH: Int, extras: String = """"releaseRateUGPerDay": 100, "patchWearH": 84""") =
            """{ "id": "$id", "route": "patchApply", "timeH": $timeH, "doseMG": 0, "ester": "E2", "extras": { $extras } }"""
        fun off(id: String, timeH: Int, extras: String = "") =
            """{ "id": "$id", "route": "patchRemove", "timeH": $timeH, "doseMG": 0, "ester": "E2", "extras": { $extras } }"""
        val rows = listOf(
            on("a", 100), on("b", 110), on("c", 120), on("d", 130),
            off("off-b", 150, """"patchRemovalFor": "b""""),
            // One naming none ends the oldest still on: a, then c. An empty name is none.
            off("off-1", 160), off("off-2", 170, """"patchRemovalFor": """""),
            off("off-gone", 180, """"patchRemovalFor": "deleted""""),
        )
        // The other mode's removal must not end a patch here.
        val result = parser.parse(kiraJson(rows.joinToString(), transmascEvents = off("off-t", 140)), ImportSource.KIRA)

        assertEquals(
            mapOf("a" to 160 * HOUR_MS, "b" to 150 * HOUR_MS, "c" to 170 * HOUR_MS, "d" to null),
            result.medicationDoses.associate { it.provenance.externalId to it.patchRemovedAtEpochMillis },
        )
        assertTrue(result.medicationDoses.all { it.patchWearHours == 84.0 })
        assertEquals(setOf("off-gone", "off-t"), result.warnings.map { it.externalId }.toSet())
    }

    // hrt.mahiro.uk simulates each mode on its own.
    @Test
    fun oyamaRemovalInOneModeDoesNotEndAPatchOfTheOther() {
        val result = parser.parse(
            """
            {
              "meta": { "version": 2 }, "mode": "transfem",
              "modes": {
                "transfem": { "events": [
                  { "id": "on", "route": "patchApply", "timeH": 1000, "doseMG": 0, "ester": "E2", "extras": { "releaseRateUGPerDay": 100 } }
                ], "labResults": [] },
                "transmasc": { "events": [
                  { "id": "off", "route": "patchRemove", "timeH": 1050, "doseMG": 0, "ester": "E2", "extras": {} }
                ], "labResults": [] }
              }
            }
            """.trimIndent(),
            ImportSource.OYAMA,
        )

        assertNull(result.medicationDoses.single().patchRemovedAtEpochMillis)
        assertEquals(listOf("off"), result.warnings.map { it.externalId })
    }

    // Kira 2.6.5: a removal naming no patch skips a patch whose wear time ended over 24 h before.
    @Test
    fun kiraRemovalNamingNoPatch_followsThePlannedWearTimes() {
        fun on(id: String, timeH: Int, wearH: Int? = 84, ester: String = "E2") =
            """{ "id": "$id", "route": "patchApply", "timeH": $timeH, "doseMG": 0, "ester": "$ester",
                 "extras": { "releaseRateUGPerDay": 100${wearH?.let { """, "patchWearH": $it""" }.orEmpty()} } }"""
        fun off(id: String, timeH: Int, ester: String = "E2") =
            """{ "id": "$id", "route": "patchRemove", "timeH": $timeH, "doseMG": 0, "ester": "$ester", "extras": {} }"""
        fun removals(vararg rows: String) =
            parser.parse(kiraJson(rows.joinToString()), ImportSource.KIRA).medicationDoses
                .associate { it.provenance.externalId to it.patchRemovedAtEpochMillis?.div(HOUR_MS) }

        // a's wear time ended 72 h before: the removal is b's, and a ends by its plan.
        assertEquals(mapOf("a" to null, "b" to 1156L), removals(on("a", 1000), on("b", 1084), off("off", 1156)))
        // Within 24 h after a's wear time it is still a's, the oldest.
        assertEquals(mapOf("a" to 1100L, "b" to null), removals(on("a", 1000), on("b", 1084), off("off", 1100)))
        // Past every plan: the newest, up to 240 h after its wear time, and then none.
        assertEquals(mapOf("a" to null, "b" to 1400L), removals(on("a", 1000), on("b", 1084), off("off", 1400)))
        assertEquals(mapOf("a" to null, "b" to null), removals(on("a", 1000), on("b", 1084), off("off", 1409)))
        // A patch with no wear time is on until removed.
        assertEquals(mapOf("a" to 1900L, "b" to null), removals(on("a", 1000, wearH = null), on("b", 1084), off("off", 1900)))
        // A patch of the other hormone is not this removal's.
        assertEquals(
            mapOf("t" to null, "e" to 1050L),
            removals(on("t", 1000, wearH = null, ester = "T"), on("e", 1010, wearH = null), off("off", 1050)),
        )
    }

    @Test
    fun kiraFileOfANewerVersionIsRefused() {
        assertFatal("""{ "format": "kira-hrt", "version": 2, "events": [] }""", "Kira")
        assertFatal("""{ "format": "kira-hrt", "meta": { "version": 4 }, "modes": {} }""", "Kira")
    }

    private fun kiraJson(events: String, labs: String = "", transmascEvents: String = "") = """
        {
          "format": "kira-hrt", "meta": { "version": 3 }, "mode": "transfem",
          "modes": {
            "transfem": { "events": [$events], "labResults": [$labs] },
            "transmasc": { "events": [$transmascEvents], "labResults": [] }
          }
        }
    """.trimIndent()

    @Test
    fun oyamaTransmascExportImportsTLabsAndFlagsScrotalGelOnly() {
        val withMode = parser.parse(
            """
            { "modes": { "transmasc": {
              "events": [
                {"id": "t-gel-arm", "route": "gel", "timeH": 8, "ester": "T", "doseMG": 40.5, "extras": {"gelSite": 0}},
                {"id": "t-gel-thigh", "route": "gel", "timeH": 9, "ester": "T", "doseMG": 40.5, "extras": {"gelSite": 1}},
                {"id": "t-gel-scrotal", "route": "gel", "timeH": 10, "ester": "T", "doseMG": 40.5, "extras": {"gelSite": 2}}
              ],
              "labResults": [
                {"id": "t-lab-ngdl", "timeH": 20, "unit": "ng/dl", "concValue": 550},
                {"id": "t-lab-nmol", "timeH": 30, "unit": "nmol/l", "concValue": 19.1}
              ]
            } } }
            """.trimIndent(),
            ImportSource.OYAMA,
        )

        assertEquals(ExternalTrackerSourceApp.OYAMA, withMode.sourceApp)
        assertEquals(3, withMode.medicationDoses.size)
        assertEquals(listOf(BloodAnalyteKey.T, BloodAnalyteKey.T), withMode.labResults.map { it.analyteKey })
        assertEquals(listOf(BloodUnitKey.NG_DL, BloodUnitKey.NMOL_L), withMode.labResults.map { it.unitKey })
        // Oyama writes a site on every gel row; only scrotal changes its level.
        assertEquals(listOf(ExternalImportWarningReason.GEL_APPLICATION_SITE_IGNORED), withMode.warningReasons())
        assertEquals(listOf("t-gel-scrotal"), withMode.warnings.map { it.externalId })
        assertEquals(emptyList<ExternalImportWarning>(), withMode.warnings.skippedRows())

        val withoutMode = parser.parse(
            """
            { "modes": { "transmasc": {
              "events": [
                {"id": "tc-1", "route": "injection", "timeH": 10, "ester": "TC", "doseMG": 100, "extras": {}}
              ],
              "labResults": [
                {"id": "t-lab", "timeH": 20, "unit": "ng/dl", "concValue": 600},
                {"id": "e2-lab", "timeH": 20, "unit": "pg/ml", "concValue": 30}
              ]
            } } }
            """.trimIndent(),
            ImportSource.OYAMA,
        )

        assertEquals(
            listOf(BloodAnalyteKey.T to BloodUnitKey.NG_DL, BloodAnalyteKey.E2 to BloodUnitKey.PG_ML),
            withoutMode.labResults.map { it.analyteKey to it.unitKey },
        )
        assertEquals(emptyList<ExternalImportWarningReason>(), withoutMode.warningReasons())
    }

    @Test
    fun transmtfRemovalEndsThePatchItNamesAndOneNamingNoneEndsThoseBeforeIt() {
        fun patchOn(id: String, timeH: Int, instanceId: String? = null) =
            """{"id": "$id", "route": "patchApply", "timeH": $timeH, "ester": "E2", "doseMG": 0,
               "extras": {"releaseRateUGPerDay": 100${instanceId?.let { ", \"patchInstanceId\": \"$it\"" }.orEmpty()}}}"""
        fun patchOff(id: String, timeH: Int, removalFor: String? = null) =
            """{"id": "$id", "route": "patchRemove", "timeH": $timeH, "ester": "E2", "doseMG": 0,
               "extras": {${removalFor?.let { "\"patchRemovalFor\": \"$it\"" }.orEmpty()}}}"""
        val events = listOf(
            // Two patches on together; each removal names its own, by patchInstanceId or else by id.
            patchOn("left", 0, instanceId = "left-patch"), patchOn("right", 0),
            patchOff("right-off", 50, removalFor = "right"), patchOff("left-off", 80, removalFor = "left-patch"),
            // A removal naming none, from before F22, ends each patch put on before it.
            patchOn("a", 100), patchOn("b", 110), patchOff("legacy-off", 120),
            // A named removal at the very moment the patch goes on ends it then.
            patchOn("same", 200), patchOff("same-off", 200, removalFor = "same"),
            // A removal naming a patch that is not there ends nothing.
            patchOff("stray-off", 300, removalFor = "nothing"),
        ).joinToString(",\n")
        val result = parser.parse("""{"gelProducts": [], "events": [$events]}""")

        assertEquals(
            mapOf(
                "left" to 80 * HOUR_MS,
                "right" to 50 * HOUR_MS,
                "a" to 120 * HOUR_MS,
                "b" to 120 * HOUR_MS,
                "same" to 200 * HOUR_MS,
            ),
            result.medicationDoses.associate { it.provenance.externalId to it.patchRemovedAtEpochMillis },
        )
        assertEquals(setOf("right-off", "left-off", "legacy-off", "same-off"), result.pairedPatchRemovalExternalIds)
        assertEquals(listOf("stray-off"), result.warnings.map { it.externalId })
        assertEquals(ExternalImportWarningMessageKey.PATCH_REMOVAL_UNPAIRED, result.warnings.single().messageKey)
    }

    @Test
    fun oyamaUsesOnlyNumericWearForPairingAndAutomaticRemoval() {
        val result = parser.parse(
            """
            {"modes": {"transfem": {"events": [
              {"id": "first", "route": "patchApply", "timeH": 10, "ester": "E2", "doseMG": 1, "extras": {"patchWearH": "12"}},
              {"id": "second", "route": "patchApply", "timeH": 50, "ester": "E2", "doseMG": 1, "extras": {"patchWearH": 84}},
              {"id": "off", "route": "patchRemove", "timeH": 60, "ester": "E2", "doseMG": 0}
            ]}}}
            """.trimIndent(),
            ImportSource.OYAMA,
        )
        val (first, second) = result.medicationDoses
        assertNull(first.patchWearHours)
        assertEquals(60 * HOUR_MS, first.patchRemovedAtEpochMillis)
        assertEquals(84.0, second.patchWearHours)
        assertNull(second.patchRemovedAtEpochMillis)
    }

    @Test
    fun transmtfDoesNotUseOyamaWearOrTreatInvalidTargetsAsLegacyRemovals() {
        // Transmtf retains extras when it imports a file from another tracker.
        val result = parser.parse(
            """
            {"gelProducts": [], "events": [
              {"id": "on", "route": "patchApply", "timeH": 10, "ester": "E2", "doseMG": 1, "extras": {"patchWearH": 84}},
              {"id": "null", "route": "patchRemove", "timeH": 20, "ester": "E2", "doseMG": 0, "extras": {"patchRemovalFor": null}},
              {"id": "blank", "route": "patchRemove", "timeH": 30, "ester": "E2", "doseMG": 0, "extras": {"patchRemovalFor": ""}},
              {"id": "spaced", "route": "patchRemove", "timeH": 40, "ester": "E2", "doseMG": 0, "extras": {"patchRemovalFor": " on "}}
            ]}
            """.trimIndent(),
            ImportSource.TRANSMTF,
        )
        val patch = result.medicationDoses.single()
        assertNull(patch.patchRemovedAtEpochMillis)
        assertNull(patch.patchWearHours)
        assertEquals(listOf("null", "blank", "spaced"), result.warnings.map { it.externalId })
        assertTrue(result.warnings.all { it.messageKey == ExternalImportWarningMessageKey.PATCH_REMOVAL_UNPAIRED })
    }

    @Test
    fun aSkippedDuplicatePatchTakesNoRemovalFromThePatchKept() {
        val result = parser.parse(
            """
            {"gelProducts": [], "events": [
              {"id": "dup", "route": "patchApply", "timeH": 0, "ester": "E2", "doseMG": 0, "extras": {"releaseRateUGPerDay": 100}},
              {"id": "dup-off", "route": "patchRemove", "timeH": 20, "ester": "E2", "doseMG": 0, "extras": {"patchRemovalFor": "dup"}},
              {"id": "dup", "route": "patchApply", "timeH": 30, "ester": "E2", "doseMG": 0, "extras": {"releaseRateUGPerDay": 100}},
              {"id": "dup-off-2", "route": "patchRemove", "timeH": 50, "ester": "E2", "doseMG": 0, "extras": {"patchRemovalFor": "dup"}}
            ]}
            """.trimIndent(),
        )

        // The first "dup" is kept, with its own removal, not the skipped one's at hour 50.
        assertEquals(
            mapOf("dup" to 20 * HOUR_MS),
            result.medicationDoses.associate { it.provenance.externalId to it.patchRemovedAtEpochMillis },
        )
        assertEquals(setOf("dup-off"), result.pairedPatchRemovalExternalIds)
    }

    @Test
    fun noMtfRemovalEndsEveryPatchOfItsHormoneOnBeforeIt() {
        val result = parser.parse(
            """
            {"hrtRecorder": {"platform":"android-native"}, "events": [
              {"id": "on-1", "category": "estradiol", "route": "patchApply", "timeH": 10, "compound": "E2",
               "doseMG": 0, "extras": {"releaseRateUGPerDay": 50}},
              {"id": "on-2", "category": "estradiol", "route": "patchApply", "timeH": 20, "compound": "E2",
               "doseMG": 0, "extras": {"releaseRateUGPerDay": 50}},
              {"id": "t-off", "category": "testosterone", "route": "patchRemove", "timeH": 25, "compound": "T", "doseMG": 0},
              {"id": "off", "route": "patchRemove", "timeH": 30, "compound": "E2", "doseMG": 0},
              {"id": "late-off", "category": "estradiol", "route": "patchRemove", "timeH": 40, "compound": "E2", "doseMG": 0},
              {"id": "on-3", "category": "estradiol", "route": "patchApply", "timeH": 50, "compound": "E2",
               "doseMG": 0, "extras": {"releaseRateUGPerDay": 50}}
            ]}
            """.trimIndent(),
        )

        assertEquals(ExternalTrackerSourceApp.NOMTF, result.sourceApp)
        assertEquals(
            mapOf("on-1" to 30 * HOUR_MS, "on-2" to 30 * HOUR_MS, "on-3" to null),
            result.medicationDoses.associate { it.provenance.externalId to it.patchRemovedAtEpochMillis },
        )
        assertEquals(setOf("off"), result.pairedPatchRemovalExternalIds)
        assertEquals(
            listOf(
                ExternalImportWarningMessageKey.PATCH_REMOVAL_UNPAIRED to "t-off",
                ExternalImportWarningMessageKey.PATCH_REMOVAL_UNPAIRED to "late-off",
            ),
            result.warnings.map { it.messageKey to it.externalId },
        )
    }
}

private const val HOUR_MS = 3_600_000L
