package com.mkx.hrttracker.ui.log

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.isValidPatchRemoval
import com.mkx.hrttracker.model.medication.PatchRowFit
import com.mkx.hrttracker.model.medication.PatchRowSlot
import com.mkx.hrttracker.model.medication.PatchSectionLabel
import com.mkx.hrttracker.model.medication.PatchSheetButton
import com.mkx.hrttracker.model.medication.PatchStatus
import com.mkx.hrttracker.model.medication.PatchWearDraft
import com.mkx.hrttracker.model.medication.patchRowFit
import com.mkx.hrttracker.model.medication.patchSaveReplaces
import com.mkx.hrttracker.model.medication.patchSectionLabel
import com.mkx.hrttracker.model.medication.patchSheetRow
import com.mkx.hrttracker.model.medication.patchSheetShowsSave
import com.mkx.hrttracker.model.medication.patchShowsWearTime
import com.mkx.hrttracker.model.medication.patchSlotWidth
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HrtButton
import com.mkx.hrttracker.ui.components.HrtSheetScaffold
import com.mkx.hrttracker.ui.components.HrtTooltipBox
import com.mkx.hrttracker.ui.components.SplitRowDivider
import com.mkx.hrttracker.ui.components.HrtDateTimeGroup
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
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import com.mkx.hrttracker.util.pickedAt
import com.mkx.hrttracker.util.repeatedHourOffset

/**
 * The patch sheet: a PATCH_ON record's plan and medication, its wear time as a status row (and,
 * while worn, the Remove automatically row), and when it went on. Its bottom row
 * ([patchSheetRow]): Delete and Remove now while worn; after it came off by its wear time, Delete
 * and Confirm; after it was taken off by hand or a "Remove patch" record ended it, Delete. Save
 * joins them while something is unsaved, half the row, with Delete and the action as icons beside
 * it (after it came off by its wear time, Delete alone), and always where Delete would stand alone
 * at rest ([patchSheetShowsSave]). Once it came off, the status row is a split row: its text side
 * opens to edit the removal time by hand, and the X at its end is "Still wearing it", a draft the
 * row previews and Save writes (not on one a "Remove patch" record ended: that record holds the
 * removal). A removed patch has no Remove automatically row, and its section reads Removed.
 * [sheetPatch] is the live record.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PatchSheet(
    uiState: MedicationLogEntryUiState,
    sheetPatch: PatchSheetFacts?,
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
        patchTimeText(LocalDateTime.ofInstant(at, zone), today, timeFormatter, dateFormatter)
    }
    // Before the live record lands, as it opens: worn until removed. The layout follows the saved
    // record; the status row follows the drafts, as Save would write them.
    val patch = sheetPatch?.facts
    val savedStatus = patch?.statusAt(now) ?: PatchStatus.Wearing(null)
    val removedAtDraft = uiState.patchRemovedAtDraft
    // "Still wearing it", drafted: its removal time goes, and its wear time is switched off.
    val cleared = uiState.patchEndCleared
    val appliedAtDraft = uiState.appliedInstant()
    // None while the drafted times would take the patch off before it went on: Save says so, and
    // the status row keeps the saved record's, or the picked removal, so its error reads against it.
    // It pairs anew with the first "Remove patch" after its drafted application time.
    val draft = sheetPatch?.let { sheet ->
        val record = sheet.facts.record
        val removedAtOrSaved = if (cleared) null else removedAtDraft ?: record.patchRemovedAt
        if (!isValidPatchRemoval(MedicationApplicationType.PATCH_ON, appliedAtDraft, removedAtOrSaved)) return@let null
        sheet.drafted(
            record.copy(
                appliedAt = appliedAtDraft,
                patchWearHours = uiState.patchWear.hours,
                patchRemovedAt = removedAtOrSaved,
            ),
        )
    }
    val status = draft?.statusAt(now)
        ?: removedAtDraft?.let { at -> PatchStatus.RemovedManually(at, null) }
        ?: savedStatus
    // Its wear time, only while worn (as it opens: shown). It stays while its wheels hold an edit,
    // when the wear time runs out with the sheet open, and comes back once "Still wearing it"
    // drafts the patch as worn.
    val showsWearTime = patchShowsWearTime(savedStatus) || uiState.isPatchWearEdited ||
        (cleared && status is PatchStatus.Wearing)
    // The removal time the status row edits by hand, drafted or saved (after it came off by its
    // wear time: that time, until one is picked). Not one a "Remove patch" record ended: that
    // record holds the time, and is edited itself. Nor once "Still wearing it" is drafted: the row
    // then reads what Save leaves, Wearing or a "Remove patch" record's removal.
    val removedAt = if (cleared) null else when (savedStatus) {
        // The drafted automatic time, as the row shows it (an edited application time moves it).
        is PatchStatus.RemovedAutomatically -> removedAtDraft ?: (status as? PatchStatus.RemovedAutomatically)?.at ?: savedStatus.at
        is PatchStatus.RemovedManually -> savedStatus.takeIf { it.removalRecordUuid == null }
            ?.let { removed -> removedAtDraft ?: removed.at }
        is PatchStatus.Wearing -> null
    }
    // A patch logged ahead of time is not on yet: no row says it is worn, and it has no Remove now.
    val started = !appliedAtDraft.isAfter(now)
    val showsStatus = started || status !is PatchStatus.Wearing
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
                isSheetOpen = sheetState.currentValue == SheetValue.Expanded,
                status = savedStatus,
                draft = status,
                started = started,
                // Save where Delete would stand alone.
                unsaved = patchSheetShowsSave(savedStatus, uiState.hasUnsavedPatchEdit(patch), started),
                onAction = { button ->
                    if (!locked) {
                        when (button) {
                            PatchSheetButton.REMOVE_NOW -> onRemoveNow()
                            PatchSheetButton.CONFIRM -> onConfirm()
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

        if (showsStatus || showsWearTime) {
            Spacer(modifier = Modifier.height(8.dp))
            MedicationEditorSectionLabel(
                stringResource(
                    // By the saved record; by the draft once "Still wearing it" is drafted.
                    when (if (showsWearTime) PatchSectionLabel.WEAR_TIME else patchSectionLabel(if (cleared) status else savedStatus)) {
                        PatchSectionLabel.WEAR_TIME -> R.string.patch_wear_time
                        PatchSectionLabel.REMOVED -> R.string.patch_removed_label
                    },
                ),
            )
            Column {
                val count = if (showsWearTime) 2 else 1
                when {
                    // Not on yet: its wear time alone.
                    !showsStatus -> Unit
                    removedAt != null -> PatchRemovalRow(
                        status = status,
                        timeText = timeText,
                        count = count,
                        removedAt = removedAt,
                        onRemovedAtChange = { at -> if (!isSaving) onRemovedAtChange(at) },
                        onNow = { if (!isSaving) onRemovedNow() },
                        onStillWearing = { if (!isSaving) onStillWearing() },
                        appliedAt = appliedAtDraft,
                        zone = zone,
                        recordZone = uiState.appliedZoneId,
                        dateText = dateFormatter,
                        timeFormatter = timeFormatter,
                    )
                    else -> PatchStatusRow(
                        status = status,
                        wornShare = (draft ?: patch)?.wornShareAt(now),
                        timeText = timeText,
                        count = count,
                    )
                }
                // It grows in from its top when "Still wearing it" brings it back, as a row joins an
                // HrtSection (Settings' Repeat reminders); it leaves at once, as it did.
                AnimatedVisibility(
                    visible = showsWearTime,
                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = ExitTransition.None,
                ) {
                    PatchWearCard(
                        draft = uiState.patchWear,
                        isSaving = isSaving,
                        onDraftChange = { draft -> if (!isSaving) onPatchWearChange(draft) },
                        onScrollingChange = { scrolling -> isPatchWearScrolling = scrolling },
                        showsSectionLabel = false,
                        index = if (showsStatus) 1 else 0,
                        count = if (showsStatus) 2 else 1,
                        // The segment gap under the status row, as the group's spacing gave it.
                        modifier = Modifier.padding(
                            top = if (showsStatus) dimensionResource(R.dimen.list_segment_gap) else 0.dp,
                        ),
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
            appliedDateText = dateFormatter,
            appliedTimeText = { it.format(timeFormatter) },
            appliedZoneId = uiState.appliedZoneId,
            appliedOffset = uiState.appliedOffset,
            onAppliedDateChange = { if (!isSaving) onAppliedDateChange(it) },
            onAppliedTimeChange = { if (!isSaving) onAppliedTimeChange(it) },
            errorText = uiState.patchErrorRes
                ?.takeIf { it == R.string.patch_error_applied_after_removal }
                ?.let { stringResource(it) },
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
 * automatically turned on past its wear time drafts it. Or Manually removed by a "Remove patch"
 * record, which that record edits.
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
        leadingContent = { PatchStickerIcon(status) },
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
private fun PatchStickerIcon(status: PatchStatus) {
    Icon(
        // Once it came off, by its wear time or by hand: the "Remove patch" icon.
        painter = painterResource(if (status is PatchStatus.Wearing) R.drawable.ic_sticker else R.drawable.ic_tab_close_inactive),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * Which pass of a repeated fall-back hour a time edited from [at] means: [at]'s own in such an hour,
 * else the last one seen, so a time moved out of the hour and back keeps its pass. Null with none seen.
 */
@Composable
internal fun rememberRepeatedHourPass(at: ZonedDateTime): ZoneOffset? {
    val current = at.repeatedHourOffset()
    var lastSeen by rememberSaveable { mutableStateOf(current) }
    SideEffect { if (current != null) lastSeen = current }
    return current ?: lastSeen
}

/**
 * The status row once the patch came off, by its wear time or by hand: Automatically or Manually
 * removed, and when. A split row, as SplitSwitchListItem draws the worn sheet's Remove
 * automatically row: a tap on its text side opens it to a date, a time and Now, which draft a
 * removal by hand at [removedAt]'s other half kept; the X at its end is "Still wearing it"
 * ([onStillWearing]), named by its tooltip on a long press. While the draft is worn (a later
 * put-on time) it reads Wearing, stays shut and has no X.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PatchRemovalRow(
    status: PatchStatus,
    timeText: (Instant) -> String,
    count: Int,
    removedAt: Instant,
    onRemovedAtChange: (Instant) -> Unit,
    onNow: () -> Unit,
    onStillWearing: () -> Unit,
    appliedAt: Instant,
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
    val stateText = stringResource(if (open) R.string.home_low_stock_expanded_state else R.string.home_low_stock_collapsed_state)
    val actionText = stringResource(if (open) R.string.patch_status_collapse else R.string.patch_status_expand)

    val removedAtZoned = removedAt.atZone(zone)
    val repeatedHourPass = rememberRepeatedHourPass(removedAtZoned)
    // On its own pass of an hour the clocks repeat, as Put on's; the other when only that one is
    // after the patch went on and not ahead.
    val onPicked = { picked: LocalDateTime ->
        onRemovedAtChange(
            pickedAt(picked, zone, repeatedHourPass, from = appliedAt, until = Instant.now()).toInstant(),
        )
    }
    // The header takes the tap, and its ripple covers the header's whole row, the other side's
    // too, but not the opened fields: on some phones (Samsung's) a ripple keeps the size it had at
    // the press, so it would cover only the closed card as it opens. Its press rounds the card's
    // corners, as a clickable row's does.
    val headerSource = remember { MutableInteractionSource() }

    EditorSegmentedListItem(
        index = 0,
        count = count,
        modifier = Modifier.fillMaxWidth(),
        pressInteractions = headerSource,
        contentPadding = PaddingValues(0.dp),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .indication(headerSource, ripple()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = headerSource,
                            indication = null,
                            enabled = canOpen,
                            onClickLabel = actionText,
                        ) { expanded = !open }
                        .semantics { if (canOpen) stateDescription = stateText }
                        .padding(
                            start = start,
                            end = if (canOpen) 12.dp else end,
                            top = padding.calculateTopPadding(),
                            bottom = padding.calculateBottomPadding(),
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PatchStickerIcon(status)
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
                }
                if (canOpen) {
                    // The other side: "Still wearing it". Its icon sits at the row's end inset.
                    val stillWearing = stringResource(R.string.patch_still_wearing)
                    SplitRowDivider()
                    HrtTooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                        tooltip = { PlainTooltip { Text(stillWearing) } },
                        state = rememberTooltipState(),
                    ) {
                        IconButton(onClick = onStillWearing, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = stillWearing,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            // As PatchWearCard opens its wheels.
            AnimatedVisibility(
                visible = open,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
            ) {
                // 6dp more than the row's own 10dp bottom inset: 16dp, as the fields sit from its start.
                Column(modifier = Modifier.padding(start = start, end = end, bottom = padding.calculateBottomPadding() + 6.dp)) {
                    // As Put on's, with Now after the time.
                    HrtDateTimeGroup(
                        date = removedAtZoned.toLocalDate(),
                        time = removedAtZoned.toLocalTime(),
                        dateText = dateText(removedAtZoned.toLocalDate()),
                        timeText = removedAtZoned.toLocalTime().format(timeFormatter),
                        // The time of day stays.
                        onDateChange = { date -> onPicked(date.atTime(removedAtZoned.toLocalTime())) },
                        // The date stays.
                        onTimeChange = { time -> onPicked(removedAtZoned.toLocalDate().atTime(time)) },
                        // Where the date pickers' days are: the phone's zone, not the record's.
                        minimumDate = appliedAt.atZone(zone).toLocalDate(),
                        maximumDate = LocalDate.now(zone),
                        onNow = onNow,
                    )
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
 * The worn share of the wear time; full with a check once it came off by it. M3 Expressive's
 * determinate ring as it comes: rounded ends and a gap to the track.
 */
@Composable
private fun PatchRing(progress: Float, checked: Boolean) {
    // Checked, it says what the row's title already does: nothing for TalkBack.
    val label = if (checked) null else stringResource(R.string.patch_ring_worn_share, (progress * 100).roundToInt())
    Box(
        modifier = Modifier
            .size(32.dp)
            .clearAndSetSemantics { label?.let { contentDescription = it } },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.size(32.dp),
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
 * The bottom row by [patchSheetRow], in an M3 standard (not connected) button group. At rest the
 * labels share the row by [patchRowFit]. While something is [unsaved],
 * Save grows in at the row's end to half of it, a pill as wide as it has grown, Save whole behind
 * it from its end, fading in as the filled role moves to it from the action. Beside it Delete and
 * the action shrink to a quarter each, their labels giving way to their icons, or the actions fade
 * out as Delete takes their room. While the draft is another kind, the action filled at rest
 * turns into Save where it stands instead, its label crossfading ([patchSaveReplaces]). Each
 * button's part of the row moves on one spring, so the parts add up to the row all along. A button as its icon alone shows its label in a tooltip on a long
 * press, which takes no click. Every button is as tall as the tallest label needs, so they grow
 * together with the font.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PatchSheetButtons(
    isSheetOpen: Boolean,
    status: PatchStatus,
    draft: PatchStatus,
    started: Boolean,
    unsaved: Boolean,
    // The saved record's action: Remove now or Confirm.
    onAction: (PatchSheetButton) -> Unit,
    onDelete: () -> Unit,
    onSave: () -> Unit,
) {
    // The record lands as the sheet slides up: its buttons are just there, as HrtSheetButtons'.
    val spec = if (isSheetOpen) MaterialTheme.motionScheme.fastSpatialSpec<Float>() else snap()
    val restRow = patchSheetRow(status, unsaved = false, started = started)
    // Save, once it stands at the row's end, stays there when the draft turns another kind: only
    // the action leaves, and Delete takes its room.
    var saveStands by remember { mutableStateOf(false) }
    val replaced = patchSaveReplaces(status, unsaved, draft, started, saveStands)
    SideEffect { saveStands = unsaved && replaced == null }
    // Save's slot given to the action that turns into it, if any.
    val liveRow = patchSheetRow(status, unsaved, draft, started)
        .map { if (replaced != null && it.button == PatchSheetButton.SAVE) it.copy(button = replaced) else it }
        .associateBy { it.button }
    // How a leaving action shows as it goes: as it would beside Save in its own kind.
    val sameKindRow = patchSheetRow(status, unsaved, started = started).associateBy { it.button }
    val saveProgress by animateFloatAsState(
        targetValue = if (unsaved && replaced == null) 1f else 0f,
        animationSpec = spec,
        label = "Save",
    )
    val shown = saveProgress.coerceIn(0f, 1f)
    // The action filled at rest: the filled role moves from it to Save, as Save grows in. None
    // beside Delete alone, which stays tonal.
    val filledAtRest = restRow.firstOrNull { it.filled }?.button
    val filledColors = ButtonDefaults.buttonColors()
    val tonalColors = ButtonDefaults.filledTonalButtonColors()
    val actionColors = filledColors.lerpTo(tonalColors, shown)
    val saveColors = tonalColors.lerpTo(filledColors, shown)
    val tooltips = PatchSheetButton.entries.associateWith { rememberTooltipState() }
    val tooltipPosition = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above)
    val labels = PatchSheetButton.entries.associateWith { stringResource(it.labelRes) }
    val gap = ButtonGroupDefaults.HorizontalArrangement.spacing
    val labelPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight)

    // What each button needs to show its label in full, and the row's height, measured as the
    // buttons lay them out (in px).
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val textMeasurer = rememberTextMeasurer()
    // As a button styles its label.
    val textStyle = LocalTextStyle.current.merge(MaterialTheme.typography.labelLarge)
    val sizes = remember(textMeasurer, textStyle, density, layoutDirection, labels) {
        with(density) {
            val texts = labels.mapValues { (_, text) ->
                textMeasurer.measure(text, textStyle, maxLines = 1, softWrap = false).size
            }
            val sides = labelPadding.calculateStartPadding(layoutDirection).roundToPx() +
                labelPadding.calculateEndPadding(layoutDirection).roundToPx()
            PatchRowSizes(
                widths = texts.mapValues { (_, text) -> (sides + text.width).toFloat() },
                height = maxOf(
                    ButtonDefaults.MinHeight.roundToPx(),
                    texts.values.maxOf { it.height } +
                        labelPadding.calculateTopPadding().roundToPx() + labelPadding.calculateBottomPadding().roundToPx(),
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
        val width = constraints.maxWidth.toFloat()
        val gapPx = with(density) { gap.toPx() }
        // At rest: Delete as wide as the action, as its label, or as its icon alone, and the
        // action takes the rest. One action at most beside Delete.
        val actions = restRow.map { it.button } - PatchSheetButton.DELETE
        val fit = if (actions.isEmpty()) {
            null
        } else {
            patchRowFit(width, gapPx, sizes.widths.getValue(PatchSheetButton.DELETE), sizes.widths.getValue(actions.single()))
        }
        val restDelete = when (fit) {
            null -> width
            PatchRowFit.EVEN -> (width - gapPx * actions.size) / (actions.size + 1)
            PatchRowFit.NARROW_DELETE -> sizes.widths.getValue(PatchSheetButton.DELETE)
            PatchRowFit.ICON_DELETE -> with(density) { DeleteIconWidth.toPx() }
        }
        val room = width - restDelete - gapPx * actions.size
        val restWidths = actions.associateWith { room }
        fun PatchRowSlot.showsIcon() =
            iconOnly || (button == PatchSheetButton.DELETE && share == null && fit == PatchRowFit.ICON_DELETE)

        // Each button's part of the row and the gap before it, of the row and a gap; Delete takes
        // what the others leave. Its presence, and how far its label has given way to its icon.
        val parts = PatchSheetButton.entries.associateWith { button ->
            val slot = liveRow[button]
            val target = when {
                slot == null -> 0f
                slot.share != null -> slot.share
                else -> (restWidths[button] ?: 0f).plus(gapPx) / (width + gapPx)
            }
            animateFloatAsState(targetValue = target, animationSpec = spec, label = "Part $button").value.coerceAtLeast(0f)
        }
        val presence = PatchSheetButton.entries.associateWith { button ->
            val target = if (button in liveRow) 1f else 0f
            animateFloatAsState(targetValue = target, animationSpec = spec, label = "In $button").value.coerceIn(0f, 1f)
        }
        val iconProgress = PatchSheetButton.entries.associateWith { button ->
            val target = if ((liveRow[button] ?: sameKindRow[button])?.showsIcon() == true) 1f else 0f
            animateFloatAsState(targetValue = target, animationSpec = spec, label = "Icon $button").value.coerceIn(0f, 1f)
        }
        // How far an action's label has turned into Save's.
        val saveLabelProgress = PatchSheetButton.entries.associateWith { button ->
            val target = if (button == replaced) 1f else 0f
            animateFloatAsState(targetValue = target, animationSpec = spec, label = "As Save $button").value.coerceIn(0f, 1f)
        }
        val saveWidthPx = patchSlotWidth(0.5f, width, gapPx).roundToInt()
        val buttons = PatchSheetButton.entries.filter { it == PatchSheetButton.DELETE || it in liveRow || parts.getValue(it) > 0f }
        // ponytail: the parts always add up to the row's, so nothing overflows into a menu.
        ButtonGroup(
            overflowIndicator = { },
            modifier = Modifier.fillMaxWidth(),
            // Each gap is in the button after it, so a button brings its own as it grows in.
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            buttons.forEach { button ->
                val label = labels.getValue(button)
                customItem(
                    menuContent = { },
                    buttonGroupContent = {
                        val itemModifier = if (button == PatchSheetButton.DELETE) {
                            Modifier.weight(1f)
                        } else {
                            Modifier
                                .width(with(density) { (parts.getValue(button) * (width + gapPx)).toDp() })
                                .padding(start = gap)
                        }
                        Box(itemModifier) {
                            if (button == PatchSheetButton.SAVE) {
                                // A pill as wide as Save has grown, Save whole behind it from its
                                // end, so its shape stays round. Once grown it is the pill's own
                                // width.
                                HrtButton(
                                    text = label,
                                    onClick = onSave,
                                    colors = saveColors,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(rowHeight)
                                        .graphicsLayer { alpha = shown }
                                        .clip(CircleShape)
                                        .layout { measurable, constraints ->
                                            val whole = if (shown < 1f) maxOf(constraints.maxWidth, saveWidthPx) else constraints.maxWidth
                                            val placeable = measurable.measure(constraints.copy(minWidth = whole, maxWidth = whole))
                                            layout(constraints.maxWidth, placeable.height) {
                                                placeable.place(constraints.maxWidth - placeable.width, 0)
                                            }
                                        },
                                )
                            } else {
                                val icon = iconProgress.getValue(button)
                                val iconOnly = (liveRow[button] ?: sameKindRow[button])?.showsIcon() == true
                                // A leaving action takes no click.
                                val onClick = when {
                                    button == PatchSheetButton.DELETE -> onDelete
                                    button == replaced -> onSave
                                    button in liveRow -> { -> onAction(button) }
                                    else -> { -> }
                                }
                                HrtTooltipBox(
                                    positionProvider = tooltipPosition,
                                    tooltip = { PlainTooltip { Text(label) } },
                                    state = tooltips.getValue(button),
                                    enableUserInput = iconOnly,
                                ) {
                                    Button(
                                        onClick = onClick,
                                        colors = if (button == filledAtRest) actionColors else tonalColors,
                                        contentPadding = PaddingValues(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(rowHeight)
                                            .graphicsLayer { alpha = presence.getValue(button) },
                                    ) {
                                        // The label, giving way to the icon or to Save's label in its
                                        // place: only one of them at rest, read out by TalkBack.
                                        val asSave = saveLabelProgress.getValue(button)
                                        val texts = listOf(
                                            label to (1f - icon) * (1f - asSave),
                                            labels.getValue(PatchSheetButton.SAVE) to asSave,
                                        )
                                        Box(contentAlignment = Alignment.Center) {
                                            for ((text, textAlpha) in texts) {
                                                if (textAlpha > 0f) {
                                                    Text(
                                                        text = text,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier
                                                            .padding(
                                                                start = labelPadding.calculateStartPadding(layoutDirection),
                                                                end = labelPadding.calculateEndPadding(layoutDirection),
                                                            )
                                                            .graphicsLayer { alpha = textAlpha },
                                                    )
                                                }
                                            }
                                            val iconRes = button.iconRes
                                            val iconAlpha = icon * (1f - asSave)
                                            if (iconAlpha > 0f && iconRes != null) {
                                                Icon(
                                                    painter = painterResource(iconRes),
                                                    contentDescription = label,
                                                    modifier = Modifier
                                                        .size(ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight))
                                                        .graphicsLayer { alpha = iconAlpha },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

private val PatchSheetButton.labelRes: Int
    get() = when (this) {
        PatchSheetButton.DELETE -> R.string.delete_entries_confirm
        PatchSheetButton.REMOVE_NOW -> R.string.patch_remove_now
        PatchSheetButton.CONFIRM -> R.string.patch_confirm
        PatchSheetButton.SAVE -> R.string.save
    }

/** Its icon, shown in place of its label as an icon-only button; Confirm and Save are never one. */
private val PatchSheetButton.iconRes: Int?
    get() = when (this) {
        PatchSheetButton.DELETE -> R.drawable.ic_delete
        // As the "Remove patch" and the put-on patch records show.
        PatchSheetButton.REMOVE_NOW -> R.drawable.ic_tab_close_inactive
        PatchSheetButton.CONFIRM, PatchSheetButton.SAVE -> null
    }

/** What the bottom row's buttons need, in px: its height, and the widths that show each label in full. */
private class PatchRowSizes(
    val widths: Map<PatchSheetButton, Float>,
    val height: Int,
)

private fun ButtonColors.lerpTo(other: ButtonColors, fraction: Float) = copy(
    containerColor = lerp(containerColor, other.containerColor, fraction),
    contentColor = lerp(contentColor, other.contentColor, fraction),
)

/** Delete as an icon alone, at rest when the row is short of room. */
private val DeleteIconWidth = 48.dp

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
