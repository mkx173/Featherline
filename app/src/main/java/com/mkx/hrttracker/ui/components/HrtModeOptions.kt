package com.mkx.hrttracker.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.settings.HrtMode

@get:StringRes
internal val HrtMode.labelRes: Int
    get() = when (this) {
        HrtMode.FEMINIZING -> R.string.settings_hrt_mode_feminizing
        HrtMode.MASCULINIZING -> R.string.settings_hrt_mode_masculinizing
    }

@get:StringRes
private val HrtMode.hormoneRes: Int
    get() = when (this) {
        HrtMode.FEMINIZING -> R.string.medication_category_estradiol
        HrtMode.MASCULINIZING -> R.string.medication_category_testosterone
    }

/** The HRT modes as radio rows, for onboarding's page and Settings' sheet. Null: none chosen yet. */
@Composable
internal fun HrtModeOptions(
    selected: HrtMode?,
    onSelect: (HrtMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.list_segment_gap)),
    ) {
        HrtMode.entries.forEachIndexed { index, mode ->
            val isSelected = mode == selected
            val scheme = MaterialTheme.colorScheme
            // Contrast levels turn secondaryContainer dark on a light page, so all on it is its own.
            val contentColor = if (isSelected) scheme.onSecondaryContainer else scheme.onSurface
            val supportingColor = if (isSelected) scheme.onSecondaryContainer else scheme.onSurfaceVariant
            EditorSegmentedListItem(
                index = index,
                count = HrtMode.entries.size,
                onClick = { onSelect(mode) },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        role = Role.RadioButton
                        this.selected = isSelected
                    },
                containerColor = if (isSelected) {
                    scheme.secondaryContainer
                } else {
                    segmentedRowContainerColor()
                },
                supportingContent = { Text(text = stringResource(mode.hormoneRes), color = supportingColor) },
                // The row takes the tap and says it is selected.
                trailingContent = {
                    RadioButton(
                        selected = isSelected,
                        onClick = null,
                        colors = RadioButtonDefaults.colors(selectedColor = contentColor),
                    )
                },
            ) {
                Text(
                    text = stringResource(mode.labelRes),
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                )
            }
        }
    }
}
