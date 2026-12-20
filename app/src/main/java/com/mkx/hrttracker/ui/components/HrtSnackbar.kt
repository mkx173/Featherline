package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import java.util.IdentityHashMap

private const val SNACKBAR_DURATION_MS = 5_000

// One with an action (Undo) waits as long as M3's long snackbar, so the action can be reached.
private const val SNACKBAR_WITH_ACTION_DURATION_MS = 10_000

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
    if (pageHost == null) {
        showSnackbar(visuals)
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

// The messages showOnOpenPage has on a page's queue, and whether each has been seen: HrtSnackbar's
// timer ran for it, with nothing over it. Main thread only.
private val PageMessagesSeen = IdentityHashMap<SnackbarVisuals, Boolean>()

private val SnackbarIconSize = 20.dp

/** [isHeld]: something is over it, so its time doesn't run: the app's host, under a sheet or a dialog. */
@Composable
internal fun HrtSnackbar(snackbarData: SnackbarData, isHeld: Boolean = false) {
    val visuals = snackbarData.visuals
    val message = visuals.message
    val actionLabel = visuals.actionLabel

    // The host shows each one Indefinite; this is its one timer. No countdown is drawn: a ring
    // read as something still at work.
    // Five seconds (ten with an action), or what the system's "Time to take action" setting and
    // TalkBack ask for: longer for a snackbar with a button or the X, so its action stays reachable.
    val accessibilityManager = LocalAccessibilityManager.current
    val hasControls = actionLabel != null || visuals.withDismissAction
    val durationMs = if (actionLabel != null) SNACKBAR_WITH_ACTION_DURATION_MS else SNACKBAR_DURATION_MS
    // Not under the app lock, which hides it, nor while held: it would end unread. It starts over
    // once nothing is over it.
    val isPaused = LocalAppLocked.current || isHeld
    LaunchedEffect(snackbarData, isPaused) {
        if (isPaused) return@LaunchedEffect
        PageMessagesSeen.replace(visuals, true)
        val timeout = accessibilityManager?.calculateRecommendedTimeoutMillis(
            originalTimeoutMillis = durationMs.toLong(),
            containsIcons = visuals is DoneMessageVisuals || visuals is ErrorMessageVisuals,
            containsText = true,
            containsControls = hasControls,
        ) ?: durationMs.toLong()
        delay(timeout)
        snackbarData.dismiss()
    }

    // The Snackbar(snackbarData) convenience overload applies a 12dp margin; the
    // slot overload we use does not, so add it back. The slot Snackbar keeps its
    // own shadow elevation since nothing clips it.
    Snackbar(
        modifier = Modifier.padding(12.dp),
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
                IconButton(
                    onClick = {
                        (snackbarData.visuals as? StockNudgeVisuals)?.onDismissTapped?.invoke()
                        snackbarData.dismiss()
                    },
                ) {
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
