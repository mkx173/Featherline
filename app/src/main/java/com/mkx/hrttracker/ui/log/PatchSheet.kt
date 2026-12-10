package com.mkx.hrttracker.ui.log

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.takeOrElse
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.isValidPatchRemoval
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.PatchRowFit
import com.mkx.hrttracker.model.medication.PatchSectionLabel
import com.mkx.hrttracker.model.medication.PatchSheetButton
import com.mkx.hrttracker.model.medication.PatchStatus
import com.mkx.hrttracker.model.medication.PatchWearDraft
import com.mkx.hrttracker.model.medication.patchActionSplit
import com.mkx.hrttracker.model.medication.patchRowFit
import com.mkx.hrttracker.model.medication.patchSectionLabel
import com.mkx.hrttracker.model.medication.patchSheetRow
import com.mkx.hrttracker.model.medication.patchShowsWearTime
import com.mkx.hrttracker.ui.components.DatePickerModal
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HrtButton
import com.mkx.hrttracker.ui.components.HrtFilledTonalButton
import com.mkx.hrttracker.ui.components.HrtSheetScaffold
import com.mkx.hrttracker.ui.components.HrtPickerField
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
import com.mkx.hrttracker.util.formatEditorZoneLabel
import com.mkx.hrttracker.util.rememberAppLocale
import com.mkx.hrttracker.util.rememberLocalizedShortTimeFormatter
import com.mkx.hrttracker.util.rememberUses24HourTimeFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * The patch sheet: a PATCH_ON record's plan and medication, its wear time as a status row (and,
 * while worn or after it came off by its wear time, the Remove automatically row), and when it went
 * on. Its bottom row ([patchSheetRow]): Delete and Remove now while worn; after it came off by its
 * wear time, Delete, Still wearing it and Confirm; after it was taken off by hand, Delete and Still
 * wearing it (after a legacy patch's "Remove patch" record: Delete alone). Save joins them while
 * something is unsaved. Once it came off, the status row opens to edit the removal time by hand
 * (not a legacy patch's: its "Remove patch" record holds it). A legacy patch has no wear time, so
 * no Remove automatically row; nor has a patch taken off by hand, drafted or saved, whose section
 * reads Removed. [patch] is the live record.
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
    onConfirm: () -> Unit,
    onDeleteClick: () -> Unit,
    onSaveClick: () -> Unit,
    onStillWearing: () -> Unit,
    onRemovedAtChange: (Instant) -> Unit,
    onRemovedNow: () -> Unit,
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
    // record; the status row follows the drafts, as Save would write them.
    val savedStatus = patch?.statusAt(now) ?: PatchStatus.Wearing(null)
    val legacy = patch?.record?.patchLegacy == true
    val removedAtDraft = uiState.patchRemovedAtDraft
    val appliedAtDraft = uiState.appliedAt().toInstant()
    // None while the drafted times would take the patch off before it went on: Save says so, and
    // the status row keeps the saved record's, or the picked removal, so its error reads against it.
    val draft = patch?.let { facts ->
        val removedAtOrSaved = removedAtDraft ?: facts.record.patchRemovedAt
        if (!isValidPatchRemoval(MedicationApplicationType.PATCH_ON, appliedAtDraft, removedAtOrSaved)) return@let null
        facts.copy(
            record = facts.record.copy(
                appliedAt = appliedAtDraft,
                patchWearHours = uiState.patchWear.hours,
                patchRemovedAt = removedAtOrSaved,
            ),
        )
    }
    val status = draft?.statusAt(now)
        ?: removedAtDraft?.let { at -> PatchStatus.RemovedManually(at, null) }
        ?: savedStatus
    // Its wear time, while worn or after it ran out (as it opens: shown); a legacy patch has none.
    // A removal by hand drafted after it ran out hides it, as Save would leave the sheet. Only that
    // animates: the saved record's layout is there as the sheet opens.
    val hasWearTimeRow = patchShowsWearTime(savedStatus, savedStatus, legacy)
    val showsWearTime = patchShowsWearTime(savedStatus, status, legacy)
    // The removal time the status row edits by hand, drafted or saved (after it came off by its
    // wear time: that time, until one is picked). Not a legacy patch's: its "Remove patch" record
    // holds that time, and is edited itself.
    val removedAt = when (savedStatus) {
        // The drafted automatic time, as the row shows it (an edited application time moves it).
        is PatchStatus.RemovedAutomatically -> removedAtDraft ?: (status as? PatchStatus.RemovedAutomatically)?.at ?: savedStatus.at
        is PatchStatus.RemovedManually -> savedStatus.takeIf { it.legacyRemovalRecordUuid == null }
            ?.let { removed -> removedAtDraft ?: removed.at }
        is PatchStatus.Wearing -> null
    }
    val isSaving = uiState.isSaving || uiState.isDeleting || uiState.isSaved
    var isPatchWearScrolling by remember { mutableStateOf(false) }

    HrtSheetScaffold(
        title = stringResource(R.string.patch_title),
        sheetState = sheetState,
        confirmButtonText = null,
        onDismissRequest = onDismissRequest,
        onCloseClick = onCloseClick,
        fillAvailableHeight = false,
        isSaving = isSaving,
        bottomRow = { locked ->
            PatchSheetButtons(
                status = savedStatus,
                draft = status,
                unsaved = uiState.hasUnsavedPatchEdit(patch),
                onAction = { button ->
                    if (!locked) {
                        when (button) {
                            PatchSheetButton.REMOVE_NOW -> onRemoveNow()
                            PatchSheetButton.CONFIRM -> onConfirm()
                            PatchSheetButton.STILL_WEARING -> onStillWearing()
                            PatchSheetButton.DELETE, PatchSheetButton.SAVE -> Unit
                        }
                    }
                },
                onDelete = { if (!locked) onDeleteClick() },
                onSave = { if (!locked && !isPatchWearScrolling) onSaveClick() },
            )
        },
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
        MedicationEditorSectionLabel(
            stringResource(
                when (patchSectionLabel(savedStatus, status, legacy)) {
                    PatchSectionLabel.WEAR_TIME -> R.string.patch_wear_time
                    PatchSectionLabel.REMOVED -> R.string.patch_removed_label
                },
            ),
        )
        Column {
            val count = if (showsWearTime) 2 else 1
            if (removedAt != null) {
                PatchRemovalRow(
                    status = status,
                    timeText = timeText,
                    count = count,
                    removedAt = removedAt,
                    onRemovedAtChange = { at -> if (!isSaving) onRemovedAtChange(at) },
                    onNow = { if (!isSaving) onRemovedNow() },
                    // Where the date pickers' days are: the phone's zone, not the record's.
                    appliedDate = appliedAtDraft.atZone(zone).toLocalDate(),
                    zone = zone,
                    recordZone = uiState.appliedZoneId,
                    dateText = dateFormatter,
                    timeFormatter = timeFormatter,
                )
            } else {
                PatchStatusRow(
                    status = status,
                    wornShare = (draft ?: patch)?.wornShareAt(now),
                    timeText = timeText,
                    count = count,
                )
            }
            if (hasWearTimeRow) {
                // As the open status row opens and shuts; the gap goes with it.
                AnimatedVisibility(
                    visible = showsWearTime,
                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
                ) {
                    PatchWearCard(
                        draft = uiState.patchWear,
                        isSaving = isSaving,
                        onDraftChange = { draft -> if (!isSaving) onPatchWearChange(draft) },
                        onScrollingChange = { scrolling -> isPatchWearScrolling = scrolling },
                        modifier = Modifier.padding(top = dimensionResource(R.dimen.list_segment_gap)),
                        showsSectionLabel = false,
                        index = 1,
                        count = 2,
                    )
                }
            }
        }
        if (uiState.patchErrorRes == R.string.patch_error_removal_before_applied) {
            PatchErrorLine(stringResource(R.string.patch_error_removal_before_applied))
        }

        Spacer(modifier = Modifier.height(8.dp))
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
            sectionLabel = stringResource(R.string.patch_put_on_label),
        )
    }
}

/** The status text under the title: until when it is worn, or when it came off. */
@Composable
private fun patchStatusSupporting(status: PatchStatus, timeText: (Instant) -> String): String = when (status) {
    is PatchStatus.Wearing -> status.until
        ?.let { until -> stringResource(R.string.patch_status_until, timeText(until)) }
        ?: stringResource(R.string.patch_status_until_removed)
    is PatchStatus.RemovedAutomatically -> timeText(status.at)
    is PatchStatus.RemovedManually -> timeText(status.at)
}

/**
 * Wearing, with its ring, or its preview Automatically removed, with its check, as Remove
 * automatically turned on past its wear time drafts it. Or a legacy patch's Manually removed,
 * which its record edits.
 */
@Composable
private fun PatchStatusRow(
    status: PatchStatus,
    wornShare: Double?,
    timeText: (Instant) -> String,
    count: Int,
) {
    EditorSegmentedListItem(
        index = 0,
        count = count,
        modifier = Modifier.fillMaxWidth(),
        leadingContent = { PatchStickerIcon() },
        supportingContent = { Text(patchStatusSupporting(status, timeText)) },
        trailingContent = if (status is PatchStatus.RemovedAutomatically) {
            { PatchRing(1f, checked = true) }
        } else {
            wornShare?.let { share -> { PatchRing(share.toFloat(), checked = false) } }
        },
    ) {
        Text(stringResource(patchStatusTitleRes(status)))
    }
}

@Composable
private fun PatchStickerIcon() {
    Icon(
        painter = painterResource(R.drawable.ic_sticker),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * The status row once the patch came off, by its wear time or by hand: Automatically or Manually
 * removed, and when. A tap opens it, with the chevron, to a date, a time and Now, which draft a
 * removal by hand at [removedAt]'s other half kept. While the draft is worn (Remove automatically
 * turned off) it reads Wearing and stays shut. As SplitSwitchListItem draws the row under it, so
 * the two match.
 */
@Composable
private fun PatchRemovalRow(
    status: PatchStatus,
    timeText: (Instant) -> String,
    count: Int,
    removedAt: Instant,
    onRemovedAtChange: (Instant) -> Unit,
    onNow: () -> Unit,
    appliedDate: LocalDate,
    zone: ZoneId,
    recordZone: ZoneId,
    dateText: (LocalDate) -> String,
    timeFormatter: DateTimeFormatter,
) {
    val canOpen = status !is PatchStatus.Wearing
    var expanded by rememberSaveable { mutableStateOf(false) }
    // Shut while worn, and still shut when it comes off again.
    LaunchedEffect(canOpen) { if (!canOpen) expanded = false }
    val open = expanded && canOpen
    val layoutDirection = LocalLayoutDirection.current
    val padding = ListItemDefaults.ContentPadding
    val start = padding.calculateStartPadding(layoutDirection)
    val end = padding.calculateEndPadding(layoutDirection)
    val rotation by animateFloatAsState(if (open) 180f else 0f, label = "Chevron")
    val stateText = stringResource(if (open) R.string.home_low_stock_expanded_state else R.string.home_low_stock_collapsed_state)
    val actionText = stringResource(if (open) R.string.patch_status_collapse else R.string.patch_status_expand)

    val removedAtZoned = removedAt.atZone(zone)
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    if (pickingDate) {
        DatePickerModal(
            // The time of day stays.
            onDateSelected = { date -> onRemovedAtChange(date.atTime(removedAtZoned.toLocalTime()).atZone(zone).toInstant()) },
            onDismiss = { pickingDate = false },
            initialSelectedDate = removedAtZoned.toLocalDate(),
            minimumDate = appliedDate,
            maximumDate = LocalDate.now(zone),
        )
    }
    if (pickingTime) {
        TimePickerModal(
            // The date stays.
            onTimeSelected = { time ->
                onRemovedAtChange(removedAtZoned.toLocalDate().atTime(time).atZone(zone).toInstant())
                true
            },
            onDismiss = { pickingTime = false },
            initialTime = removedAtZoned.toLocalTime(),
            is24Hour = rememberUses24HourTimeFormat(),
        )
    }

    EditorSegmentedListItem(
        index = 0,
        count = count,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(0.dp),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = canOpen, onClickLabel = actionText) { expanded = !open }
                    .semantics { if (canOpen) stateDescription = stateText }
                    .padding(start = start, end = end, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PatchStickerIcon()
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(patchStatusTitleRes(status)),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Normal,
                    )
                    Text(
                        text = patchStatusSupporting(status, timeText),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (canOpen) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.graphicsLayer { rotationZ = rotation },
                    )
                }
            }
            // As PatchWearCard opens its wheels.
            AnimatedVisibility(
                visible = open,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
            ) {
                Column(modifier = Modifier.padding(start = start, end = end, bottom = padding.calculateBottomPadding())) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(FieldGap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RemovalFields(
                            dateValue = dateText(removedAtZoned.toLocalDate()),
                            timeValue = removedAtZoned.toLocalTime().format(timeFormatter),
                            onPickDate = { pickingDate = true },
                            onPickTime = { pickingTime = true },
                            modifier = Modifier.weight(1f),
                        )
                        HrtFilledTonalButton(text = stringResource(R.string.patch_now), onClick = onNow, compact = true)
                    }
                    // As under Put on: the fields are in the phone's zone, which the record's may not be.
                    val locale = rememberAppLocale()
                    val zoneNote = remember(removedAt, zone, recordZone, locale) {
                        formatEditorZoneLabel(zone, removedAt, deviceZone = recordZone, locale = locale)
                    }
                    if (zoneNote != null) {
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_xsmall)))
                        Text(
                            text = zoneNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The removal's date and time, as wide as each other, with Put on's calendar and clock icons when
 * each value still shows in full beside its icon; else without them. Measured as M3's TextField
 * lays out a leading icon: in its touch box, the value after the start padding less the icon's
 * own inset there.
 */
@Composable
private fun RemovalFields(
    dateValue: String,
    timeValue: String,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val textMeasurer = rememberTextMeasurer()
    // As HrtTextField styles its value.
    val textStyle = MaterialTheme.typography.bodyLarge
    val iconBox = LocalMinimumInteractiveComponentSize.current.takeOrElse { 0.dp }
    val fieldPadding = TextFieldDefaults.contentPaddingWithoutLabel()
    BoxWithConstraints(modifier = modifier) {
        val fieldWidth = (maxWidth - FieldGap) / 2
        val showsIcons = remember(textMeasurer, textStyle, density, layoutDirection, iconBox, fieldWidth, dateValue, timeValue) {
            val iconInset = ((iconBox - FieldIconSize) / 2).coerceAtLeast(0.dp)
            val chrome = iconBox +
                (fieldPadding.calculateStartPadding(layoutDirection) - iconInset).coerceAtLeast(0.dp) +
                fieldPadding.calculateEndPadding(layoutDirection)
            listOf(dateValue, timeValue).all { value ->
                val text = with(density) { textMeasurer.measure(value, textStyle, maxLines = 1, softWrap = false).size.width.toDp() }
                chrome + text <= fieldWidth
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(FieldGap)) {
            HrtPickerField(
                value = dateValue,
                description = stringResource(R.string.select_date),
                onOpen = onPickDate,
                modifier = Modifier.weight(1f),
                leadingIcon = if (showsIcons) {
                    { Icon(painter = painterResource(R.drawable.ic_calendar_month), contentDescription = null) }
                } else {
                    null
                },
            )
            HrtPickerField(
                value = timeValue,
                description = stringResource(R.string.select_time),
                onOpen = onPickTime,
                modifier = Modifier.weight(1f),
                leadingIcon = if (showsIcons) {
                    { Icon(painter = painterResource(R.drawable.ic_schedule), contentDescription = null) }
                } else {
                    null
                },
            )
        }
    }
}

private val FieldGap = 8.dp

/** M3's icon in a text field. */
private val FieldIconSize = 24.dp

/**
 * The worn share of the wear time; full with a check once it came off by it. A whole track, no
 * gap and flat ends, so it reads as a measure and not as M3's loading arc.
 */
@Composable
private fun PatchRing(progress: Float, checked: Boolean) {
    // Checked, it says what the row's title already does: nothing for TalkBack.
    val label = if (checked) null else stringResource(R.string.patch_ring_worn_share, (progress * 100).roundToInt())
    Box(
        modifier = Modifier
            .size(36.dp)
            .clearAndSetSemantics { label?.let { contentDescription = it } },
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

/**
 * The bottom row by [patchSheetRow], in an M3 standard (not connected) button group. Save grows
 * in at the row's end while something is [unsaved] and goes again with the edit: a pill as wide
 * as it has grown, after the gap, fading in as the filled role moves to it from the action, all on
 * one progress. After it came off by its wear time, Still wearing it sits tonal between Delete and
 * Confirm, and leaves as Save grows in: it shrinks from its end, fading, on Save's progress. Beside
 * the actions, Delete is drawn by [patchRowFit], and the two actions share their room by
 * [patchActionSplit]. A [draft] of another kind takes the action out: it fades as Delete and Save
 * take its room. Every button is as tall as the tallest label needs, so they grow together with
 * the font.
 */
@Composable
private fun PatchSheetButtons(
    status: PatchStatus,
    draft: PatchStatus,
    unsaved: Boolean,
    // The saved record's action: Remove now, Confirm or Still wearing it.
    onAction: (PatchSheetButton) -> Unit,
    onDelete: () -> Unit,
    onSave: () -> Unit,
) {
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val saveShare by animateFloatAsState(targetValue = if (unsaved) 1f else 0f, animationSpec = spec, label = "Save")
    val shown = saveShare.coerceIn(0f, 1f)
    val saveShown = unsaved || saveShare > 0f
    // The saved record's action, the one filled at rest: the filled role moves from it to Save, as
    // Save grows in. None beside Delete alone, which stays tonal.
    val restRow = patchSheetRow(status, unsaved = false)
    val liveRow = patchSheetRow(status, unsaved, draft)
    val action = restRow.lastOrNull { it != PatchSheetButton.DELETE }
    val actionLive = action != null && action in liveRow
    val actionShare by animateFloatAsState(
        targetValue = if (actionLive) 1f else 0f,
        animationSpec = spec,
        label = "Action",
    )
    // Delete beside its action, drawn by patchRowFit; still while the action leaves, so its room
    // goes to Delete and Save gradually.
    val paired = action != null && actionShare > 0f
    val actionKept = actionShare.coerceIn(0f, 1f)
    // The tonal action before it at rest (Still wearing it, before Confirm), which leaves as Save
    // grows in.
    val second = restRow.firstOrNull { it != PatchSheetButton.DELETE && it != action }
    val secondLive = second != null && second in liveRow
    val secondShare by animateFloatAsState(
        targetValue = if (secondLive) 1f else 0f,
        animationSpec = spec,
        label = "Second",
    )
    val secondKept = secondShare.coerceIn(0f, 1f)
    val secondShown = second != null && paired && secondShare > 0f
    val buttons = buildList {
        add(PatchSheetButton.DELETE)
        if (secondShown) add(second!!)
        if (paired) add(action!!)
        if (saveShown) add(PatchSheetButton.SAVE)
    }
    // A leaving action takes no click.
    val actionClick = { if (actionLive && action != null) onAction(action) }
    val secondClick = { if (secondLive && second != null) onAction(second) }
    val sources = remember { PatchSheetButton.entries.associateWith { MutableInteractionSource() } }
    val gap = ButtonGroupDefaults.HorizontalArrangement.spacing
    val deleteText = stringResource(R.string.delete_entries_confirm)
    val deleteIcon = painterResource(R.drawable.ic_delete)
    val actionText = actionTextRes(action)?.let { stringResource(it) }.orEmpty()
    val secondText = actionTextRes(second)?.let { stringResource(it) }.orEmpty()
    val saveText = stringResource(R.string.save)
    val filledColors = ButtonDefaults.buttonColors()
    val tonalColors = ButtonDefaults.filledTonalButtonColors()
    val actionColors = filledColors.lerpTo(tonalColors, shown)
    val saveColors = tonalColors.lerpTo(filledColors, shown)

    // What each button needs to show its label in full, and the row's height, measured as the
    // buttons lay them out (in px).
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val textMeasurer = rememberTextMeasurer()
    // As a button styles its label.
    val textStyle = LocalTextStyle.current.merge(MaterialTheme.typography.labelLarge)
    val sizes = remember(textMeasurer, textStyle, density, layoutDirection, deleteText, actionText, secondText, saveText) {
        with(density) {
            val texts = listOf(deleteText, actionText, secondText, saveText)
                .associateWith { textMeasurer.measure(it, textStyle, maxLines = 1, softWrap = false).size }
            val button = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight)
            val buttonStart = button.calculateStartPadding(layoutDirection)
            val buttonEnd = button.calculateEndPadding(layoutDirection).roundToPx()
            PatchRowSizes(
                action = buttonStart.roundToPx() + texts.getValue(actionText).width + buttonEnd,
                second = buttonStart.roundToPx() + texts.getValue(secondText).width + buttonEnd,
                height = maxOf(
                    ButtonDefaults.MinHeight.roundToPx(),
                    texts.values.maxOf { it.height } +
                        button.calculateTopPadding().roundToPx() + button.calculateBottomPadding().roundToPx(),
                ),
                // HrtButton's: its icon in a 24dp box, 2dp less padding on that side.
                delete = (buttonStart - OpticalIconInset).roundToPx() + 24.dp.roundToPx() +
                    ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight).roundToPx() +
                    texts.getValue(deleteText).width + buttonEnd,
                save = maxOf(
                    ButtonDefaults.MinWidth.roundToPx(),
                    buttonStart.roundToPx() + texts.getValue(saveText).width + buttonEnd,
                ),
            )
        }
    }
    val rowHeight = with(density) { sizes.height.toDp() }

    // At least a button's touch height, whatever the row's own; the box doesn't pass it on, so the
    // buttons keep the row's height.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = LocalMinimumInteractiveComponentSize.current.takeOrElse { 0.dp }),
        contentAlignment = Alignment.Center,
    ) {
        val gapPx = with(density) { gap.roundToPx() }
        // At rest, Still wearing it too; with Save, the action alone.
        val restActions = listOfNotNull(sizes.second.takeIf { second != null }, sizes.action).map(Int::toFloat)
        fun fit(withSave: Boolean) = patchRowFit(
            space = (constraints.maxWidth - if (withSave) gapPx + sizes.save else 0).toFloat(),
            gap = gapPx.toFloat(),
            deleteWidth = sizes.delete.toFloat(),
            actionWidths = if (withSave) listOf(sizes.action.toFloat()) else restActions,
            saveShown = withSave,
        )
        val restFit = fit(withSave = false)
        val saveFit = fit(withSave = true)
        // Delete beside the actions: as wide as each, as its label, or its icon alone.
        fun PatchRowFit.deleteWidth(count: Int): Dp = when (this) {
            PatchRowFit.EVEN -> (maxWidth - gap * (count - 1)) / count
            PatchRowFit.NARROW_DELETE -> with(density) { sizes.delete.toDp() }
            PatchRowFit.ICON_DELETE -> DeleteIconWidth
        }
        val restDeleteWidth = restFit.deleteWidth(count = 1 + restActions.size)
        // Still wearing it's share of the room Delete leaves the two actions at rest.
        val secondWidth = with(density) {
            patchActionSplit(
                room = (maxWidth - restDeleteWidth - gap * 2).toPx(),
                firstWidth = sizes.second.toFloat(),
                lastWidth = sizes.action.toFloat(),
            ).toDp()
        }
        val secondWidthPx = with(density) { secondWidth.roundToPx() }
        // Save beside a pair at its own width, else as wide as Delete; Delete alone takes what Save
        // leaves. As the action leaves, each moves from the one to the other, and the action keeps
        // what is left.
        val loneSaveWidth = (maxWidth - gap) / 2
        val saveWidth = if (paired) lerp(loneSaveWidth, with(density) { sizes.save.toDp() }, actionKept) else loneSaveWidth
        val deleteWidth = lerp(
            maxWidth - (gap + loneSaveWidth) * shown,
            lerp(restDeleteWidth, saveFit.deleteWidth(count = 2), shown),
            actionKept,
        )
        // Its label where both ends of Save's progress give it one, or once it has the room.
        val fitLabeled = when {
            !saveShown -> restFit.deleteLabeled
            shown >= 1f -> saveFit.deleteLabeled
            else -> restFit.deleteLabeled && saveFit.deleteLabeled
        }
        val deleteLabeled = !paired || fitLabeled || deleteWidth >= with(density) { sizes.delete.toDp() }
        val saveWidthPx = with(density) { saveWidth.roundToPx() }
        // ponytail: the widths always add up to the row's, so nothing overflows into a menu.
        ButtonGroup(
            overflowIndicator = { },
            modifier = Modifier.fillMaxWidth(),
            // Each gap is in the button after it, so Save brings its own as it grows in.
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            buttons.forEach { button ->
                val source = sources.getValue(button)
                val colors = if (button == action) actionColors else tonalColors
                customItem(
                    menuContent = { },
                    buttonGroupContent = {
                        when (button) {
                            // The gap, then a pill as wide as it has kept, the button whole behind it
                            // from its start, as Save grows in. Only its label may end in an ellipsis.
                            second -> Box(
                                Modifier
                                    .width((gap + secondWidth) * secondKept)
                                    .animateWidth(source)
                                    .padding(start = gap),
                            ) {
                                FilledTonalButton(
                                    onClick = secondClick,
                                    interactionSource = source,
                                    contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(rowHeight)
                                        .graphicsLayer { alpha = secondKept }
                                        .clip(CircleShape)
                                        .layout { measurable, constraints ->
                                            val width = maxOf(constraints.maxWidth, secondWidthPx)
                                            val whole = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                                            layout(constraints.maxWidth, whole.height) { whole.placeRelative(0, 0) }
                                        },
                                ) {
                                    Text(text = secondText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            // After Delete: the gap is its own, outside the button.
                            PatchSheetButton.REMOVE_NOW, PatchSheetButton.CONFIRM, PatchSheetButton.STILL_WEARING -> HrtButton(
                                text = actionText,
                                onClick = actionClick,
                                colors = colors,
                                interactionSource = source,
                                modifier = Modifier
                                    .weight(1f)
                                    .animateWidth(source)
                                    .graphicsLayer { alpha = actionKept }
                                    .padding(start = gap)
                                    .height(rowHeight),
                            )
                            PatchSheetButton.DELETE -> if (deleteLabeled) {
                                HrtButton(
                                    text = deleteText,
                                    onClick = onDelete,
                                    iconPainter = deleteIcon,
                                    iconModifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)),
                                    iconSpacing = ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight),
                                    colors = colors,
                                    interactionSource = source,
                                    modifier = (if (paired) Modifier.width(deleteWidth) else Modifier.weight(1f))
                                        .height(rowHeight)
                                        .animateWidth(source),
                                )
                            } else {
                                // A button with only an icon: outside the Labeled Icon Rule.
                                FilledTonalButton(
                                    onClick = onDelete,
                                    interactionSource = source,
                                    contentPadding = PaddingValues(),
                                    modifier = Modifier.width(deleteWidth).height(rowHeight).animateWidth(source),
                                ) {
                                    Icon(
                                        painter = deleteIcon,
                                        contentDescription = deleteText,
                                        modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)),
                                    )
                                }
                            }
                            // The gap, then a pill as wide as Save has grown, Save whole behind it
                            // from its end, so its shape stays round.
                            PatchSheetButton.SAVE -> Box(
                                Modifier
                                    .width((gap + saveWidth) * shown)
                                    .animateWidth(source)
                                    .padding(start = gap),
                            ) {
                                HrtButton(
                                    text = saveText,
                                    onClick = onSave,
                                    colors = saveColors,
                                    interactionSource = source,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(rowHeight)
                                        .graphicsLayer { alpha = shown }
                                        .clip(CircleShape)
                                        .layout { measurable, constraints ->
                                            val width = maxOf(constraints.maxWidth, saveWidthPx)
                                            val whole = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                                            layout(constraints.maxWidth, whole.height) {
                                                whole.place(constraints.maxWidth - whole.width, 0)
                                            }
                                        },
                                )
                            }
                        }
                    },
                )
            }
        }
    }
}

private fun actionTextRes(button: PatchSheetButton?): Int? = when (button) {
    PatchSheetButton.REMOVE_NOW -> R.string.patch_remove_now
    PatchSheetButton.CONFIRM -> R.string.patch_confirm
    PatchSheetButton.STILL_WEARING -> R.string.patch_still_wearing
    PatchSheetButton.DELETE, PatchSheetButton.SAVE, null -> null
}

/** What the bottom row's buttons need, in px: its height, and the widths that show each label in full. */
private class PatchRowSizes(
    val height: Int,
    val action: Int,
    val second: Int,
    val delete: Int,
    val save: Int,
)

private fun ButtonColors.lerpTo(other: ButtonColors, fraction: Float) = copy(
    containerColor = lerp(containerColor, other.containerColor, fraction),
    contentColor = lerp(contentColor, other.contentColor, fraction),
)

/** Delete as an icon alone. */
private val DeleteIconWidth = 48.dp

/** The Labeled Icon Rule's: less padding on the icon's side, so icon and label read as centered. */
private val OpticalIconInset = 2.dp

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
