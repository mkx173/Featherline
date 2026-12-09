package com.mkx.hrttracker.ui.log

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.minus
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.takeOrElse
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.isValidPatchRemoval
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.PatchSheetButton
import com.mkx.hrttracker.model.medication.PatchSplitFit
import com.mkx.hrttracker.model.medication.PatchStatus
import com.mkx.hrttracker.model.medication.PatchWearDraft
import com.mkx.hrttracker.model.medication.patchSheetRow
import com.mkx.hrttracker.model.medication.patchSplitFit
import com.mkx.hrttracker.ui.components.DatePickerModal
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HrtButton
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
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * The patch sheet: a PATCH_ON record's plan and medication, its wear time as a status row (and,
 * while worn, the Remove automatically row), and when it went on. Its bottom row
 * ([patchSheetRow]): Delete and Remove now while worn; after it came off by its wear time, Delete
 * and Took it off now, with Still wearing it in the split button's menu; after it was taken off by
 * hand, Delete and Still wearing it (after a legacy patch's "Remove patch" record: Delete alone).
 * Save joins them while something is unsaved. A legacy patch has no wear time, so no Remove
 * automatically row. [patch] is the live record.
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
    // Remove now and Took it off now.
    onRemoveNow: () -> Unit,
    onDeleteClick: () -> Unit,
    onSaveClick: () -> Unit,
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
    // record; the status row follows the drafts, as Save would write them.
    val savedStatus = patch?.statusAt(now) ?: PatchStatus.Wearing(null)
    val isWearing = savedStatus is PatchStatus.Wearing
    // Its wear time, while worn; a legacy patch has none (as it opens: shown).
    val showsWearTime = isWearing && patch?.record?.patchLegacy != true
    val removedAtDraft = uiState.patchRemovedAtDraft
    val appliedAtDraft = uiState.appliedAt().toInstant()
    // None while the drafted times would take the patch off before it went on: Save says so, and
    // the status row keeps the saved record's.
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
    val status = draft?.statusAt(now) ?: savedStatus
    // The Manually removed row's time, drafted or saved: what its pickers start from. Not a legacy
    // patch's: its "Remove patch" record holds that time, and is edited itself.
    val removedAt = (savedStatus as? PatchStatus.RemovedManually)
        ?.takeIf { removed -> removed.legacyRemovalRecordUuid == null }
        ?.let { removed -> removedAtDraft ?: removed.at }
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
                onRemoveNow = { if (!locked) onRemoveNow() },
                onStillWearing = { if (!locked) onStillWearing() },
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
        MedicationEditorSectionLabel(stringResource(R.string.patch_wear_time))
        Column(verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.list_segment_gap))) {
            PatchStatusRow(
                status = status,
                wornShare = (draft ?: patch)?.wornShareAt(now),
                timeText = timeText,
                count = if (showsWearTime) 2 else 1,
                removedAt = removedAt,
                onRemovedAtChange = { at -> if (!isSaving) onRemovedAtChange(at) },
                // Where the date pickers' days are: the phone's zone, not the record's.
                appliedDate = appliedAtDraft.atZone(zone).toLocalDate(),
                zone = zone,
            )
            if (showsWearTime) {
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
    }
}

/**
 * Wearing / Automatically removed / Manually removed, with its ring, its check or its pencil.
 * With [removedAt], the row was taken off by hand and edits that time: a date, then a time.
 */
@Composable
private fun PatchStatusRow(
    status: PatchStatus,
    wornShare: Double?,
    timeText: (Instant) -> String,
    count: Int,
    removedAt: Instant?,
    onRemovedAtChange: (Instant) -> Unit,
    appliedDate: LocalDate,
    zone: ZoneId,
) {
    val supporting = when (status) {
        is PatchStatus.Wearing -> status.until
            ?.let { until -> stringResource(R.string.patch_status_until, timeText(until)) }
            ?: stringResource(R.string.patch_status_until_removed)
        is PatchStatus.RemovedAutomatically -> timeText(status.at)
        // The picked time even while Save would refuse it, so its error reads against it.
        is PatchStatus.RemovedManually -> timeText(removedAt ?: status.at)
    }
    var pickingDate by remember { mutableStateOf(false) }
    var pickedDate by remember { mutableStateOf<LocalDate?>(null) }
    val removedAtZoned = removedAt?.atZone(zone)
    if (removedAtZoned != null && pickingDate) {
        DatePickerModal(
            onDateSelected = { date -> pickedDate = date },
            onDismiss = { pickingDate = false },
            initialSelectedDate = removedAtZoned.toLocalDate(),
            minimumDate = appliedDate,
            maximumDate = LocalDate.now(zone),
        )
    }
    val date = pickedDate
    if (removedAtZoned != null && date != null) {
        TimePickerModal(
            onTimeSelected = { time ->
                onRemovedAtChange(date.atTime(time).atZone(zone).toInstant())
                true
            },
            onDismiss = { pickedDate = null },
            initialTime = removedAtZoned.toLocalTime(),
            is24Hour = rememberUses24HourTimeFormat(),
        )
    }

    EditorSegmentedListItem(
        index = 0,
        count = count,
        onClick = if (removedAtZoned != null) ({ pickingDate = true }) else null,
        modifier = Modifier.fillMaxWidth(),
        leadingContent = {
            Icon(
                painter = painterResource(R.drawable.ic_sticker),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        supportingContent = { Text(supporting) },
        // The pencil while the row edits its time, whatever the drafted time does; the row is the target.
        trailingContent = when {
            removedAt != null -> ({
                Icon(
                    painter = painterResource(R.drawable.ic_edit),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            })
            status is PatchStatus.RemovedAutomatically -> ({ PatchRing(1f, checked = true) })
            else -> wornShare?.let { share -> { PatchRing(share.toFloat(), checked = false) } }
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
 * one progress. Beside an action, Delete is drawn by [patchSplitFit]. A [draft] of another kind
 * takes the action out: it fades as Delete and Save take its room. Every button is as tall as the
 * tallest label needs, so they grow together with the font.
 */
@Composable
private fun PatchSheetButtons(
    status: PatchStatus,
    draft: PatchStatus,
    unsaved: Boolean,
    onRemoveNow: () -> Unit,
    onStillWearing: () -> Unit,
    onDelete: () -> Unit,
    onSave: () -> Unit,
) {
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val saveShare by animateFloatAsState(targetValue = if (unsaved) 1f else 0f, animationSpec = spec, label = "Save")
    val shown = saveShare.coerceIn(0f, 1f)
    val saveShown = unsaved || saveShare > 0f
    // The saved record's action, the one filled at rest: the filled role moves from it to Save, as
    // Save grows in. None beside Delete alone, which stays tonal.
    val action = patchSheetRow(status, unsaved = false).firstOrNull { it != PatchSheetButton.DELETE }
    val actionLive = action != null && action in patchSheetRow(status, unsaved, draft)
    val actionShare by animateFloatAsState(
        targetValue = if (actionLive) 1f else 0f,
        animationSpec = spec,
        label = "Action",
    )
    // Delete beside an action, Remove now, Still wearing it or the split button, drawn by
    // patchSplitFit; still while the action leaves, so its room goes to Delete and Save gradually.
    val paired = action != null && actionShare > 0f
    val actionKept = actionShare.coerceIn(0f, 1f)
    val buttons = patchSheetRow(status, saveShown, if (paired) status else draft)
    val split = PatchSheetButton.TOOK_IT_OFF_NOW in buttons
    // A leaving action takes no click.
    val removeNowClick = { if (actionLive) onRemoveNow() }
    val stillWearingClick = { if (actionLive) onStillWearing() }
    val sources = remember { PatchSheetButton.entries.associateWith { MutableInteractionSource() } }
    // The chevron's own, so a press on one part of the split button does not show on the other.
    val chevronSource = remember { MutableInteractionSource() }
    var menuOpen by remember { mutableStateOf(false) }
    val gap = ButtonGroupDefaults.HorizontalArrangement.spacing
    val deleteText = stringResource(R.string.delete_entries_confirm)
    val deleteIcon = painterResource(R.drawable.ic_delete)
    val removeNowText = stringResource(R.string.patch_remove_now)
    val tookItOffText = stringResource(R.string.patch_took_it_off_now)
    val stillWearingText = stringResource(R.string.patch_still_wearing)
    val moreText = stringResource(R.string.more_options)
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
    val sizes = remember(
        textMeasurer, textStyle, density, layoutDirection, deleteText, removeNowText, tookItOffText, stillWearingText, saveText,
    ) {
        with(density) {
            val texts = listOf(deleteText, removeNowText, tookItOffText, stillWearingText, saveText)
                .associateWith { textMeasurer.measure(it, textStyle, maxLines = 1, softWrap = false).size }
            val button = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight)
            val leading = SplitButtonDefaults.leadingButtonContentPaddingFor(SplitButtonDefaults.SmallContainerHeight)
            val leadingStart = leading.calculateStartPadding(layoutDirection)
            val leadingEnd = leading.calculateEndPadding(layoutDirection).roundToPx()
            val buttonStart = button.calculateStartPadding(layoutDirection)
            val buttonEnd = button.calculateEndPadding(layoutDirection).roundToPx()
            val tookItOff = texts.getValue(tookItOffText).width
            PatchRowSizes(
                removeNow = buttonStart.roundToPx() + texts.getValue(removeNowText).width + buttonEnd,
                stillWearing = buttonStart.roundToPx() + texts.getValue(stillWearingText).width + buttonEnd,
                height = maxOf(
                    ButtonDefaults.MinHeight.roundToPx(),
                    texts.values.maxOf { it.height } +
                        button.calculateTopPadding().roundToPx() + button.calculateBottomPadding().roundToPx(),
                ),
                // HrtButton's: its icon in a 24dp box, 2dp less padding on that side.
                delete = (buttonStart - OpticalIconInset).roundToPx() + 24.dp.roundToPx() +
                    ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight).roundToPx() +
                    texts.getValue(deleteText).width + buttonEnd,
                leading = (leadingStart - OpticalIconInset).roundToPx() + SplitButtonDefaults.LeadingIconSize.roundToPx() +
                    ButtonDefaults.IconSpacing.roundToPx() + tookItOff + leadingEnd,
                leadingWithoutIcon = leadingStart.roundToPx() + tookItOff + leadingEnd,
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
        val splitTrailingPx = with(density) { (SplitButtonDefaults.Spacing + SplitTrailingWidth).roundToPx() }
        // Remove now or Still wearing it stands in for the split's leading part, with no chevron
        // and no icon.
        val actionWidth = if (PatchSheetButton.REMOVE_NOW in buttons) sizes.removeNow else sizes.stillWearing
        fun fit(withSave: Boolean) = patchSplitFit(
            space = (constraints.maxWidth - if (withSave) gapPx + sizes.save else 0).toFloat(),
            gap = gapPx.toFloat(),
            splitTrailing = if (split) splitTrailingPx.toFloat() else 0f,
            deleteIconWidth = with(density) { SplitTrailingWidth.toPx() },
            deleteWidth = sizes.delete.toFloat(),
            leadingWidth = (if (split) sizes.leading else actionWidth).toFloat(),
            leadingWidthWithoutIcon = (if (split) sizes.leadingWithoutIcon else actionWidth).toFloat(),
            saveShown = withSave,
        )
        val restFit = fit(withSave = false)
        val saveFit = fit(withSave = true)
        val fit = if (saveShown) saveFit else restFit
        // Delete beside its action: as wide as the split's leading part or the action, as its
        // label, or its icon alone.
        val evenWidth = if (split) {
            (maxWidth - gap - SplitButtonDefaults.Spacing - SplitTrailingWidth) / 2
        } else {
            (maxWidth - gap) / 2
        }
        fun PatchSplitFit.deleteWidth(): Dp = when (this) {
            PatchSplitFit.EVEN -> evenWidth
            PatchSplitFit.NARROW_DELETE, PatchSplitFit.NO_CHECK_ICON -> with(density) { sizes.delete.toDp() }
            PatchSplitFit.ICON_DELETE, PatchSplitFit.MOST_ROOM -> SplitTrailingWidth
        }
        // Save beside a pair at its own width, else as wide as Delete; Delete alone takes what Save
        // leaves. As the action leaves, each moves from the one to the other, and the action keeps
        // what is left.
        val loneSaveWidth = (maxWidth - gap) / 2
        val saveWidth = if (paired) lerp(loneSaveWidth, with(density) { sizes.save.toDp() }, actionKept) else loneSaveWidth
        val deleteWidth = lerp(
            maxWidth - (gap + loneSaveWidth) * shown,
            lerp(restFit.deleteWidth(), saveFit.deleteWidth(), shown),
            actionKept,
        )
        // Its label once it has the room, as the action leaves.
        val deleteLabeled = !paired || fit.deleteLabeled || deleteWidth >= with(density) { sizes.delete.toDp() }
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
                            // After Delete: the gap is its own, outside the button.
                            PatchSheetButton.REMOVE_NOW, PatchSheetButton.STILL_WEARING -> HrtButton(
                                text = if (button == PatchSheetButton.REMOVE_NOW) removeNowText else stillWearingText,
                                onClick = if (button == PatchSheetButton.REMOVE_NOW) removeNowClick else stillWearingClick,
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
                            PatchSheetButton.TOOK_IT_OFF_NOW -> Box(
                                Modifier
                                    .weight(1f)
                                    .animateWidth(source)
                                    .graphicsLayer { alpha = actionKept }
                                    .padding(start = gap),
                            ) {
                                PatchSplitButton(
                                    colors = colors,
                                    source = source,
                                    chevronSource = chevronSource,
                                    height = rowHeight,
                                    checkIcon = fit.checkIcon,
                                    tookItOffText = tookItOffText,
                                    stillWearingText = stillWearingText,
                                    moreText = moreText,
                                    menuOpen = menuOpen,
                                    onMenuOpenChange = { menuOpen = it },
                                    onTookItOffNow = removeNowClick,
                                    onStillWearing = stillWearingClick,
                                )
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

/** What the bottom row's buttons need, in px: its height, and the widths that show each label in full. */
private class PatchRowSizes(
    val height: Int,
    val removeNow: Int,
    val stillWearing: Int,
    val delete: Int,
    val leading: Int,
    val leadingWithoutIcon: Int,
    val save: Int,
)

private fun ButtonColors.lerpTo(other: ButtonColors, fraction: Float) = copy(
    containerColor = lerp(containerColor, other.containerColor, fraction),
    contentColor = lerp(contentColor, other.contentColor, fraction),
)

/**
 * Took it off now, and Still wearing it in the menu: the M3 split button, [height] tall. Not an
 * HrtButton: a split button's parts are their own component, so the leading part keeps the
 * Labeled Icon Rule's centering by hand (2dp less padding on the icon's side), on one line. It
 * drops its [checkIcon] where the row is short of space, before the label is cut short.
 */
@Composable
private fun PatchSplitButton(
    colors: ButtonColors,
    source: MutableInteractionSource,
    chevronSource: MutableInteractionSource,
    height: Dp,
    checkIcon: Boolean,
    tookItOffText: String,
    stillWearingText: String,
    moreText: String,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    onTookItOffNow: () -> Unit,
    onStillWearing: () -> Unit,
) {
    val padding = SplitButtonDefaults.leadingButtonContentPaddingFor(SplitButtonDefaults.SmallContainerHeight)
    SplitButtonLayout(
        modifier = Modifier.fillMaxWidth().height(height),
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = onTookItOffNow,
                modifier = Modifier.fillMaxWidth(),
                colors = colors,
                contentPadding = if (checkIcon) padding.minus(PaddingValues(start = OpticalIconInset)) else padding,
                interactionSource = source,
            ) {
                if (checkIcon) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check_circle),
                        contentDescription = null,
                        modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize),
                    )
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                }
                Text(text = tookItOffText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        trailingButton = {
            // The menu hangs from the chevron, so it lines up with the row's end.
            Box {
                SplitButtonDefaults.TrailingButton(
                    checked = menuOpen,
                    onCheckedChange = onMenuOpenChange,
                    // As tall as the leading part: this box doesn't pass the row's height on.
                    modifier = Modifier.width(SplitTrailingWidth).fillMaxHeight(),
                    colors = colors,
                    interactionSource = chevronSource,
                ) {
                    val rotation by animateFloatAsState(if (menuOpen) 180f else 0f, label = "Chevron")
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = moreText,
                        modifier = Modifier
                            .size(SplitButtonDefaults.TrailingIconSize)
                            .graphicsLayer { rotationZ = rotation },
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpenChange(false) }) {
                    DropdownMenuItem(
                        text = { Text(stillWearingText) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_timer), contentDescription = null) },
                        onClick = {
                            onMenuOpenChange(false)
                            onStillWearing()
                        },
                    )
                }
            }
        },
    )
}

/** The split button's chevron, and Delete as an icon alone. */
private val SplitTrailingWidth = 48.dp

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
