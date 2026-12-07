// Canonical section container. New section-style screens MUST use HrtSection
// rather than hand-rolling a section header + Column(spacedBy(list_segment_gap))
// + manual index/count. Rows inside an HrtSection inherit their segment position
// automatically; do not pass index/count there.
package com.mkx.hrttracker.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R

/** Position of a row within its segmented group. Drives the rounded-corner shape. */
data class SegmentPosition(val index: Int, val count: Int)

/**
 * Set by [HrtSection] for each visible row so [EditorSegmentedListItem] /
 * [PreferenceSegmentedListItem] can default their index/count. Null outside a
 * section (rows then fall back to index 0 / count 1 = a standalone card).
 */
val LocalSegmentPosition = compositionLocalOf<SegmentPosition?> { null }

/**
 * Assigns each row a [SegmentPosition] from its order among the *counted*
 * (visible) rows. Hidden rows (false) get null and are excluded from the count,
 * so adding/removing/conditionally hiding a row needs no manual renumbering.
 */
internal fun segmentPositionsFor(counted: List<Boolean>): List<SegmentPosition?> {
    val total = counted.count { it }
    var index = 0
    return counted.map { visible ->
        if (visible) SegmentPosition(index++, total) else null
    }
}

/**
 * Collapses a row's separate index/count into a single explicit position, or
 * null to inherit. Requires both or neither -- a partial override (only one set)
 * would silently mix an explicit value with an inherited one, so it fails loud.
 */
internal fun explicitSegmentPosition(index: Int?, count: Int?): SegmentPosition? {
    require((index == null) == (count == null)) {
        "Pass both index and count, or neither (got index=$index, count=$count)."
    }
    return if (index != null && count != null) SegmentPosition(index, count) else null
}

/**
 * Resolves a row's segment position: [explicitPosition] wins; otherwise inherit
 * from [LocalSegmentPosition] (set by [HrtSection]); otherwise a standalone card
 * (0 of 1). Single resolution point so rows inside an HrtSection omit index/count.
 */
@Composable
internal fun currentSegmentPosition(explicitPosition: SegmentPosition? = null): SegmentPosition =
    explicitPosition ?: LocalSegmentPosition.current ?: SegmentPosition(0, 1)

/** Test-observable hook: the resolved [SegmentPosition] a row rendered with. */
internal val SegmentPositionSemanticsKey = SemanticsPropertyKey<SegmentPosition>("SegmentPosition")

/** Publishes [position] on the node so tests can assert a row honored its inherited position. */
internal fun Modifier.segmentPositionSemantics(position: SegmentPosition): Modifier =
    semantics { this[SegmentPositionSemanticsKey] = position }

/** Recorder for [HrtSection] rows. Mirrors LazyListScope: non-composable, appends entries. */
interface HrtSectionScope {
    /** A row that is always present. */
    fun item(content: @Composable () -> Unit)

    /**
     * A row that animates in/out with [visible]. Always rendered (so it can
     * animate out), but only counted toward the segment group when visible, so
     * its siblings reflow their shapes as it appears/disappears. While it animates
     * out it retains its last segment shape (see [HrtSection]) rather than snapping
     * to a standalone card mid-collapse.
     */
    fun animatedItem(visible: Boolean, content: @Composable () -> Unit)
}

private class HrtSectionEntry(
    val animated: Boolean,
    val visible: Boolean,
    val content: @Composable () -> Unit,
)

private class HrtSectionScopeImpl : HrtSectionScope {
    val entries = mutableListOf<HrtSectionEntry>()

    override fun item(content: @Composable () -> Unit) {
        entries += HrtSectionEntry(animated = false, visible = true, content = content)
    }

    override fun animatedItem(visible: Boolean, content: @Composable () -> Unit) {
        entries += HrtSectionEntry(animated = true, visible = visible, content = content)
    }
}

/**
 * The canonical "section header + grouped segmented rows" container.
 *
 * Owns the header, the inter-row gap (R.dimen.list_segment_gap), and each
 * visible row's SegmentPosition (supplied via LocalSegmentPosition), so rows
 * never hand-number index/count. Declaration order is the source of truth;
 * `if (cond) item {}` adjusts the count automatically.
 *
 * @param title section header text; null renders the grouped rows with no header.
 * @param topPadding adds the standard header top padding (false for the first section).
 * @param headerTrailing optional trailing slot in the header (e.g. divider/action).
 */
@Composable
fun HrtSection(
    title: String?,
    modifier: Modifier = Modifier,
    topPadding: Boolean = true,
    headerTrailing: (@Composable RowScope.() -> Unit)? = null,
    // When true, the header title and [headerTrailing] align by their text
    // baselines instead of vertically centering. The trailing slot must apply
    // Modifier.alignByBaseline() to its own text. Use for a text trailing (e.g.
    // a summary) of a different size than the title; leave false for icon/divider
    // trailings so they stay centered.
    headerTrailingAlignByBaseline: Boolean = false,
    content: HrtSectionScope.() -> Unit,
) {
    val scope = HrtSectionScopeImpl().apply(content)
    val visibilities = scope.entries.map { it.visible }
    val positions = segmentPositionsFor(visibilities)
    val gap = dimensionResource(R.dimen.list_segment_gap)

    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) {
            HrtSectionHeader(
                text = title,
                topPadding = topPadding,
                trailingAlignByBaseline = headerTrailingAlignByBaseline,
                trailing = headerTrailing,
            )
        }
        // Gaps are leading spacers inside each row (not Arrangement.spacedBy) so a
        // collapsed animatedItem leaves no double gap - its leading spacer collapses
        // together with its AnimatedVisibility content.
        scope.entries.forEachIndexed { i, entry ->
            key(i) {
                // An animating-out row stops being counted, so its own position
                // would drop to null (a standalone, fully-rounded card) and its
                // corners would morph mid-collapse. Latch the last counted position
                // so the leaving row keeps its shape; siblings still reflow off the
                // live count.
                val rawPosition = positions[i]
                var lastPosition by remember { mutableStateOf(rawPosition) }
                if (rawPosition != null) lastPosition = rawPosition
                val position = rawPosition ?: lastPosition

                // The leading gap belongs to the row whenever an earlier row is
                // visible, independent of this row's own visibility. Gating it on
                // preceding visibility (not this row's own nulled-out position) keeps
                // the gap inside the AnimatedVisibility content so it collapses
                // together with the row on exit, instead of vanishing the instant
                // the row turns invisible.
                val hasLeadingGap = visibilities.take(i).any { it }
                val body: @Composable () -> Unit = {
                    CompositionLocalProvider(LocalSegmentPosition provides position) {
                        Column {
                            if (hasLeadingGap) {
                                Spacer(modifier = Modifier.height(gap))
                            }
                            entry.content()
                        }
                    }
                }
                if (entry.animated) {
                    AnimatedVisibility(
                        visible = entry.visible,
                        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
                    ) { body() }
                } else {
                    body()
                }
            }
        }
    }
}

/** Section header: uppercased titleSmall on onSurfaceVariant, with an optional trailing slot. */
@Composable
fun HrtSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    topPadding: Boolean = true,
    // See HrtSection.headerTrailingAlignByBaseline. When true the title opts into
    // baseline alignment so a text [trailing] sharing the same Row aligns to its
    // baseline rather than centering.
    trailingAlignByBaseline: Boolean = false,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // Start inset as HrtTextField's and MedicationEditorSectionLabel's labels.
            .padding(start = 4.dp, bottom = 10.dp, top = if (topPadding) 4.dp else 0.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .then(if (trailingAlignByBaseline) Modifier.alignByBaseline() else Modifier),
        )
        trailing?.invoke(this)
    }
}
