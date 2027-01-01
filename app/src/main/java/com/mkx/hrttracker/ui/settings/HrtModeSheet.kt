package com.mkx.hrttracker.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.ui.components.HrtModeOptions
import com.mkx.hrttracker.ui.components.HrtSheetScaffold
import com.mkx.hrttracker.ui.components.rememberSheetSave
import com.mkx.hrttracker.ui.hideBottomSheet

/** Chooses the HRT mode: a tap selects, Save applies. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HrtModeSheet(
    current: HrtMode,
    /** Returns whether it went through. */
    onSave: suspend (HrtMode) -> Boolean,
    onDismissRequest: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var choice by rememberSaveable { mutableStateOf(current) }
    val close = { hideBottomSheet(scope, sheetState, onDismissRequest) }
    val save = rememberSheetSave(close)

    HrtSheetScaffold(
        title = stringResource(R.string.settings_hrt_mode),
        sheetState = sheetState,
        confirmButtonText = stringResource(R.string.save),
        onDismissRequest = onDismissRequest,
        onCloseClick = close,
        fillAvailableHeight = false,
        isSaving = save.isSaving,
        onConfirm = { if (choice != current) save.run { onSave(choice) } else close() },
    ) {
        Text(
            text = stringResource(R.string.settings_hrt_mode_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
        HrtModeOptions(selected = choice, onSelect = { choice = it })
    }
}
