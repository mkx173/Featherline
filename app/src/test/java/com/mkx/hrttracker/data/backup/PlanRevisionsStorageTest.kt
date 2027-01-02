package com.mkx.hrttracker.data.backup

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.local.MedicationLogEntryEntity
import com.mkx.hrttracker.data.repository.HomeSnapshotRepository
import com.mkx.hrttracker.data.repository.MedicationGroupMedicationInput
import com.mkx.hrttracker.data.repository.CurrentOrFuturePlannedSlotsBlockArchiveException
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationGroupSaveRefusedException
import com.mkx.hrttracker.data.repository.SaveRefusal
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleInput
import com.mkx.hrttracker.data.repository.toEntity
import com.mkx.hrttracker.data.repository.toMedicationLogEntryModel
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.data.repository.HomeSnapshotCodec
import com.mkx.hrttracker.data.repository.HomeSnapshotRecord
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleTimeInput
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.changedBy
import com.mkx.hrttracker.data.repository.MedicineStockMutator
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.reminder.MedicationReminderSlot
import com.mkx.hrttracker.reminder.nextReminderAlert
import com.mkx.hrttracker.reminder.buildMissingScheduledLogEntries
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A plan changed by the real repository, as the database, a backup and Home's cache keep it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlanRevisionsStorageTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseHolder: DatabaseHolder = mockk()
    private val gate: HomeSnapshotRepository = mockk()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val crypto = BackupCrypto(TestBackupArgon2KeyDeriver())
    private val medicine = testMedicine(uuid = UUID.fromString("5a4b3c2d-0000-4000-8000-000000000001"))
    private val other = testMedicine(uuid = UUID.fromString("5a4b3c2d-0000-4000-8000-000000000002"), preparation = MedicinePreparation.Pill(strengthMgPerTablet = 1.0))
    private val since = LocalDate.of(2026, 11, 1)
    private val now = LocalDateTime.of(2026, 11, 8, 12, 0)

    private lateinit var room: HrtTrackerDatabase
    private lateinit var plans: MedicationGroupRepository

    @Before
    fun setUp() {
        room = Room.inMemoryDatabaseBuilder(context, HrtTrackerDatabase::class.java).build()
        coEvery { databaseHolder.get() } returns room
        every { databaseHolder.databaseFlow } returns MutableStateFlow(null)
        coEvery { databaseHolder.withTransaction<Any?>(any()) } coAnswers {
            room.withTransaction { firstArg<suspend (HrtTrackerDatabase) -> Any?>().invoke(room) }
        }
        coEvery { databaseHolder.runTransaction(any()) } coAnswers {
            room.withTransaction { firstArg<suspend (HrtTrackerDatabase) -> Unit>().invoke(room) }
        }
        coEvery { gate.runHomeDataMutation<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
        plans = MedicationGroupRepository(databaseHolder, gate, appScope)
    }

    @After
    fun tearDown() {
        appScope.cancel()
        room.close()
    }

    /** Each row of the agreed rule, through the real save, for a plan at 08:00 and 20:00 edited at noon. */
    @Test
    fun anEditAtNoonAppliesAtOnce() = runBlocking {
        suspend fun todayAfter(edit: (MedicationGroup) -> Map<UUID?, LocalTime>, count: Int = 2): List<Pair<LocalTime, Int>> {
            val plan = create()
            log(plan.uuid, since.atTime(8, 0), plan.slot(8))
            save(plan.uuid, edit(plan), count)
            return plans.getGroup(plan.uuid)!!.also { assertEquals(1, it.earlierRevisions.size) }.dosesOn(now.toLocalDate())
        }
        val eight = LocalTime.of(8, 0)
        assertEquals(listOf(eight to 1, at(20) to 2), todayAfter({ it.slots() }))
        assertEquals(listOf(eight to 1, at(22) to 2), todayAfter({ it.slots(evening = 22) }))
        assertEquals(listOf(eight to 1, at(20) to 2), todayAfter({ it.slots(morning = 13) }))
        assertEquals(listOf(eight to 1, at(20) to 2), todayAfter({ it.slots() + (null to at(7)) }))
        assertEquals(listOf(eight to 1, at(10) to 2), todayAfter({ it.slots(evening = 10) }))
    }

    @Test
    fun aSecondEditReplacesTheFirst_untilADoseHasComeOrWasLogged() = runBlocking {
        val plan = create()
        log(plan.uuid, since.atTime(8, 0), plan.slot(8))
        suspend fun revisions() = plans.getGroup(plan.uuid)!!.earlierRevisions.map { it.until }
        // 20:00 to 10:00 by mistake, then to 22:00: tonight's dose is at 22:00, not missed at 10:00.
        save(plan.uuid, plan.slots(evening = 10), count = 1)
        save(plan.uuid, plan.slots(evening = 22), count = 1, at = now.plusMinutes(5))
        assertEquals(listOf(now), revisions())
        assertEquals(listOf(at(8) to 1, at(22) to 1), plans.getGroup(plan.uuid)!!.dosesOn(now.toLocalDate()))
        // Overdue at 10:00 again, and logged: that dose stays.
        save(plan.uuid, plan.slots(evening = 10), count = 1, at = now.plusMinutes(10))
        log(plan.uuid, now.withHour(10), plan.slot(20))
        save(plan.uuid, plan.slots(evening = 22), count = 1, at = now.plusMinutes(15))
        assertEquals(listOf(now, now.plusMinutes(15)), revisions())
        assertEquals(listOf(at(8) to 1, at(10) to 1), plans.getGroup(plan.uuid)!!.dosesOn(now.toLocalDate()))
        // And one tomorrow comes after tonight's.
        save(plan.uuid, plan.slots(evening = 21), count = 1, at = now.plusDays(1))
        assertEquals(3, revisions().size)
    }

    /** Changed while the clock was a month ahead, and again once it is right: the new change applies at once. */
    @Test
    fun aChangeAppliesAtOnce_afterOneMadeWithTheClockAhead() = runBlocking {
        for (ahead in listOf(now.plusDays(30), now.plusMinutes(90))) {
            val plan = create()
            log(plan.uuid, since.atTime(8, 0), plan.slot(8))
            save(plan.uuid, plan.slots(), count = 2, at = ahead)
            save(plan.uuid, plan.slots(), count = 3, at = now)
            val saved = plans.getGroup(plan.uuid)!!
            assertEquals(listOf(at(8) to 1, at(20) to 3), saved.dosesOn(now.toLocalDate()))
            assertEquals(listOf(at(8) to 3, at(20) to 3), saved.dosesOn(now.toLocalDate().plusDays(1)))
            assertTrue("${saved.earlierRevisions.map { it.until }}", saved.earlierRevisions.all { it.until <= now })
            // What the editor showed before the save.
            assertEquals(saved.earlierRevisions, plan.let { first ->
                val item = MedicationGroupMedicationInput(first.medications.single().uuid, medicine.uuid, MedicationApplicationType.ORAL, DoseInstruction.TabletFraction(1, 1), 3)
                first.copy(
                    medications = first.medications.map { it.copy(count = 2) },
                    earlierRevisions = listOf(com.mkx.hrttracker.model.medication.PlanRevision(first.schedule, first.medications, ahead)),
                ).changedBy(schedule(first.slots()), listOf(item), listOf(since.atTime(8, 0)), now).earlierRevisions
            })
        }
    }

    /** A second edit that would have had a dose since the first comes after it: nothing was missed. */
    @Test
    fun aSecondEditAddsNoDoseToThePast() = runBlocking {
        suspend fun edited(second: LocalDateTime, hour: Int): MedicationGroup {
            val plan = create()
            log(plan.uuid, since.atTime(8, 0), plan.slot(8))
            save(plan.uuid, mapOf(plan.slot(8) to at(8)), count = 1)
            save(plan.uuid, mapOf(plan.slot(8) to at(8), null to at(hour)), count = 1, at = second)
            return plans.getGroup(plan.uuid)!!
        }
        val today = now.toLocalDate()
        // 20:00 taken off at noon; 21:00 added at 07:00 the next day, or 14:00 at 15:00 the same day.
        val nextDay = edited(now.plusDays(1).withHour(7), hour = 21)
        assertEquals(listOf(at(8) to 1), nextDay.dosesOn(today))
        assertEquals(listOf(at(8) to 1, at(21) to 1), nextDay.dosesOn(today.plusDays(1)))
        val sameDay = edited(now.withHour(15), hour = 14)
        assertEquals(listOf(at(8) to 1), sameDay.dosesOn(today))
        assertEquals(listOf(at(8) to 1, at(14) to 1), sameDay.dosesOn(today.plusDays(1)))
        // Corrected the next day, the day before keeps no dose moved into it either.
        val plan = create()
        log(plan.uuid, since.atTime(8, 0), plan.slot(8))
        save(plan.uuid, mapOf(plan.slot(8) to at(8)), count = 1)
        save(plan.uuid, plan.slots(evening = 10), count = 1, at = now.plusDays(1).withHour(7))
        assertEquals(listOf(at(8) to 1), plans.getGroup(plan.uuid)!!.dosesOn(today))
    }

    /** 20:00 moved to 14:00 at noon and not taken: moving it to 22:00 at 15:00 leaves it missed. */
    @Test
    fun aSecondEditKeepsTheFirstsDoseThatHasCome() = runBlocking {
        val plan = create()
        log(plan.uuid, since.atTime(8, 0), plan.slot(8))
        save(plan.uuid, plan.slots(evening = 14), count = 1)
        save(plan.uuid, plan.slots(evening = 22), count = 1, at = now.withHour(15))
        val edited = plans.getGroup(plan.uuid)!!
        assertEquals(listOf(at(8) to 1, at(14) to 1), edited.dosesOn(now.toLocalDate()))
        assertEquals(listOf(at(8) to 1, at(22) to 1), edited.dosesOn(now.toLocalDate().plusDays(1)))
    }

    /** Nothing of an archived plan changes, with records or none. */
    @Test
    fun anArchivedPlanIsNotSavedOver() = runBlocking {
        for (hasRecord in listOf(false, true)) {
            val plan = create()
            if (hasRecord) log(plan.uuid, since.atTime(8, 0), plan.slot(8))
            plans.archiveGroup(plan.uuid, now = instant(now))
            val archived = plans.getGroup(plan.uuid)
            for ((slots, name) in listOf(plan.slots(morning = 9) to "Plan", plan.slots() to "Renamed")) {
                val failure = runCatching { save(plan.uuid, slots, count = 1, at = now.plusHours(1), name = name) }.exceptionOrNull()
                assertEquals(SaveRefusal.LOCKED, (failure as? MedicationGroupSaveRefusedException)?.refusal)
            }
            assertEquals(archived, plans.getGroup(plan.uuid))
        }
    }

    /** On the night New York skips 02:00 to 03:00, a 02:30 dose is due at 03:30: at 03:05 it is still to come. */
    @Test
    fun justAfterTheClocksGoForward_anArchiveTakesTheSkippedHoursDoseAlong_andAChangeLeavesIt() = runBlocking {
        val savedZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        try {
            val sunday = LocalDate.of(2027, 3, 14)
            val halfPastTwo = LocalTime.of(2, 30)
            suspend fun createAtNight(): MedicationGroup {
                val plan = create()
                log(plan.uuid, since.atTime(8, 0), plan.slot(8))
                save(plan.uuid, mapOf(plan.slot(8) to halfPastTwo, plan.slot(20) to at(20)), count = 1)
                return plans.getGroup(plan.uuid)!!
            }
            val at = sunday.atTime(3, 5)

            val archived = createAtNight()
            plans.archiveGroup(archived.uuid, now = instant(at))
            assertEquals(emptyList<Any>(), plans.getGroup(archived.uuid)!!.dosesOn(sunday))
            assertEquals(listOf(halfPastTwo to 1, at(20) to 1), plans.getGroup(archived.uuid)!!.dosesOn(sunday.minusDays(1)))

            // Logged ahead, it holds the archive off, as any dose not due yet does; from 03:31 on it is of the past.
            val logged = createAtNight()
            log(logged.uuid, sunday.atTime(halfPastTwo), logged.schedule.timeSlots.first().uuid)
            assertTrue(runCatching { plans.archiveGroup(logged.uuid, now = instant(at)) }.exceptionOrNull() is CurrentOrFuturePlannedSlotsBlockArchiveException)
            plans.archiveGroup(logged.uuid, now = instant(sunday.atTime(3, 31)))
            assertEquals(listOf(halfPastTwo to 1), plans.getGroup(logged.uuid)!!.dosesOn(sunday))

            // A change goes by the clock alone: one time can't tell the 02:30 dose, moved or taken
            // off, from a time added at 03:00.
            val moved = createAtNight()
            save(moved.uuid, mapOf(moved.schedule.timeSlots.first().uuid to at(4), moved.slot(20) to at(20)), count = 2, at = at)
            assertEquals(listOf(halfPastTwo to 1, at(20) to 2), plans.getGroup(moved.uuid)!!.dosesOn(sunday))
            // It rings at 03:30.
            val alert = plans.getGroup(moved.uuid)!!.nextReminderAlert(instant(at), emptyList(), ReminderRepeats(count = 0), null, ZoneId.systemDefault())
            assertEquals(sunday.atTime(halfPastTwo) to instant(sunday.atTime(3, 30)), alert?.let { it.doseAt to it.alertAt })
        } finally {
            TimeZone.setDefault(savedZone)
        }
    }

    /** A plan that hid its past, with a time added before its first record: taking off the first time leaves its start. */
    @Test
    fun aPlanKeepsItsStart_whicheverTimeIsTakenOff() = runBlocking {
        for (each in listOf(medicine, other)) room.medicineDao().insert(each.toEntity())
        // Night owl from 01:00, its first medication day the day before; and from 10:00.
        for ((boundary, start) in listOf(
            MedicationDayBoundary.FourAm to since.plusDays(1).atTime(1, 0), MedicationDayBoundary.Midnight to since.atTime(10, 0),
        )) {
            var uuid: UUID? = null
            suspend fun plan() = plans.getGroup(uuid!!)!!
            suspend fun edit(slots: Map<UUID?, LocalTime>, at: LocalDateTime) {
                uuid = plans.saveGroup(
                    uuid = uuid, name = "Plan", colorKey = MedicationGroupColorKey.ROSE,
                    schedule = schedule(slots).copy(startAt = start, dayBoundary = boundary),
                    medications = listOf(
                        MedicationGroupMedicationInput(
                            uuid?.let { plan().medications.single().uuid }, medicine.uuid, MedicationApplicationType.ORAL, DoseInstruction.TabletFraction(1, 1),
                        ),
                    ),
                    includePastScheduledSlots = false, now = instant(at),
                )
            }
            edit(mapOf(null to at(8)), start)
            edit(mapOf(plan().slot(8) to at(8), null to at(20)), start.plusDays(1).withHour(15))
            log(uuid!!, since.plusDays(3).atTime(8, 0), plan().slot(8))
            val before = plan()
            edit(mapOf(before.slot(20) to at(20)), now)
            val after = plan()
            assertEquals(1, after.earlierRevisions.size)
            assertEquals(start to start.toLocalDate(), after.schedule.pickedStartAt to after.schedule.startDate)
            fun MedicationGroup.past() = timeline.dosesBetween(since.atStartOfDay(), now).toList()
            assertEquals(before.past(), after.past())
            assertEquals(listOf(at(20) to 1), after.dosesOn(now.toLocalDate().plusDays(1)))
        }
    }

    /** The editor shows a stored count it can't edit as 1. Changing another item leaves it as stored. */
    @Test
    fun anItemTheEditKeepsKeepsItsStoredCount() = runBlocking {
        val plan = create()
        log(plan.uuid, since.atTime(8, 0), plan.slot(8))
        val removal = MedicationGroupMedicationInput(
            uuid = UUID.randomUUID(), medicineUuid = null, applicationType = MedicationApplicationType.PATCH_OFF, doseInstruction = DoseInstruction.Noop,
        )
        suspend fun saveItems(tablets: Int, at: LocalDateTime) = plans.saveGroup(
            uuid = plan.uuid, name = "Plan", colorKey = MedicationGroupColorKey.ROSE, schedule = schedule(plan.slots()),
            medications = listOf(
                MedicationGroupMedicationInput(
                    plan.medications.single().uuid, medicine.uuid, MedicationApplicationType.ORAL, DoseInstruction.TabletFraction(1, 1), tablets,
                ),
                removal,
            ),
            now = instant(at),
        )
        saveItems(tablets = 1, at = now)
        room.openHelper.writableDatabase.execSQL("UPDATE medication_group_items SET count = 2 WHERE uuid = '${removal.uuid}'")
        saveItems(tablets = 3, at = now.plusDays(1))
        assertEquals(listOf(3, 2), plans.getGroup(plan.uuid)!!.medications.map { it.count })
    }

    /** Replacing the plan's row deletes what is under it: a new name writes its revisions back. */
    @Test
    fun aNewNameKeepsTheRevisions_andDeletingThePlanDeletesThem() = runBlocking {
        val plan = changedTwice()
        save(plan.uuid, plan.slots(), count = 3, at = now.plusDays(3), name = "Renamed")
        val renamed = plans.getGroup(plan.uuid)!!
        assertEquals("Renamed" to 2, renamed.name to renamed.earlierRevisions.size)
        assertEquals(plan.copy(name = "Renamed", updatedAt = renamed.updatedAt), renamed)

        plans.deleteGroup(plan.uuid)
        for (table in listOf("medication_group_revisions", "medication_group_revision_items", "medication_group_revision_schedule_times")) {
            room.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); assertEquals(table, 0, it.getInt(0)) }
        }
    }

    @Test
    fun aChangedPlanAndItsRecordsRestoreAsTheyWere() = runBlocking {
        val plan = changedTwice()
        plans.archiveGroup(plan.uuid, now = instant(now.plusDays(3)))
        val before = plans.getGroups()
        val records = records()
        assertEquals(2, before.single().earlierRevisions.size)

        val json = exportServiceFor(listOf(medicine, other), records, groups = before).buildBackupSnapshotJson(instant(now))
        restoreService().restoreBackupBytes(crypto.encryptSnapshotJson(json, "password".toCharArray()), "password")

        assertEquals(before, plans.getGroups())
        // One is of a slot only an earlier revision has, and one says no slot, which stays so.
        assertEquals(records, records())
        assertTrue(records.any { record -> before.single().schedule.timeSlots.none { it.uuid == record.scheduleTimeUuid } })
    }

    /** Each revision keeps its own day ending; one in a file from before it had any has its plan's. */
    @Test
    fun eachRevisionsDayEndingIsRestored() = runBlocking {
        for (first in MedicationDayBoundary.entries) {
            val plan = create(first)
            log(plan.uuid, since.atTime(8, 0), plan.slot(8))
            val other = MedicationDayBoundary.fromSwitch(!first.endsAtFourAm)
            save(plan.uuid, plan.slots(), count = 1, boundary = other)
            save(plan.uuid, plan.slots(), count = 2, at = now.plusDays(1), boundary = other)
            save(plan.uuid, plan.slots(), count = 2, at = now.plusDays(2), boundary = first)
            val before = plans.getGroup(plan.uuid)!!
            fun MedicationGroup.endings() = earlierRevisions.map { it.schedule.dayBoundary } + schedule.dayBoundary
            assertEquals(listOf(first, other, other, first), before.endings())
            assertEquals(listOf(before), cached(before))

            val json = exportServiceFor(
                listOf(medicine, this@PlanRevisionsStorageTest.other), records().filter { it.sourceGroupUuid == plan.uuid }, groups = listOf(before),
            ).buildBackupSnapshotJson(instant(now))
            suspend fun restored(json: String): MedicationGroup {
                restoreService().restoreBackupBytes(crypto.encryptSnapshotJson(json, "password".toCharArray()), "password")
                return plans.getGroup(plan.uuid)!!
            }
            assertEquals(before, restored(json))
            // Only a revision writes it last in its object.
            val older = json.replace(Regex(""","dayEndsAtFourAm":(true|false)\}"""), "}")
            assertEquals(List(4) { first }, restored(older).endings())
        }
    }

    @Test
    fun homesCacheKeepsTheRevisions() = runBlocking {
        val plan = changedTwice()
        assertEquals(listOf(plan), cached(plan))
    }

    private fun cached(plan: MedicationGroup): List<MedicationGroup> {
        val record = HomeSnapshotRecord(
            schemaVersion = 1, generation = 1L, generatedAtEpochMillis = 0L, anchorDateEpochDay = 0L, zoneId = "UTC",
            activeGroups = listOf(plan), scheduleEntries = emptyList(), antiandrogenHistoryEntries = emptyList(),
            userProfile = com.mkx.hrttracker.model.personalization.UserProfile(),
        )
        return HomeSnapshotCodec.decode(HomeSnapshotCodec.encode(record)).activeGroups
    }

    /** Saved over and over, the plan in the database is what the rules the editor previews with say. */
    @Test
    fun whatIsSavedIsWhatThePreviewShows() = runBlocking {
        val slotIds = List(3) { UUID(9, it.toLong()) }
        var changes = 0
        repeat(25) { case ->
            val random = kotlin.random.Random(case)
            fun slots(): Map<UUID?, LocalTime> = slotIds.shuffled(random).take(random.nextInt(1, 4))
                .zip(listOf(8, 10, 13, 20, 22).shuffled(random)).associate { (id, hour) -> UUID(case.toLong(), id.leastSignificantBits) to at(hour) }
            val uuid = save(null, slots(), count = 1, at = since.atStartOfDay())
            log(uuid, since.atTime(8, 0), null)
            var moment = now
            repeat(6) {
                moment = moment.plusMinutes(random.nextLong(1, 900))
                val plan = plans.getGroup(uuid)!!
                val edited: Map<UUID?, LocalTime> =
                    if (random.nextInt(4) == 0) plan.schedule.timeSlots.associate { it.uuid to it.time } else slots()
                val count = random.nextInt(1, 3)
                val item = MedicationGroupMedicationInput(
                    plan.medications.single().uuid, medicine.uuid, MedicationApplicationType.ORAL, DoseInstruction.TabletFraction(1, 1), count,
                )
                val expected = plan.changedBy(schedule(edited), listOf(item), listOf(since.atTime(8, 0)), moment)
                save(uuid, edited, count, at = moment)
                val saved = plans.getGroup(uuid)!!
                assertEquals("$case", expected.schedule to expected.earlierRevisions, saved.schedule to saved.earlierRevisions)
                assertEquals("$case", count, saved.medications.single().count)
                // Its start is the one it was made with.
                assertEquals(since to null, saved.schedule.since to saved.schedule.pickedStartAt)
                if (saved.earlierRevisions.size > plan.earlierRevisions.size) changes++
            }
        }
        assertTrue("$changes", changes > 50)
    }

    /** A patch put on late, for a dose from before its wear time was changed, comes off as that dose said. */
    @Test
    fun aRecordTakesTheWearTimeOfItsOwnDose() = runBlocking {
        val patch = testMedicine(
            key = MedicationKey.ESTRADIOL_PATCH,
            preparation = MedicinePreparation.Patch(MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(50.0)),
        )
        room.medicineDao().insert(patch.toEntity())
        suspend fun savePatch(uuid: UUID?, hours: Double, at: LocalDateTime) = plans.saveGroup(
            uuid = uuid, name = "Patch", colorKey = MedicationGroupColorKey.ROSE, schedule = schedule(mapOf(null to at(8))),
            medications = listOf(
                MedicationGroupMedicationInput(
                    uuid = uuid?.let { plans.getGroup(it)!!.medications.single().uuid }, medicineUuid = patch.uuid,
                    applicationType = MedicationApplicationType.PATCH_ON, doseInstruction = DoseInstruction.WholeUnit, patchWearHours = hours,
                ),
            ),
            now = instant(at),
        )
        val uuid = savePatch(null, 84.0, since.atStartOfDay())
        val logs = MedicationLogRepository(databaseHolder, gate, MedicineStockMutator(), appScope)
        suspend fun logPatch(doseAt: LocalDateTime) = logs.saveNewEntries(
            buildMissingScheduledLogEntries(
                plans.getGroup(uuid)!!, MedicationReminderSlot(uuid, doseAt, plans.getGroup(uuid)!!.timeline.dosesAt(doseAt).single().scheduleTimeUuid),
                emptyList(), instant(now), ZoneId.systemDefault(),
            ),
        ).single().patchWearHours
        assertEquals(84.0, logPatch(since.atTime(8, 0)))
        savePatch(uuid, 72.0, now)
        assertEquals(84.0, logPatch(now.withHour(8)))
        assertEquals(72.0, logPatch(now.plusDays(1).withHour(8)))
    }

    /** A medicine only an earlier revision asks for can be archived: the plan has no use for it any more. */
    @Test
    fun onlyTheLatestRevisionKeepsAMedicineFromBeingArchived() = runBlocking {
        changedTwice()
        assertEquals(0 to 1, room.medicineDao().activeGroupReferenceCount(other.uuid.toString()) to room.medicineDao().activeGroupReferenceCount(medicine.uuid.toString()))
    }

    private suspend fun create(boundary: MedicationDayBoundary = MedicationDayBoundary.Midnight): MedicationGroup =
        plans.getGroup(save(null, mapOf(null to at(8), UUID.randomUUID() to at(20)), count = 1, at = since.atStartOfDay(), boundary = boundary))!!

    /**
     * The other medicine at 08:00 and 20:00; from [now] two of this one at 08:00 alone; from two
     * days on three, at 08:00 and 20:00. With records of both slots from before, and one that says none.
     */
    private suspend fun changedTwice(): MedicationGroup {
        val plan = plans.getGroup(save(null, mapOf(null to at(8), UUID.randomUUID() to at(20)), count = 1, at = since.atStartOfDay(), of = other))!!
        log(plan.uuid, since.atTime(8, 0), plan.slot(8))
        log(plan.uuid, since.atTime(20, 0), plan.slot(20))
        log(plan.uuid, since.plusDays(1).atTime(8, 0), null)
        save(plan.uuid, mapOf(plan.slot(8) to at(8)), count = 2)
        save(plan.uuid, mapOf(plan.slot(8) to at(8), null to at(20)), count = 3, at = now.plusDays(2))
        return plans.getGroup(plan.uuid)!!
    }

    private fun at(hour: Int): LocalTime = LocalTime.of(hour, 0)

    private fun MedicationGroup.slot(hour: Int): UUID = schedule.timeSlots.single { it.time == at(hour) }.uuid

    private fun MedicationGroup.slots(morning: Int = 8, evening: Int = 20): Map<UUID?, LocalTime> = mapOf(slot(8) to at(morning), slot(20) to at(evening))

    private fun MedicationGroup.dosesOn(day: LocalDate) = timeline.dosesOn(day).map { it.scheduledFor.toLocalTime() to it.medications.single().count }

    private fun schedule(slots: Map<UUID?, LocalTime>) = MedicationGroupScheduleInput(
        type = MedicationGroupScheduleType.DAILY,
        interval = 1,
        since = since,
        weeklyDaysOfWeek = emptySet(),
        times = slots.values.toList(),
        timeSlots = slots.map { (uuid, time) -> MedicationGroupScheduleTimeInput(uuid, time) },
    )

    private suspend fun save(
        uuid: UUID?,
        slots: Map<UUID?, LocalTime>,
        count: Int,
        at: LocalDateTime = now,
        name: String = "Plan",
        of: Medicine = medicine,
        boundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
    ): UUID {
        for (each in listOf(medicine, other)) {
            if (room.medicineDao().getByUuid(each.uuid.toString()) == null) room.medicineDao().insert(each.toEntity())
        }
        return plans.saveGroup(
            uuid = uuid,
            name = name,
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = schedule(slots).copy(dayBoundary = boundary),
            medications = listOf(
                MedicationGroupMedicationInput(
                    uuid = uuid?.let { plans.getGroup(it)!!.medications.single().uuid },
                    medicineUuid = of.uuid,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                    count = count,
                ),
            ),
            now = instant(at),
        )
    }

    private suspend fun log(plan: UUID, scheduledFor: LocalDateTime, slot: UUID?) = room.medicationLogDao().insertEntry(
        MedicationLogEntryEntity(
            uuid = UUID.randomUUID().toString(),
            category = medicine.category.name,
            medicineUuid = medicine.uuid.toString(),
            applicationType = MedicationApplicationType.ORAL.name,
            doseInstructionKind = "TABLET_FRACTION",
            tabletFractionNumerator = 1,
            tabletFractionDenominator = 1,
            doseVolumeMl = null,
            doseWeightGrams = null,
            equivalentE2Mg = null,
            sourceGroupUuid = plan.toString(),
            scheduleTimeUuid = slot?.toString(),
            appliedAtEpochMillis = instant(scheduledFor).toEpochMilli(),
            scheduledForIso = scheduledFor.toString(),
        ),
    )

    private suspend fun records(): List<MedicationLogEntry> = room.medicationLogDao().getEntries()
        .map { it.toMedicationLogEntryModel(listOf(medicine, other).associateBy { each -> each.uuid.toString() }) }
        .sortedBy { it.appliedAt }

    private fun instant(at: LocalDateTime) = at.atZone(ZoneId.systemDefault()).toInstant()

    private fun restoreService() = BackupRestoreService(
        context = context,
        databaseHolder = databaseHolder,
        settingsRepository = mockk(relaxed = true),
        homeSnapshotRepository = gate,
        medicationReminderScheduler = mockk(relaxed = true),
        reminderCapabilityReconciler = mockk(relaxed = true),
        widgetAppearanceRepository = mockk(relaxed = true),
        backupCrypto = crypto,
        healthConnectCapabilityReconciler = mockk(relaxed = true),
    )
}
