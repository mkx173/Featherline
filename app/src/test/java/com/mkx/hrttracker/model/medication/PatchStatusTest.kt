package com.mkx.hrttracker.model.medication

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class PatchStatusTest {
    private val t0 = Instant.parse("2026-12-01T08:00:00Z")
    private fun h(hours: Long): Instant = t0.plus(Duration.ofHours(hours))
    private val patchMedicine = testMedicine(
        key = MedicationKey.ESTRADIOL_PATCH,
        preparation = MedicinePreparation.Patch(MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(100.0)),
    )

    private fun patch(
        at: Instant = t0,
        wearHours: Double? = null,
        removedAt: Instant? = null,
    ) = MedicationLogEntry(
        uuid = UUID.randomUUID(),
        medicine = patchMedicine,
        category = MedicationCategory.ESTRADIOL,
        applicationType = MedicationApplicationType.PATCH_ON,
        doseInstruction = DoseInstruction.WholeUnit,
        equivalentE2Mg = null,
        sourceGroupUuid = null,
        appliedAt = at,
        patchWearHours = wearHours,
        patchRemovedAt = removedAt,
    )

    private fun removal(at: Instant) = MedicationLogEntry(
        uuid = UUID.randomUUID(),
        medicine = null,
        category = MedicationCategory.ESTRADIOL,
        applicationType = MedicationApplicationType.PATCH_OFF,
        doseInstruction = DoseInstruction.Noop,
        equivalentE2Mg = null,
        sourceGroupUuid = null,
        appliedAt = at,
    )

    @Test
    fun `the end rule - its own removal, else its wear time, or the first later removal record when sooner`() {
        fun end(wear: Double?, own: Double?, vararg removals: Double) =
            patchEnd(wear, own, removals.asSequence()) { it }
        // No end of its own: the first "Remove patch" after it, else never, as in 1.4.2.
        assertEquals(PatchEnd.RemovalRecord(40.0, 40.0), end(null, null, 40.0, 50.0))
        assertEquals(PatchEnd.Never, end(null, null))
        // One at the instant it went on is the previous patch's.
        assertEquals(PatchEnd.RemovalRecord(84.0, 84.0), end(null, null, 0.0, 84.0))
        assertEquals(PatchEnd.OwnRemoval(10.0), end(null, 10.0, -5.0, 0.0))
        // Its wear time, unless a record comes sooner; a later record changes nothing.
        assertEquals(PatchEnd.WearTime(84.0), end(84.0, null))
        assertEquals(PatchEnd.WearTime(84.0), end(84.0, null, 100.0))
        assertEquals(PatchEnd.RemovalRecord(40.0, 40.0), end(84.0, null, 40.0))
        // Its own removal time stands in for the wear time, earlier or later.
        assertEquals(PatchEnd.OwnRemoval(100.0), end(84.0, 100.0))
        assertEquals(PatchEnd.OwnRemoval(30.0), end(84.0, 30.0, 40.0))
        assertEquals(PatchEnd.RemovalRecord(40.0, 40.0), end(84.0, 100.0, 40.0))
        // A tie stays its own.
        assertEquals(PatchEnd.OwnRemoval(40.0), end(null, 40.0, 40.0))
        assertEquals(PatchEnd.WearTime(84.0), end(84.0, null, 84.0))
    }

    @Test
    fun `each status`() {
        assertEquals(PatchStatus.Wearing(h(84)), PatchFacts(patch(wearHours = 84.0)).statusAt(h(10)))
        assertEquals(PatchStatus.Wearing(null), PatchFacts(patch()).statusAt(h(1000)))
        assertEquals(PatchStatus.RemovedAutomatically(h(84)), PatchFacts(patch(wearHours = 84.0)).statusAt(h(84)))
        assertEquals(
            PatchStatus.RemovedManually(h(30), null),
            PatchFacts(patch(wearHours = 84.0, removedAt = h(30))).statusAt(h(31)),
        )
        // Worn past its wear time, until taken off by hand.
        assertEquals(PatchStatus.Wearing(h(100)), PatchFacts(patch(wearHours = 84.0, removedAt = h(100))).statusAt(h(90)))
        // By a "Remove patch" record.
        val record = removal(h(40))
        val ended = PatchFacts(patch(), record)
        assertEquals(PatchStatus.Wearing(h(40)), ended.statusAt(h(39)))
        assertEquals(PatchStatus.RemovedManually(h(40), record.uuid), ended.statusAt(h(41)))
        // The record comes before its wear time, so it ends it; one after changes nothing.
        assertEquals(
            PatchStatus.RemovedManually(h(40), record.uuid),
            PatchFacts(patch(wearHours = 84.0), record).statusAt(h(41)),
        )
        val late = removal(h(90))
        assertEquals(PatchStatus.RemovedAutomatically(h(84)), PatchFacts(patch(wearHours = 84.0), late).statusAt(h(95)))
        // Taken off by hand before the record: its own removal.
        assertEquals(
            PatchStatus.RemovedManually(h(30), null),
            PatchFacts(patch(removedAt = h(30)), record).statusAt(h(41)),
        )
    }

    @Test
    fun `a put-on record's row reads Wearing while its patch is on, then Removed`() {
        val worn = PatchFacts(patch(wearHours = 84.0))
        val byHand = PatchFacts(patch(removedAt = h(10)))
        val byRecord = PatchFacts(patch(), removal(h(40)))
        val byUuid = listOf(worn, byHand, byRecord).associateBy { it.record.uuid }
        fun status(vararg patches: PatchFacts, at: Instant) =
            patchRecordStatus(patches.map { it.record.uuid }, byUuid, at)

        // Logged ahead of time: the row's usual status until it goes on, then Wearing.
        assertNull(status(worn, at = h(-1)))
        assertEquals(PatchRecordStatus.WEARING, status(worn, at = h(0)))
        assertEquals(PatchRecordStatus.WEARING, status(worn, at = h(83)))
        // Automatically, at its wear time; by hand, at its removal time.
        assertEquals(PatchRecordStatus.REMOVED, status(worn, at = h(84)))
        assertEquals(PatchRecordStatus.REMOVED, status(byHand, at = h(11)))
        // By a "Remove patch" record.
        assertEquals(PatchRecordStatus.WEARING, status(byRecord, at = h(39)))
        assertEquals(PatchRecordStatus.REMOVED, status(byRecord, at = h(41)))
        // A slot of two patches: Wearing while either is on.
        assertEquals(PatchRecordStatus.WEARING, status(byHand, worn, at = h(20)))
        // Not a patch: the row's usual status.
        assertNull(patchRecordStatus(listOf(UUID.randomUUID()), byUuid, h(0)))
        assertNull(patchRecordStatus(emptyList(), byUuid, h(0)))
    }

    @Test
    fun `patchFacts pairs each patch with the first removal after it, whatever its hormone`() {
        val early = patch()
        val late = patch(at = h(15))
        val last = patch(at = h(20))
        val atTheSameInstant = removal(t0)
        val first = removal(h(10))
        val second = removal(h(20))
        // Of two at one instant, the first listed.
        val secondTwin = removal(h(20))
        // "Remove patch" records are all stored as estradiol: one ends a testosterone patch too.
        val testosterone = patch().copy(category = MedicationCategory.TESTOSTERONE)
        val facts = patchFacts(listOf(second, early, late, last, testosterone, secondTwin, first, atTheSameInstant))
        assertEquals(
            listOf(PatchFacts(early, first), PatchFacts(late, second), PatchFacts(last, null), PatchFacts(testosterone, first)),
            facts,
        )
    }

    @Test
    fun `a drafted application time pairs with the first removal after it`() {
        // Put on at 10:00, "Remove patch" at 11:00 and 12:00; moved to 11:30, it ends at 12:00.
        val eleven = removal(h(3))
        val noon = removal(h(4))
        val removals = listOf(noon, eleven)
        val saved = patch(at = h(2))
        assertEquals(eleven, removalOf(saved, removals))
        val drafted = saved.copy(appliedAt = h(3).plus(Duration.ofMinutes(30)))
        assertEquals(noon, removalOf(drafted, removals))
        assertNull(removalOf(saved.copy(appliedAt = h(5)), removals))
    }

    @Test
    fun `the removals still ending a patch are the ones that must stay`() {
        val removals = linkedMapOf(
            "kept-12" to h(12),
            "paired-12" to h(12),
            "paired-20" to h(20),
            "paired-30" to h(30),
        )
        fun endless(vararg appliedAt: Instant) = appliedAt.map { it to null }
        // Ends at 12 (a tie: the one listed first), at 20, and none.
        val needed = removalsEndingPatches(endless(h(10), h(15), h(40)), removals)
        assertEquals(setOf("kept-12", "paired-20"), needed)
        // At its own instant a removal is the previous patch's: the next one ends it.
        assertEquals(setOf("paired-30"), removalsEndingPatches(endless(h(20)), removals))
        assertEquals(emptySet<String>(), removalsEndingPatches(emptyList(), removals))
        // A patch whose own end comes first, or at the same instant, needs none of them.
        assertEquals(emptySet<String>(), removalsEndingPatches(listOf(h(10) to h(11), h(15) to h(20)), removals))
        assertEquals(setOf("paired-20"), removalsEndingPatches(listOf(h(15) to h(25)), removals))
    }

    @Test
    fun `the card lists the patches on and the ones removed automatically in the last 24 hours, oldest first`() {
        val now = h(100)
        val wearingNewer = PatchFacts(patch(at = h(90)))
        val wearingOlder = PatchFacts(patch(at = h(20), wearHours = 168.0))
        val autoRecent = PatchFacts(patch(at = h(0), wearHours = 77.0)) // off at 77, 23 h ago
        val autoOld = PatchFacts(patch(at = h(0), wearHours = 75.0)) // off at 75, 25 h ago
        val manual = PatchFacts(patch(at = h(0), removedAt = h(99)))
        val later = PatchFacts(patch(at = h(101)))
        val patches = listOf(wearingNewer, autoOld, manual, later, autoRecent, wearingOlder)

        val card = patches.onCardAt(now) { it }
        assertEquals(listOf(autoRecent, wearingOlder, wearingNewer), card.map { it.first })
        assertEquals(PatchStatus.RemovedAutomatically(h(77)), card.first().second)
        // The cache keeps one put on later too: it is on the card once it goes on.
        assertEquals(listOf(wearingNewer, later, autoRecent, wearingOlder), patches.shownFrom(now) { it })
        assertEquals(emptyList<PatchFacts>(), listOf(autoRecent).onCardAt(h(102)) { it })
    }

    @Test
    fun `a patch with no end leaves the card after seven days`() {
        val endless = PatchFacts(patch(at = h(0)))
        assertEquals(Duration.ofDays(7), EndlessPatchOnCardFor)
        val lookbackH = EndlessPatchOnCardFor.toHours()
        assertEquals(listOf(endless), listOf(endless).onCardAt(h(lookbackH)) { it }.map { it.first })
        assertEquals(emptyList<PatchFacts>(), listOf(endless).onCardAt(h(lookbackH + 1)) { it })
        // Its status still reads worn: only the screens leave it out.
        assertEquals(PatchStatus.Wearing(null), endless.statusAt(h(lookbackH + 1)))
    }

    @Test
    fun `worn share is the worn part of the wear time while it is on`() {
        val facts = PatchFacts(patch(wearHours = 80.0))
        assertEquals(0.25, facts.wornShareAt(h(20))!!, 1e-9)
        assertEquals(0.0, facts.wornShareAt(h(-5))!!, 0.0)
        assertNull(facts.wornShareAt(h(80)))
        assertNull(PatchFacts(patch()).wornShareAt(h(20)))
        // Worn past its wear time, until it is taken off: full.
        assertEquals(1.0, PatchFacts(patch(wearHours = 80.0, removedAt = h(100))).wornShareAt(h(90))!!, 0.0)
        // Off once a "Remove patch" record ends it.
        assertNull(PatchFacts(patch(wearHours = 80.0), removal(h(10))).wornShareAt(h(20)))
    }
}
