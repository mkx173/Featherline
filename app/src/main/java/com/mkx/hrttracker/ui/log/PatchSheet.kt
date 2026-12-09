package com.mkx.hrttracker.ui.log

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.PatchStatus
import com.mkx.hrttracker.model.medication.PatchWearDraft
import com.mkx.hrttracker.ui.components.DatePickerModal
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HrtSheetScaffold
import com.mkx.hrttracker.ui.components.TimePickerModal
import com.mkx.hrttracker.ui.medication.MedicationEditorSectionLabel
import com.mkx.hrttracker.ui.medication.MedicationLogAppliedAtFields
import com.mkx.hrttracker.ui.medication.MedicationLogEntryLinkedMedicationSummary
import com.mkx.hrttracker.ui.medication.PatchWearCard
import com.mkx.hrttracker.ui.medication.patchStatusTitleRes
import com.mkx.hrttracker.ui.medication.patchTimeText
import com.mkx.hrttracker.ui.medication.sourceGroupScheduleOffset
import com.mkx.hrttracker.ui.medication.toDoseInstructionOrNull
import com.mkx.hrttracker.util.dateLabelFormatter
import com.mkx.hrttracker.util.rememberAppLocale
import com.mkx.hrttracker.util.rememberLocalizedShortTimeFormatter
import com.mkx.hrttracker.util.rememberUses24HourTimeFormat
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * The patch sheet: a PATCH_ON record's plan and medication, its wear time as a status row (and,
 * while worn, the Remove automatically row), and when it went on. Remove now (while worn) or
 * Delete, and Save. After it came off by its wear time, Took it off now or Still wearing it.
 * [patch] is the live record; the sheet follows it after every write.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PatchSheet(
    uiState: MedicationLogEntryUiState,
    patch: PatchFacts?,
    sheetState: SheetState,
    sourceGroupScheduleOffsetOutsideFulfillmentWindow: Boolean,
    onDismissRequest: () -> Unit,
    onCloseClick: () -> Unit,
    onAppliedDateChange: (LocalDate) -> Unit,
    onAppliedTimeChange: (LocalTime) -> Unit,
    onPatchWearChange: (PatchWearDraft) -> Unit,
    onRemoveNow: () -> Unit,
    onDeleteClick: () -> Unit,
    onSaveClick: () -> Unit,
    onTookItOffNow: () -> Unit,
    onStillWearing: () -> Unit,
    onRemovedAtChange: (Instant) -> Unit,
) {
    val appLocale = rememberAppLocale()
    val now by rememberMinuteClock()
    val zone = remember { ZoneId.systemDefault() }
    val today = now.atZone(zone).toLocalDate()
    val dateFormatter = remember(appLocale, today) { dateLabelFormatter(appLocale, today) }
    val timeFormatter = rememberLocalizedShortTimeFormatter(appLocale)
    val timeText = { at: Instant ->
        patchTimeText(LocalDateTime.ofInstant(at, zone), today, appLocale, timeFormatter, dateFormatter)
    }
    // Before the live record lands, as it opens: worn until removed. The layout follows the saved
    // record; the status row follows the drafted wear time and application time, as Save would.
    val savedStatus = patch?.statusAt(now) ?: PatchStatus.Wearing(null)
    val isWearing = savedStatus is PatchStatus.Wearing
    val draft = patch?.let { facts ->
        facts.copy(
            record = facts.record.copy(
                appliedAt = uiState.appliedAt().toInstant(),
                patchWearHours = uiState.patchWear.hours,
            ),
        )
    }
    val status = draft?.statusAt(now) ?: PatchStatus.Wearing(null)
    val isSaving = uiState.isSaving || uiState.isDeleting || uiState.isSaved
    var isPatchWearScrolling by remember { mutableStateOf(false) }

    HrtSheetScaffold(
        title = stringResource(R.string.patch_title),
        sheetState = sheetState,
        confirmButtonText = stringResource(R.string.save),
        onDismissRequest = onDismissRequest,
        onCloseClick = onCloseClick,
        fillAvailableHeight = false,
        isSaving = isSaving,
        destructiveButtonText = stringResource(
            if (isWearing) R.string.patch_remove_now else R.string.delete_entries_confirm,
        ),
        onDestructiveAction = if (isWearing) onRemoveNow else onDeleteClick,
        onConfirm = { if (!isPatchWearScrolling) onSaveClick() },
    ) {
        // The plan and medication cards, as the record sheet shows them.
        val scheduledForText = uiState.scheduledFor?.let { scheduledFor ->
            stringResource(
                R.string.medication_editor_original_schedule,
                "${dateFormatter(scheduledFor.toLocalDate())} ${scheduledFor.toLocalTime().format(timeFormatter)}",
            )
        }
        val scheduleOffsetText = uiState.scheduledFor?.let { scheduledFor ->
            sourceGroupScheduleOffset(
                scheduledFor,
                LocalDateTime.of(uiState.appliedDate, uiState.appliedTime),
                uiState.appliedZoneId,
                uiState.appliedOffset,
            )
        }?.let { offset -> stringResource(offset.labelRes, offset.value) }
        MedicationLogEntryLinkedMedicationSummary(
            lockedMedicine = uiState.resolvedMedicine,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = uiState.doseInstructionDraft.toDoseInstructionOrNull(),
            countText = uiState.countText,
            recordIndicator = uiState.recordIndicator,
            sourceGroupName = uiState.sourceGroupName,
            sourceGroupColorKey = uiState.sourceGroupColorKey,
            sourceGroupIsArchived = uiState.sourceGroupIsArchived,
            sourceGroupScheduledForText = scheduledForText,
            sourceGroupScheduleOffsetText = scheduleOffsetText,
            sourceGroupScheduleOffsetOutsideFulfillmentWindow = sourceGroupScheduleOffsetOutsideFulfillmentWindow,
            selectedStockProjection = uiState.selectedStockProjection,
        )

        Spacer(modifier = Modifier.height(8.dp))
        MedicationEditorSectionLabel(stringResource(R.string.patch_wear_time))
        Column(verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.list_segment_gap))) {
            PatchStatusRow(
                status = status,
                wornShare = draft?.wornShareAt(now),
                timeText = timeText,
                count = if (isWearing) 2 else 1,
                onRemovedAtChange = onRemovedAtChange,
                appliedDate = uiState.appliedDate,
                zone = zone,
            )
            if (isWearing) {
                PatchWearCard(
                    draft = uiState.patchWear,
                    isSaving = isSaving,
                    onDraftChange = { draft -> if (!isSaving) onPatchWearChange(draft) },
                    onScrollingChange = { scrolling -> isPatchWearScrolling = scrolling },
                    showsSectionLabel = false,
                    index = 1,
                    count = 2,
                )
            }
        }
        if (uiState.patchErrorRes == R.string.patch_error_removal_before_applied) {
            PatchErrorLine(stringResource(R.string.patch_error_removal_before_applied))
        }

        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_small)))
        MedicationLogAppliedAtFields(
            appliedDate = uiState.appliedDate,
            appliedTime = uiState.appliedTime,
            appliedDateText = dateFormatter(uiState.appliedDate),
            appliedTimeText = uiState.appliedTime.format(timeFormatter),
            appliedZoneId = uiState.appliedZoneId,
            appliedOffset = uiState.appliedOffset,
            onAppliedDateChange = { if (!isSaving) onAppliedDateChange(it) },
            onAppliedTimeChange = { if (!isSaving) onAppliedTimeChange(it) },
            errorText = uiState.patchErrorRes
                ?.takeIf { it == R.string.patch_error_applied_after_removal }
                ?.let { stringResource(it) },
        )

        if (savedStatus is PatchStatus.RemovedAutomatically) {
            Spacer(modifier = Modifier.height(16.dp))
            PatchRemovedChoices(
                onTookItOffNow = { if (!isSaving) onTookItOffNow() },
                onStillWearing = { if (!isSaving) onStillWearing() },
            )
        }
    }
}

/** Wearing / Automatically removed / Manually removed, with its ring, its check or its chevron. */
@Composable
private fun PatchStatusRow(
    status: PatchStatus,
    wornShare: Double?,
    timeText: (Instant) -> String,
    count: Int,
    onRemovedAtChange: (Instant) -> Unit,
    appliedDate: LocalDate,
    zone: ZoneId,
) {
    val supporting = when (status) {
        is PatchStatus.Wearing -> status.until
            ?.let { until -> stringResource(R.string.patch_status_until, timeText(until)) }
            ?: stringResource(R.string.patch_status_until_removed)
        is PatchStatus.RemovedAutomatically -> timeText(status.at)
        is PatchStatus.RemovedManually -> timeText(status.at)
    }
    // The Manually removed row edits its time: a date, then a time.
    var pickingDate by remember { mutableStateOf(false) }
    var pickedDate by remember { mutableStateOf<LocalDate?>(null) }
    val removedAt = (status as? PatchStatus.RemovedManually)?.at?.atZone(zone)
    if (removedAt != null && pickingDate) {
        DatePickerModal(
            onDateSelected = { date -> pickedDate = date },
            onDismiss = { pickingDate = false },
            initialSelectedDate = removedAt.toLocalDate(),
            minimumDate = appliedDate,
            maximumDate = LocalDate.now(zone),
        )
    }
    val date = pickedDate
    if (removedAt != null && date != null) {
        TimePickerModal(
            onTimeSelected = { time ->
                onRemovedAtChange(date.atTime(time).atZone(zone).toInstant())
                true
            },
            onDismiss = { pickedDate = null },
            initialTime = removedAt.toLocalTime(),
            is24Hour = rememberUses24HourTimeFormat(),
        )
    }

    EditorSegmentedListItem(
        index = 0,
        count = count,
        onClick = if (removedAt != null) ({ pickingDate = true }) else null,
        modifier = Modifier.fillMaxWidth(),
        leadingContent = {
            Icon(
                painter = painterResource(R.drawable.ic_sticker),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        supportingContent = { Text(supporting) },
        trailingContent = when (status) {
            is PatchStatus.Wearing -> wornShare?.let { share -> { PatchRing(share.toFloat(), checked = false) } }
            is PatchStatus.RemovedAutomatically -> ({ PatchRing(1f, checked = true) })
            is PatchStatus.RemovedManually -> ({
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            })
        },
    ) {
        Text(stringResource(patchStatusTitleRes(status)))
    }
}

/**
 * The worn share of the wear time; full with a check once it came off by it. A whole track, no
 * gap and flat ends, so it reads as a measure and not as M3's loading arc.
 */
@Composable
private fun PatchRing(progress: Float, checked: Boolean) {
    val label = if (checked) {
        stringResource(R.string.patch_status_removed_automatically)
    } else {
        stringResource(R.string.patch_ring_worn_share, (progress * 100).roundToInt())
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.size(36.dp),
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeCap = StrokeCap.Butt,
            gapSize = 0.dp,
        )
        if (checked) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Took it off now | Still wearing it: an M3 standard button group, two equal items. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PatchRemovedChoices(onTookItOffNow: () -> Unit, onStillWearing: () -> Unit) {
    val choices = listOf(
        Triple(stringResource(R.string.patch_took_it_off_now), R.drawable.ic_check_circle, onTookItOffNow),
        Triple(stringResource(R.string.patch_still_wearing), R.drawable.ic_timer, onStillWearing),
    )
    val interactionSources = remember { List(choices.size) { MutableInteractionSource() } }
    ButtonGroup(
        overflowIndicator = { menuState -> ButtonGroupDefaults.OverflowIndicator(menuState) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        choices.forEachIndexed { index, (label, iconRes, onClick) ->
            customItem(
                buttonGroupContent = {
                    FilledTonalButton(
                        onClick = onClick,
                        interactionSource = interactionSources[index],
                        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                        modifier = Modifier
                            .weight(1f)
                            .animateWidth(interactionSources[index]),
                    ) {
                        Icon(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                menuContent = { menuState ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        leadingIcon = { Icon(painterResource(iconRes), contentDescription = null) },
                        onClick = {
                            menuState.dismiss()
                            onClick()
                        },
                    )
                },
            )
        }
    }
}

@Composable
private fun PatchErrorLine(text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_error),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.error,
        )
        Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/** Now, to the minute: the status and ring move on while the sheet is open. */
@Composable
private fun rememberMinuteClock() = produceState(Instant.now()) {
    while (true) {
        delay(MILLIS_PER_MINUTE - System.currentTimeMillis() % MILLIS_PER_MINUTE)
        value = Instant.now()
    }
}

private const val MILLIS_PER_MINUTE = 60_000L
