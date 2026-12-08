package com.mkx.hrttracker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.mkx.hrttracker.util.calendarMonthTitleFormatter
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** Months counted from year 0, so adjacent months are 1 apart across a year's end. */
fun YearMonth.monthOrdinal(): Int = year * 12 + monthValue - 1

private sealed interface MonthStripItem {
    data class Year(val year: Int, val isFirst: Boolean) : MonthStripItem
    data class Month(val month: YearMonth, val indexInYear: Int, val countInYear: Int) : MonthStripItem
}

/**
 * [months] (ascending) in one row that scrolls sideways: each year's label, then its months as one
 * connected button group. A month's button calls [onMonthClick]; the row stays where it is, so
 * months can be tried one after another. It opens with [selectedMonth] near its start, one item
 * before it in view, or at its end with none selected.
 *
 * Each month shows itself as selected as far as [selectionWeight] (by [monthOrdinal], 0 to 1) says,
 * so a swipe elsewhere can carry the selection; without it the selection fades from month to month
 * by itself. A new [scrollRequest] scrolls the row to [scrollTarget], centred if months after it
 * allow, else at the end.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MonthStrip(
    months: List<YearMonth>,
    selectedMonth: YearMonth?,
    appLocale: Locale,
    onMonthClick: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
    selectionWeight: ((Int) -> Float)? = null,
    scrollRequest: Int = 0,
    scrollTarget: YearMonth? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    val items = remember(months) {
        buildList {
            months.groupBy { it.year }.entries.forEachIndexed { yearIndex, (year, yearMonths) ->
                add(MonthStripItem.Year(year, isFirst = yearIndex == 0))
                yearMonths.forEachIndexed { i, month -> add(MonthStripItem.Month(month, i, yearMonths.size)) }
            }
        }
    }
    val selectedIndex = items.indexOfFirst { it is MonthStripItem.Month && it.month == selectedMonth }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (selectedIndex >= 0) (selectedIndex - 1).coerceAtLeast(0) else items.lastIndex.coerceAtLeast(0),
    )
    // The requests made before the row opened are already behind it.
    val requestsAtOpen = remember { scrollRequest }
    LaunchedEffect(scrollRequest) {
        val targetIndex = items.indexOfFirst { it is MonthStripItem.Month && it.month == scrollTarget }
        if (scrollRequest == requestsAtOpen || targetIndex < 0) return@LaunchedEffect
        val info = listState.layoutInfo
        // A month's width, from the button itself if on screen, else from one that is.
        val size = info.visibleItemsInfo.firstOrNull { it.index == targetIndex }?.size
            ?: info.visibleItemsInfo.filter { items[it.index] is MonthStripItem.Month }.maxOfOrNull { it.size }
            ?: 0
        val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
        // One scroll, to where the month sits centred; the row stops at its end if it can't.
        listState.animateScrollToItem(targetIndex, scrollOffset = size / 2 - center)
    }
    val weight = selectionWeight ?: rememberFadingSelection(selectedMonth)
    // Read out with its year, as a month title of another year reads.
    val fullLabel = remember(appLocale) { calendarMonthTitleFormatter(appLocale, currentYear = Int.MIN_VALUE) }

    LazyRow(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        contentPadding = contentPadding,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(
            items = items,
            key = { item ->
                when (item) {
                    is MonthStripItem.Year -> "year-${item.year}"
                    is MonthStripItem.Month -> item.month.toString()
                }
            },
        ) { item ->
            when (item) {
                is MonthStripItem.Year -> Text(
                    text = item.year.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = if (item.isFirst) 0.dp else 16.dp, end = 10.dp),
                )
                is MonthStripItem.Month -> MonthStripButton(
                    label = Month.of(item.month.monthValue).getDisplayName(TextStyle.SHORT_STANDALONE, appLocale),
                    description = fullLabel(item.month.atDay(1)),
                    selected = item.month == selectedMonth,
                    selection = { weight(item.month.monthOrdinal()) },
                    roundStart = item.indexInYear == 0,
                    roundEnd = item.indexInYear == item.countInYear - 1,
                    onClick = { onMonthClick(item.month) },
                    modifier = Modifier.padding(
                        start = if (item.indexInYear == 0) 0.dp else ButtonGroupDefaults.ConnectedSpaceBetween
                    ),
                )
            }
        }
    }
}

/** A selection that fades from the month it was to [selected], past none between. */
@Composable
private fun rememberFadingSelection(selected: YearMonth?): (Int) -> Float {
    val fade = remember { Animatable(1f) }
    var from by remember { mutableStateOf(selected) }
    var to by remember { mutableStateOf(selected) }
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(selected) {
        if (selected == to) return@LaunchedEffect
        from = to
        to = selected
        fade.snapTo(0f)
        fade.animateTo(1f, spec)
    }
    return { ordinal ->
        val t = fade.value
        (if (ordinal == to?.monthOrdinal()) t else 0f) + (if (ordinal == from?.monthOrdinal()) 1f - t else 0f)
    }
}

/**
 * A month in the strip: a section row's color, secondaryContainer when selected, and a connected
 * group's shape (round outer ends, 8 dp inner corners, 4 dp while pressed), blended toward the
 * selected look, round all over, by [selection], 0 to 1. Read only while drawing, so a swipe or a
 * fade redraws the buttons without recomposing them.
 */
@Composable
private fun MonthStripButton(
    label: String,
    description: String,
    selected: Boolean,
    selection: () -> Float,
    roundStart: Boolean,
    roundEnd: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // As an HrtSection row: surfaceContainerLow.
    val container = segmentedRowContainerColor()
    val selectedContainer = MaterialTheme.colorScheme.secondaryContainer
    val content = MaterialTheme.colorScheme.onSurface
    val selectedContent = MaterialTheme.colorScheme.onSecondaryContainer
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val press = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "monthStripPress",
    )
    val density = LocalDensity.current
    val height = ButtonDefaults.MinHeight
    val full = with(density) { height.toPx() / 2 }
    val inner = with(density) { 8.dp.toPx() }
    val innerPressed = with(density) { 4.dp.toPx() }
    fun corner(round: Boolean, selection: Float, press: Float) =
        if (round) full else lerp(lerp(inner, innerPressed, press), full, selection)

    Box(
        modifier = modifier
            .height(height)
            .widthIn(min = 48.dp)
            .graphicsLayer {
                val weight = selection()
                val start = corner(roundStart, weight, press.value)
                val end = corner(roundEnd, weight, press.value)
                shape = RoundedCornerShape(topStart = start, topEnd = end, bottomEnd = end, bottomStart = start)
                clip = true
            }
            .drawBehind { drawRect(lerp(container, selectedContainer, selection())) }
            .selectable(
                selected = selected,
                interactionSource = interactions,
                indication = ripple(),
                role = Role.RadioButton,
                onClick = onClick,
            )
            .semantics { contentDescription = description }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = { lerp(content, selectedContent, selection()) },
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}
