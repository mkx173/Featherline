package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.data.repository.MedicationGroupMedicationInput
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleInput
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleTimeInput
import com.mkx.hrttracker.data.repository.changedBy
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.medicationDayStart
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

/** What a plan asks for after night owl was turned on or off goes by where it ended up, not by the saves that led there. */
class NightOwlOrderTest {
    private val monday = LocalDate.of(2026, 11, 2)
    private val tablet = testMedicationGroupMedication(uuid = UUID(2, 1), medicine = testMedicine(), count = 1)
    private val types = listOf(emptySet(), setOf(DayOfWeek.MONDAY), setOf(DayOfWeek.SUNDAY), setOf(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY))
    private val times = listOf("00:30", "22:00").map(LocalTime::parse)
    private val MedicationDayBoundary.other get() = MedicationDayBoundary.fromSwitch(!endsAtFourAm)

    private fun plan(ending: MedicationDayBoundary, time: LocalTime, weekdays: Set<DayOfWeek>, interval: Int) = MedicationGroup(
        uuid = UUID(1, 1), name = "Plan", medications = listOf(tablet), notificationsEnabled = true, createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
        schedule = MedicationGroupSchedule(
            type = if (weekdays.isEmpty()) MedicationGroupScheduleType.DAILY else MedicationGroupScheduleType.WEEKLY, interval = interval, since = monday,
            weeklyDaysOfWeek = weekdays, times = listOf(time), dayBoundary = ending,
            timeSlots = listOf(MedicationGroupScheduleTime(UUID(3, 0), time, medicationDayStart(monday, ending))),
        ),
    )

    /** As the form saves it: its weekdays move along with the switch. */
    private fun MedicationGroup.saved(
        at: LocalDateTime, ending: MedicationDayBoundary = schedule.dayBoundary, time: LocalTime = schedule.times.single(), interval: Int = schedule.interval, added: DayOfWeek? = null,
    ) = changedBy(
        MedicationGroupScheduleInput(
            schedule.type, interval, firstSchedule.since,
            schedule.weeklyDaysOfWeek.mapTo(mutableSetOf()) { it.plus(schedule.daysMovedBy(ending)) } + listOfNotNull(added),
            listOf(time), listOf(MedicationGroupScheduleTimeInput(schedule.timeSlots.single().uuid, time)), dayBoundary = ending,
        ),
        listOf(MedicationGroupMedicationInput(tablet.uuid, tablet.medicineUuid, tablet.applicationType, tablet.doseInstruction, tablet.count)), emptyList(), at,
    )

    private fun MedicationGroup.next(from: LocalDateTime) = timeline.dosesFrom(from).take(6).map { it.scheduledFor }.toList()

    private fun forEachPlan(check: (String, MedicationGroup, LocalDateTime) -> Unit) {
        for (ending in MedicationDayBoundary.entries) for (weekdays in types) for (time in times) for (interval in 1..3) for (day in 15L..28L) {
            check("$ending $weekdays $time every $interval, day $day", plan(ending, time, weekdays, interval), monday.plusDays(day).atTime(12, 0))
        }
    }

    /** Collected, so one run shows how many cases there are of a kind. */
    private fun report(name: String, total: Int, wrong: List<String>) =
        assertEquals("$name: ${wrong.size} of $total wrong\n${wrong.take(6).joinToString("\n")}\n", 0, wrong.size)

    @Test
    fun undoneMinutesLater_withAnotherEdit_itLeavesNoTrace() {
        var total = 0
        val wrong = mutableListOf<String>()
        forEachPlan { case, plan, now ->
            val own = plan.schedule.dayBoundary
            for (time in times) for (interval in 1..3) for (added in listOf(null, DayOfWeek.WEDNESDAY).filter { it == null || plan.schedule.weeklyDaysOfWeek.isNotEmpty() }) {
                val direct = plan.saved(now.plusMinutes(5), time = time, interval = interval, added = added)
                val undone = plan.saved(now, ending = own.other).saved(now.plusMinutes(5), ending = own, time = time, interval = interval, added = added)
                total++
                if (direct.next(now) != undone.next(now)) wrong += "$case -> $time every $interval +$added: ${direct.next(now).take(3)} but ${undone.next(now).take(3)}"
            }
        }
        report("undone", total, wrong)
    }

    @Test
    fun undoneMinutesLater_withTheTimeMovedThereAndBack_itLeavesNoTrace() {
        var total = 0
        val wrong = mutableListOf<String>()
        forEachPlan { case, plan, now ->
            val own = plan.schedule.dayBoundary
            for (time in times) {
                val undone = plan.saved(now, ending = own.other, time = time).saved(now.plusMinutes(5), ending = own, time = plan.schedule.times.single())
                // A weekly plan's weekdays show on the form, which goes by the plan it opened on.
                if (plan.schedule.weeklyDaysOfWeek != undone.schedule.weeklyDaysOfWeek) continue
                total++
                if (plan.next(now) != undone.next(now)) wrong += "$case via $time: ${plan.next(now).take(3)} but ${undone.next(now).take(3)}"
            }
        }
        report("there and back", total, wrong)
    }

    @Test
    fun anotherIntervalWithTheSwitchOrAfterItIsTheSame() {
        var total = 0
        val wrong = mutableListOf<String>()
        forEachPlan { case, plan, now ->
            val other = plan.schedule.dayBoundary.other
            for (interval in 1..3) for (later in listOf(5L, 60 * 24, 60 * 24 * 9)) {
                val at = now.plusMinutes(later)
                val together = plan.saved(now, ending = other, interval = interval).next(at)
                val after = plan.saved(now, ending = other).saved(at, interval = interval).next(at)
                val before = plan.saved(now.minusDays(1), interval = interval).saved(now, ending = other).next(at)
                total++
                if (setOf(together, after, before).size > 1) wrong += "$case -> every $interval, $later min: ${together.take(2)}, after ${after.take(2)}, before ${before.take(2)}"
            }
        }
        report("interval", total, wrong)
    }

    @Test
    fun aloneItMovesNoDoseOfTheSmallHours() {
        var total = 0
        val wrong = mutableListOf<String>()
        forEachPlan { case, plan, now ->
            if (plan.schedule.times.single() == times[0]) {
                val switched = plan.saved(now, ending = plan.schedule.dayBoundary.other)
                total++
                if (plan.next(now) != switched.next(now)) wrong += "$case: ${plan.next(now).take(3)} but ${switched.next(now).take(3)}"
            }
        }
        report("alone", total, wrong)
    }
}
