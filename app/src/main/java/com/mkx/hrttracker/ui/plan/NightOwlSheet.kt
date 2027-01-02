package com.mkx.hrttracker.ui.plan

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.repository.isNextDoseUnclear
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.dosesAhead
import com.mkx.hrttracker.model.medication.instantAsOf
import com.mkx.hrttracker.model.medication.timeline
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HrtSheetScaffold
import com.mkx.hrttracker.ui.hideBottomSheet
import com.mkx.hrttracker.util.LocalDateFormatter
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.medicationDay
import com.mkx.hrttracker.util.rememberAppLocale
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit

/**
 * This with night owl turned on or off. Turned back to what is saved, the answer ([withNextDose]) is
 * undone: the weekdays it moved go back, and any the user picked stay as picked.
 */
internal fun MedicationGroupEditorUiState.withNightOwl(enabled: Boolean): MedicationGroupEditorUiState {
    val boundary = MedicationDayBoundary.fromSwitch(enabled)
    if (isArchived || boundary == medicationDayBoundary) return this
    return copy(
        medicationDayBoundary = boundary,
        countsFrom = null,
        weeklyDaysOfWeek = weeklyDaysOfWeek.mapTo(mutableSetOf()) { day -> if (day in movedWeekdays) day.plus(boundary.daysADoseMoves) else day },
        movedWeekdays = emptySet(),
    )
}

/** How many days later a dose before 04:00 is, its time kept, once days end at this. */
private val MedicationDayBoundary.daysADoseMoves: Long get() = if (endsAtFourAm) -1 else 1

/**
 * Whether the form has to ask when the next dose is: night owl is not as saved on a plan with a past,
 * and that leaves it open. It goes by the form as it is now, however it got there, so an edit after the
 * switch, or the plan's records read after it, asks as well.
 */
internal fun MedicationGroupEditorUiState.isNextDoseUnclear(now: LocalDateTime): Boolean =
    countsFrom == null && hasPast && !isArchived && !shouldFreezeMedicationGroupEditorRecordPresentation(this) &&
            savedPlan != null && medicationDayBoundary != savedPlan.schedule.dayBoundary &&
            toScheduleInput(now).isNextDoseUnclear

/**
 * This with the user's answer. A dose that [keepsTime] is of the day before to a night owl, and of the
 * next one again without it, so the days the plan counts and its weekdays move by one. One that
 * doesn't keeps its day, and nothing moves.
 */
internal fun MedicationGroupEditorUiState.withNextDose(keepsTime: Boolean): MedicationGroupEditorUiState {
    val since = checkNotNull(savedPlan).schedule.since
    if (!keepsTime) return copy(countsFrom = since)
    val days = medicationDayBoundary.daysADoseMoves
    val answered = copy(countsFrom = since.plusDays(days))
    // Weekdays the user hasn't touched follow the start, and there is nothing to move unless the form shows them.
    if (!hasUserCustomizedWeeklyDays && scheduleType != MedicationGroupScheduleType.WEEKLY) return answered
    val moved = scheduleWeekdays(LocalDateTime.MIN).mapTo(mutableSetOf()) { day -> day.plus(days) }
    return answered.copy(weeklyDaysOfWeek = moved, hasUserCustomizedWeeklyDays = true, movedWeekdays = moved)
}

/** One answer to when the next dose is: [plan] as it is saved then, and the [dose] that tells it from the other. */
internal data class NightOwlReading(
    val keepsTime: Boolean,
    val plan: MedicationGroup,
    /** The first dose the two don't share, most often the next one. */
    val dose: LocalDateTime,
    /** The last one they do share before it: on Monday to Wednesday the other Monday is days off. */
    val after: LocalDateTime?,
    /** The dose the plan has now, which the sheet offers first; else the nearest to it. */
    val isSuggested: Boolean = false,
    val isPlanned: Boolean = false,
)

/** Both answers, the earlier dose first, by the doses Preview lists for each. */
internal fun MedicationGroupEditorUiState.nightOwlReadings(
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault(),
    clockNow: Instant = now.atZone(zoneId).toInstant(),
): List<NightOwlReading> {
    fun MedicationGroup.next() = timeline.dosesAhead(SHARED_DOSES_AT_MOST + 1, now, clockNow, zoneId).map { dose -> dose.scheduledFor }
    val plans = listOf(true, false).map { keepsTime -> keepsTime to (withNextDose(keepsTime).planOnceSaved(now) ?: return emptyList()) }
    val doses = plans.map { (_, plan) -> plan.next() }
    val shared = doses[0].zip(doses[1]).takeWhile { (one, other) -> one == other }.size
    val after = doses[0].getOrNull(shared - 1)
    val readings = plans.zip(doses) { (keepsTime, plan), next ->
        NightOwlReading(keepsTime, plan, next.getOrNull(shared) ?: return emptyList(), after)
    }.sortedBy(NightOwlReading::dose)
    val saved = checkNotNull(savedPlan)
    val planned = saved.next().firstOrNull { at -> after == null || at.isAfter(after) }
    fun NightOwlReading.isPlanned() = saved.timeline.dosesAt(dose).any()
    val suggested = readings.firstOrNull { reading -> reading.dose == planned }
        ?: readings.firstOrNull { reading -> reading.isPlanned() }
        ?: readings.minBy { reading -> planned?.let { Duration.between(it, reading.dose).abs() } ?: Duration.ZERO }
    return readings.map { reading ->
        if (reading === suggested) reading.copy(isSuggested = true, isPlanned = reading.isPlanned()) else reading
    }
}

/** Two plans a day apart share doses only on weekdays in a row, and a week has seven. */
private const val SHARED_DOSES_AT_MOST = 7

/** A medication day on the sheet's timeline, from its start to its end, and its doses. */
internal data class NightOwlDay(
    val day: LocalDate,
    val from: LocalDateTime,
    val to: LocalDateTime,
    val passed: List<LocalDateTime>,
    val ahead: List<LocalDateTime>,
) {
    /** When the calendar date turns within it: what follows are the small hours a night owl adds. */
    val midnight: LocalDateTime get() = day.plusDays(1).atStartOfDay()
}

/**
 * The days both answers show: today, that of the last dose they share, each one's first own and the
 * day after, and yesterday where that is few.
 */
internal fun List<NightOwlReading>.timelineDays(now: LocalDateTime): List<LocalDate> {
    fun NightOwlReading.dayOf(at: LocalDateTime) = medicationDay(at, plan.dayBoundaryAt(at))
    val today = first().plan.timeline.dayUnderWay(now)
    val doseDays = map { reading -> reading.dayOf(reading.dose) }
    val days = (doseDays + listOfNotNull(today, first().run { after?.let(::dayOf) }, doseDays.max().plusDays(1))).toSortedSet()
    return (if (days.size < 4) days + today.minusDays(1) else days).sorted()
}

internal fun NightOwlReading.timelineOf(
    days: List<LocalDate>,
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault(),
    clockNow: Instant = now.atZone(zoneId).toInstant(),
): List<NightOwlDay> {
    val moment = now.instantAsOf(clockNow, zoneId)
    return days.map { day ->
        val from = plan.timeline.endOf(day.minusDays(1))
        val to = plan.timeline.endOf(day)
        val (passed, ahead) = plan.timeline.dosesBetween(from, to).map { dose -> dose.scheduledFor }
            .partition { at -> at.atZone(zoneId).toInstant().isBefore(moment) }
        NightOwlDay(day, from, to, passed, ahead)
    }
}

/** Asks when the next dose is, once night owl is turned on or off and that leaves it open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NightOwlSheet(
    readings: List<NightOwlReading>,
    now: LocalDateTime,
    zoneId: ZoneId,
    clockNow: Instant,
    turnsOn: Boolean,
    dateFormatter: LocalDateFormatter,
    timeFormatter: DateTimeFormatter,
    onAnswer: (keepsTime: Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    if (readings.isEmpty()) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var keepsTime by rememberSaveable { mutableStateOf(readings.first(NightOwlReading::isSuggested).keepsTime) }
    val days = remember(readings, now) { readings.timelineDays(now) }

    HrtSheetScaffold(
        title = readings.first().after?.let { after ->
            stringResource(R.string.group_night_owl_dose_after_title, dateTimeText(after, dateFormatter, timeFormatter))
        } ?: stringResource(R.string.group_night_owl_next_dose_title),
        sheetState = sheetState,
        confirmButtonText = stringResource(if (turnsOn) R.string.group_night_owl_turn_on else R.string.group_night_owl_turn_off),
        onDismissRequest = onCancel,
        onCloseClick = { hideBottomSheet(scope, sheetState, onCancel) },
        fillAvailableHeight = false,
        isSaving = false,
        onConfirm = { hideBottomSheet(scope, sheetState) { onAnswer(keepsTime) } },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.list_segment_gap)),
        ) {
            readings.forEachIndexed { index, reading ->
                val isSelected = reading.keepsTime == keepsTime
                EditorSegmentedListItem(
                    index = index,
                    count = readings.size,
                    onClick = { keepsTime = reading.keepsTime },
                    modifier = Modifier.semantics {
                        role = Role.RadioButton
                        selected = isSelected
                    },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = upcomingDoseDayLabel(reading.dose, now, reading.plan.schedule.dayBoundary, dateFormatter),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = reading.whenText(now, dateFormatter, timeFormatter),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            // The row takes the tap and says it is selected.
                            RadioButton(selected = isSelected, onClick = null, modifier = Modifier.padding(start = 12.dp))
                        }
                        NightOwlTimeline(
                            days = remember(reading, days, now, zoneId, clockNow) { reading.timelineOf(days, now, zoneId, clockNow) },
                            now = now,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun dateTimeText(at: LocalDateTime, dateFormatter: LocalDateFormatter, timeFormatter: DateTimeFormatter): String =
    stringResource(R.string.group_night_owl_next_dose_at, dateFormatter(at.toLocalDate()), at.format(timeFormatter))

/** Its date and time. Only the time where the row's title is that date, or today. */
@Composable
private fun NightOwlReading.whenText(
    now: LocalDateTime,
    dateFormatter: LocalDateFormatter,
    timeFormatter: DateTimeFormatter,
): String {
    val day = upcomingDoseDay(dose, now, plan.schedule.dayBoundary)
    val at = if (day.isNight || day.daysAway == 1L) dateTimeText(dose, dateFormatter, timeFormatter) else dose.format(timeFormatter)
    return if (isPlanned) stringResource(R.string.group_night_owl_next_dose_planned, at) else at
}

/**
 * A bar for each of [days], as long as the day is, the small hours a night owl adds to it darker. A line
 * with a triangle under it is a dose, one that has been in gray, and the one that says so is now. It
 * only draws what the row already says.
 */
@Composable
private fun NightOwlTimeline(days: List<NightOwlDay>, now: LocalDateTime) {
    val colors = MaterialTheme.colorScheme
    val locale = rememberAppLocale()
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = colors.onSurfaceVariant)
    val nowStyle = MaterialTheme.typography.labelMedium.copy(color = colors.tertiary, fontWeight = FontWeight.SemiBold)
    val todayText = stringResource(R.string.plan_group_upcoming_today)
    val nowText = stringResource(R.string.group_schedule_start_now)
    val textHeight = with(LocalDensity.current) { measurer.measure(nowText, nowStyle).size.height.toDp() }
    val today = days.first { day -> day.to.isAfter(now) }.day

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(textHeight * 2 + BAR_TOP_GAP + BAR_HEIGHT + NOW_GAP)
            .clearAndSetSemantics {},
    ) {
        val barTop = (textHeight + BAR_TOP_GAP).toPx()
        val barBottom = barTop + BAR_HEIGHT.toPx()
        val gaps = days.zipWithNext { day, next -> if (next.day == day.day.plusDays(1)) 2.dp.toPx() else SKIP_WIDTH.toPx() }
        fun minutes(from: LocalDateTime, to: LocalDateTime) = ChronoUnit.MINUTES.between(from, to).toFloat()
        val scale = (size.width - gaps.sum()) / days.sumOf { day -> minutes(day.from, day.to).toDouble() }.toFloat()
        fun drawCentered(text: TextLayoutResult, x: Float, top: Float) =
            drawText(text, topLeft = Offset((x - text.size.width / 2f).coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f)), top))

        var left = 0f
        days.forEachIndexed { index, day ->
            val width = minutes(day.from, day.to) * scale
            fun xOf(at: LocalDateTime) = left + minutes(day.from, at) * scale
            val name = if (day.day == today) todayText else "${day.day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)} ${day.day.dayOfMonth}"
            drawCentered(
                measurer.measure(name, labelStyle, TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = width.toInt().coerceAtLeast(0))),
                x = left + width / 2,
                top = 0f,
            )
            val bar = Rect(left, barTop, left + width, barBottom)
            clipPath(Path().apply { addRoundRect(RoundRect(bar, CornerRadius(4.dp.toPx()))) }) {
                drawRect(colors.surfaceContainerHighest, bar.topLeft, bar.size)
                if (day.to.isAfter(day.midnight)) {
                    val tail = xOf(maxOf(day.midnight, day.from))
                    drawRect(colors.primary.copy(alpha = 0.2f), Offset(tail, barTop), Size(bar.right - tail, bar.height))
                }
            }
            (day.passed.map { at -> at to colors.outline } + day.ahead.map { at -> at to colors.primary }).forEach { (at, color) ->
                val line = 3.dp.toPx()
                val x = xOf(at).coerceIn(left + line, maxOf(left + line, left + width - line))
                drawRoundRect(color, Offset(x - line / 2, barTop), Size(line, bar.height), CornerRadius(line / 2))
                val half = 4.dp.toPx()
                val top = barBottom + 1.dp.toPx()
                drawPath(Path().apply { moveTo(x, top); lineTo(x + half, top + 5.dp.toPx()); lineTo(x - half, top + 5.dp.toPx()); close() }, color)
            }
            if (day.day == today) {
                val line = 2.dp.toPx()
                val x = xOf(maxOf(now, day.from)).coerceIn(line / 2, size.width - line / 2)
                drawRoundRect(colors.tertiary, Offset(x - line / 2, barTop - 3.dp.toPx()), Size(line, bar.height + 9.dp.toPx()), CornerRadius(line / 2))
                drawCentered(measurer.measure(nowText, nowStyle), x, barBottom + NOW_GAP.toPx())
            }
            left += width
            gaps.getOrNull(index)?.let { gap ->
                if (gap > 2.dp.toPx()) {
                    repeat(3) { dot ->
                        drawCircle(colors.onSurfaceVariant, 1.dp.toPx(), Offset(left + gap / 2 + (dot - 1) * 4.dp.toPx(), bar.center.y))
                    }
                }
                left += gap
            }
        }
    }
}

private val BAR_HEIGHT = 22.dp
private val BAR_TOP_GAP = 4.dp

/** Under the bars, for the triangles. */
private val NOW_GAP = 8.dp

/** Between days with others left out. */
private val SKIP_WIDTH = 24.dp
