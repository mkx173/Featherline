package com.mkx.hrttracker.model.medication

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

class DoseStatusTest {
    @Test
    fun isFulfilled_requires_the_full_stored_count_for_matching_medications() {
        val group = medicationGroup(
            uuid = UUID.fromString("6c7cf2ef-f59d-4ec6-bad9-fb0f80ec4ebb"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 16),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0))
            ),
            medications = listOf(
                medication(
                    uuid = UUID.fromString("e5f15765-159c-4c25-bffd-73a198a0f932"),
                    medicine = estradiolMedicine(dose = 2.0),
                    count = 2
                )
            )
        )
        val scheduledFor = LocalDateTime.of(2026, 4, 16, 9, 0)
        val firstEntry = groupEntry(
            groupUuid = group.uuid,
            medicine = estradiolMedicine(dose = 2.0),
            appliedAt = scheduledFor.plusMinutes(2),
            scheduledFor = scheduledFor
        )
        val secondEntry = groupEntry(
            groupUuid = group.uuid,
            medicine = estradiolMedicine(dose = 2.0),
            appliedAt = scheduledFor.plusMinutes(5),
            scheduledFor = scheduledFor
        )

        assertEquals(
            false,
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(firstEntry),
            ).isFulfilled
        )
        assertEquals(
            true,
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(firstEntry, secondEntry),
            ).isFulfilled
        )
    }

    @Test
    fun isFulfilled_accepts_single_counted_log_row_when_its_count_meets_requirement() {
        val group = medicationGroup(
            uuid = UUID.fromString("71a82ba5-4f60-455f-b2b2-acd98265f933"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 16),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0))
            ),
            medications = listOf(
                medication(
                    uuid = UUID.fromString("2f81db0f-22d8-4326-8667-fbf27d6560f8"),
                    medicine = estradiolMedicine(dose = 2.0),
                    count = 2
                )
            )
        )
        val scheduledFor = LocalDateTime.of(2026, 4, 16, 9, 0)

        assertEquals(
            false,
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(
                    groupEntry(
                        groupUuid = group.uuid,
                        medicine = group.medications.single().medicine,
                        appliedAt = scheduledFor.plusMinutes(2),
                        scheduledFor = scheduledFor,
                        count = 1
                    )
                ),
            ).isFulfilled
        )
        assertEquals(
            true,
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(
                    groupEntry(
                        groupUuid = group.uuid,
                        medicine = group.medications.single().medicine,
                        appliedAt = scheduledFor.plusMinutes(2),
                        scheduledFor = scheduledFor,
                        count = 2
                    )
                ),
            ).isFulfilled
        )
    }

    @Test
    fun isFulfilled_uses_strict_schedule_fulfillment_window() {
        val group = medicationGroup(
            uuid = UUID.fromString("570b5e05-5409-4979-971e-140f26eba0fd"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 16),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(7, 0), LocalTime.of(9, 0), LocalTime.of(11, 0))
            ),
            medications = listOf(
                medication(
                    uuid = UUID.fromString("3334cfa5-a2e8-4f82-889f-4f9a7d45e6b7"),
                    medicine = estradiolMedicine(dose = 2.0)
                )
            )
        )
        val scheduledFor = LocalDateTime.of(2026, 4, 16, 9, 0)

        assertEquals(
            false,
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(
                    groupEntry(
                        groupUuid = group.uuid,
                        medicine = group.medications.single().medicine,
                        appliedAt = scheduledFor.plusHours(1),
                        scheduledFor = scheduledFor
                    )
                ),
            ).isFulfilled
        )
        assertEquals(
            true,
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(
                    groupEntry(
                        groupUuid = group.uuid,
                        medicine = group.medications.single().medicine,
                        appliedAt = scheduledFor.plusHours(1).minusSeconds(1),
                        scheduledFor = scheduledFor
                    )
                ),
            ).isFulfilled
        )
        assertEquals(
            false,
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(
                    groupEntry(
                        groupUuid = group.uuid,
                        medicine = group.medications.single().medicine,
                        appliedAt = scheduledFor.minusHours(1),
                        scheduledFor = scheduledFor
                    )
                ),
            ).isFulfilled
        )
        assertEquals(
            true,
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(
                    groupEntry(
                        groupUuid = group.uuid,
                        medicine = group.medications.single().medicine,
                        appliedAt = scheduledFor.minusHours(1).plusSeconds(1),
                        scheduledFor = scheduledFor
                    )
                ),
            ).isFulfilled
        )
        assertEquals(
            false,
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(
                    groupEntry(
                        groupUuid = group.uuid,
                        medicine = group.medications.single().medicine,
                        appliedAt = scheduledFor.minusHours(1).minusMinutes(1),
                        scheduledFor = scheduledFor
                    )
                ),
            ).isFulfilled
        )
        assertEquals(
            false,
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(
                    groupEntry(
                        groupUuid = group.uuid,
                        medicine = group.medications.single().medicine,
                        appliedAt = scheduledFor.plusHours(1).plusMinutes(1),
                        scheduledFor = scheduledFor
                    )
                ),
            ).isFulfilled
        )
    }

    @Test
    fun isFulfilled_recognizes_cross_timezone_entry() {
        val tokyoZone = ZoneId.of("Asia/Tokyo")
        val scheduledFor = LocalDateTime.of(2026, 4, 16, 8, 0)

        val appliedAtTokyo = scheduledFor.atZone(tokyoZone).toInstant()

        val group = medicationGroup(
            uuid = UUID.fromString("6e4a4fb6-f4db-4bc4-8ce5-74232e216ea4"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0))
            ),
            medications = listOf(
                medication(
                    uuid = UUID.fromString("cfdee6a7-89a6-4592-b581-19677f58e5e4"),
                    medicine = estradiolMedicine(dose = 2.0)
                )
            )
        )

        val medication = group.medications.single()
        val entry = MedicationLogEntry(
            uuid = UUID.randomUUID(),
            medicine = medication.medicine,
            category = MedicationCategory.ESTRADIOL,
            applicationType = medication.applicationType,
            doseInstruction = medication.doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = group.uuid,
            appliedAt = appliedAtTokyo,
            appliedAtTimeZoneId = tokyoZone.id,
            scheduledFor = scheduledFor
        )

        assertTrue(
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(entry),
            ).isFulfilled
        )
    }

    @Test
    fun isFulfilled_rejects_cross_timezone_entry_outside_fulfillment_window() {
        val tokyoZone = ZoneId.of("Asia/Tokyo")
        val scheduledFor = LocalDateTime.of(2026, 4, 16, 8, 0)

        val appliedAtLate = LocalDateTime.of(2026, 4, 16, 10, 1)
            .atZone(tokyoZone).toInstant()

        val group = medicationGroup(
            uuid = UUID.fromString("2d2205a1-27ae-409c-a1ce-bbc99454ccaa"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0), LocalTime.of(10, 0))
            ),
            medications = listOf(
                medication(
                    uuid = UUID.fromString("22ff3796-065b-4d46-973a-3b4ea9da6b90"),
                    medicine = estradiolMedicine(dose = 2.0)
                )
            )
        )

        val medication = group.medications.single()
        val entry = MedicationLogEntry(
            uuid = UUID.randomUUID(),
            medicine = medication.medicine,
            category = MedicationCategory.ESTRADIOL,
            applicationType = medication.applicationType,
            doseInstruction = medication.doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = group.uuid,
            appliedAt = appliedAtLate,
            appliedAtTimeZoneId = tokyoZone.id,
            scheduledFor = scheduledFor
        )

        assertFalse(
            testDoseStatus(
                plan = group,
                scheduledFor = scheduledFor,
                scheduleTimeUuid = group.schedule.timeSlots.first { it.time == scheduledFor.toLocalTime() }.uuid,
                entries = listOf(entry),
            ).isFulfilled
        )
    }

    /** A dose taken too late was taken: nothing is missing, yet it isn't fulfilled. An untaken one misses all. */
    @Test
    fun aLateDoseIsNeitherMissingNorFulfilled() {
        val group = twoTabletsAtNine()
        val at = LocalDateTime.of(2026, 4, 16, 9, 0)
        val late = groupEntry(group.uuid, group.medications.single().medicine, appliedAt = at.plusHours(20), scheduledFor = at, count = 2)
        val signature = MedicationSignature.fromGroupMedication(group.medications.single())

        val taken = testDoseStatus(group, at, listOf(late))
        assertEquals(emptyMap<MedicationSignature, Int>(), taken.missing)
        assertEquals(listOf(late), taken.otherRecords)
        assertFalse(taken.isFulfilled)
        assertFalse(taken.hasOnTimeRecord)

        val untaken = testDoseStatus(group, at, emptyList())
        assertEquals(mapOf(signature to 2), untaken.missing)
        assertFalse(untaken.isFulfilled)

        val half = testDoseStatus(group, at, listOf(late.copy(appliedAt = testInstant(at), count = 1)))
        assertEquals(mapOf(signature to 1), half.missing)
        assertTrue(half.hasOnTimeRecord)
        assertFalse(half.isFulfilled)
    }

    /** A dose is judged by what it asked for, whatever its plan asks for now. */
    @Test
    fun aDoseIsJudgedByItsOwnMedications() {
        val group = twoTabletsAtNine()
        val at = LocalDateTime.of(2026, 4, 16, 9, 0)
        val one = groupEntry(group.uuid, group.medications.single().medicine, appliedAt = at, scheduledFor = at, count = 1)
        val dose = group.timeline.dosesAt(at).single()
        val askedForOne = dose.copy(medications = dose.medications.map { it.copy(count = 1) })

        assertFalse(group.timeline.statusOf(dose, listOf(one)).isFulfilled)
        assertTrue(group.timeline.statusOf(askedForOne, listOf(one)).isFulfilled)
        assertEquals(emptyMap<MedicationSignature, Int>(), group.timeline.statusOf(askedForOne, listOf(one)).missing)
    }

    private fun twoTabletsAtNine() = medicationGroup(
        uuid = UUID.fromString("0c1f4a0e-6f0f-4f0b-8a55-3a9c6f1d2b77"),
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 4, 1),
            weeklyDaysOfWeek = emptySet(),
            times = listOf(LocalTime.of(9, 0)),
        ),
        medications = listOf(
            medication(
                uuid = UUID.fromString("5d0f7a53-4f3e-4d6b-9a53-0b7a0f6c9e21"),
                medicine = estradiolMedicine(dose = 2.0),
                count = 2,
            ),
        ),
    )

    private fun medicationGroup(
        uuid: UUID,
        schedule: MedicationGroupSchedule,
        medications: List<MedicationGroupMedication>
    ): MedicationGroup {
        return MedicationGroup(
            uuid = uuid,
            name = "Test group",
            schedule = schedule,
            medications = medications,
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z")
        )
    }

    private fun groupEntry(
        groupUuid: UUID,
        medicine: Medicine?,
        appliedAt: LocalDateTime,
        scheduledFor: LocalDateTime? = null,
        count: Int = 1
    ): MedicationLogEntry {
        return MedicationLogEntry(
            uuid = UUID.randomUUID(),
            medicine = medicine,
            category = medicine?.category ?: MedicationCategory.ESTRADIOL,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            equivalentE2Mg = null,
            sourceGroupUuid = groupUuid,
            appliedAt = testInstant(appliedAt),
            scheduledFor = scheduledFor,
            count = count
        )
    }

    private fun medication(
        uuid: UUID,
        medicine: Medicine,
        count: Int = 1,
    ): MedicationGroupMedication {
        return MedicationGroupMedication(
            uuid = uuid,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            count = count
        )
    }

    // Deterministic uuid keyed on (key, dose) so two medicines with the same
    // strength share a uuid and thus produce an equal MedicationSignature.
    private fun estradiolMedicine(
        dose: Double,
        key: MedicationKey = MedicationKey.ESTRADIOL,
    ): Medicine {
        val preparation = MedicinePreparation.Pill(strengthMgPerTablet = dose)
        return testMedicine(
            uuid = UUID.nameUUIDFromBytes(
                "medicine:${key.name}:$dose".toByteArray(StandardCharsets.UTF_8)
            ),
            key = key,
            preparation = preparation,
        )
    }
}
