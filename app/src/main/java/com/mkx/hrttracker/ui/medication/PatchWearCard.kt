package com.mkx.hrttracker.ui.medication

import com.mkx.hrttracker.ui.components.LocalSheetDismissFocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.PATCH_WEAR_SUGGESTED_HOURS
import com.mkx.hrttracker.model.medication.patchWearDaysText
import com.mkx.hrttracker.model.medication.patchWearHoursFromDaysText
import com.mkx.hrttracker.ui.components.HrtTextField

/**
 * A patch's wear time in days: a field and suggestion chips. Empty is no wear time, so the
 * patch stays on until a removal is recorded. Reset goes back to [resetHours].
 */
@Composable
internal fun PatchWearCard(
    modifier: Modifier = Modifier,
    patchWearHours: Double?,
    isSaving: Boolean,
    onPatchWearHoursChange: (Double?) -> Unit,
    // What reset goes back to: a plan slot's own wear time, else until removed.
    resetHours: Double? = null,
    // The field before it moves focus here on IME Next; this one is last, so Done.
    focusRequester: FocusRequester? = null,
) {
    val focusManager = LocalFocusManager.current
    // On API 26, clearing focus in a sheet makes the platform jump focus back to the first
    // text field; parking on the sheet's non-text anchor dismisses the IME without the jump.
    val dismissFocusAnchor = LocalSheetDismissFocusRequester.current
    var text by remember { mutableStateOf(patchWearHours?.let(::patchWearDaysText).orEmpty()) }
    // Follow a value set from outside (a chip, reset, a plan that loaded late), but leave the
    // field alone while what is typed already means it ("3." while typing "3.5").
    LaunchedEffect(patchWearHours) {
        if (patchWearHoursFromDaysText(text) != patchWearHours) {
            text = patchWearHours?.let(::patchWearDaysText).orEmpty()
        }
    }
    fun select(hours: Double?) {
        if (isSaving) return
        text = hours?.let(::patchWearDaysText).orEmpty()
        onPatchWearHoursChange(hours)
    }
    val days = patchWearHours?.div(24.0)
    Column(modifier = modifier.fillMaxWidth()) {
        HrtTextField(
            value = text,
            onValueChange = { value ->
                if (isSaving) return@HrtTextField
                text = value
                onPatchWearHoursChange(patchWearHoursFromDaysText(value))
            },
            label = stringResource(R.string.patch_wear_time),
            placeholder = stringResource(R.string.patch_wear_until_removed),
            leadingIcon = {
                Icon(painter = painterResource(R.drawable.ic_timer), contentDescription = null)
            },
            // Back to resetHours. Always there, disabled while the field already holds it, so the
            // field's width doesn't change as a value comes and goes.
            trailingIcon = {
                IconButton(
                    onClick = { select(resetHours) },
                    enabled = patchWearHoursFromDaysText(text) != resetHours,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_restart_alt),
                        contentDescription = stringResource(R.string.patch_wear_reset),
                    )
                }
            },
            suffix = if (text.isNotBlank()) {
                pluralStringResource(R.plurals.patch_wear_days_unit, if (days == 1.0) 1 else 2)
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = { dismissFocusAnchor?.requestFocus() ?: focusManager.clearFocus() },
            ),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .let { if (focusRequester != null) it.focusRequester(focusRequester) else it },
        )
        // Fill-in chips, as the dose presets: a tap sets the field and nothing stays selected.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                PATCH_WEAR_SUGGESTED_HOURS.forEach { hours ->
                    AssistChip(
                        onClick = { select(hours) },
                        label = {
                            Text(
                                pluralStringResource(
                                    R.plurals.patch_wear_days,
                                    if (hours == 24.0) 1 else 2,
                                    patchWearDaysText(hours),
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}
