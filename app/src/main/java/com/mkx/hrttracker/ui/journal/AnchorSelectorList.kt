package com.mkx.hrttracker.ui.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.journal.TrackedDate
import com.mkx.hrttracker.ui.components.HrtSheetScaffold
import com.mkx.hrttracker.ui.components.SupportMessageListItem
import com.mkx.hrttracker.ui.hideBottomSheet
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnchorSelectorSheet(
    title: String,
    anchors: List<TrackedDate>,
    today: LocalDate,
    onDismissRequest: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    HrtSheetScaffold(
        title = title,
        sheetState = sheetState,
        // A picker: a row chooses, so there is no confirm.
        confirmButtonText = null,
        onDismissRequest = onDismissRequest,
        onCloseClick = { hideBottomSheet(scope, sheetState, onDismissRequest) },
        fillAvailableHeight = false,
        isSaving = false,
    ) {
        AnchorSelectorList(
            anchors = anchors,
            today = today,
            onSelect = { anchorId ->
                onSelect(anchorId)
                hideBottomSheet(scope, sheetState, onDismissRequest)
            },
        )
    }
}

// The anchor picker's list. Its sheet has two hosts (timeline overflow, widget config).
// Empty list shows the standard info-row empty state.
@Composable
fun AnchorSelectorList(
    anchors: List<TrackedDate>,
    today: LocalDate,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (anchors.isEmpty()) {
        SupportMessageListItem(
            text = stringResource(R.string.anchor_selector_empty_state),
            painter = painterResource(R.drawable.ic_info),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            modifier = modifier.fillMaxWidth(),
        )
        return
    }

    val nodes = remember(anchors, today) {
        anchors.map { anchor ->
            TimelineNodeUiState(
                anchor = anchor.toAnchorRowUiState(today),
                isPinned = false,
            )
        }
    }

    // A Column, not a LazyColumn: the sheet already scrolls, and a person tracks a handful of dates.
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.list_segment_gap)),
    ) {
        nodes.forEachIndexed { index, node ->
            AnchorMilestoneCard(
                node = node,
                segIndex = index,
                segCount = nodes.size,
                isEditMode = false,
                today = today,
                onSetPinned = { _, _ -> },
                onUpdateDate = { anchor -> onSelect(anchor.id) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
