package com.mkx.hrttracker.ui.medication

import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.home.HomeCardType
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.PatchStatus
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.ui.main.MainPatchCardItem
import com.mkx.hrttracker.ui.main.MainUiState
import com.mkx.hrttracker.ui.main.homeCardHasData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.ZoneOffset
import java.util.UUID

/** The patch's pure UI pieces: its time labels, the Home line, the card's visibility. */
class PatchTextTest {
    private val zone = ZoneOffset.UTC
    private val sunday = LocalDate.of(2026, 12, 6)
    private fun at(date: LocalDate, hour: Int): Instant = date.atTime(hour, 0).toInstant(zone)

    private fun patch(
        appliedAt: Instant = at(sunday, 8),
        wearHours: Double? = 72.0,
    ) = PatchFacts(
        MedicationLogEntry(
            uuid = UUID.randomUUID(),
            medicine = testMedicine(
                key = MedicationKey.ESTRADIOL_PATCH,
                preparation = MedicinePreparation.Patch(
                    MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(100.0),
                ),
            ),
            category = MedicationCategory.ESTRADIOL,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            equivalentE2Mg = null,
            sourceGroupUuid = null,
            appliedAt = appliedAt,
            appliedAtTimeZoneId = zone.id,
            patchWearHours = wearHours,
        ),
    )

    @Test
    fun `a time reads as a time that day, else with its date, never its weekday`() {
        val time = DateTimeFormatter.ofPattern("HH:mm")
        val date: (LocalDate) -> String = { "${it.monthValue}/${it.dayOfMonth}" }
        fun text(day: LocalDate) = patchTimeText(day.atTime(8, 0), sunday, time, date)
        assertEquals("08:00", text(sunday))
        assertEquals("${sunday.plusDays(1).monthValue}/${sunday.plusDays(1).dayOfMonth} 08:00", text(sunday.plusDays(1)))
        assertEquals("${sunday.minusDays(6).monthValue}/${sunday.minusDays(6).dayOfMonth} 08:00", text(sunday.minusDays(6)))
        assertEquals("${sunday.plusDays(7).monthValue}/${sunday.plusDays(7).dayOfMonth} 08:00", text(sunday.plusDays(7)))
    }

    @Test
    fun `the Home line names the removal ahead, the time since it went on, or the time since it came off`() {
        val applied = at(sunday, 8)
        val wed = at(sunday.plusDays(3), 8)
        assertEquals(PatchCardLine(R.string.patch_card_until, wed), patchCardLine(PatchStatus.Wearing(wed), applied))
        // No wear time: "On for 4d", counted from when it went on, not "Until removed".
        assertEquals(
            PatchCardLine(R.string.patch_card_on_for, applied, elapsed = true),
            patchCardLine(PatchStatus.Wearing(null), applied),
        )
        assertEquals(
            PatchCardLine(R.string.patch_card_removed_ago, wed, elapsed = true),
            patchCardLine(PatchStatus.RemovedAutomatically(wed), applied),
        )
    }

    @Test
    fun `History says how a patch ends`() {
        val record = patch().record // Sun 08:00, 72 h: off Wed 08:00
        fun line(record: MedicationLogEntry, now: Instant) = patchHistoryLine(PatchFacts(record), now)
        val wed = at(sunday.plusDays(3), 8)
        val monday = at(sunday.plusDays(1), 8)
        assertEquals(PatchCardLine(R.string.patch_status_until, wed), line(record, monday))
        assertEquals(
            PatchCardLine(R.string.patch_status_until_removed, null),
            line(record.copy(patchWearHours = null), monday),
        )
        assertEquals(
            PatchCardLine(R.string.patch_card_removes_at, wed),
            line(record, at(sunday.plusDays(4), 8)),
        )
        val tuesday = at(sunday.plusDays(2), 10)
        assertEquals(
            PatchCardLine(R.string.patch_removed_manually_at, tuesday),
            line(record.copy(patchRemovedAt = tuesday), monday.plusSeconds(3_600L * 72)),
        )
        // Before its removal time it is still worn, until then.
        assertEquals(
            PatchCardLine(R.string.patch_status_until, tuesday),
            line(record.copy(patchRemovedAt = tuesday), monday),
        )
        // A "Remove patch" record on Tuesday ends it before its wear time.
        val removal = MedicationLogEntry(
            uuid = UUID.randomUUID(),
            medicine = null,
            category = MedicationCategory.ESTRADIOL,
            applicationType = MedicationApplicationType.PATCH_OFF,
            doseInstruction = DoseInstruction.Noop,
            equivalentE2Mg = null,
            sourceGroupUuid = null,
            appliedAt = tuesday,
        )
        assertEquals(
            PatchCardLine(R.string.patch_removed_manually_at, tuesday),
            patchHistoryLine(PatchFacts(record, removal), at(sunday.plusDays(4), 8)),
        )
    }

    @Test
    fun `the Patch card shows while a patch is on or came off by itself within a day`() {
        fun visible(now: LocalDateTime, vararg patches: PatchFacts): Boolean {
            val state = MainUiState(now = now, patchCardItems = patches.map { MainPatchCardItem(it) })
            return homeCardHasData(state, HomeCardType.PATCH)
        }
        val worn = patch(
            appliedAt = LocalDateTime.now().minusHours(2).atZone(java.time.ZoneId.systemDefault()).toInstant(),
            wearHours = 72.0,
        )
        val now = LocalDateTime.now()
        assertFalse(visible(now))
        assertTrue(visible(now, worn))
        assertTrue(visible(now.plusHours(70 + 23), worn))
        assertFalse(visible(now.plusHours(70 + 25), worn))
    }
}
