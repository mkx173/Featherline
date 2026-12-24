package com.mkx.hrttracker.ui.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.home.HomeCardLayout
import com.mkx.hrttracker.model.home.HomeCardType
import com.mkx.hrttracker.model.home.canHide
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.ui.components.HazeAlertDialog
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableColumn

internal fun visibleDialogCardOrder(
    layout: HomeCardLayout,
    hrtMode: HrtMode,
): List<HomeCardType> = when (hrtMode) {
    HrtMode.FEMINIZING -> layout.order
    HrtMode.MASCULINIZING -> layout.order.filterNot { it == HomeCardType.ANTIANDROGEN }
}

internal fun mergeDialogCardLayout(
    original: HomeCardLayout,
    visibleOrder: List<HomeCardType>,
    visibleHidden: Set<HomeCardType>,
    hrtMode: HrtMode,
): Pair<List<HomeCardType>, Set<HomeCardType>> {
    if (hrtMode == HrtMode.FEMINIZING) {
        return visibleOrder to visibleHidden
    }
    val omitted = original.order.filterNot { it in visibleOrder }
    val mergedOrder = visibleOrder.toMutableList()
    omitted.forEach { card ->
        val originalIndex = original.order.indexOf(card).coerceIn(0, mergedOrder.size)
        mergedOrder.add(originalIndex, card)
    }
    val mergedHidden = visibleHidden.toMutableSet().apply {
        omitted.forEach { card ->
            if (card in original.hidden) add(card) else remove(card)
        }
    }
    return mergedOrder to mergedHidden
}

@Composable
fun HomeCardLayoutDialog(
    layout: HomeCardLayout,
    onConfirm: (order: List<HomeCardType>, hidden: Set<HomeCardType>) -> Unit,
    onDismiss: () -> Unit,
    hrtMode: HrtMode = HrtMode.FEMINIZING,
) {
    val view = LocalView.current
    // Draft state: order + hidden mutate freely; nothing escapes until Done.
    var draftOrder by remember(layout, hrtMode) {
        mutableStateOf(visibleDialogCardOrder(layout, hrtMode))
    }
    var draftHidden by remember(layout, hrtMode) {
        mutableStateOf(layout.hidden.intersect(draftOrder.toSet()))
    }

    // Mirror the pinned tray's settle gate: onDragStopped fires at release, BEFORE
    // ReorderableColumn's onSettle applies the new order. Done stays enabled; a tap
    // during settle is buffered (confirmPending) and fired once the order settles, so
    // the committed order is never the stale (pre-settle) one.
    var settlingAfterDrag by remember { mutableStateOf(false) }
    var confirmPending by remember { mutableStateOf(false) }
    // A drag only reorders (and defers an onSettle) if the dragged row crossed a
    // neighbour, which always fires onMove first. So arm the settle gate only when a
    // move actually happened: a long-press released without crossing leaves draftOrder
    // already final, and Done commits instantly instead of waiting on the backstop below.
    var movedDuringDrag by remember { mutableStateOf(false) }
    LaunchedEffect(settlingAfterDrag) {
        if (settlingAfterDrag) {
            // Backstop for a drag that crossed a neighbour but returned to its origin
            // (moved, yet onSettle never fires). Rare; draftOrder is already final.
            delay(1000)
            settlingAfterDrag = false
        }
    }
    LaunchedEffect(settlingAfterDrag, confirmPending) {
        if (confirmPending && !settlingAfterDrag) {
            val (mergedOrder, mergedHidden) = mergeDialogCardLayout(
                original = layout,
                visibleOrder = draftOrder,
                visibleHidden = draftHidden,
                hrtMode = hrtMode,
            )
            onConfirm(mergedOrder, mergedHidden)
            confirmPending = false
        }
    }

    HazeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val title = stringResource(R.string.home_card_layout_title)
            Text(text = title)
        },
        text = {
            ReorderableColumn(
                modifier = Modifier.fillMaxWidth(),
                list = draftOrder,
                onSettle = { fromIndex, toIndex ->
                    draftOrder = draftOrder.moved(fromIndex, toIndex)
                    settlingAfterDrag = false
                },
                onMove = {
                    movedDuringDrag = true
                    ViewCompat.performHapticFeedback(
                        view,
                        HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK,
                    )
                },
                verticalArrangement = Arrangement.spacedBy(
                    dimensionResource(R.dimen.list_segment_gap),
                ),
            ) { index, type, _ ->
                key(type) {
                    val rowInteraction = remember { MutableInteractionSource() }
                    val gripInteraction = remember { MutableInteractionSource() }
                    val onDragStopped: (Float) -> Unit = {
                        settlingAfterDrag = movedDuringDrag
                        movedDuringDrag = false
                    }
                    val name = stringResource(homeCardNameRes(type, hrtMode))
                    val leadingPainter = homeCardLeadingPainter(type)
                    val hidden = type in draftHidden
                    val moveActions = homeCardMoveActions(
                        name = name,
                        index = index,
                        count = draftOrder.size,
                        order = draftOrder,
                        onReorder = { newOrder -> draftOrder = newOrder },
                    )
                    HomeCardLayoutRow(
                        name = name,
                        leadingPainter = leadingPainter,
                        leadingIconSize = homeCardLeadingIconSize(type),
                        hidden = hidden,
                        onToggleHidden = {
                            draftHidden = if (hidden) draftHidden - type else draftHidden + type
                        }.takeIf { type.canHide },
                        gripModifier = Modifier.draggableHandle(
                            interactionSource = gripInteraction,
                            onDragStopped = onDragStopped,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .longPressDraggableHandle(
                                interactionSource = rowInteraction,
                                onDragStopped = onDragStopped,
                            )
                            .semantics { customActions = moveActions },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    // Always enabled: if a drag is still settling, buffer the commit
                    // until onSettle (or the safety net) clears the gate.
                    if (settlingAfterDrag) confirmPending = true
                    else {
                        val (mergedOrder, mergedHidden) = mergeDialogCardLayout(
                            original = layout,
                            visibleOrder = draftOrder,
                            visibleHidden = draftHidden,
                            hrtMode = hrtMode,
                        )
                        onConfirm(mergedOrder, mergedHidden)
                    }
                },
            ) {
                Text(stringResource(R.string.journal_done))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun HomeCardLayoutRow(
    name: String,
    leadingPainter: Painter,
    leadingIconSize: Dp,
    hidden: Boolean,
    // Null for a card that can't be hidden: no visibility toggle, and a tap does nothing.
    onToggleHidden: (() -> Unit)?,
    gripModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    // Container + content cross-fade as visibility toggles: shown ->
    // secondaryContainer/onSecondaryContainer, hidden -> surfaceContainerHighest/onSurfaceVariant.
    val containerColor by animateColorAsState(
        targetValue = if (hidden) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        label = "homeCardRowContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = if (hidden) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        },
        label = "homeCardRowContent",
    )
    Surface(
        onClick = onToggleHidden ?: { },
        enabled = onToggleHidden != null,
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                // The visibility toggle's height, for the row that has none.
                .heightIn(min = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
            // 8.dp matches the leading icon -> title gap used by the real cards.
        ) {
            // Leading icon mirrors the card's own header: an 18.dp slot holding the
            // card's actual glyph size (low-stock is 16.dp, the rest 18.dp).
            Box(
                modifier = Modifier.size(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = leadingPainter,
                    contentDescription = null,
                    modifier = Modifier.size(leadingIconSize),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = name,
                // Same text style as the real card titles (labelLarge + SemiBold).
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Normal,
                modifier = Modifier
                    .weight(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            CompositionLocalProvider(
                LocalMinimumInteractiveComponentSize provides Dp.Unspecified
            ) {
                // Visibility toggle first, then drag grip — same cluster order/styling as the
                // journal pinned tray's unpin -> grip cluster (EditTrailingCluster).
                if (onToggleHidden != null) IconButton(
                    onClick = onToggleHidden,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(
                        modifier = Modifier.size(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(
                                if (hidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                            ),
                            contentDescription = stringResource(
                                if (hidden) R.string.home_card_show else R.string.home_card_hide,
                                name,
                            ),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                // DragGrip replicated inline (JournalComponents.DragGrip is private).
                Box(
                    modifier = Modifier.size(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_drag_indicator),
                        contentDescription = null,
                        modifier = gripModifier.size(22.dp),
                    )
                }
            }
        }
    }
}

internal fun homeCardNameRes(
    type: HomeCardType,
    hrtMode: HrtMode = HrtMode.FEMINIZING,
): Int = when (type) {
    HomeCardType.LOW_STOCK -> R.string.home_card_name_low_stock
    HomeCardType.E2_HERO -> if (hrtMode == HrtMode.MASCULINIZING) {
        R.string.home_card_name_t_hero
    } else {
        R.string.home_card_name_e2_hero
    }

    HomeCardType.E2_CHART -> if (hrtMode == HrtMode.MASCULINIZING) {
        R.string.home_card_name_t_chart
    } else {
        R.string.home_card_name_e2_chart
    }

    HomeCardType.PATCH -> R.string.patch_title
    HomeCardType.ANTIANDROGEN -> R.string.home_card_name_antiandrogen
    HomeCardType.TIMELINE -> R.string.home_card_name_timeline
}

@Composable
private fun homeCardLeadingPainter(type: HomeCardType): Painter = when (type) {
    HomeCardType.LOW_STOCK -> painterResource(R.drawable.ic_inventory_2)
    HomeCardType.E2_HERO -> rememberVectorPainter(Icons.Rounded.MonitorHeart)
    HomeCardType.E2_CHART -> rememberVectorPainter(Icons.AutoMirrored.Rounded.ShowChart)
    HomeCardType.PATCH -> painterResource(R.drawable.ic_sticker)
    HomeCardType.ANTIANDROGEN -> painterResource(R.drawable.ic_medication)
    HomeCardType.TIMELINE -> painterResource(R.drawable.ic_event)
}

/** Glyph size mirroring each real card's leading icon; low-stock renders at 16.dp, the rest 18.dp. */
private fun homeCardLeadingIconSize(type: HomeCardType): Dp = when (type) {
    HomeCardType.LOW_STOCK -> 20.dp
    else -> 22.dp
}

@Composable
private fun homeCardMoveActions(
    name: String,
    index: Int,
    count: Int,
    order: List<HomeCardType>,
    onReorder: (List<HomeCardType>) -> Unit,
): List<CustomAccessibilityAction> {
    val moveTop = stringResource(R.string.home_card_move_to_top, name)
    val moveUp = stringResource(R.string.home_card_move_up, name)
    val moveDown = stringResource(R.string.home_card_move_down, name)
    return buildList {
        if (index > 0) {
            add(CustomAccessibilityAction(moveTop) { onReorder(order.moved(index, 0)); true })
            add(CustomAccessibilityAction(moveUp) { onReorder(order.moved(index, index - 1)); true })
        }
        if (index < count - 1) {
            add(CustomAccessibilityAction(moveDown) { onReorder(order.moved(index, index + 1)); true })
        }
    }
}

/** Single reorder math source for drag settle + a11y moves; out-of-range leaves the list unchanged. */
private fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}
