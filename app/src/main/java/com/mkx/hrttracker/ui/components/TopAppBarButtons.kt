package com.mkx.hrttracker.ui.components

import android.view.ViewConfiguration
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.shadow.DropShadowPainter
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.shadow.ShadowContext
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.toSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.ripple
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp

// The top app bar's buttons, as the redesign's: circles in the pill bar's color; side by side they join
// as an HrtSection's rows do (2dp apart, 4dp inner corners, round outer ends), and a pressed one
// morphs into a circle. More joins the group, last; the page's main action (Save) is its own
// circle, last of all, set apart.
private val TopAppBarButtonSize: Dp = 48.dp
private val TopAppBarButtonGap: Dp = 2.dp
private val TopAppBarButtonInnerCorner: Dp = 4.dp
private val TopAppBarMainGap: Dp = 6.dp
private val TopAppBarButtonEndNudge: Dp = 2.dp
// Lifts the buttons off the page under the bar: after the pill bar's shadow, scaled from its 64dp
// to the buttons' 48dp (24dp blur and 4dp down become 18dp and 3dp), spread 4dp, in black at an
// opacity the bar sets as it takes over (TopAppBarButtonShadows).
private val TopAppBarButtonShadow = Shadow(
    radius = 18.dp,
    color = Color.Black,
    spread = 4.dp,
    offset = DpOffset(0.dp, 3.dp),
)
// Light while the page rests under the bar (its title still in the page), stronger as it scrolls
// on and content passes under the buttons, as iOS 26's glass buttons' shadow strengthens
// over content (about 3.5% to 7.5%, measured on 26.5).
private const val TopAppBarButtonShadowRestOpacity = 0.03f
private const val TopAppBarButtonShadowTakenOverOpacity = 0.06f
// From the bar's edge to its outer buttons, after the bar's own 4dp: the body's 16dp inset.
val TopAppBarButtonEdgeInset: Dp = 12.dp

private enum class TopAppBarButtonPosition { Alone, First, Middle, Last }

private val LocalTopAppBarButtonPosition = compositionLocalOf { TopAppBarButtonPosition.Alone }

/**
 * The bar's buttons' shadows, which the bar draws ([topAppBarButtonShadows]) rather than each
 * button: Material's bar clips its row to 64dp, 8dp past a button, and the shadow reaches 25dp. The
 * bar draws them behind its row with every button cut out, as iOS 26's glass buttons are (measured
 * on 26.5): no shadow shows through a frosted button, or falls on the one beside it.
 */
@Stable
internal class TopAppBarButtonShadows(
    // How far the bar has taken over, 0 to 1, with the page's scroll: past the page title's
    // hand-over, or for a bar without one, the content's overlap. Read while drawing, so it
    // redraws only the shadows.
    private val takenOver: () -> Float,
) {
    internal class Button {
        // Set on every placement, equal or not, so a button that moves redraws the shadows.
        var coordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
        var shape: Shape by mutableStateOf(CircleShape)

        // Its own context, cleared whenever the shape changes: the shared one keeps a bitmap for
        // every shape it is given, and a held button's morph gives it a new one each frame.
        private val context = ShadowContext()
        private var painterShape: Shape? = null
        private var painter: DropShadowPainter? = null

        fun painter(): DropShadowPainter {
            val shape = shape
            painter?.takeIf { shape == painterShape }?.let { return it }
            context.clearCache()
            painterShape = shape
            return context.createDropShadowPainter(shape, TopAppBarButtonShadow).also { painter = it }
        }
    }

    internal val buttons = mutableStateListOf<Button>()
    internal var host: LayoutCoordinates? = null

    internal fun DrawScope.draw() {
        val host = host?.takeIf { it.isAttached } ?: return
        val placed = buttons.mapNotNull { button ->
            val coordinates = button.coordinates
                ?.takeIf { it.isAttached && it.findRootCoordinates() === host.findRootCoordinates() }
                ?: return@mapNotNull null
            Triple(button, host.localPositionOf(coordinates, Offset.Zero), coordinates.size.toSize())
        }
        if (placed.isEmpty()) return
        val opacity = lerp(
            TopAppBarButtonShadowRestOpacity,
            TopAppBarButtonShadowTakenOverOpacity,
            takenOver().coerceIn(0f, 1f),
        )
        val cut = Path()
        for ((button, at, size) in placed) {
            cut.addPath(Path().apply { addOutline(button.shape.createOutline(size, layoutDirection, this@draw)) }, at)
        }
        clipPath(cut, ClipOp.Difference) {
            for ((button, at, size) in placed) {
                translate(at.x, at.y) { with(button.painter()) { draw(size, alpha = opacity) } }
            }
        }
    }
}

internal val LocalTopAppBarButtonShadows = staticCompositionLocalOf<TopAppBarButtonShadows?> { null }

/** Draws the bar's buttons' shadows, behind the bar's content: on the bar, after its background. */
internal fun Modifier.topAppBarButtonShadows(shadows: TopAppBarButtonShadows): Modifier =
    onPlaced { shadows.host = it }.drawBehind { with(shadows) { draw() } }

object TopAppBarButtonDefaults {
    /**
     * The pill bar's color ([chromeGlassColor]), with onSurfaceVariant icons: a plain button. With
     * blur off, a bare icon, as Material's icon button.
     */
    @Composable
    fun colors(
        containerColor: Color = if (LocalHazeBlurEnabled.current) chromeGlassColor() else Color.Transparent,
        contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    ): IconButtonColors = IconButtonDefaults.iconButtonColors(
        containerColor = containerColor,
        contentColor = contentColor,
        // Material's disabled container is onSurface at 12% over the surface. Composited here, so
        // it stays opaque: the page scrolls under the bar and showed through it. None for a bare icon.
        disabledContainerColor = if (containerColor == Color.Transparent) {
            Color.Transparent
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                .compositeOver(MaterialTheme.colorScheme.surface)
        },
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
    )

    /** A filled button's colors (HrtButton), for an action that was one, such as Save. */
    @Composable
    fun filledColors(): IconButtonColors = colors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    )

    /** A filled tonal button's colors (HrtFilledTonalButton), for an action that was one. */
    @Composable
    fun tonalColors(): IconButtonColors = colors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )
}

/**
 * A top app bar button: its shape comes from its place in a [TopAppBarActions] group. Held, or
 * while [expanded] (e.g. its overflow menu is open), it rounds into a circle, as an HrtSection row
 * does: for a press, only once it has lasted the tap timeout (the delay Compose gives a press in a
 * scrolling list), so a quick tap keeps the shape.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TopAppBarButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    expanded: Boolean = false,
    colors: IconButtonColors = TopAppBarButtonDefaults.colors(),
    content: @Composable () -> Unit,
) {
    val position = LocalTopAppBarButtonPosition.current
    // With blur off the buttons are bare icons, each a circle as Alone: no shadow, no joined shape
    // or round end to nudge from.
    val glass = LocalHazeBlurEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    // Keeps the active press ripple fixed while [expanded] (e.g. overflow menu open), releasing
    // it to fade out once the menu closes.
    val rippleInteractionSource = remember { MutableInteractionSource() }
    val currentExpanded by rememberUpdatedState(expanded)
    LaunchedEffect(interactionSource, rippleInteractionSource) {
        var activePress: PressInteraction.Press? = null
        var heldRelease: PressInteraction.Release? = null
        var syntheticPress: PressInteraction.Press? = null

        launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        heldRelease?.let {
                            rippleInteractionSource.emit(it)
                            heldRelease = null
                        }
                        syntheticPress?.let {
                            rippleInteractionSource.emit(PressInteraction.Cancel(it))
                            syntheticPress = null
                        }
                        activePress = interaction
                        rippleInteractionSource.emit(interaction)
                    }
                    is PressInteraction.Release -> {
                        // Wait one frame so onClick's state update (expanded = true) has recomposed.
                        withFrameNanos { }
                        if (currentExpanded && activePress == interaction.press) {
                            heldRelease = interaction
                        } else {
                            if (activePress == interaction.press) activePress = null
                            rippleInteractionSource.emit(interaction)
                        }
                    }
                    is PressInteraction.Cancel -> {
                        if (activePress == interaction.press) activePress = null
                        heldRelease = null
                        rippleInteractionSource.emit(interaction)
                    }
                    else -> rippleInteractionSource.emit(interaction)
                }
            }
        }

        snapshotFlow { currentExpanded }.collect { isExpanded ->
            if (isExpanded) {
                if (activePress == null && syntheticPress == null) {
                    val press = PressInteraction.Press(Offset.Zero)
                    syntheticPress = press
                    rippleInteractionSource.emit(press)
                }
            } else {
                heldRelease?.let { release ->
                    heldRelease = null
                    activePress = null
                    rippleInteractionSource.emit(release)
                }
                syntheticPress?.let { press ->
                    syntheticPress = null
                    rippleInteractionSource.emit(PressInteraction.Release(press))
                }
            }
        }
    }
    // The ends of a group carry their icon 2dp in from their round side: a round end looks
    // lighter, so this centres the icon to the eye. Once morphed into a circle, both sides are
    // round and the offset animates back to 0.
    val baseNudge = when (position) {
        TopAppBarButtonPosition.First -> TopAppBarButtonEndNudge
        TopAppBarButtonPosition.Last -> -TopAppBarButtonEndNudge
        else -> 0.dp
    }
    val shape: Shape
    val nudge: Dp
    if (position == TopAppBarButtonPosition.Alone || !glass) {
        shape = CircleShape
        nudge = 0.dp
    } else {
        var held by remember { mutableStateOf(false) }
        val tapTimeout = ViewConfiguration.getTapTimeout().toLong()
        LaunchedEffect(interactionSource) {
            interactionSource.interactions
                .filterIsInstance<PressInteraction>()
                .collectLatest { interaction ->
                    if (interaction is PressInteraction.Press) {
                        delay(tapTimeout)
                        held = true
                    } else {
                        held = false
                    }
                }
        }
        val morph by animateFloatAsState(
            targetValue = if (held || expanded) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "topAppBarButtonMorph",
        )
        // The inner corners only: the outer ends are round already.
        val innerCorner = lerp(TopAppBarButtonInnerCorner, TopAppBarButtonSize / 2, morph)
            .coerceAtLeast(0.dp)
        val round = CornerSize(50)
        val inner = CornerSize(innerCorner)
        shape = when (position) {
            TopAppBarButtonPosition.First -> RoundedCornerShape(round, inner, inner, round)
            TopAppBarButtonPosition.Middle -> RoundedCornerShape(inner)
            TopAppBarButtonPosition.Last -> RoundedCornerShape(inner, round, round, inner)
            TopAppBarButtonPosition.Alone -> CircleShape
        }
        nudge = baseNudge * (1f - morph)
    }
    // Not Material's IconButton: it keys its ripple on its shape, so the held press's corners,
    // passed to it, dropped the ripple they had just started. Clipped from outside instead, as
    // EditorSegmentedListItem's corners.
    val containerColor = if (enabled) colors.containerColor else colors.disabledContainerColor
    val contentColor = if (enabled) colors.contentColor else colors.disabledContentColor
    val hazed = glass && LocalChromeHazeState.current != null
    val shadows = LocalTopAppBarButtonShadows.current.takeIf { glass }
    val shadow = remember(shadows) { shadows?.let { TopAppBarButtonShadows.Button() } }
    if (shadows != null && shadow != null) {
        DisposableEffect(shadows, shadow) {
            shadows.buttons += shadow
            onDispose { shadows.buttons -= shadow }
        }
        SideEffect { shadow.shape = shape }
    }
    Box(
        modifier = modifier
            .size(TopAppBarButtonSize)
            .then(if (shadow != null) Modifier.onPlaced { shadow.coordinates = it } else Modifier)
            .clip(shape)
            // Frosted over the page, its color the tint; solid where there is no blur. The opaque
            // container stays under the blur, as the pill bar's, for the blur's empty first frame.
            .background(containerColor)
            .then(if (hazed) Modifier.hazeChrome(style = HazeMaterials.regular(containerColor = containerColor)) else Modifier)
            .indication(
                interactionSource = rippleInteractionSource,
                // The button's own content color: ripple() alone took the bar's, lost on a filled Save.
                indication = ripple(color = contentColor),
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides contentColor,
        ) {
            Box(Modifier.offset(x = nudge)) { content() }
        }
    }
}

/** A button's icon that changes, as Edit to Done: the two crossfade. */
@Composable
fun <T> TopAppBarCrossfadeIcon(target: T, icon: @Composable (T) -> Unit) {
    Crossfade(
        targetState = target,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "topAppBarIcon",
    ) { icon(it) }
}

/** Builds a [TopAppBarActions] group: one [item] per button, in order. */
class TopAppBarButtonsScope internal constructor() {
    internal val items = mutableListOf<@Composable () -> Unit>()

    /** One button: a [TopAppBarButton], or a Box with one and its menu. */
    fun item(content: @Composable () -> Unit) {
        items += content
    }
}

/**
 * The bar's actions: the [buttons] and [more], last, joined in one group, then [main], the page's
 * main action (Save), its own circle, set apart. The items' [TopAppBarButton]s take their shapes
 * from their places.
 */
@Composable
fun TopAppBarActions(
    main: (@Composable () -> Unit)? = null,
    more: (@Composable () -> Unit)? = null,
    buttons: TopAppBarButtonsScope.() -> Unit = {},
) {
    val items = TopAppBarButtonsScope().apply(buttons).items + listOfNotNull(more)
    Row(
        modifier = Modifier.padding(end = TopAppBarButtonEdgeInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(TopAppBarButtonGap)) {
            items.forEachIndexed { index, item ->
                val position = when {
                    items.size == 1 -> TopAppBarButtonPosition.Alone
                    index == 0 -> TopAppBarButtonPosition.First
                    index == items.lastIndex -> TopAppBarButtonPosition.Last
                    else -> TopAppBarButtonPosition.Middle
                }
                CompositionLocalProvider(LocalTopAppBarButtonPosition provides position, content = item)
            }
        }
        if (main != null) {
            if (items.isNotEmpty()) Spacer(Modifier.width(TopAppBarMainGap))
            CompositionLocalProvider(LocalTopAppBarButtonPosition provides TopAppBarButtonPosition.Alone, content = main)
        }
    }
}

/** The bar's navigation button (Back, Close), a circle at the body's inset. */
@Composable
fun TopAppBarNavigation(content: @Composable () -> Unit) {
    Row(modifier = Modifier.padding(start = TopAppBarButtonEdgeInset)) {
        CompositionLocalProvider(LocalTopAppBarButtonPosition provides TopAppBarButtonPosition.Alone, content = content)
    }
}
