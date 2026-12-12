package com.mkx.hrttracker.reminder

import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.testMedicationLogEntry
import com.mkx.hrttracker.model.medication.testMedicine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/** Which patches get a removal reminder, when, and which reminders on screen still stand. */
class PatchRemovalReminderPlannerTest {
    private val t0 = Instant.parse("2026-12-01T08:00:00Z")
    private fun h(hours: Long): Instant = t0.plus(Duration.ofHours(hours))

    private val plan = group(UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001"), notificationsEnabled = true)
    private val mutedPlan = group(UUID.fromString("aaaaaaaa-0000-4000-8000-000000000002"), notificationsEnabled = false)
    private val groups = listOf(plan, mutedPlan).associateBy(MedicationGroup::uuid)

    private val patchMedicine = testMedicine(
        key = MedicationKey.ESTRADIOL_PATCH,
        preparation = MedicinePreparation.Patch(MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(100.0)),
    )

    private fun patch(
        source: UUID? = plan.uuid,
        wearHours: Double? = 84.0,
        removedAt: Instant? = null,
    ): MedicationLogEntry = testMedicationLogEntry(
        medicine = patchMedicine,
        applicationType = MedicationApplicationType.PATCH_ON,
        doseInstruction = DoseInstruction.WholeUnit,
        sourceGroupUuid = source,
        appliedAt = t0,
    ).copy(patchWearHours = wearHours, patchRemovedAt = removedAt)

    private fun group(uuid: UUID, notificationsEnabled: Boolean, archivedAt: Instant? = null) = MedicationGroup(
        uuid = uuid,
        name = "Patches",
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 11, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(9, 0)),
        ),
        medications = emptyList(),
        notificationsEnabled = notificationsEnabled,
        createdAt = t0,
        updatedAt = t0,
        archivedAt = archivedAt,
    )

    private fun alarms(vararg records: MedicationLogEntry, now: Instant = h(1), armed: Map<UUID, Instant> = emptyMap()) =
        buildPatchRemovalAlarms(records.toList(), groups, now, armed)

    @Test
    fun aPlannedPatchWithAWearTime_isRemindedAtItsAutomaticRemoval() {
        val record = patch()
        assertEquals(h(84), patchRemovalReminderAt(record, plan))
        assertEquals(mapOf(record.uuid to h(84)), alarms(record))
    }

    @Test
    fun aPatchLoggedWithNoPlan_isRemindedToo_whateverPlanIsHandedIn() {
        val record = patch(source = null)
        assertEquals(h(84), patchRemovalReminderAt(record, null))
        assertEquals(h(84), patchRemovalReminderAt(record, mutedPlan))
        assertEquals(mapOf(record.uuid to h(84)), alarms(record))
        assertTrue(patchRemovalDue(record, null, alertAt = h(84), now = h(84)))
        // Removed by hand, or with no wear time: none, as for a plan's.
        assertNull(patchRemovalReminderAt(patch(source = null, removedAt = h(10)), null))
        assertNull(patchRemovalReminderAt(patch(source = null, wearHours = null), null))
    }

    @Test
    fun noReminder_forAMutedRemovedOrEndlessPatch() {
        assertNull(patchRemovalReminderAt(patch(source = mutedPlan.uuid), mutedPlan))
        assertNull(patchRemovalReminderAt(patch(removedAt = h(10)), plan))
        assertNull(patchRemovalReminderAt(patch(wearHours = null), plan))
        // Its plan deleted, or the wrong plan handed in.
        assertNull(patchRemovalReminderAt(patch(), null))
        assertNull(patchRemovalReminderAt(patch(), mutedPlan))
        assertEquals(
            emptyMap<UUID, Instant>(),
            alarms(
                patch(source = mutedPlan.uuid),
                patch(removedAt = h(10)),
                patch(wearHours = null),
                patch(source = UUID.randomUUID()),
            ),
        )
    }

    @Test
    fun anArchivedPlanWithRemindersOn_stillReminds_forThePatchStillWorn() {
        val archived = group(plan.uuid, notificationsEnabled = true, archivedAt = h(2))
        assertEquals(h(84), patchRemovalReminderAt(patch(), archived))
    }

    @Test
    fun aRemovalTimePassed_isNotArmed_unlessArmedForItAndNotDelivered() {
        val record = patch(wearHours = 2.0)
        assertEquals(emptyMap<UUID, Instant>(), alarms(record, now = h(3)))
        // At the instant itself it has rung.
        assertEquals(emptyMap<UUID, Instant>(), alarms(record, now = h(2)))
        // Armed for it, and the phone was off: armed again, to fire at once.
        assertEquals(mapOf(record.uuid to h(2)), alarms(record, now = h(3), armed = mapOf(record.uuid to h(2))))
        // Armed for another time (the wear time was changed since): not that one.
        assertEquals(emptyMap<UUID, Instant>(), alarms(record, now = h(3), armed = mapOf(record.uuid to h(1))))
    }

    @Test
    fun anExtendedWearTime_movesTheAlarm() {
        val record = patch()
        val extended = record.copy(patchWearHours = 96.0)
        assertEquals(mapOf(record.uuid to h(96)), alarms(extended, armed = mapOf(record.uuid to h(84))))
    }

    @Test
    fun aDelivery_postsOnlyForItsOwnTime_whileCurrent() {
        val record = patch(wearHours = 2.0)
        assertTrue(patchRemovalDue(record, plan, alertAt = h(2), now = h(2)))
        assertTrue(patchRemovalDue(record, plan, alertAt = h(2), now = h(3).minusMillis(1)))
        // An hour late: stale, as a dose alert.
        assertFalse(patchRemovalDue(record, plan, alertAt = h(2), now = h(3)))
        // Early, as after the clock was set back.
        assertFalse(patchRemovalDue(record, plan, alertAt = h(2), now = h(1)))
        // The wear time moved since it was armed, or the patch is gone, removed or muted.
        assertFalse(patchRemovalDue(record.copy(patchWearHours = 3.0), plan, alertAt = h(2), now = h(2)))
        assertFalse(patchRemovalDue(null, plan, alertAt = h(2), now = h(2)))
        assertFalse(patchRemovalDue(record.copy(patchRemovedAt = h(1)), plan, alertAt = h(2), now = h(2)))
        assertFalse(patchRemovalDue(record, group(plan.uuid, notificationsEnabled = false), alertAt = h(2), now = h(2)))
    }

    @Test
    fun aReminderOnScreen_staysWhileItsRemovalStands_andGoesOtherwise() {
        val kept = patch(wearHours = 2.0)
        val removed = patch(wearHours = 2.0)
        val extended = patch(wearHours = 2.0)
        val deleted = patch(wearHours = 2.0)
        val shown = listOf(kept, removed, extended, deleted).associate { it.uuid to h(2) }
        val records = listOf(
            kept,
            removed.copy(patchRemovedAt = h(3)),
            extended.copy(patchWearHours = 12.0),
        )
        assertEquals(
            setOf(removed.uuid, extended.uuid, deleted.uuid),
            patchRemovalRemindersToCancel(shown, records, groups, now = h(5)),
        )
        // Its plan's reminders turned off.
        assertEquals(
            setOf(kept.uuid),
            patchRemovalRemindersToCancel(
                mapOf(kept.uuid to h(2)),
                listOf(kept),
                mapOf(plan.uuid to group(plan.uuid, notificationsEnabled = false)),
                now = h(5),
            ),
        )
    }
}
