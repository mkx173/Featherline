package com.mkx.hrttracker.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import java.util.IdentityHashMap
import java.util.WeakHashMap

private const val SNACKBAR_DURATION_MS = 5_000

// One with an action (Undo) waits as long as M3's long snackbar, so the action can be reached.
private const val SNACKBAR_WITH_ACTION_DURATION_MS = 10_000

// In sight this long, a message has been read, and a page change may take it.
private const val SNACKBAR_READ_MS = 2_000L

/** A message for something done (Backup saved): a check leads it. */
class DoneMessageVisuals(override val message: String) : SnackbarVisuals {
    override val actionLabel: String? = null
    override val withDismissAction: Boolean = true
    override val duration: SnackbarDuration = SnackbarDuration.Indefinite
}

/** A message for something that failed (Unable to save backup): the error icon leads it. */
class ErrorMessageVisuals(override val message: String) : SnackbarVisuals {
    override val actionLabel: String? = null
    override val withDismissAction: Boolean = true
    override val duration: SnackbarDuration = SnackbarDuration.Indefinite
}

/** A message with an action (View, on one for low stock), and no icon. */
class ActionMessageVisuals(override val message: String, override val actionLabel: String) : SnackbarVisuals {
    override val withDismissAction: Boolean = true
    override val duration: SnackbarDuration = SnackbarDuration.Indefinite
}

/** Information, with no icon (Your backups stay in the folder). */
class InfoMessageVisuals(override val message: String) : SnackbarVisuals {
    override val actionLabel: String? = null
    override val withDismissAction: Boolean = true
    override val duration: SnackbarDuration = SnackbarDuration.Indefinite
}

/**
 * The snackbar queues of the full-screen pages open over the app, topmost last. Such a page covers
 * the app's snackbar, so it has a queue of its own: what the app was showing waits under the page
 * and comes back after, and never stands ahead of the page's own messages.
 */
val PageSnackbarHosts = mutableStateListOf<SnackbarHostState>()

/** A full-screen page's own queue: in [PageSnackbarHosts] while the page [isOpen], not as it closes. */
@Composable
fun rememberPageSnackbarHostState(isOpen: Boolean): SnackbarHostState {
    val hostState = remember { SnackbarHostState() }
    DisposableEffect(isOpen) {
        if (isOpen) PageSnackbarHosts += hostState
        onDispose { PageSnackbarHosts -= hostState }
    }
    return hostState
}

/**
 * Shows [visuals] on the queue of the topmost open full-screen page, or on this one, the app's, when
 * none is open. A page's messages go with it: shown or still waiting, each ends as the page starts
 * to close, and none shows on the page below. False for one not seen by then, waiting its turn or
 * held under a sheet the whole time: its caller may show it again, on the page left.
 */
suspend fun SnackbarHostState.showOnOpenPage(visuals: SnackbarVisuals): Boolean {
    val pageHost = PageSnackbarHosts.lastOrNull()
    // It answers the last tap: one in sight makes way, or each tap of a chip that finds nothing
    // (Paste) or of the plan editor's lock would queue five more seconds of the same.
    (pageHost ?: this).makeWayFor(visuals)
    if (pageHost == null) {
        // The same one still waits to be seen, as behind one with an action: once is enough.
        if (AppMessageTurns.keys.any { it !== visualsInSight && it.message == visuals.message }) return true
        showInTurn(visuals)
        return true
    }
    var hadItsTurn = true
    PageMessagesSeen[visuals] = false
    try {
        coroutineScope {
            val shown = launch { pageHost.showSnackbar(visuals) }
            val closed = launch {
                snapshotFlow { pageHost in PageSnackbarHosts }.first { !it }
                if (shown.isActive) {
                    hadItsTurn = PageMessagesSeen[visuals] == true
                    shown.cancel()
                }
            }
            shown.join()
            closed.cancel()
        }
    } finally {
        PageMessagesSeen.remove(visuals)
    }
    return hadItsTurn
}

/**
 * [SnackbarHostState.showSnackbar] for the app's queue: the one in sight makes way for it
 * ([makesWayFor]), and an error goes ahead of any other not seen yet and of one with an action in
 * sight: those come after it, none lost, the one in sight with the time it had left. All of the app's
 * go through here, or an error would wait out the ones that don't.
 */
suspend fun SnackbarHostState.showInTurn(visuals: SnackbarVisuals): SnackbarResult = coroutineScope {
    makeWayFor(visuals)
    try {
        var turn: Deferred<SnackbarResult>
        do {
            // Undispatched: in the host's queue at once, so the ones an error moves back queue up after it.
            turn = async(start = CoroutineStart.UNDISPATCHED) { showSnackbar(visuals) }
            AppMessageTurns[visuals] = turn
            if (visuals is ErrorMessageVisuals) {
                val inSight = visualsInSight
                AppMessageTurns.forEach { (other, itsTurn) ->
                    // One without an action in sight has just made way.
                    if (other is ErrorMessageVisuals || other === inSight && other.actionLabel == null) return@forEach
                    if (other === inSight) currentSnackbarData?.let { RanMsBefore[other] = it.ranMsUnobserved }
                    itsTurn.cancel()
                }
            }
            turn.join()
        } while (turn.isCancelled)
        turn.await()
    } finally {
        AppMessageTurns -= visuals
        RanMsBefore -= visuals
    }
}

/**
 * Dismisses the snackbar in sight as [page] changes, if it [goesWithPage]: it was about the page
 * left. Any other stays, with the time it has left.
 */
@Composable
fun DismissSnackbarOnPageChange(hostState: SnackbarHostState, page: Any?) {
    LaunchedEffect(page) {
        hostState.currentSnackbarData?.takeIf { it.goesWithPage }?.dismiss()
    }
}

/**
 * Whether a page change takes it: in sight long enough to have been read. Not one with an action,
 * which stays in reach, nor one posted as the page changes, which is the new page's.
 */
internal val SnackbarData.goesWithPage: Boolean
    get() = visuals.actionLabel == null && ranMsUnobserved >= SNACKBAR_READ_MS

/** Whether it has been in sight, on any page. */
internal val SnackbarData.hasBeenInSight: Boolean
    get() = ranMsUnobserved > 0L

/**
 * Whether it goes for good as [next] is posted, rather than [next] waiting. Not one with an action,
 * which only an error interrupts ([showInTurn]), nor an error for one with an action.
 */
private fun SnackbarData.makesWayFor(next: SnackbarVisuals): Boolean = hasBeenInSight &&
    visuals.actionLabel == null && !(visuals is ErrorMessageVisuals && next.actionLabel != null)

private fun SnackbarHostState.makeWayFor(next: SnackbarVisuals) {
    currentSnackbarData?.takeIf { it.makesWayFor(next) }?.dismiss()
}

private val SnackbarHostState.visualsInSight: SnackbarVisuals?
    get() = currentSnackbarData?.takeIf { it.hasBeenInSight }?.visuals

private val SnackbarData.ranMsUnobserved: Long
    get() = Snapshot.withoutReadObservation { SnackbarRanMs[this]?.longValue ?: 0L }

// The messages showOnOpenPage has on a page's queue, and whether each has been seen: HrtSnackbar's
// timer ran for it, with nothing over it. Main thread only.
private val PageMessagesSeen = IdentityHashMap<SnackbarVisuals, Boolean>()

// What showInTurn has on the app's queue, the one in sight and those waiting, in order. Canceling a
// turn sends its message to the end. Main thread only.
private val AppMessageTurns = mutableMapOf<SnackbarVisuals, Job>()

// How long one an error interrupted had been in sight, to go on from as it comes back: the host makes
// it a new SnackbarData then. Main thread only.
private val RanMsBefore = IdentityHashMap<SnackbarVisuals, Long>()

// How long each message has been in sight, kept with the message and not the composable, for the
// pages that change under it (goesWithPage). Main thread only.
private val SnackbarRanMs = WeakHashMap<SnackbarData, MutableLongState>()

private val SnackbarIconSize = 20.dp

private val SnackbarTimeBarHeight = 3.dp

// The page a snackbar is on, and whether it fades with it. Plain fields: it is drawn by them, and
// drawn again as that page's alpha changes.
private class SnackbarPage<P>(var page: P) {
    // Settled as the page starts to fade, so that it can't jump partway; null at rest.
    var fades: Boolean? = null
}

/**
 * [HrtSnackbar] over pages that change under it: one that goes with its page ([goesWithPage]) fades
 * with it, and any other in sight stays as it is. [page] is the one open now, and [pageAlpha] how far
 * one has faded in or out, null for one that isn't there.
 */
@Composable
internal fun <P> HrtSnackbarOverPages(
    snackbarData: SnackbarData,
    page: P,
    pageAlpha: (P) -> Float?,
    isHeld: Boolean,
) {
    val latestPage by rememberUpdatedState(page)
    val latestPageAlpha by rememberUpdatedState(pageAlpha)
    // Its page: the one it is in sight on. One posted as the page changes takes the new one, as does
    // one that stays through the change.
    val own = remember(snackbarData) { SnackbarPage(page) }
    if (!snackbarData.goesWithPage) own.page = page
    Box(
        Modifier.graphicsLayer {
            // Gone with its page while the host still fades it out: nothing of it on the next one.
            val ownAlpha = latestPageAlpha(own.page) ?: if (own.page == latestPage) 1f else 0f
            if (ownAlpha == 1f) {
                own.fades = null
            } else if (own.fades == null) {
                own.fades = snackbarData.goesWithPage || !snackbarData.hasBeenInSight
            }
            alpha = if (own.fades == true) ownAlpha else 1f
        },
    ) {
        HrtSnackbar(snackbarData, isHeld = isHeld)
    }
}

/** [isHeld]: something is over it, so its time doesn't run: the app's host, under a sheet or a dialog. */
@Composable
internal fun HrtSnackbar(snackbarData: SnackbarData, isHeld: Boolean = false) {
    val visuals = snackbarData.visuals
    val message = visuals.message
    val actionLabel = visuals.actionLabel

    // The host shows each one Indefinite; this is its one timer. On one with an action, a bar along
    // the bottom edge shrinks as it runs.
    // Five seconds (ten with an action), or what the system's "Time to take action" setting and
    // TalkBack ask for: longer for a snackbar with a button or the X, so its action stays reachable.
    val accessibilityManager = LocalAccessibilityManager.current
    val hasControls = actionLabel != null || visuals.withDismissAction
    val durationMs = if (actionLabel != null) SNACKBAR_WITH_ACTION_DURATION_MS else SNACKBAR_DURATION_MS
    // Not under the app lock, which hides it, nor while held: it would end unread. Once nothing is
    // over it, it goes on from where it stopped.
    val isPaused = LocalAppLocked.current || isHeld
    // Whether it has been in sight. One that arrives paused, under a sheet or a dialog, stays out
    // of sight until that closes, then gets all its time.
    var hasShown by remember(snackbarData) { mutableStateOf(!isPaused) }
    // One without an action ends when a sheet, dialog, page or write starts over it: under its
    // scrim it can't be read. One with an action waits there, paused.
    LaunchedEffect(snackbarData, isHeld) {
        if (isHeld && hasShown && actionLabel == null) snackbarData.dismiss()
    }
    // The time it has run, kept across a pause, and the share left, for the bar; null for no bar:
    // one without an action, or with no end.
    val ranMs = remember(snackbarData) {
        SnackbarRanMs.getOrPut(snackbarData) { mutableLongStateOf(RanMsBefore[visuals] ?: 0L) }
    }
    val timeLeft = remember(snackbarData) { mutableStateOf(if (actionLabel != null) 1f else null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(snackbarData, isPaused, lifecycle) {
        if (isPaused) return@LaunchedEffect
        hasShown = true
        PageMessagesSeen.replace(visuals, true)
        val timeout = accessibilityManager?.calculateRecommendedTimeoutMillis(
            originalTimeoutMillis = durationMs.toLong(),
            containsIcons = visuals is DoneMessageVisuals || visuals is ErrorMessageVisuals,
            containsText = true,
            containsControls = hasControls,
        ) ?: durationMs.toLong()
        // TalkBack on Android 8 and 9 asks that one with controls stay until it is dismissed.
        if (timeout == Long.MAX_VALUE) {
            timeLeft.value = null
            // No time runs out for it, but it has been in sight (hasBeenInSight), then read
            // (goesWithPage).
            ranMs.longValue = maxOf(ranMs.longValue, 1L)
            // Read in one stretch on screen: a delay runs on in the background.
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                delay(SNACKBAR_READ_MS)
                ranMs.longValue = maxOf(ranMs.longValue, SNACKBAR_READ_MS)
            }
            return@LaunchedEffect
        }
        // Counted in frame times, not an animation, which "Remove animations" would end at once.
        // Only while the app is on screen: frames stop in the background, but the first one back
        // is stamped with the time spent away, so each stretch on screen counts from its own first
        // frame.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val ranBefore = ranMs.longValue
            val start = withFrameMillis { it }
            while (ranMs.longValue < timeout) {
                withFrameMillis { now ->
                    ranMs.longValue = ranBefore + now - start
                    if (actionLabel != null) {
                        timeLeft.value = (1f - ranMs.longValue.toFloat() / timeout).coerceAtLeast(0f)
                    }
                }
            }
            snackbarData.dismiss()
        }
    }

    // The X and a swipe: the user's own dismissal, which the stock nudge counts toward opting out.
    val dismissByUser = {
        (visuals as? StockNudgeVisuals)?.onDismissTapped?.invoke()
        snackbarData.dismiss()
    }
    val timeBarColor = MaterialTheme.colorScheme.inversePrimary
    val shape = SnackbarDefaults.shape

    // Fades in as it comes out from under what held it, as the host fades in one that isn't held.
    AnimatedVisibility(
        visible = hasShown || !isPaused,
        enter = fadeIn(tween(durationMillis = 150, easing = LinearEasing)),
    ) {
        // Swiped either way, it goes; nothing shows behind it.
        SwipeToDismissBox(
            state = rememberSwipeToDismissBoxState(),
            backgroundContent = {},
            onDismiss = { dismissByUser() },
        ) {
            // The Snackbar(snackbarData) convenience overload applies a 12dp margin; the
            // slot overload we use does not, so add it back. The slot Snackbar keeps its
            // own shadow elevation since nothing clips it.
            Snackbar(
                modifier = Modifier
                    .padding(12.dp)
                    // The time bar, over the bottom edge and inside the corners; read only in draw, so
                    // its every frame redraws without recomposing.
                    .drawWithCache {
                        val clip = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
                        val barHeight = SnackbarTimeBarHeight.toPx()
                        onDrawWithContent {
                            drawContent()
                            val width = size.width * (timeLeft.value ?: return@onDrawWithContent)
                            val left = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
                            clipPath(clip) {
                                drawRect(timeBarColor, Offset(left, size.height - barHeight), Size(width, barHeight))
                            }
                        }
                    },
                action = actionLabel?.let { label ->
                    {
                        TextButton(
                            onClick = { snackbarData.performAction() },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = SnackbarDefaults.actionContentColor,
                            ),
                        ) {
                            Text(
                                text = label,
                            )
                        }
                    }
                },
                dismissAction = if (visuals.withDismissAction) {
                    {
                        IconButton(onClick = dismissByUser) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(
                                    R.string.stock_snackbar_action_dismiss,
                                ),
                            )
                        }
                    }
                } else {
                    null
                },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // A check for done, the error icon for a failure, nothing for information. On the
                    // inverse surface the light-on-dark roles read: inversePrimary, and errorContainer
                    // standing in for an inverse error.
                    when (visuals) {
                        is DoneMessageVisuals -> Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle_filled),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.inversePrimary,
                            modifier = Modifier.size(SnackbarIconSize),
                        )
                        is ErrorMessageVisuals -> Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_error),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.size(SnackbarIconSize),
                        )
                        else -> Unit
                    }
                    Text(
                        text = message,
                    )
                }
            }
        }
    }
}
