package com.mkx.hrttracker.ui.catalog.stock

import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.repository.StockReceived
import com.mkx.hrttracker.data.repository.StockRecount
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.model.medication.MedicineStockProjection
import com.mkx.hrttracker.model.medication.RunwayProjection
import com.mkx.hrttracker.model.medication.formatStockCount
import com.mkx.hrttracker.ui.catalog.AdjustSheetTab
import com.mkx.hrttracker.ui.components.ConnectedButtonGroup
import com.mkx.hrttracker.ui.components.ConnectedButtonGroupLayout
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HazeModalBottomSheet
import com.mkx.hrttracker.ui.components.HrtButton
import com.mkx.hrttracker.ui.components.HrtFilledTonalButton
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.components.stockCountPluralQuantity
import com.mkx.hrttracker.ui.components.stockRateUnitRes
import com.mkx.hrttracker.ui.components.stockUnitNounPluralRes
import com.mkx.hrttracker.ui.hideBottomSheet
import com.mkx.hrttracker.ui.medication.LocalSheetDismissFocusRequester
import com.mkx.hrttracker.util.rememberAppLocale
import java.math.BigDecimal
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdjustStockSheet(
    projection: MedicineStockProjection,
    initialTab: AdjustSheetTab,
    receivedOnly: Boolean = false,
    previewRunway: (MedicineStock) -> RunwayProjection?,
    onRecount: (StockRecount) -> Unit,
    onReceived: (StockReceived) -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    onDismissRequest: () -> Unit,
    onCloseClick: (() -> Unit)? = null,
) {
    val appLocale = rememberAppLocale()
    val effectiveInitialTab = if (receivedOnly) AdjustSheetTab.RECEIVED else initialTab
    var activeTab by remember(effectiveInitialTab) { mutableStateOf(effectiveInitialTab) }
    val isContainer =
        projection.medicine.preparation is MedicinePreparation.InjectionMultiUseVial ||
                projection.medicine.preparation is MedicinePreparation.GelContainer
    val scope = rememberCoroutineScope()
    val resolvedOnCloseClick = onCloseClick ?: {
        hideBottomSheet(scope, sheetState, onDismissRequest)
    }

    val density = LocalDensity.current
    val navigationBarBottomPadding = with(density) {
        WindowInsets.navigationBars.getBottom(this).toDp()
    }

    HazeModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismissRequest,
        modifier = Modifier.consumeWindowInsets(WindowInsets.navigationBars),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = dimensionResource(R.dimen.padding_large),
                    end = dimensionResource(R.dimen.padding_large),
                    bottom =
                        dimensionResource(R.dimen.padding_large) + navigationBarBottomPadding,
                ),
        ) {
            // On API 26 the ModalBottomSheet window auto-focuses the first text
            // field, opening the IME on entry; a field's IME action then clears
            // focus and the window re-grants it to that same field, so the
            // keyboard won't dismiss. Parking focus on this non-text anchor —
            // requested on entry, and reused for IME dismissal via
            // LocalSheetDismissFocusRequester — avoids both.
            val dismissFocusAnchor = remember { FocusRequester() }
            LaunchedEffect(Unit) { dismissFocusAnchor.requestFocus() }
            Spacer(
                // Decorative dismiss anchor: focusable for the IME workaround
                // but kept out of the a11y/traversal tree so TalkBack and
                // keyboard navigation don't land on an empty stop.
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .focusRequester(dismissFocusAnchor)
                    .focusable(),
            )

            // Same header box as MedicationEditorSheetScaffold: 40 dp tall, 8 dp gap below.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ButtonDefaults.MinHeight),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.stock_adjust_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                HrtFilledTonalButton(
                    text = stringResource(R.string.stock_cancel),
                    onClick = resolvedOnCloseClick,
                    compact = true,
                )
            }

            Spacer(Modifier.height(dimensionResource(R.dimen.padding_small)))

            CompositionLocalProvider(
                LocalMinimumInteractiveComponentSize provides Dp.Unspecified
            ) {
                ConnectedButtonGroup(
                    modifier = Modifier.fillMaxWidth(),
                    options = AdjustSheetTab.entries,
                    selectedOption = activeTab,
                    optionLabel = { tab -> stringResource(tab.labelRes) },
                    onOptionSelected = { tab -> activeTab = tab },
                    enabled = !receivedOnly,
                    layout = ConnectedButtonGroupLayout.ROW,
                    expandOptions = true,
                )
            }

            Spacer(Modifier.height(dimensionResource(R.dimen.padding_small)))

            CompositionLocalProvider(
                LocalSheetDismissFocusRequester provides dismissFocusAnchor,
            ) {
                when (activeTab) {
                    AdjustSheetTab.RECOUNT -> RecountForm(
                        projection = projection,
                        isContainer = isContainer,
                        locale = appLocale,
                        previewRunway = previewRunway,
                        onSubmit = onRecount,
                    )

                    AdjustSheetTab.RECEIVED -> ReceivedForm(
                        projection = projection,
                        isContainer = isContainer,
                        locale = appLocale,
                        previewRunway = previewRunway,
                        onSubmit = onReceived,
                    )
                }
            }
        }
    }
}

@Composable
internal fun RecountForm(
    projection: MedicineStockProjection,
    isContainer: Boolean,
    locale: Locale,
    previewRunway: (MedicineStock) -> RunwayProjection?,
    onSubmit: (StockRecount) -> Unit,
) {
    val stock = projection.medicine.stock
    val allowDecimal = projection.medicine.preparation.allowsDecimalAdjustStockCount()
    val placeholderText = remember(stock.unitsRemaining, allowDecimal) {
        stock.unitsRemaining.toEditableCountOrEmpty(allowDecimal).ifEmpty { "0" }
    }
    val unitsRemainingState = remember(projection.medicine.uuid) { TextFieldState() }
    val unitsRemainingText = unitsRemainingState.text.toString()

    val unitsRemaining = parseAdjustStockCount(unitsRemainingText, allowDecimal)
    val canConfirm = unitsRemaining != null && unitsRemaining >= 0
    val effectiveUnitsRemaining = unitsRemaining ?: (stock.unitsRemaining ?: 0.0)
    val previewStock = stock.adjustPreviewStock(
        unitsRemaining = effectiveUnitsRemaining,
        isContainer = isContainer,
    )

    // Steps read the state, not the last composition's text, so two steps before a redraw both count.
    val stepRecount: (Int) -> Unit = { delta ->
        unitsRemainingState.setTextAndPlaceCursorAtEnd(
            stepAdjustStockCountText(
                unitsRemainingState.text.toString().ifEmpty { placeholderText },
                delta,
                allowDecimal,
            ),
        )
    }

    Column {
        StockStepperCard(
            label = stringResource(R.string.stock_adjust_field_current_stock),
            state = unitsRemainingState,
            unit = adjustStockUnitLabel(projection.medicine),
            unitPluralRes = stockUnitNounPluralRes(
                projection.medicine.preparation,
                projection.medicine.category,
            ),
            leadingIconRes = R.drawable.ic_box_edit,
            placeholder = placeholderText,
            allowDecimal = allowDecimal,
            onStep = stepRecount,
        )
        val presets = quickAddPresets(projection.medicine)
        if (presets.isEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
        } else {
            QuickAddChips(
                presets = presets,
                onAdd = stepRecount,
            )
        }
        AfterPreview(
            projection = projection,
            hypotheticalStock = previewStock,
            locale = locale,
            previewRunway = previewRunway,
        )
        HrtButton(
            text = stringResource(R.string.stock_adjust_save),
            enabled = canConfirm,
            onClick = {
                val resolvedUnitsRemaining = unitsRemaining ?: return@HrtButton
                onSubmit(StockRecount(unitsRemaining = resolvedUnitsRemaining))
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = dimensionResource(R.dimen.padding_small)),
        )
    }
}

@Composable
internal fun ReceivedForm(
    projection: MedicineStockProjection,
    isContainer: Boolean,
    locale: Locale,
    previewRunway: (MedicineStock) -> RunwayProjection?,
    onSubmit: (StockReceived) -> Unit,
) {
    val allowDecimal = projection.medicine.preparation.allowsDecimalAdjustStockCount()
    val initialReceivedText = remember(
        projection.medicine.uuid,
        projection.medicine.stock.trackingEnabled,
        projection.medicine.stock.unitsRemaining,
        projection.medicine.stock.openContainerAmount,
    ) {
        if (
            !projection.medicine.stock.trackingEnabled &&
            storedTotalUnits(projection) > 0.0
        ) {
            "0"
        } else {
            ""
        }
    }
    val receivedState = remember(initialReceivedText) { TextFieldState(initialReceivedText) }
    val receivedText = receivedState.text.toString()

    val received = parseAdjustStockCount(receivedText, allowDecimal)
    val canConfirm = canConfirmReceived(received, projection.medicine.stock.trackingEnabled)
    val effectiveUnitsRemaining = if (isContainer) {
        (projection.medicine.stock.unitsRemaining ?: 0.0) + (received ?: 0.0)
    } else {
        storedTotalUnits(projection) + (received ?: 0.0)
    }
    val previewStock = projection.medicine.stock.adjustPreviewStock(
        unitsRemaining = effectiveUnitsRemaining,
        isContainer = isContainer,
    )

    val stepReceived: (Int) -> Unit = { delta ->
        receivedState.setTextAndPlaceCursorAtEnd(
            stepAdjustStockCountText(receivedState.text.toString(), delta, allowDecimal),
        )
    }

    Column {
        StockStepperCard(
            label = stringResource(R.string.stock_adjust_field_add_to_stock),
            state = receivedState,
            unit = adjustStockUnitLabel(projection.medicine),
            unitPluralRes = stockUnitNounPluralRes(
                projection.medicine.preparation,
                projection.medicine.category,
            ),
            leadingIconRes = R.drawable.ic_box_add,
            allowDecimal = allowDecimal,
            onStep = stepReceived,
        )
        val presets = quickAddPresets(projection.medicine)
        if (presets.isEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
        } else {
            QuickAddChips(
                presets = presets,
                onAdd = stepReceived,
            )
        }
        AfterPreview(
            projection = projection,
            hypotheticalStock = previewStock,
            locale = locale,
            previewRunway = previewRunway,
        )
        HrtButton(
            text = stringResource(R.string.stock_adjust_add),
            enabled = canConfirm,
            onClick = {
                val resolvedReceived = received ?: return@HrtButton
                onSubmit(StockReceived(unitsReceived = resolvedReceived))
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = dimensionResource(R.dimen.padding_small)),
        )
    }
}

@Composable
private fun AfterPreview(
    projection: MedicineStockProjection,
    hypotheticalStock: MedicineStock,
    locale: Locale,
    previewRunway: (MedicineStock) -> RunwayProjection?,
) {
    val preparation = projection.medicine.preparation
    val runway = previewRunway(hypotheticalStock)?.let { runwayProjection ->
        adjustPreviewRunwayText(runwayProjection)
    }?.resolve()
    val displayCount = hypotheticalStock.unitsRemaining ?: 0.0
    val unitLabel = adjustStockAfterUnitPluralRes(
        preparation,
        projection.medicine.category,
    )?.let { pluralRes ->
        pluralStringResource(pluralRes, stockCountPluralQuantity(displayCount))
    } ?: adjustStockUnitLabel(projection.medicine)
    val title = stringResource(
        R.string.stock_adjust_after,
        formatAdjustStockCount(displayCount, locale),
        unitLabel,
    )
    PreferenceSegmentedListItem(
        title = title,
        index = 0,
        count = 1,
        supportingText = runway,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        leadingContent = {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_forward),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        },
    )
}

private fun MedicineStock.adjustPreviewStock(
    unitsRemaining: Double,
    isContainer: Boolean,
): MedicineStock {
    val resolvedUnitsRemaining = unitsRemaining.coerceAtLeast(0.0)
    return copy(
        trackingEnabled = true,
        unitsRemaining = resolvedUnitsRemaining,
        unitsLastTotal = resolvedUnitsRemaining,
        openContainerAmount = if (isContainer && trackingEnabled) openContainerAmount else null,
    )
}

internal data class AdjustPreviewRunwayText(
    @param:StringRes val resId: Int? = null,
    @param:PluralsRes val pluralResId: Int? = null,
    val intArg: Int? = null,
)

internal fun adjustPreviewRunwayText(runway: RunwayProjection): AdjustPreviewRunwayText? {
    return when (runway) {
        is RunwayProjection.Days -> AdjustPreviewRunwayText(
            pluralResId = R.plurals.stock_runway_days_remaining,
            intArg = runway.days,
        )

        RunwayProjection.BeyondHorizon -> AdjustPreviewRunwayText(
            resId = R.string.stock_runway_more_than_one_year,
        )

        RunwayProjection.NoSchedule -> null
    }
}

@Composable
private fun AdjustPreviewRunwayText.resolve(): String {
    return when {
        pluralResId != null && intArg != null ->
            pluralStringResource(pluralResId, intArg, intArg)

        resId != null -> stringResource(resId)
        else -> ""
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StockStepperCard(
    label: String,
    state: TextFieldState,
    unit: String,
    @PluralsRes unitPluralRes: Int?,
    @DrawableRes leadingIconRes: Int,
    onStep: (Int) -> Unit,
    placeholder: String = "0",
    allowDecimal: Boolean,
) {
    val value = state.text.toString()
    val inputTransformation = remember(allowDecimal) {
        // Delete only the characters the count can't take, not the whole text, so the cursor
        // stays where it was.
        InputTransformation {
            val typed = BooleanArray(length)
            for (change in 0 until changes.changeCount) {
                val range = changes.getRange(change)
                for (i in range.min until range.max) typed[i] = true
            }
            // From the end, so each deletion leaves the earlier indices where they were.
            rejectedAdjustStockCountChars(toString(), typed::get, allowDecimal)
                .asReversed()
                .forEach { delete(it, it + 1) }
        }
    }
    val effectiveCount = parseAdjustStockCount(value.ifEmpty { placeholder }, allowDecimal) ?: 0.0
    val unitLabel = unitPluralRes?.let {
        pluralStringResource(it, stockCountPluralQuantity(effectiveCount))
    } ?: unit
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // Park on the sheet's non-text anchor instead of clearing focus: on API 26
    // clearFocus lets the window re-grant focus to this field, reopening the IME.
    val dismissFocusAnchor = LocalSheetDismissFocusRequester.current
    val dismissKeyboard: () -> Unit = {
        dismissFocusAnchor?.requestFocus() ?: focusManager.clearFocus()
    }

    EditorSegmentedListItem(
        index = 0,
        count = 1,
        onClick = { focusRequester.requestFocus() },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        overlineContent = {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = {
            Icon(
                painter = painterResource(leadingIconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = { onStep(-1) },
                    enabled = effectiveCount > 0,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = stringResource(R.string.stock_adjust_decrease_count),
                    )
                }
                FilledTonalIconButton(
                    onClick = { onStep(1) },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.stock_adjust_increase_count),
                    )
                }
            }
        },
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 2.dp),
        ) {
            val numberStyle = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Box(modifier = Modifier.alignByBaseline()) {
                // Invisible sizer (or hint placeholder when empty) — keeps the
                // editable field's width tied to the typed text so the unit
                // label can sit immediately next to the number. The trailing
                // padding reserves room for the text cursor so it isn't clipped
                // (and doesn't trigger the field's internal horizontal scroll)
                // when the caret sits at the end of the value.
                Text(
                    text = value.ifEmpty { placeholder },
                    style = numberStyle,
                    color = if (value.isEmpty()) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    } else {
                        Color.Transparent
                    },
                    modifier = Modifier.padding(end = 2.dp),
                )
                BasicTextField(
                    state = state,
                    inputTransformation = inputTransformation,
                    textStyle = numberStyle,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (allowDecimal) {
                            KeyboardType.Decimal
                        } else {
                            KeyboardType.Number
                        },
                        imeAction = ImeAction.Done,
                    ),
                    onKeyboardAction = { dismissKeyboard() },
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .matchParentSize()
                        .focusRequester(focusRequester),
                )
            }
            Text(
                text = unitLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

@Composable
private fun QuickAddChips(
    presets: List<Int>,
    onAdd: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        presets.forEach { preset ->
            AssistChip(
                onClick = { onAdd(preset) },
                label = { Text(text = "+$preset") },
            )
        }
    }
}

private fun quickAddPresets(medicine: Medicine): List<Int> = when (medicine.preparation) {
    is MedicinePreparation.Pill,
    is MedicinePreparation.Capsule -> listOf(10, 14, 21, 28)

    is MedicinePreparation.InjectionSingleUseVial -> {
        if (medicine.category == MedicationCategory.GNRH_AGONIST) listOf(1, 3) else listOf(5, 10)
    }
    is MedicinePreparation.Patch -> listOf(8, 12, 24)
    else -> emptyList()
}

@Composable
private fun adjustStockUnitLabel(medicine: Medicine): String {
    val unitRes = when (medicine.preparation) {
        is MedicinePreparation.InjectionMultiUseVial -> R.string.stock_unit_vials
        is MedicinePreparation.GelContainer -> R.string.stock_unit_containers
        else -> stockRateUnitRes(medicine.preparation, medicine.category)
    }
    return if (unitRes != null) stringResource(unitRes) else ""
}

@PluralsRes
internal fun adjustStockAfterUnitPluralRes(
    preparation: MedicinePreparation,
    category: MedicationCategory? = null,
): Int? {
    return stockUnitNounPluralRes(preparation, category)
}

internal fun parseAdjustStockCount(
    text: String,
    allowDecimal: Boolean,
): Double? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.any { !it.isDigit() && it != '.' && it != ',' }) return null
    if (!allowDecimal && trimmed.any { it == '.' || it == ',' }) return null
    val normalized = if (allowDecimal) {
        val separatorCount = trimmed.count { it == '.' || it == ',' }
        if (separatorCount > 1) return null
        trimmed.replace(',', '.')
    } else {
        trimmed
    }
    val value = normalized.toDoubleOrNull() ?: return null
    if (!value.isFinite() || value < 0.0) return null
    return value
}

// Adding 0 is a no-op once tracking is on; while it's off, it turns tracking on
// with the stored count, so 0 stays valid there.
internal fun canConfirmReceived(received: Double?, trackingEnabled: Boolean): Boolean =
    received != null && (received > 0.0 || !trackingEnabled)

// The indices of an edited count to drop. [typed] marks the characters just typed or pasted; the
// rest were already valid and stay. A typed character goes unless it is a digit or the count's
// one separator: one typed into a count that already has one goes too, so typing "," into 12.5
// can't make it 1,25.
internal fun rejectedAdjustStockCountChars(
    text: String,
    typed: (Int) -> Boolean,
    allowDecimal: Boolean,
): List<Int> {
    fun isSeparator(char: Char) = allowDecimal && (char == '.' || char == ',')
    var hasSeparator = text.indices.any { !typed(it) && isSeparator(text[it]) }
    return text.indices.filter { i ->
        when {
            !typed(i) || text[i].isDigit() -> false
            isSeparator(text[i]) && !hasSeparator -> {
                hasSeparator = true
                false
            }
            else -> true
        }
    }
}

internal fun stepAdjustStockCountText(
    current: String,
    delta: Int,
    allowDecimal: Boolean,
): String {
    val next = ((parseAdjustStockCount(current, allowDecimal) ?: 0.0) + delta)
        .coerceAtLeast(0.0)
    return formatEditableStockCount(next, allowDecimal)
}

private fun MedicinePreparation.containerSizeUnits(): Double {
    return when (this) {
        is MedicinePreparation.InjectionMultiUseVial -> vialVolumeMl
        is MedicinePreparation.GelContainer -> containerWeightGrams
        else -> 0.0
    }
}

private fun storedTotalUnits(projection: MedicineStockProjection): Double {
    val stock = projection.medicine.stock
    val preparation = projection.medicine.preparation
    return when (preparation) {
        is MedicinePreparation.InjectionMultiUseVial,
        is MedicinePreparation.GelContainer -> {
            val containerSize = preparation.containerSizeUnits()
            (stock.unitsRemaining ?: 0.0) * containerSize +
                    (stock.openContainerAmount ?: 0.0)
        }

        else -> stock.unitsRemaining ?: 0.0
    }
}

internal fun formatAdjustStockCount(value: Double, locale: Locale): String =
    formatStockCount(value, locale)

private val AdjustSheetTab.labelRes: Int
    get() = when (this) {
        AdjustSheetTab.RECOUNT -> R.string.stock_adjust_tab_recount
        AdjustSheetTab.RECEIVED -> R.string.stock_adjust_tab_received
    }

private fun MedicinePreparation.allowsDecimalAdjustStockCount(): Boolean {
    return this is MedicinePreparation.Pill
}

private fun Double?.toEditableCountOrEmpty(allowDecimal: Boolean): String {
    val value = this ?: return ""
    return formatEditableStockCount(value, allowDecimal)
}

private fun formatEditableStockCount(value: Double, allowDecimal: Boolean): String {
    val resolved = value.coerceAtLeast(0.0)
    if (!allowDecimal) return resolved.toLong().toString()
    return BigDecimal.valueOf(resolved).stripTrailingZeros().toPlainString()
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, widthDp = 420)
@Composable
private fun AdjustStockSheetPillRecountPreview() {
    val appLocale = rememberAppLocale()
    AdjustStockSheetPreviewContainer {
        RecountForm(
            projection = previewProjection(
                medicine = previewMedicine(
                    preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
                    stock = MedicineStock(
                        trackingEnabled = true,
                        unitsRemaining = 18.0,
                    ),
                ),
                dosesPerDayMagnitude = 1.0,
                totalStockUnits = 18.0,
                runwayDays = 18.0,
                state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY,
            ),
            isContainer = false,
            locale = appLocale,
            previewRunway = { null },
            onSubmit = {},
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, widthDp = 420)
@Composable
private fun AdjustStockSheetSingleUseVialReceivedPreview() {
    val appLocale = rememberAppLocale()
    AdjustStockSheetPreviewContainer {
        ReceivedForm(
            projection = previewProjection(
                medicine = previewMedicine(
                    preparation = MedicinePreparation.InjectionSingleUseVial(
                        strengthMgPerVial = 5.0,
                    ),
                    stock = MedicineStock(
                        trackingEnabled = true,
                        unitsRemaining = 3.0,
                    ),
                ),
                dosesPerDayMagnitude = 0.14,
                totalStockUnits = 3.0,
                runwayDays = 21.0,
                state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY,
            ),
            isContainer = false,
            locale = appLocale,
            previewRunway = { null },
            onSubmit = {},
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, widthDp = 420)
@Composable
private fun AdjustStockSheetMultiUseVialReceivedPreview() {
    val appLocale = rememberAppLocale()
    val preparation = MedicinePreparation.InjectionMultiUseVial(
        concentrationMgPerMl = 10.0,
        vialVolumeMl = 5.0,
    )
    AdjustStockSheetPreviewContainer {
        ReceivedForm(
            projection = previewProjection(
                medicine = previewMedicine(
                    preparation = preparation,
                    stock = MedicineStock(
                        trackingEnabled = true,
                        unitsRemaining = 2.0,
                        openContainerAmount = 2.5,
                    ),
                ),
                dosesPerDayMagnitude = 0.2,
                totalStockUnits = 12.5,
                runwayDays = 62.5,
                state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY,
            ),
            isContainer = true,
            locale = appLocale,
            previewRunway = { null },
            onSubmit = {},
        )
    }
}

@Composable
private fun AdjustStockSheetPreviewContainer(content: @Composable () -> Unit) {
    com.mkx.hrttracker.ui.theme.HrtTrackerTheme(dynamicColor = false) {
        androidx.compose.material3.Surface {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(dimensionResource(R.dimen.padding_large)),
            ) {
                content()
            }
        }
    }
}
