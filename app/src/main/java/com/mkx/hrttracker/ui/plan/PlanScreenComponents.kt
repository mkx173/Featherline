package com.mkx.hrttracker.ui.plan

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.PatchStatus
import com.mkx.hrttracker.model.medication.PlanDaySchedule
import com.mkx.hrttracker.model.medication.PlanDayScheduleEntry
import com.mkx.hrttracker.model.medication.dayBoundary
import com.mkx.hrttracker.model.medication.formatSummary
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HrtPill
import com.mkx.hrttracker.ui.components.HrtPillSize
import com.mkx.hrttracker.ui.components.SupportMessageListItem
import com.mkx.hrttracker.ui.components.exemptFromPagerSwipe
import com.mkx.hrttracker.ui.history.HistoryEntryGroupHeader
import com.mkx.hrttracker.ui.medication.MedicationApplicationIcon
import com.mkx.hrttracker.ui.medication.MedicationLogScheduleOffset
import com.mkx.hrttracker.ui.medication.doseInstructionSummary
import com.mkx.hrttracker.ui.medication.medicationEntrySupportingText
import com.mkx.hrttracker.ui.medication.medicationEntryTitle
import com.mkx.hrttracker.ui.medication.medicationLogScheduleOffset
import com.mkx.hrttracker.ui.medication.medicationRouteLabel
import com.mkx.hrttracker.ui.medication.patchTimeText
import com.mkx.hrttracker.ui.medication.patchWearDurationText
import com.mkx.hrttracker.util.displayZoneOf
import com.mkx.hrttracker.util.LocalDateFormatter
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.ui.theme.rememberMedicationGroupColorScheme
import com.mkx.hrttracker.util.appliedAtAsLocalDateTime
import com.mkx.hrttracker.util.dateLabelFormatter
import com.mkx.hrttracker.util.isCrossZone
import com.mkx.hrttracker.util.labelRes
import com.mkx.hrttracker.util.localizedShortTimeFormatter
import com.mkx.hrttracker.util.MedicationDayTimeLabel
import com.mkx.hrttracker.util.isPastMidnight
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.medicationDay
import com.mkx.hrttracker.util.medicationDayTimeText
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

internal val SelectedDayRowIndicatorSlotSize = 14.dp
internal val SelectedDayCrossZoneIndicatorGlyphSize = 13.dp

@Composable
private fun SelectedDayCrossZoneIndicatorIcon(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(SelectedDayRowIndicatorSlotSize),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Public,
            contentDescription = stringResource(R.string.cross_timezone_entry_indicator),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(SelectedDayCrossZoneIndicatorGlyphSize),
        )
    }
}

/**
 * Memoizes the sorted selected-day rows: building them does a per-unplanned-entry
 * time-zone conversion plus a sort, and the lazy interval builder below re-executes on
 * every recomposition of the host LazyColumn's content, not just when the schedule
 * changes — so callers compute the rows here, in composable scope, and pass them in.
 */
@Composable
internal fun rememberSelectedDayRows(
    daySchedule: PlanDaySchedule,
    groupsByUuid: Map<UUID, MedicationGroup>,
): List<SelectedDayRowModel> {
    return remember(daySchedule, groupsByUuid) { selectedDayRows(daySchedule, groupsByUuid) }
}

internal fun LazyListScope.selectedDaySectionItems(
    date: LocalDate,
    today: LocalDate,
    overallStatus: PlanCalendarDayStatus,
    hasMissedDose: Boolean,
    rows: List<SelectedDayRowModel>,
    appLocale: Locale,
    timeFormatter: DateTimeFormatter,
    onScheduledClick: (PlanDayScheduleEntry) -> Unit,
    onUnplannedClick: (MedicationLogEntry) -> Unit,
    // The patches worn on the day, on top; not counted in the day's done and total.
    wearing: List<PatchFacts> = emptyList(),
    now: LocalDateTime = LocalDateTime.now(),
    // The instant of [now], to the second; else [now]'s, which picks the first pass of an hour
    // that repeats.
    clockNow: Instant? = null,
    groupsByUuid: Map<UUID, MedicationGroup> = emptyMap(),
    dateFormatter: LocalDateFormatter = { it.toString() },
    onWearingClick: (PatchFacts) -> Unit = { },
) {
    val scheduledRows = rows.filterIsInstance<SelectedDayRowModel.Scheduled>()
    val scheduledCount = scheduledRows.size
    val completedScheduledCount = scheduledRows.count { it.entry.isFulfilled }
    val offPlanCount = rows.size - scheduledCount
    // One row per patch: a worn patch's own record row folds into its Wearing row (counts keep it).
    val folded = foldedPatchRows(wearing, rows)
    val foldedRows = folded.values.toSet()
    val shownRows = rows.filterNot(foldedRows::contains)
    val countLabel = selectedDayHeaderCountLabel(
        date = date,
        today = today,
        completedScheduledCount = completedScheduledCount,
        scheduledCount = scheduledCount,
        offPlanCount = offPlanCount
    )

    item(
        key = "selected-day-header",
        contentType = "selected-day-header"
    ) {
        HistoryEntryGroupHeader(
            date = date,
            today = today,
            dayStatus = overallStatus,
            hasMissedDose = hasMissedDose,
            hasOffPlanRecord = offPlanCount > 0,
            countLabel = countLabel,
            appLocale = appLocale,
            modifier = Modifier.padding(top = 4.dp)
        )
    }

    wearing.forEachIndexed { index, patch ->
        item(
            key = "selected-day-wearing-${patch.record.uuid}",
            contentType = "selected-day-row"
        ) {
            Column(modifier = Modifier.testTag("plan_day_row")) {
                Spacer(
                    modifier = Modifier.height(
                        dimensionResource(if (index == 0) R.dimen.padding_xsmall else R.dimen.list_segment_gap)
                    )
                )
                PlanWearingRow(
                    patch = patch,
                    date = date,
                    now = now,
                    clockNow = clockNow,
                    groupColorKey = patch.record.sourceGroupUuid?.let(groupsByUuid::get)?.colorKey,
                    index = index,
                    itemCount = wearing.size + shownRows.size,
                    putOn = folded[patch.record.uuid],
                    appLocale = appLocale,
                    timeFormatter = timeFormatter,
                    dateFormatter = dateFormatter,
                    onClick = { onWearingClick(patch) },
                )
            }
        }
    }

    if (shownRows.isEmpty() && wearing.isEmpty()) {
        item(
            key = "selected-day-empty",
            contentType = "selected-day-empty"
        ) {
            Column {
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_xsmall)))
                SupportMessageListItem(
                    text = stringResource(R.string.plan_selected_day_records_empty),
                    painter = painterResource(R.drawable.ic_info),
                )
            }
        }
    } else {
        shownRows.forEachIndexed { rowIndex, row ->
            val index = wearing.size + rowIndex
            item(
                key = selectedDayRowKey(row),
                contentType = "selected-day-row"
            ) {
                Column(modifier = Modifier.testTag("plan_day_row")) {
                    Spacer(
                        modifier = Modifier.height(
                            dimensionResource(
                                if (index == 0) {
                                    R.dimen.padding_xsmall
                                } else {
                                    R.dimen.list_segment_gap
                                }
                            )
                        )
                    )
                    when (row) {
                        is SelectedDayRowModel.Scheduled -> {
                            SelectedDayRow(
                                date = date,
                                today = today,
                                row = row,
                                index = index,
                                itemCount = wearing.size + shownRows.size,
                                timeFormatter = timeFormatter,
                                onClick = { onScheduledClick(row.entry) }
                            )
                        }

                        is SelectedDayRowModel.Unplanned -> {
                            SelectedDayRow(
                                date = date,
                                today = today,
                                row = row,
                                index = index,
                                itemCount = wearing.size + shownRows.size,
                                timeFormatter = timeFormatter,
                                onClick = { onUnplannedClick(row.entry) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The worn patch each folded record row belongs to: an off-plan record of the patch, or a fulfilled plan slot
 * once every record fulfilling it is a worn patch (a slot still short of patches keeps its own row).
 */
internal fun foldedPatchRows(
    wearing: List<PatchFacts>,
    rows: List<SelectedDayRowModel>,
): Map<UUID, SelectedDayRowModel> {
    val worn = wearing.mapTo(HashSet()) { it.record.uuid }
    return buildMap {
        rows.forEach { row ->
            when (row) {
                is SelectedDayRowModel.Scheduled -> {
                    val ids = row.entry.fulfillingEntryUuids
                    if (row.entry.isFulfilled && ids.isNotEmpty() && worn.containsAll(ids)) ids.forEach { put(it, row) }
                }
                is SelectedDayRowModel.Unplanned -> if (row.entry.uuid in worn) put(row.entry.uuid, row)
            }
        }
    }
}

/**
 * A patch worn on the day: "Wearing · until Wed 08:00", or "Removed" and when, once it is off. On the day it
 * went on, [putOn] is its folded record row: the line reads "Put on 08:02", with the plan's done check.
 */
@Composable
private fun PlanWearingRow(
    patch: PatchFacts,
    date: LocalDate,
    now: LocalDateTime,
    clockNow: Instant?,
    groupColorKey: MedicationGroupColorKey?,
    index: Int,
    itemCount: Int,
    putOn: SelectedDayRowModel?,
    appLocale: Locale,
    timeFormatter: DateTimeFormatter,
    dateFormatter: LocalDateFormatter,
    onClick: () -> Unit,
) {
    val record = patch.record
    val deviceZone = ZoneId.systemDefault()
    val status = patch.statusAt(clockNow ?: now.atZone(deviceZone).toInstant())
    // Its times on the clock it was put on by, as its record's row reads them (wornOnDay's days).
    val zone = displayZoneOf(record, deviceZone)
    val timeText = { at: Instant ->
        patchTimeText(LocalDateTime.ofInstant(at, zone), date, appLocale, timeFormatter, dateFormatter)
    }
    val (valueText, keyText) = when (status) {
        is PatchStatus.Wearing -> stringResource(R.string.patch_status_wearing) to (
            status.until?.let { until -> stringResource(R.string.patch_status_until, timeText(until)) }
                ?: stringResource(R.string.patch_status_until_removed)
            )
        is PatchStatus.RemovedAutomatically -> stringResource(R.string.patch_status_removed) to timeText(status.at)
        is PatchStatus.RemovedManually -> stringResource(R.string.patch_status_removed) to timeText(status.at)
    }
    EditorSegmentedListItem(
        index = index,
        count = itemCount,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SelectedDayMedicationIconSurface(
                state = SelectedDayRowState.PLANNED,
                medicine = record.medicine,
                applicationType = record.applicationType,
                colorScheme = rememberMedicationGroupColorScheme(colorKey = groupColorKey),
                iconRes = R.drawable.ic_sticker,
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = medicationEntryTitle(record.medicine, record.applicationType),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .weight(1f)
                            .alignByBaseline(),
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val supporting = if (putOn == null) {
                        AnnotatedString(
                            medicationEntrySupportingText(
                                medicine = record.medicine,
                                doseInstruction = record.doseInstruction,
                                applicationType = record.applicationType,
                                count = record.count,
                                doseAmountDelta = record.doseAmountDelta,
                            )
                        )
                    } else {
                        val putOnText = stringResource(R.string.patch_put_on, timeText(record.appliedAt))
                        val doseText = record.medicine?.let {
                            doseInstructionSummary(it, record.doseInstruction, record.count, record.doseAmountDelta)
                        }
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)) {
                                if (putOn is SelectedDayRowModel.Scheduled) appendInlineContent(PUT_ON_CHECK, "✓")
                                append(putOnText)
                            }
                            doseText?.let { append(" · "); append(it) }
                        }
                    }
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        inlineContent = putOnCheckContent,
                        modifier = Modifier
                            .weight(1f)
                            .alignByBaseline(),
                    )
                    Text(
                        text = keyText.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline()
                    )
                }
            }
        }
    }
}

private const val PUT_ON_CHECK = "put-on-check"

// The plan's done check before "Put on 08:02", in the line's primary color.
private val putOnCheckContent = mapOf(
    PUT_ON_CHECK to InlineTextContent(Placeholder(1.5.em, 1.2.em, PlaceholderVerticalAlign.TextCenter)) {
        Icon(
            painter = painterResource(R.drawable.ic_check),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 4.dp).fillMaxSize(),
        )
    }
)

@Composable
private fun SelectedDayRow(
    date: LocalDate,
    today: LocalDate,
    row: SelectedDayRowModel,
    index: Int,
    itemCount: Int,
    timeFormatter: DateTimeFormatter,
    onClick: () -> Unit
) {
    val rowColorScheme = rememberMedicationGroupColorScheme(colorKey = row.groupColorKey)
    val rowState = when (row) {
        is SelectedDayRowModel.Scheduled -> selectedDayScheduledRowState(date, today, row.entry)
        is SelectedDayRowModel.Unplanned -> SelectedDayRowState.MANUAL
    }
    val labelText = when (rowState) {
        SelectedDayRowState.LOGGED -> stringResource(R.string.plan_schedule_entry_logged)
        SelectedDayRowState.DUE -> stringResource(R.string.plan_schedule_entry_due_soon)
        SelectedDayRowState.PAST_DUE -> stringResource(R.string.plan_schedule_entry_past_due)
        SelectedDayRowState.MISSED -> stringResource(R.string.plan_schedule_entry_missed)
        SelectedDayRowState.PLANNED -> stringResource(R.string.plan_schedule_entry_planned)
        SelectedDayRowState.MANUAL -> stringResource(R.string.plan_entry_label_manual)
    }
    val outsideScheduleWindowLoggedAt = when (row) {
        is SelectedDayRowModel.Scheduled -> if (!row.entry.isFulfilled) {
            row.entry.outsideScheduleWindowLoggedAt
        } else {
            null
        }

        is SelectedDayRowModel.Unplanned -> null
    }
    val displayedLoggedAt = when (row) {
        is SelectedDayRowModel.Scheduled -> row.entry.loggedAt ?: outsideScheduleWindowLoggedAt
        is SelectedDayRowModel.Unplanned -> null
    }
    val loggedDayOffsetText = when (row) {
        is SelectedDayRowModel.Scheduled -> if (displayedLoggedAt != null) {
            selectedDayLoggedDayOffsetDays(
                scheduledDate = date,
                loggedAt = displayedLoggedAt,
                boundary = row.dayBoundary,
            )?.let { dayOffset ->
                val absoluteDayOffset = kotlin.math.abs(dayOffset).toInt()
                stringResource(
                    if (dayOffset > 0) {
                        R.string.plan_schedule_entry_logged_day_offset_later
                    } else {
                        R.string.plan_schedule_entry_logged_day_offset_earlier
                    },
                    absoluteDayOffset
                )
            }
        } else {
            null
        }

        is SelectedDayRowModel.Unplanned -> null
    }
    val scheduleOffsetText = selectedDayRowScheduleOffset(row, displayedLoggedAt)
        ?.let { offset -> stringResource(offset.labelRes, offset.value) }
    val labelDisplayText = if (scheduleOffsetText == null) {
        labelText.uppercase()
    } else {
        "${labelText.uppercase()} $scheduleOffsetText"
    }
    val labelColor = when (rowState) {
        SelectedDayRowState.LOGGED -> MaterialTheme.colorScheme.primary
        SelectedDayRowState.DUE -> MaterialTheme.colorScheme.tertiary
        SelectedDayRowState.PAST_DUE,
        SelectedDayRowState.MISSED,
        SelectedDayRowState.PLANNED,
        SelectedDayRowState.MANUAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val supportingText = medicationEntrySupportingText(
        medicine = row.medicine,
        doseInstruction = row.doseInstruction,
        applicationType = row.applicationType,
        count = row.medicationCount,
        doseAmountDelta = row.doseAmountDelta,
        showsPatchWear = true,
        patchWearHours = row.patchWearHours,
    )
    val timeLabel = when (row) {
        is SelectedDayRowModel.Scheduled -> if (displayedLoggedAt != null) {
            selectedDayLoggedTimeLabel(
                loggedAt = displayedLoggedAt,
                fallbackScheduledTime = row.entry.scheduledTime,
                timeFormatter = timeFormatter,
                loggedDayOffsetText = loggedDayOffsetText
            )
        } else {
            medicationDayTimeText(LocalContext.current, row.entry.scheduledFor, date, row.dayBoundary, timeFormatter)
        }

        is SelectedDayRowModel.Unplanned -> medicationDayTimeText(LocalContext.current, row.sortTime, date, row.dayBoundary, timeFormatter)
    }
    val timeLabelIsPastMidnight = row.dayBoundary.isPastMidnight(
        when (row) {
            is SelectedDayRowModel.Scheduled -> displayedLoggedAt ?: row.entry.scheduledFor
            is SelectedDayRowModel.Unplanned -> row.sortTime
        }.toLocalTime()
    )
    val isCrossZoneRow = when (row) {
        is SelectedDayRowModel.Unplanned -> isCrossZone(row.entry)
        is SelectedDayRowModel.Scheduled -> row.entry.isLastFulfillingEntryCrossZone
    }
    val titleText = medicationEntryTitle(row.medicine, row.applicationType)

    EditorSegmentedListItem(
        index = index,
        count = itemCount,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SelectedDayMedicationIconSurface(
                state = rowState,
                medicine = row.medicine,
                applicationType = row.applicationType,
                colorScheme = rowColorScheme,
                showUnreadLoggedBadge = outsideScheduleWindowLoggedAt != null
            )
            Column(
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .weight(1f)
                            .alignByBaseline(),
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    MedicationDayTimeLabel(
                        text = timeLabel,
                        isPastMidnight = timeLabelIsPastMidnight,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier
                            .alignByBaseline()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = supportingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .alignByBaseline(),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isCrossZoneRow) {
                            SelectedDayCrossZoneIndicatorIcon()
                        }
                        Text(
                            text = labelDisplayText,
                            style = MaterialTheme.typography.labelMedium,
                            color = labelColor,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            modifier = Modifier
                                .alignByBaseline()
                        )
                    }
                }
            }
        }
    }
}

internal fun selectedDayRows(
    daySchedule: PlanDaySchedule,
    groupsByUuid: Map<UUID, MedicationGroup>,
): List<SelectedDayRowModel> {
    return buildList {
        addAll(
            daySchedule.scheduledEntries.map { entry ->
                SelectedDayRowModel.Scheduled(entry)
            }
        )
        addAll(
            daySchedule.unplannedEntries.map { entry ->
                SelectedDayRowModel.Unplanned(
                    entry = entry,
                    sortTime = appliedAtAsLocalDateTime(entry),
                    dayBoundary = entry.dayBoundary(groupsByUuid),
                )
            }
        )
    }.sortedWith(selectedDayRowComparator)
}

private fun selectedDayRowKey(row: SelectedDayRowModel): String {
    return when (row) {
        is SelectedDayRowModel.Scheduled -> {
            "selected-day-scheduled-" +
                    "${row.entry.groupUuid}-" +
                    "${row.entry.scheduleTimeUuid}-" +
                    "${row.entry.scheduledFor}-" +
                    "${row.entry.medication.uuid}"
        }

        is SelectedDayRowModel.Unplanned -> "selected-day-unplanned-${row.entry.uuid}"
    }
}

internal fun selectedDayLoggedDayOffsetDays(
    scheduledDate: LocalDate,
    loggedAt: LocalDateTime?,
    boundary: MedicationDayBoundary,
): Long? {
    val loggedDate = loggedAt?.let { medicationDay(it, boundary) } ?: return null
    val dayOffset = ChronoUnit.DAYS.between(scheduledDate, loggedDate)
    if (dayOffset == 0L) {
        return null
    }

    return dayOffset
}

internal fun selectedDayLoggedTimeLabel(
    loggedAt: LocalDateTime?,
    fallbackScheduledTime: LocalTime,
    timeFormatter: DateTimeFormatter,
    loggedDayOffsetText: String?
): String {
    val loggedTimeText = loggedAt?.format(timeFormatter)
        ?: fallbackScheduledTime.format(timeFormatter)
    return if (loggedDayOffsetText == null) {
        loggedTimeText
    } else {
        "$loggedTimeText ($loggedDayOffsetText)"
    }
}

/**
 * A selected-day row's "N h later/earlier" label: real minutes, as on Home, to the log the row
 * shows at [displayedLoggedAt]; none for an unlogged or off-plan row.
 */
internal fun selectedDayRowScheduleOffset(
    row: SelectedDayRowModel,
    displayedLoggedAt: LocalDateTime?,
): MedicationLogScheduleOffset? = when (row) {
    is SelectedDayRowModel.Scheduled -> row.entry.loggedOffsetMinutes
        ?.takeIf { displayedLoggedAt != null }
        ?.let(::selectedDayScheduleOffset)

    is SelectedDayRowModel.Unplanned -> null
}

/** The label for a logged row's real-minute offset (scheduleOffsetMinutes), or null inside the hour. */
internal fun selectedDayScheduleOffset(deltaMinutes: Long): MedicationLogScheduleOffset? {
    if (kotlin.math.abs(deltaMinutes) < MINUTES_PER_HOUR) {
        return null
    }
    return medicationLogScheduleOffset(deltaMinutes)
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun RegimenGroupCard(
    group: MedicationGroup,
    remindersEnabled: Boolean,
    hasNotificationAccess: Boolean,
    appLocale: Locale,
    dateFormatter: (LocalDate) -> String,
    timeFormatter: DateTimeFormatter,
    upcomingOccurrences: List<LocalDateTime>,
    onClick: () -> Unit,
    index: Int? = null,
    itemCount: Int? = null,
    selected: Boolean = false,
    showNotificationIcon: Boolean = true,
    showChevron: Boolean = true,
    showUpcomingSection: Boolean = true,
    showStartDate: Boolean = true,
    firstDayOfWeek: DayOfWeek,
    metadataRows: List<RegimenGroupCardMetadata> = emptyList(),
    /** Names [upcomingOccurrences]' days: today and tomorrow as the plan counts them. */
    now: LocalDateTime = LocalDateTime.now(),
) {
    val groupColorScheme = rememberMedicationGroupColorScheme(colorKey = group.colorKey)
    val groupStartDate = remember(group.schedule.since, dateFormatter) {
        dateFormatter(group.schedule.since)
    }
    val grouStartDateText = stringResource(
        R.string.group_schedule_since_summary,
        groupStartDate,
    )

    EditorSegmentedListItem(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        index = index,
        count = itemCount,
        containerColor = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(IntrinsicSize.Min)
            ) {
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .padding(vertical = 4.dp)
                        .fillMaxHeight()
                        .background(
                            color = groupColorScheme.primary,
                            shape = RoundedCornerShape(3.dp)
                        )
                )
                Column(
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_repeat),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )

                        val groupScheduleSummary = group.schedule.formatSummary(
                            locale = appLocale,
                            timeFormatter = timeFormatter,
                            dailyIntervalLabel = scheduleIntervalLabel(
                                interval = group.schedule.interval,
                                singleIntervalLabel = stringResource(
                                    R.string.group_schedule_daily_single_interval_summary
                                ),
                                multipleIntervalLabel = pluralStringResource(
                                    R.plurals.group_schedule_daily_interval_summary,
                                    group.schedule.interval,
                                    group.schedule.interval
                                )
                            ),
                            weeklyIntervalLabel = scheduleIntervalLabel(
                                interval = group.schedule.interval,
                                singleIntervalLabel = stringResource(
                                    R.string.group_schedule_weekly_single_interval_summary
                                ),
                                multipleIntervalLabel = pluralStringResource(
                                    R.plurals.group_schedule_weekly_interval_summary,
                                    group.schedule.interval,
                                    group.schedule.interval
                                )
                            ),
                            firstDayOfWeek = firstDayOfWeek,
                        )
                        Text(
                            text = groupScheduleSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .weight(1f),
                        )
                    }
                    if (showStartDate) {
                        RegimenGroupCardMetadataRow(
                            metadata = RegimenGroupCardMetadata(
                                iconPainter = painterResource(R.drawable.ic_event),
                                text = grouStartDateText,
                            ),
                        )
                    }
                    metadataRows.forEach { metadata ->
                        RegimenGroupCardMetadataRow(metadata = metadata)
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // One moon per night-owl plan, rather than one on each of its times.
                    if (group.schedule.dayBoundary.endsAtFourAm) {
                        Box(
                            modifier = Modifier.size(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_moon_stars),
                                contentDescription = stringResource(R.string.settings_medication_day_ends_at_four_am),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    if (showNotificationIcon &&
                        shouldShowRegimenNotificationIcon(remindersEnabled, hasNotificationAccess)
                    ) {
                        val notificationsEnabled = isRegimenNotificationIconEnabled(
                            remindersEnabled = remindersEnabled,
                            hasNotificationAccess = hasNotificationAccess,
                            groupNotificationsEnabled = group.notificationsEnabled
                        )
                        Icon(
                            painter = painterResource(
                                if (notificationsEnabled) {
                                    R.drawable.ic_notifications
                                } else {
                                    R.drawable.ic_notifications_off
                                }
                            ),
                            contentDescription = stringResource(
                                if (notificationsEnabled) {
                                    R.string.plan_group_notifications_enabled
                                } else {
                                    R.string.plan_group_notifications_disabled
                                }
                            ),
                            tint = if (notificationsEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (showChevron) {
                        // Non-selectable call sites render a static chevron (these
                        // never toggle `selected`).
                        Icon(
                            imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.ChevronRight,
                            contentDescription = if (selected) {
                                stringResource(R.string.plan_batch_add_group_selected)
                            } else {
                                null
                            },
                            tint = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    } else {
                        // Selectable card: the check fades in/out by animating its
                        // tint between transparent and primary, using the same
                        // DefaultEffects spring the SegmentedListItem uses for its
                        // container-color transition.
                        val checkColor by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.Transparent
                            },
                            animationSpec = tween(
                                durationMillis = 75
                            ),
                            label = "regimenGroupCheckColor",
                        )
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = if (selected) {
                                stringResource(R.string.plan_batch_add_group_selected)
                            } else {
                                null
                            },
                            tint = checkColor,
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 2.dp)
            ) {
                group.medications.forEach { medication ->
                    val doseSummary = listOfNotNull(
                        medication.medicine?.let {
                            doseInstructionSummary(
                                medicine = it,
                                instruction = medication.doseInstruction,
                                count = medication.count,
                            )
                        },
                        // A timed patch's wear time ("3 days"); until removed says nothing.
                        medication.patchWearHours
                            ?.takeIf { medication.applicationType == MedicationApplicationType.PATCH_ON }
                            ?.let { hours -> patchWearDurationText(hours) },
                    ).joinToString(separator = " · ")
                    RegimenMedicationChip(
                        groupColorScheme = groupColorScheme,
                        medicine = medication.medicine,
                        applicationType = medication.applicationType,
                        medicationName = medicationEntryTitle(
                            medication.medicine,
                            medication.applicationType,
                        ),
                        doseSummary = doseSummary
                    )
                }
            }

            if (showUpcomingSection) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 2.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )

                val upcomingScrollState = rememberScrollState()
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        // Overflowing chips scroll sideways; otherwise the swipe switches tabs.
                        .exemptFromPagerSwipe { upcomingScrollState.maxValue > 0 }
                        .horizontalScroll(upcomingScrollState)
                        .padding(top = 2.dp, bottom = 6.dp)
                ) {
                    upcomingOccurrences.forEachIndexed { index, occurrence ->
                        UpcomingOccurrenceChip(
                            label = upcomingDoseDayLabel(
                                occurrence = occurrence,
                                now = now,
                                boundary = group.schedule.dayBoundary,
                                dateFormatter = dateFormatter,
                            ),
                            time = occurrence.toLocalTime().format(timeFormatter),
                            emphasized = index == 0
                        )
                    }
                }
            }
        }
    }
}

internal data class RegimenGroupCardMetadata(
    val text: String,
    val icon: ImageVector? = null,
    val iconPainter: Painter? = null,
)

@Composable
private fun RegimenGroupCardMetadataRow(
    metadata: RegimenGroupCardMetadata,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (metadata.iconPainter != null) {
            Icon(
                painter = metadata.iconPainter,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp)
            )
        } else if (metadata.icon != null) {
            Icon(
                imageVector = metadata.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = metadata.text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

internal fun shouldShowRegimenNotificationIcon(
    remindersEnabled: Boolean,
    hasNotificationAccess: Boolean
): Boolean {
    return remindersEnabled || !hasNotificationAccess
}

internal fun isRegimenNotificationIconEnabled(
    remindersEnabled: Boolean,
    hasNotificationAccess: Boolean,
    groupNotificationsEnabled: Boolean
): Boolean {
    return remindersEnabled && hasNotificationAccess && groupNotificationsEnabled
}

private fun scheduleIntervalLabel(
    interval: Int,
    singleIntervalLabel: String,
    multipleIntervalLabel: String
): String {
    return if (interval == 1) {
        singleIntervalLabel
    } else {
        multipleIntervalLabel
    }
}

@Composable
private fun SelectedDayMedicationIconSurface(
    state: SelectedDayRowState,
    medicine: Medicine?,
    applicationType: MedicationApplicationType,
    colorScheme: ColorScheme,
    showUnreadLoggedBadge: Boolean = false,
    // In place of the route's glyph (the Wearing row's plain sticker).
    iconRes: Int? = null,
) {
    // Announce what the row's visible route text says ("Custom" for a
    // CUSTOM-category medicine), not the raw route, so TalkBack matches the screen.
    val applicationTypeLabel = medicationRouteLabel(medicine, applicationType)
    val showLoggedBadge = state == SelectedDayRowState.LOGGED
    val showDueBadge = state == SelectedDayRowState.DUE
    val showPastDueBadge = state == SelectedDayRowState.PAST_DUE && !showUnreadLoggedBadge
    val useOutlinedIcon = state == SelectedDayRowState.PAST_DUE ||
            state == SelectedDayRowState.MISSED ||
            showUnreadLoggedBadge

    Box(
        modifier = Modifier.size(36.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = MaterialTheme.shapes.small,
            color = colorScheme.primaryContainer,
            contentColor = colorScheme.onPrimaryContainer
        ) {
            Box(
                modifier = Modifier.size(36.dp),
                contentAlignment = Alignment.Center
            ) {
                if (iconRes != null) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = applicationTypeLabel,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    MedicationApplicationIcon(
                        applicationType = applicationType,
                        contentDescription = applicationTypeLabel,
                        modifier = Modifier.size(20.dp),
                        medicine = medicine,
                        outlined = useOutlinedIcon,
                    )
                }
            }
        }
        if (showLoggedBadge) {
            Icon(
                painter = painterResource(R.drawable.ic_check_circle_filled),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(12.dp)
                    .offset(x = 3.dp, y = 3.dp)
            )
        }
        if (showUnreadLoggedBadge) {
            Icon(
                painter = painterResource(R.drawable.ic_check_circle_filled),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(12.dp)
                    .offset(x = 3.dp, y = 3.dp)
            )
        }
        if (showDueBadge && !showUnreadLoggedBadge) {
            Icon(
                painter = painterResource(R.drawable.ic_circle),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(12.dp)
                    .offset(x = 3.dp, y = (-3).dp)
            )
        }
        if (showPastDueBadge) {
            Icon(
                painter = painterResource(R.drawable.ic_schedule_filled),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(12.dp)
                    .offset(x = 3.dp, y = (-3).dp)
            )
        }
    }
}

internal fun selectedDayHeaderCountLabel(
    date: LocalDate,
    today: LocalDate,
    completedScheduledCount: Int,
    scheduledCount: Int,
    offPlanCount: Int
): String? {
    return if (scheduledCount > 0) {
        if (offPlanCount > 0) {
            "$completedScheduledCount/$scheduledCount ($offPlanCount)"
        } else {
            "$completedScheduledCount/$scheduledCount"
        }
    } else if (offPlanCount > 0) {
        "($offPlanCount)"
    } else {
        null
    }
}

@Composable
private fun RegimenMedicationChip(
    groupColorScheme: ColorScheme,
    medicine: Medicine?,
    applicationType: MedicationApplicationType,
    medicationName: String,
    doseSummary: String,
) {
    val applicationTypeLabel = medicationRouteLabel(medicine, applicationType)

    HrtPill(
        containerColor = groupColorScheme.primaryContainer,
        contentColor = groupColorScheme.onPrimaryContainer,
        size = HrtPillSize.Medium,
    ) {
        MedicationApplicationIcon(
            applicationType = applicationType,
            contentDescription = applicationTypeLabel,
            modifier = Modifier.size(14.dp),
            medicine = medicine,
        )
        // PATCH_OFF is titled by the removal string ("Remove patch"); its route label
        // is the shortened "Patch", which adds nothing next to that title, so omit it.
        // Otherwise drop the route label only when it duplicates the title.
        val routeLabelSegment = if (applicationType == MedicationApplicationType.PATCH_OFF) {
            null
        } else {
            applicationTypeLabel.takeIf { it != medicationName }
        }
        val medicationString = listOfNotNull(
            medicationName,
            routeLabelSegment,
            doseSummary.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        Text(
            text = medicationString,
            style = MaterialTheme.typography.labelMedium,
            color = groupColorScheme.onPrimaryFixed,
            modifier = Modifier
                .padding(end = 1.dp)
        )
    }
}

@Composable
private fun UpcomingOccurrenceChip(
    label: String,
    time: String,
    emphasized: Boolean
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (emphasized) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = time,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

internal sealed interface SelectedDayRowModel {
    val sortTime: LocalDateTime

    // PATCH_OFF rows carry no medicine; null medicine suppresses the dose line.
    val medicine: com.mkx.hrttracker.model.medication.Medicine?
    val doseInstruction: com.mkx.hrttracker.model.medication.DoseInstruction
    val doseAmountDelta: Double?
    val patchWearHours: Double?
    val applicationType: MedicationApplicationType
    val medicationCount: Int
    val groupColorKey: MedicationGroupColorKey?

    /** The row's own plan's day ending (midnight for a record not from a plan): its moon and day label follow it. */
    val dayBoundary: MedicationDayBoundary

    data class Scheduled(
        val entry: PlanDayScheduleEntry
    ) : SelectedDayRowModel {
        override val sortTime: LocalDateTime = entry.scheduledFor
        override val medicine = entry.medication.medicine
        override val doseInstruction = entry.medication.doseInstruction
        override val doseAmountDelta: Double? = entry.doseAmountDelta
        override val patchWearHours: Double? = entry.patchWearHours
        override val applicationType = entry.medication.applicationType
        override val medicationCount: Int = entry.medication.count
        override val groupColorKey: MedicationGroupColorKey = entry.groupColorKey
        override val dayBoundary: MedicationDayBoundary = entry.dayBoundary
    }

    data class Unplanned(
        val entry: MedicationLogEntry,
        override val sortTime: LocalDateTime,
        override val dayBoundary: MedicationDayBoundary,
    ) : SelectedDayRowModel {
        override val medicine = entry.medicine
        override val doseInstruction = entry.doseInstruction
        override val doseAmountDelta: Double? = entry.doseAmountDelta
        override val patchWearHours: Double? = entry.patchWearHours
        override val applicationType = entry.applicationType
        override val medicationCount: Int = entry.count
        override val groupColorKey: MedicationGroupColorKey? = null
    }
}

private val selectedDayRowComparator = compareBy<SelectedDayRowModel> { row -> row.sortTime }
    .thenBy { row -> if (row is SelectedDayRowModel.Unplanned) 1 else 0 }
    .thenBy { row ->
        (row as? SelectedDayRowModel.Scheduled)?.entry?.groupCreatedAt ?: Instant.EPOCH
    }
    .thenBy { row ->
        (row as? SelectedDayRowModel.Scheduled)?.entry?.medicationSortOrder ?: 0
    }

// A dose reads planned until an hour before its time, due within the hour and missed after
// that, on any date: a night-owl plan's evening is yesterday by the calendar before 04:00.
internal fun selectedDayScheduledRowState(
    date: LocalDate,
    today: LocalDate,
    entry: PlanDayScheduleEntry,
): SelectedDayRowState = when {
    entry.isFulfilled -> SelectedDayRowState.LOGGED
    entry.hasOutsideScheduleWindowEntry -> SelectedDayRowState.MISSED
    entry.isDueSoon -> SelectedDayRowState.DUE
    date == today && entry.isPastDue -> SelectedDayRowState.PAST_DUE
    date.isBefore(today) && entry.isPastDue -> SelectedDayRowState.MISSED
    else -> SelectedDayRowState.PLANNED
}

internal enum class SelectedDayRowState {
    LOGGED,
    DUE,
    PAST_DUE,
    MISSED,
    PLANNED,
    MANUAL,
}

@Preview(showBackground = true, widthDp = 420, heightDp = 560)
@Composable
private fun SelectedDaySectionPreview() {
    val uiState = buildPlanPreviewUiState()
    val appLocale = Locale.US
    val timeFormatter = localizedShortTimeFormatter(appLocale, uses24HourFormat = false)

    // Renders through the same lazy builder production uses so the preview cannot
    // drift from the real section.
    PlanScreenComponentPreviewContainer {
        val rows = rememberSelectedDayRows(uiState.daySchedule, uiState.groupsByUuid)
        LazyColumn {
            selectedDaySectionItems(
                date = uiState.daySchedule.date,
                today = uiState.today,
                overallStatus = uiState.calendarDays[uiState.daySchedule.date]?.status
                    ?: PlanCalendarDayStatus.NONE,
                hasMissedDose = uiState.calendarDays[uiState.daySchedule.date]?.hasMissedDose == true,
                rows = rows,
                appLocale = appLocale,
                timeFormatter = timeFormatter,
                onScheduledClick = { },
                onUnplannedClick = { }
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 420)
@Composable
private fun SelectedDayRowPreview() {
    val uiState = buildPlanPreviewUiState()
    val timeFormatter = localizedShortTimeFormatter(Locale.US, uses24HourFormat = false)
    val row = SelectedDayRowModel.Scheduled(uiState.daySchedule.scheduledEntries.first())

    PlanScreenComponentPreviewContainer {
        SelectedDayRow(
            date = uiState.daySchedule.date,
            today = uiState.today,
            row = row,
            index = 0,
            itemCount = 1,
            timeFormatter = timeFormatter,
            onClick = { }
        )
    }
}

@Preview(showBackground = true, widthDp = 420)
@Composable
private fun SelectedDayManualRowPreview() {
    val uiState = buildPlanPreviewUiState()
    val entry = uiState.daySchedule.unplannedEntries.first()
    val timeFormatter = localizedShortTimeFormatter(Locale.US, uses24HourFormat = false)

    PlanScreenComponentPreviewContainer {
        SelectedDayRow(
            date = uiState.daySchedule.date,
            today = uiState.today,
            row = SelectedDayRowModel.Unplanned(
                entry = entry,
                sortTime = appliedAtAsLocalDateTime(entry),
                dayBoundary = entry.dayBoundary(uiState.groupsByUuid),
            ),
            index = 0,
            itemCount = 1,
            timeFormatter = timeFormatter,
            onClick = { }
        )
    }
}

@Preview(showBackground = true, widthDp = 420)
@Composable
private fun RegimenGroupCardPreview() {
    val uiState = buildPlanPreviewUiState()
    val appLocale = Locale.US
    val dateFormatter = remember(appLocale, uiState.today) {
        dateLabelFormatter(appLocale, uiState.today)
    }
    val timeFormatter = localizedShortTimeFormatter(appLocale, uses24HourFormat = false)
    val group = uiState.medicationGroups.last()

    PlanScreenComponentPreviewContainer {
        RegimenGroupCard(
            group = group,
            remindersEnabled = uiState.remindersEnabled,
            hasNotificationAccess = true,
            appLocale = appLocale,
            dateFormatter = dateFormatter,
            timeFormatter = timeFormatter,
            upcomingOccurrences = uiState.nextOccurrencesByGroup[group.uuid].orEmpty(),
            now = uiState.now,
            onClick = { },
            firstDayOfWeek = DayOfWeek.MONDAY,
        )
    }
}

@Composable
private fun PlanScreenComponentPreviewContainer(
    content: @Composable () -> Unit
) {
    HrtTrackerTheme(dynamicColor = false) {
        Surface {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                content()
            }
        }
    }
}

private const val MINUTES_PER_HOUR = 60L
