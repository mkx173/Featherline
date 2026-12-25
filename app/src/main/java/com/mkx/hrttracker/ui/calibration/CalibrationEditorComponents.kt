package com.mkx.hrttracker.ui.calibration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.components.ScanMark
import com.mkx.hrttracker.ui.components.ScanMarkIcon
import com.mkx.hrttracker.ui.components.HrtErrorText
import com.mkx.hrttracker.ui.components.HrtTextField
import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.ui.components.ConnectedButtonGroup
import com.mkx.hrttracker.ui.components.ConnectedButtonGroupLayout
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HrtPill
import com.mkx.hrttracker.ui.components.HrtPillSize
import com.mkx.hrttracker.ui.components.bringWholeFieldIntoView
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.calibrationUnitLabel

@Composable
internal fun CalibrationEditorCard(
    modifier: Modifier = Modifier,
    index: Int? = null,
    count: Int? = null,
    content: @Composable () -> Unit,
) {
    EditorSegmentedListItem(
        index = index,
        count = count,
    ) {
        Box(
            modifier = modifier,
        ) {
            content()
        }
    }
}

// Under the collection date and time: how long since the last dose of the active mode's
// primary hormone, and the zone the time is in when it isn't the phone's. Nothing when neither applies.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CalibrationCollectedPills(
    timeSinceLastEstradiolDoseMillis: Long?,
    crossZoneLabel: String?,
    timeSinceLastTestosteroneDoseMillis: Long? = null,
    hrtMode: HrtMode = HrtMode.FEMINIZING,
) {
    val activeElapsedMillis = when (hrtMode) {
        HrtMode.FEMINIZING -> timeSinceLastEstradiolDoseMillis
        HrtMode.MASCULINIZING -> timeSinceLastTestosteroneDoseMillis
    }
    if (activeElapsedMillis == null && crossZoneLabel == null) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = dimensionResource(R.dimen.padding_small)),
    ) {
        activeElapsedMillis?.let { elapsedMillis ->
            CalibrationElapsedDosePill(
                elapsedMillis = elapsedMillis,
                hrtMode = hrtMode,
            )
        }
        crossZoneLabel?.let { label ->
            CalibrationCrossZonePill(label = label)
        }
    }
}

@Composable
internal fun CalibrationCrossZonePill(
    label: String,
    modifier: Modifier = Modifier,
) {
    HrtPill(
        label = label,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
        size = HrtPillSize.Medium,
        icon = { Icon(Icons.Rounded.Public, contentDescription = null, modifier = iconModifier) },
    )
}

@Composable
internal fun CalibrationElapsedDosePill(
    elapsedMillis: Long,
    hrtMode: HrtMode = HrtMode.FEMINIZING,
    modifier: Modifier = Modifier,
) {
    val labelRes = when (hrtMode) {
        HrtMode.FEMINIZING -> R.string.settings_calibration_last_e2_elapsed
        HrtMode.MASCULINIZING -> R.string.settings_calibration_last_t_elapsed
    }
    HrtPill(
        label = stringResource(
            labelRes,
            calibrationElapsedDurationLabel(elapsedMillis)
        ),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier,
        size = HrtPillSize.Medium,
        icon = {
            Icon(
                painterResource(R.drawable.ic_labs),
                contentDescription = null,
                modifier = iconModifier
            )
        },
    )
}

// On the page under the Notes section's title, which is its label: a field's own label sits
// closer to its plate than a section's title to its first row.
@Composable
internal fun CalibrationNotesField(
    notes: String,
    onNotesChange: (String) -> Unit,
    onNotesCommit: () -> Unit = {},
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var wasFocused by remember { mutableStateOf(false) }
    val label = stringResource(R.string.settings_calibration_notes_label)
    HrtTextField(
        value = notes,
        onValueChange = onNotesChange,
        modifier = Modifier
            .fillMaxWidth()
            .bringWholeFieldIntoView()
            .onFocusChanged { focusState ->
                if (focusState.isFocused) {
                    wasFocused = true
                } else if (wasFocused) {
                    wasFocused = false
                    onNotesCommit()
                }
            }
            // The title's text is the field's, as a field's own label is (HrtTextField).
            .semantics { text = AnnotatedString(label) },
        label = null,
        minLines = 3,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(
            onDone = {
                wasFocused = false
                onNotesCommit()
                focusManager.clearFocus()
                keyboardController?.hide()
            }
        ),
    )
}

@Composable
internal fun CalibrationAnalyteCard(
    analyteKey: BloodAnalyteKey,
    valueText: String,
    isError: Boolean = false,
    scanMark: ScanMark? = null,
    unit: BloodUnitKey,
    defaultUnit: BloodUnitKey,
    originalUnit: BloodUnitKey?,
    focusRequester: FocusRequester? = null,
    nextFocusRequester: FocusRequester? = null,
    imeAction: ImeAction = ImeAction.Done,
    onImeNext: () -> Unit = { },
    onValueChange: (String) -> Unit,
    onUnitChange: (BloodUnitKey) -> Unit,
    onRemoveClick: () -> Unit,
    index: Int? = null,
    count: Int? = null,
    hideReferenceRanges: Boolean = false,
    hrtMode: HrtMode = HrtMode.FEMINIZING,
) {
    CalibrationEditorCard(
        index = index,
        count = count
    ) {
        val rangeStatus = calibrationRangeStatus(
            analyteKey = analyteKey,
            valueText = valueText,
            unit = unit,
            hrtMode = hrtMode,
        )

        val analyteName = stringResource(calibrationAnalyteFullNameRes(analyteKey))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_small)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WaterDrop,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(
                            text = analyteName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Normal
                        )
                        val abbreviation = calibrationAnalyteLabel(analyteKey)
                        val target = if (hideReferenceRanges) {
                            null
                        } else {
                            calibrationTargetLabel(analyteKey, unit, hrtMode)
                        }
                        Text(
                            text = if (target != null) "$abbreviation · $target" else abbreviation,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompositionLocalProvider(
                        LocalMinimumInteractiveComponentSize provides Dp.Unspecified
                    ) {
                        IconButton(
                            onClick = onRemoveClick,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.remove_time),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            val focusManager = LocalFocusManager.current
            // Stable focusProperties lambda for hardware-keyboard Tab traversal.
            // IME "Next" doesn't use focusManager.moveFocus(...) — it routes
            // through onImeNext so the parent can drive scroll/composition.
            val focusPropertiesScope: FocusProperties.() -> Unit =
                remember(nextFocusRequester) {
                    {
                        if (nextFocusRequester != null) {
                            next = nextFocusRequester
                        }
                    }
                }
            HrtTextField(
                value = valueText,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .bringWholeFieldIntoView()
                    .then(
                        if (focusRequester != null) {
                            Modifier.focusRequester(focusRequester)
                        } else {
                            Modifier
                        }
                    )
                    .focusProperties(focusPropertiesScope)
                    // No label: the card's title names the value, and the field too.
                    .semantics { text = AnnotatedString(analyteName) },
                // An empty row a scan left reads as an error by its icon alone: no line under it.
                isError = isError || scanMark == ScanMark.MISSING,
                trailingIcon = scanMark?.let { mark -> { ScanMarkIcon(mark) } },
                label = null,
                supportingText = if (isError) {
                    {
                        HrtErrorText(stringResource(R.string.settings_calibration_error_invalid_number))
                    }
                } else {
                    null
                },
                suffix = calibrationUnitLabel(unit),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = imeAction,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { onImeNext() },
                    onDone = { focusManager.clearFocus() },
                ),
            )

            val allowedUnits = remember(analyteKey) {
                calibrationAllowedUnitsFor(analyteKey)
            }
            val defaultUnitValueLabel = remember(
                valueText, analyteKey, unit, defaultUnit, hrtMode, hideReferenceRanges,
            ) {
                calibrationValueInPreferredUnitLabel(
                    analyteKey = analyteKey,
                    valueText = valueText,
                    unit = unit,
                    preferredUnit = defaultUnit,
                    hrtMode = hrtMode,
                    hideReferenceRanges = hideReferenceRanges,
                )
            }
            val showRangeStatusChip = !hideReferenceRanges && rangeStatus != null
            if (defaultUnitValueLabel != null || showRangeStatusChip) Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                if (defaultUnitValueLabel != null) {
                    HrtPill(
                        label = defaultUnitValueLabel,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        size = HrtPillSize.Medium,
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_conversion_path),
                                contentDescription = null,
                                modifier = iconModifier,
                            )
                        },
                        fontWeight = FontWeight.Medium
                    )
                }
                if (showRangeStatusChip) {
                    Spacer(modifier = Modifier.width(8.dp))
                    CalibrationRangeStatusChip(status = rangeStatus)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                val bookmarkIcon = ImageVector.vectorResource(R.drawable.ic_bookmark)
                ConnectedButtonGroup(
                    options = allowedUnits,
                    selectedOption = unit,
                    optionLabel = { option -> calibrationUnitLabel(option) },
                    optionIcons = { option ->
                        if (option == originalUnit) {
                            listOf(bookmarkIcon)
                        } else {
                            emptyList()
                        }
                    },
                    onOptionSelected = { selectedUnit ->
                        onUnitChange(selectedUnit)
                    },
                    layout = ConnectedButtonGroupLayout.ROW,
                )
            }
        }
    }
}

@Composable
internal fun CalibrationCustomAnalyteCard(
    abbreviation: String,
    name: String,
    unitLabel: String,
    valueText: String,
    isError: Boolean = false,
    focusRequester: FocusRequester? = null,
    nextFocusRequester: FocusRequester? = null,
    imeAction: ImeAction = ImeAction.Done,
    onImeNext: () -> Unit = { },
    onValueChange: (String) -> Unit,
    onRemoveClick: () -> Unit,
    index: Int? = null,
    count: Int? = null,
) {
    CalibrationEditorCard(
        index = index,
        count = count,
    ) {
        val focusManager = LocalFocusManager.current
        val focusPropertiesScope: FocusProperties.() -> Unit =
            remember(nextFocusRequester) {
                {
                    if (nextFocusRequester != null) {
                        next = nextFocusRequester
                    }
                }
            }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_small)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                    Column {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = abbreviation,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                CompositionLocalProvider(
                    LocalMinimumInteractiveComponentSize provides Dp.Unspecified
                ) {
                    IconButton(
                        onClick = onRemoveClick,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.remove_time),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            HrtTextField(
                value = valueText,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .bringWholeFieldIntoView()
                    .then(
                        if (focusRequester != null) {
                            Modifier.focusRequester(focusRequester)
                        } else {
                            Modifier
                        }
                    )
                    .focusProperties(focusPropertiesScope)
                    // No label: the card's title names the value, and the field too.
                    .semantics { text = AnnotatedString(name) },
                isError = isError,
                label = null,
                supportingText = if (isError) {
                    {
                        HrtErrorText(stringResource(R.string.settings_calibration_error_invalid_number))
                    }
                } else {
                    null
                },
                suffix = unitLabel,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = imeAction,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { onImeNext() },
                    onDone = { focusManager.clearFocus() },
                ),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(modifier = Modifier.weight(1f))
                ConnectedButtonGroup(
                    modifier = Modifier.wrapContentWidth(),
                    options = listOf(unitLabel),
                    selectedOption = unitLabel,
                    optionLabel = { option -> option },
                    onOptionSelected = { },
                    layout = ConnectedButtonGroupLayout.ROW,
                )
            }
        }
    }
}

internal fun calibrationEditorAnalyteImeAction(index: Int, count: Int): ImeAction {
    return if (index >= count - 1) {
        ImeAction.Done
    } else {
        ImeAction.Next
    }
}


@Composable
private fun CalibrationRangeStatusChip(
    status: CalibrationRangeStatus,
    modifier: Modifier = Modifier,
) {
    val iconPainter = when (status) {
        CalibrationRangeStatus.ABOVE -> painterResource(R.drawable.ic_expand_circle_up)
        CalibrationRangeStatus.BELOW -> painterResource(R.drawable.ic_expand_circle_down)
        CalibrationRangeStatus.IN_RANGE -> painterResource(R.drawable.ic_adjust)
    }
    val labelRes = when (status) {
        CalibrationRangeStatus.ABOVE -> R.string.settings_calibration_range_status_above
        CalibrationRangeStatus.BELOW -> R.string.settings_calibration_range_status_below
        CalibrationRangeStatus.IN_RANGE -> R.string.settings_calibration_range_status_in_range
    }
    HrtPill(
        label = stringResource(labelRes),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier,
        size = HrtPillSize.Medium,
        icon = { Icon(iconPainter, contentDescription = null, modifier = iconModifier) },
        fontWeight = FontWeight.Medium,
    )
}

@Preview(showBackground = true, widthDp = 420)
@Composable
private fun CalibrationNotesFieldPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        CalibrationNotesField(
            notes = "Trough draw before morning dose.",
            onNotesChange = { },
        )
    }
}

@Preview(showBackground = true, widthDp = 420)
@Composable
private fun CalibrationAnalyteCardPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        CalibrationAnalyteCard(
            analyteKey = BloodAnalyteKey.T,
            valueText = "1.1",
            unit = BloodUnitKey.NMOL_L,
            defaultUnit = BloodUnitKey.NG_DL,
            originalUnit = BloodUnitKey.NG_DL,
            onValueChange = { },
            onUnitChange = { },
            onRemoveClick = { },
        )
    }
}

@Preview(showBackground = true, widthDp = 420)
@Composable
private fun CalibrationCustomAnalyteCardPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        CalibrationCustomAnalyteCard(
            abbreviation = "DHT",
            name = "DHT",
            unitLabel = "ng/dL",
            valueText = "18.4",
            onValueChange = { },
            onRemoveClick = { },
        )
    }
}
