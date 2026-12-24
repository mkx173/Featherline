package com.mkx.hrttracker.data.repository

import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.model.pk.HomeE2ChartWindowOption
import com.mkx.hrttracker.model.pk.PkConcentrationUnit
import com.mkx.hrttracker.model.pk.PkDoseMarker
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.pk.PkProjectionResult
import com.mkx.hrttracker.model.pk.toMainHormoneTrend
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.widget.WidgetPkDoseMarkerRecord
import com.mkx.hrttracker.widget.WidgetPkProjectionRecord
import com.mkx.hrttracker.widget.WidgetSnapshotCodec
import com.mkx.hrttracker.widget.WidgetSnapshotRecord
import com.mkx.hrttracker.widget.formatWidgetHormoneText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

class TestosteronePipelineTest {
    @Test
    fun deriveHomeAndWidgetEstimateForTestosteroneProducesPopulationNgDlWithoutCalibration() {
        val zoneId = ZoneId.of("UTC")
        val now = LocalDateTime.of(2026, 12, 24, 12, 0)
        val prep = MedicinePreparation.InjectionMultiUseVial(200.0, 10.0)
        val tc = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-000000000301"),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_CYPIONATE),
            category = MedicationCategory.TESTOSTERONE,
            preparation = prep,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_CYPIONATE, prep),
            createdAt = now.minusDays(10).atZone(zoneId).toInstant(),
            updatedAt = now.minusDays(10).atZone(zoneId).toInstant(),
            archivedAt = null,
            stock = MedicineStock(),
        )
        val imEntry = MedicationLogEntry(
            uuid = UUID.fromString("00000000-0000-4000-8000-000000000302"),
            medicine = tc,
            category = MedicationCategory.TESTOSTERONE,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.5),
            equivalentE2Mg = 100.0 * 0.6990135963743002,
            sourceGroupUuid = null,
            appliedAt = now.minusHours(48).atZone(zoneId).toInstant(),
            appliedAtTimeZoneId = zoneId.id,
            isSubcutaneous = false,
        )
        val scEntry = imEntry.copy(
            uuid = UUID.fromString("00000000-0000-4000-8000-000000000303"),
            isSubcutaneous = true,
        )

        val imInputs = E2Inputs(
            estradiolEntries = emptyList(),
            plannedSources = emptyList(),
            weightKg = 70.0,
            option = HomeE2ChartWindowOption.SEVEN_DAYS,
            fit = null,
            hormone = HrtMode.MASCULINIZING.primaryHormone,
            testosteroneEntries = listOf(imEntry),
        )
        val scInputs = imInputs.copy(testosteroneEntries = listOf(scEntry))

        assertTrue(imInputs.hasTestosteroneData)
        assertTrue(!imInputs.hasEstradiolData)

        val imEstimate = E2Derivation.deriveHomeEstimate(imInputs, now, zoneId, {})
        val scEstimate = E2Derivation.deriveHomeEstimate(scInputs, now, zoneId, {})
        assertEquals(PkHormone.TESTOSTERONE, imEstimate.hormone)
        assertEquals(PkConcentrationUnit.NG_PER_DL, imEstimate.projection.concentrationUnit)
        assertTrue(imEstimate.bandKnots.isEmpty())
        assertNull(imEstimate.calibration)

        val imLevel = requireNotNull(imEstimate.projection.toMainHormoneTrend(now, zoneId)).currentConcentration
        val scLevel = requireNotNull(scEstimate.projection.toMainHormoneTrend(now, zoneId)).currentConcentration
        assertTrue("IM ($imLevel) should exceed SC ($scLevel) at 48 h", imLevel > scLevel)

        val imKey = E2Derivation.homeEstimateKey(imInputs, now, zoneId)
        val scKey = E2Derivation.homeEstimateKey(scInputs, now, zoneId)
        assertEquals(PkHormone.TESTOSTERONE, imKey.hormone)
        assertTrue("IM vs SC must produce distinct estimate keys", imKey.logged != scKey.logged)

        val widgetProjection = E2Derivation.deriveWidgetEstimate(imInputs, now, zoneId)
        assertEquals(PkConcentrationUnit.NG_PER_DL, widgetProjection.concentrationUnit)
    }

    @Test
    fun widgetSnapshotCodecAndTextSupportTestosteroneUnits() {
        val now = LocalDateTime.of(2026, 12, 24, 12, 0)
        val record = WidgetSnapshotRecord(
            schemaVersion = 1,
            zoneId = "UTC",
            anchorDateEpochDay = now.toLocalDate().toEpochDay(),
            fourAmAnchorDateEpochDay = now.toLocalDate().toEpochDay(),
            builtAt = now,
            doneCount = 0,
            totalCount = 0,
            manualCount = 0,
            hasActiveGroups = false,
            hideMedicationDetails = false,
            adaptiveColorEnabled = true,
            e2DisplayUnit = BloodUnitKey.NG_DL.storageValue,
            appLanguageTag = "en",
            doseRows = emptyList(),
            pkProjection = WidgetPkProjectionRecord(
                generatedAtEpochMillis = now.atZone(ZoneId.of("UTC")).toInstant().toEpochMilli(),
                windowStartEpochMillis = 0L,
                windowEndEpochMillis = 10_000L,
                pkProjectionExpiresAtEpochMillis = 10_000L,
                concentrationUnit = PkConcentrationUnit.NG_PER_DL.name,
                timeH = listOf(0.0, 1.0),
                concentrations = listOf(500.0, 490.0),
                doseMarkers = listOf(WidgetPkDoseMarkerRecord(0.0, 500.0, false)),
                hormone = PkHormone.TESTOSTERONE.name,
            ),
            sourceGeneratedAtEpochMillis = 123L,
            hormone = PkHormone.TESTOSTERONE.name,
        )

        val decoded = WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record))
        assertEquals(PkHormone.TESTOSTERONE.name, decoded.hormone)
        assertEquals(PkHormone.TESTOSTERONE.name, decoded.pkProjection?.hormone)

        val ngDlText = formatWidgetHormoneText(500.0, PkConcentrationUnit.NG_PER_DL, BloodUnitKey.NG_DL, PkHormone.TESTOSTERONE)
        assertTrue("Expected T prefix and ng/dL, got $ngDlText", ngDlText.startsWith("T ~") && ngDlText.contains("ng/dL"))
        val nmolText = formatWidgetHormoneText(500.0, PkConcentrationUnit.NG_PER_DL, BloodUnitKey.NMOL_L, PkHormone.TESTOSTERONE)
        assertTrue("Expected T prefix and nmol/L, got $nmolText", nmolText.startsWith("T ~") && nmolText.contains("nmol/L"))
    }

    @Test
    fun homeSnapshotCodecRoundTripsTestosteroneInputsAndEstimateKey() {
        val now = Instant.parse("2026-12-24T12:00:00Z")
        val prep = MedicinePreparation.Capsule(225.0)
        val tu = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-000000000401"),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_UNDECYLATE),
            category = MedicationCategory.TESTOSTERONE,
            preparation = prep,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_UNDECYLATE, prep),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
        )
        val entry = MedicationLogEntry(
            uuid = UUID.fromString("00000000-0000-4000-8000-000000000402"),
            medicine = tu,
            category = MedicationCategory.TESTOSTERONE,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.WholeUnit,
            equivalentE2Mg = 225.0 * 0.6315305452156778,
            sourceGroupUuid = null,
            appliedAt = now,
            appliedAtTimeZoneId = "UTC",
            isOralFasted = true,
        )
        val inputs = E2InputsRecord(
            generation = 1L,
            epoch = 2L,
            anchorDateEpochDay = 20_446L,
            zoneId = "UTC",
            option = HomeE2ChartWindowOption.SEVEN_DAYS,
            weightKg = 70.0,
            estradiolEntries = emptyList(),
            plannedSources = emptyList(),
            hormone = PkHormone.TESTOSTERONE,
            testosteroneEntries = listOf(entry),
        )
        val decodedInputs = HomeSnapshotCodec.decodeE2Inputs(HomeSnapshotCodec.encodeE2Inputs(inputs))
        assertEquals(PkHormone.TESTOSTERONE, decodedInputs.hormone)
        assertEquals(true, decodedInputs.testosteroneEntries.single().isOralFasted)

        val estimateRecord = HomeE2EstimateRecord(
            key = HomeEstimateKey(
                engine = PK_ENGINE_VERSION,
                fitKey = null,
                weightKg = 70.0,
                logged = Digest("aa"),
                planned = Digest("bb"),
                option = HomeE2ChartWindowOption.SEVEN_DAYS,
                windowDate = LocalDateTime.ofInstant(now, ZoneId.of("UTC")).toLocalDate(),
                zoneId = "UTC",
                hormone = PkHormone.TESTOSTERONE,
            ),
            estimate = HomeE2Estimate(
                option = HomeE2ChartWindowOption.SEVEN_DAYS,
                projection = PkProjectionResult(
                    windowStartEpochMillis = 0L,
                    windowEndEpochMillis = 1_000L,
                    concentrationUnit = PkConcentrationUnit.NG_PER_DL,
                    timeH = listOf(0.0, 1.0),
                    concentrations = listOf(0.0, 100.0),
                    doseMarkers = emptyList(),
                ),
                bandKnots = emptyList(),
                calibration = null,
                hormone = PkHormone.TESTOSTERONE,
            ),
        )
        val decodedEstimate = HomeSnapshotCodec.decodeHomeEstimate(HomeSnapshotCodec.encodeHomeEstimate(estimateRecord))
        assertEquals(PkHormone.TESTOSTERONE, decodedEstimate.key.hormone)
        assertEquals(PkHormone.TESTOSTERONE, decodedEstimate.estimate.hormone)
    }

    @Test
    fun testosteroneCurrentEstimateMatchesAcrossSevenAndThirtyDayWindowsIncluding190DayTuDose() {
        val zoneId = ZoneId.of("UTC")
        val now = LocalDateTime.of(2026, 12, 24, 12, 0)
        val prep = MedicinePreparation.InjectionSingleUseVial(1000.0)
        val tu = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-000000000501"),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_UNDECYLATE),
            category = MedicationCategory.TESTOSTERONE,
            preparation = prep,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_UNDECYLATE, prep),
            createdAt = now.minusDays(250).atZone(zoneId).toInstant(),
            updatedAt = now.minusDays(250).atZone(zoneId).toInstant(),
            archivedAt = null,
            stock = MedicineStock(),
        )
        fun tuInjection(id: String, daysAgo: Long) = MedicationLogEntry(
            uuid = UUID.fromString(id),
            medicine = tu,
            category = MedicationCategory.TESTOSTERONE,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.WholeUnit,
            equivalentE2Mg = 1000.0 * 0.6315305452156778,
            sourceGroupUuid = null,
            appliedAt = now.minusDays(daysAgo).atZone(zoneId).toInstant(),
            appliedAtTimeZoneId = zoneId.id,
            isSubcutaneous = false,
        )
        val allThree = listOf(
            tuInjection("00000000-0000-4000-8000-000000000502", 22),
            tuInjection("00000000-0000-4000-8000-000000000503", 106),
            tuInjection("00000000-0000-4000-8000-000000000504", 190),
        )
        val withoutOldest = allThree.take(2)

        val sevenDayInputs = E2Inputs(
            estradiolEntries = emptyList(),
            plannedSources = emptyList(),
            weightKg = 70.0,
            option = HomeE2ChartWindowOption.SEVEN_DAYS,
            fit = null,
            hormone = PkHormone.TESTOSTERONE,
            testosteroneEntries = allThree,
        )
        val thirtyDayInputs = sevenDayInputs.copy(option = HomeE2ChartWindowOption.THIRTY_DAYS)
        val twoDoseInputs = sevenDayInputs.copy(testosteroneEntries = withoutOldest)

        val sevenDay = E2Derivation.deriveHomeEstimate(sevenDayInputs, now, zoneId, {})
        val thirtyDay = E2Derivation.deriveHomeEstimate(thirtyDayInputs, now, zoneId, {})
        val twoDose = E2Derivation.deriveHomeEstimate(twoDoseInputs, now, zoneId, {})

        val sevenCurrent = requireNotNull(sevenDay.projection.toMainHormoneTrend(now, zoneId)).currentConcentration
        val thirtyCurrent = requireNotNull(thirtyDay.projection.toMainHormoneTrend(now, zoneId)).currentConcentration
        val twoCurrent = requireNotNull(twoDose.projection.toMainHormoneTrend(now, zoneId)).currentConcentration

        assertEquals(sevenCurrent, thirtyCurrent, 0.01)
        assertTrue(
            "190-day-old TU injection must contribute (3-dose=$sevenCurrent vs 2-dose=$twoCurrent)",
            sevenCurrent > twoCurrent,
        )
        assertEquals(
            now.toLocalDate().minusDays(540L).atStartOfDay(zoneId).toInstant(),
            E2Derivation.loggedEntriesStart(now, zoneId, PkHormone.TESTOSTERONE),
        )
    }
}
