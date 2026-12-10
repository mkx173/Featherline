package com.mkx.hrttracker.ui.medication

import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.home.HomeCardType
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.PatchStatus
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.ui.main.MainPatchCardItem
import com.mkx.hrttracker.ui.main.MainUiState
import com.mkx.hrttracker.ui.main.homeCardHasData
import com.mkx.hrttracker.util.MedicationDayBoundary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/** The patch's pure UI pieces: its time labels, the Home line, the Plan's Wearing rows, the card's visibility. */
class PatchTextTest {
    private val zone = ZoneOffset.UTC
    private val sunday = LocalDate.of(2026, 12, 6)
    private fun at(date: LocalDate, hour: Int): Instant = date.atTime(hour, 0).toInstant(zone)

    private fun patch(
        appliedAt: Instant = at(sunday, 8),
        wearHours: Double? = 72.0,
        group: MedicationGroup? = null,
        putOnIn: ZoneId = zone,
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
            sourceGroupUuid = group?.uuid,
            appliedAt = appliedAt,
            appliedAtTimeZoneId = putOnIn.id,
            patchWearHours = wearHours,
        ),
    )

    private fun nightOwlGroup() = MedicationGroup(
        uuid = UUID.randomUUID(),
        name = "Night patch",
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.entries.first(),
            interval = 3,
            since = sunday,
            weeklyDaysOfWeek = emptySet(),
            times = emptyList(),
            dayBoundary = MedicationDayBoundary.FourAm,
        ),
        medications = emptyList(),
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )

    @Test
    fun `a time reads as a time that day, with its weekday within the week, else with its date`() {
        assertEquals(PatchTimeLabel.TIME, patchTimeLabel(sunday, sunday))
        assertEquals(PatchTimeLabel.WEEKDAY_TIME, patchTimeLabel(sunday.plusDays(1), sunday))
        assertEquals(PatchTimeLabel.WEEKDAY_TIME, patchTimeLabel(sunday.minusDays(6), sunday))
        assertEquals(PatchTimeLabel.DATE_TIME, patchTimeLabel(sunday.plusDays(7), sunday))
    }

    @Test
    fun `the Home line names the removal ahead, the time since it went on, or the time since it came off`() {
        val applied = at(sunday, 8)
        val wed = at(sunday.plusDays(3), 8)
        assertEquals(PatchCardLine(R.string.patch_status_until, wed), patchCardLine(PatchStatus.Wearing(wed), applied))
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
    fun `History says how a new patch ends, and leaves a legacy patch to its wear time`() {
        val record = patch().record // Sun 08:00, 72 h: off Wed 08:00
        val wed = at(sunday.plusDays(3), 8)
        val monday = at(sunday.plusDays(1), 8)
        assertEquals(PatchCardLine(R.string.patch_status_until, wed), patchHistoryLine(record, monday))
        assertEquals(
            PatchCardLine(R.string.patch_status_until_removed, null),
            patchHistoryLine(record.copy(patchWearHours = null), monday),
        )
        assertEquals(
            PatchCardLine(R.string.patch_card_removes_at, wed),
            patchHistoryLine(record, at(sunday.plusDays(4), 8)),
        )
        val tuesday = at(sunday.plusDays(2), 10)
        assertEquals(
            PatchCardLine(R.string.patch_removed_manually_at, tuesday),
            patchHistoryLine(record.copy(patchRemovedAt = tuesday), monday.plusSeconds(3_600L * 72)),
        )
        // Before its removal time it is still worn, until then.
        assertEquals(
            PatchCardLine(R.string.patch_status_until, tuesday),
            patchHistoryLine(record.copy(patchRemovedAt = tuesday), monday),
        )
        assertEquals(null, patchHistoryLine(record.copy(patchLegacy = true), monday))
    }

    @Test
    fun `a patch is on the day list from the day it went on to the day it comes off`() {
        val worn = patch() // Sun 08:00 to Wed 08:00
        val forever = patch(appliedAt = at(sunday.plusDays(1), 20), wearHours = null)
        fun on(date: LocalDate) = wornOnDay(listOf(forever, worn), date, emptyMap(), zone)
        assertEquals(emptyList<PatchFacts>(), on(sunday.minusDays(1)))
        assertEquals(listOf(worn), on(sunday))
        // Oldest first.
        assertEquals(listOf(worn, forever), on(sunday.plusDays(2)))
        assertEquals(listOf(worn, forever), on(sunday.plusDays(3)))
        // Worn until removed: every day after, for as long as the estimate looks back.
        assertEquals(listOf(forever), on(sunday.plusDays(30)))
        assertEquals(listOf(forever), on(sunday.plusDays(181)))
        assertEquals(emptyList<PatchFacts>(), on(sunday.plusDays(182)))

        // Off at the very start of a day: not worn that day.
        val endsAtMidnight = patch(wearHours = 16.0) // Sun 08:00 to Mon 00:00
        assertTrue(wornOnDay(listOf(endsAtMidnight), sunday.plusDays(1), emptyMap(), zone).isEmpty())
    }

    @Test
    fun `a patch keeps to the days of the time zone it was put on in`() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val losAngeles = ZoneId.of("America/Los_Angeles")
        // Mon 00:30 in Tokyo, off at 06:30 there: Sunday afternoon in Los Angeles.
        val worn = patch(appliedAt = sunday.plusDays(1).atTime(0, 30).atZone(tokyo).toInstant(), wearHours = 6.0, putOnIn = tokyo)
        assertEquals(listOf(worn), wornOnDay(listOf(worn), sunday.plusDays(1), emptyMap(), losAngeles))
        assertTrue(wornOnDay(listOf(worn), sunday, emptyMap(), losAngeles).isEmpty())
    }

    @Test
    fun `a night-owl plan's patch keeps to its plan's day`() {
        val group = nightOwlGroup()
        // Sun 08:00 to Thu 02:00: still Wednesday's, for a day that ends at 04:00.
        val worn = patch(wearHours = 90.0, group = group)
        val wednesday = sunday.plusDays(3)
        val thursday = sunday.plusDays(4)
        assertEquals(listOf(worn), wornOnDay(listOf(worn), wednesday, mapOf(group.uuid to group), zone))
        assertTrue(wornOnDay(listOf(worn), thursday, mapOf(group.uuid to group), zone).isEmpty())
        // The same patch with no plan: Thursday from midnight.
        assertEquals(listOf(worn), wornOnDay(listOf(worn), thursday, emptyMap(), zone))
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
