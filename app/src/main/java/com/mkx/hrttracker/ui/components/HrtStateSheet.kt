// LoadingIndicator, in the state circle of a sheet that waits.
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.mkx.hrttracker.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R

/**
 * Every sheet in the backup flow and the report scan: [icon] in its circle, [title] and
 * [detail] centred under it, the [content] (a [HrtSheetItem], rows that choose, a field),
 * then the [buttons] side by side.
 * [isWaiting] puts the loading indicator in the icon's place; [progress], a bar under the
 * detail. The sheet's state changes by changing these: the circle stays still and its face
 * changes. A sheet that asks one question is [HrtConfirmSheet], built on this.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HrtStateSheet(
    sheetState: SheetState,
    onDismiss: () -> Unit,
    icon: ImageVector,
    title: String,
    detail: String? = null,
    isWaiting: Boolean = false,
    progress: (() -> Float)? = null,
    dismissLocked: Boolean = false,
    buttons: (HrtSheetButtonsScope.() -> Unit)? = null,
    content: @Composable () -> Unit = {},
) {
    HazeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dismissLocked = dismissLocked,
        modifier = Modifier.consumeWindowInsets(WindowInsets.navigationBars),
    ) {
        EscapeAsBackEffect(onDismiss)
        // Buttons that go keep their row while it fades out.
        var shownButtons by remember { mutableStateOf(buttons) }
        if (buttons != null) shownButtons = buttons
        val isOpen = sheetState.currentValue == SheetValue.Expanded
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = dimensionResource(R.dimen.padding_large),
                    end = dimensionResource(R.dimen.padding_large),
                    bottom = sheetBottomPadding(),
                ),
        ) {
            // The head and the content 16dp apart; with no content, the buttons come right under the head.
            // A line that comes or goes, a title or a detail of another length: the head and the
            // content ease to their new height, pinned to the top, and a new line fades in once
            // they have. The buttons are outside it: the sheet stands on the screen's bottom, so
            // they stay where they are and the sheet's top moves. Only once the sheet is open: a
            // size settling while it slides up would ease too, and the sheet would stop partway.
            SheetStack(
                gap = dimensionResource(R.dimen.padding_medium),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isOpen) {
                            Modifier.animateContentSize(SheetHeightSpec, alignment = Alignment.TopCenter)
                        } else {
                            Modifier
                        }
                    ),
            ) {
                HrtStateSheetHead(icon = icon, title = title, detail = detail, isWaiting = isWaiting, progress = progress)
                content()
            }
            AnimatedVisibility(
                visible = buttons != null,
                enter = SheetLineEnter,
                exit = SheetLineExit,
            ) {
                // Going, the row is still seen as it fades, and takes no tap: its sheet has moved on.
                Column(modifier = if (buttons == null) Modifier.takesNoInput() else Modifier) {
                    Spacer(modifier = Modifier.height(SheetButtonsGap))
                    shownButtons?.let { HrtSheetButtons(isSheetOpen = isOpen, content = it) }
                }
            }
        }
    }
}

/**
 * A column [gap] apart, the gap only above a child with height: a line that comes in takes no
 * room until its height does ([SheetLineEnter]), and its gap comes with it, so the sheet's
 * height changes once, not by the gap first and the line after.
 */
@Composable
private fun SheetStack(gap: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        val gapPx = gap.roundToPx()
        var height = 0
        val tops = placeables.map { placeable ->
            if (placeable.height > 0 && height > 0) height += gapPx
            height.also { height += placeable.height }
        }
        layout(constraints.maxWidth, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            placeables.forEachIndexed { i, placeable -> placeable.placeRelative(0, tops[i]) }
        }
    }
}

// Touches and keys stop here, before the content, and TalkBack no longer finds it.
internal fun Modifier.takesNoInput() = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}.onPreviewKeyEvent { true }.clearAndSetSemantics {}

private val HeadLineGap = 10.dp

// The circle, the title and the detail, read out as one when they change.
@Composable
private fun HrtStateSheetHead(
    icon: ImageVector,
    title: String,
    detail: String?,
    isWaiting: Boolean,
    progress: (() -> Float)?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HrtStateIcon(icon, isWaiting = isWaiting)
        Spacer(modifier = Modifier.height(HeadLineGap))
        HrtStateText(text = title, style = MaterialTheme.typography.titleLarge, label = "state-title")
        // A detail that comes fades in, one that goes fades out and then leaves the column. Its gap
        // is its own: a column's gap would come at once, before the line takes its room, and push
        // down what is under the head (the PIN field as it fades out).
        var shownDetail by remember { mutableStateOf(detail) }
        if (detail != null) shownDetail = detail
        AnimatedVisibility(
            visible = detail != null,
            enter = SheetLineEnter,
            exit = SheetLineExit,
        ) {
            HrtStateText(
                modifier = Modifier.padding(top = HeadLineGap),
                text = shownDetail.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                label = "state-detail",
            )
        }
        var shownProgress by remember { mutableStateOf(progress) }
        if (progress != null) shownProgress = progress
        AnimatedVisibility(
            visible = progress != null,
            enter = SheetLineEnter,
            exit = SheetLineExit,
        ) {
            shownProgress?.let {
                LinearProgressIndicator(
                    progress = it,
                    modifier = Modifier.padding(top = HeadLineGap).fillMaxWidth().padding(horizontal = 32.dp),
                )
            }
        }
    }
}

/**
 * A title or detail of the head. A new [text] of another height fades in over the old, and the
 * head's height animation follows; one of the same height, "Image 1 of 2" turning into
 * "Image 2 of 2" or "Waiting for your security key…" turning into "Keep holding it…", takes the old one's
 * place at once: the sheet doesn't move, so nothing needs to fade.
 */
@Composable
private fun HrtStateText(
    text: String,
    style: TextStyle,
    label: String,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        // AnimatedContent fades only when the key changes: a text of another height bumps it.
        var shown by remember { mutableStateOf(text to 0) }
        if (text != shown.first) {
            fun height(line: String) = measurer.measure(line, style, constraints = Constraints(maxWidth = width)).size.height
            shown = text to if (height(text) == height(shown.first)) shown.second else shown.second + 1
        }
        AnimatedContent(
            targetState = shown,
            contentKey = { it.second },
            transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) using null },
            label = label,
        ) { (shownText, _) ->
            Text(text = shownText, style = style, color = color, textAlign = TextAlign.Center)
        }
    }
}

/**
 * [icon] in a 64dp secondaryContainer circle; [isWaiting], the loading indicator in its place.
 * A new face fades in and grows from 80% while the old one fades out; the circle stays still.
 */
@Composable
internal fun HrtStateIcon(icon: ImageVector, isWaiting: Boolean = false) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val motion = MaterialTheme.motionScheme
        AnimatedContent(
            targetState = icon to isWaiting,
            transitionSpec = { checkInTransition(motion) },
            // While it waits, a change of icon behind the indicator doesn't restart it.
            contentKey = { (shownIcon, shownWaiting) -> if (shownWaiting) null else shownIcon },
            contentAlignment = Alignment.Center,
            label = "state-icon",
        ) { (shownIcon, shownWaiting) ->
            if (shownWaiting) {
                // At its own size, 48dp, in the icon's place: the circle is the indicator's container.
                LoadingIndicator()
            } else {
                Icon(
                    imageVector = shownIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}

// The new content fades in and grows from 80% while the old fades out; a change of size eases
// rather than jumps. The state circle uses it.
private fun AnimatedContentTransitionScope<*>.checkInTransition(motion: MotionScheme): ContentTransform =
    (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.8f)) togetherWith
        fadeOut(motion.fastEffectsSpec()) using
        SizeTransform(clip = false) { _, _ -> motion.fastSpatialSpec() }

/**
 * The one thing a sheet is about, in a card: a key, a backup's device and time, a file. [icon],
 * then [title] over [supportingText]. A file name is [monospace] and wraps whole: a name
 * shortened in its middle can't tell two backups of one day apart.
 */
@Composable
internal fun HrtSheetItem(
    icon: ImageVector,
    title: String,
    supportingText: String? = null,
    monospace: Boolean = false,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column {
                Text(
                    text = title,
                    style = if (monospace) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge,
                    fontFamily = if (monospace) FontFamily.Monospace else null,
                )
                supportingText?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * How a state sheet changes: a line that goes fades out where it is ([SheetLineExit]); then the
 * lines that go leave and the ones that come take their room, and the height eases over
 * [SheetHeightSpec]; then a line that comes fades in ([SheetLineEnter]). A line that comes
 * takes no room while one goes is fading, so that one is never pushed down (the PIN field
 * under the head's new detail). For the lines a sheet puts in its own content too.
 */
internal val SheetHeightSpec = tween<IntSize>(durationMillis = 300, easing = FastOutSlowInEasing)
private const val SheetLineExitMillis = 150
internal val SheetLineEnter: EnterTransition =
    expandVertically(snap(delayMillis = SheetLineExitMillis), expandFrom = Alignment.Top) +
        fadeIn(tween(durationMillis = 200, delayMillis = SheetLineExitMillis + 300))
internal val SheetLineExit: ExitTransition = fadeOut(tween(durationMillis = SheetLineExitMillis))
