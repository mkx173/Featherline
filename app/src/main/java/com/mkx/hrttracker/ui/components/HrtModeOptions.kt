package com.mkx.hrttracker.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
            PreferenceSegmentedListItem(
                title = stringResource(mode.labelRes),
                titleColor = MaterialTheme.colorScheme.onSurface,
                supportingText = stringResource(mode.hormoneRes),
                index = index,
                count = HrtMode.entries.size,
                onClick = { onSelect(mode) },
                modifier = Modifier.semantics {
                    role = Role.RadioButton
                    this.selected = isSelected
                },
                containerColor = if (isSelected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    segmentedRowContainerColor()
                },
                // The row takes the tap and says it is selected.
                trailingContent = { RadioButton(selected = isSelected, onClick = null) },
            )
        }
    }
}
