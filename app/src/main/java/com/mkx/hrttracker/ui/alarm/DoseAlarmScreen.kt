package com.mkx.hrttracker.ui.alarm

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.dateLabelFormatter
import com.mkx.hrttracker.util.doseInstructionText
import com.mkx.hrttracker.util.localizedShortTimeFormatter
import com.mkx.hrttracker.util.medicationEntryTitle
import com.mkx.hrttracker.util.medicationRouteLabel
import com.mkx.hrttracker.util.rememberAppLocale
import com.mkx.hrttracker.util.uses24HourTimeFormat
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.launch

private data class DoseAlarmRow(val title: String, val detail: String?)

/** The full-screen alarm for one plan's dose: its time, what to take, and the answers. */
@Composable
internal fun DoseAlarmScreen(
    content: DoseAlarmContent,
    hideMedicationDetails: Boolean,
    onLog: () -> Unit,
    onSkip: () -> Unit,
    /** 0: no Snooze. */
    snoozeMinutes: Int,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
    onOpenApp: () -> Unit,
) {
    val context = LocalContext.current
    val locale = rememberAppLocale()
    val openedAt = remember { LocalDateTime.now() }
    val scheduledAt = when (content) {
        is DoseAlarmContent.Pending -> content.bundle.scheduledAt
        DoseAlarmContent.Preview -> openedAt
    }
    val planName = when (content) {
        is DoseAlarmContent.Pending -> content.bundle.items.first().groupName
        DoseAlarmContent.Preview -> stringResource(R.string.dose_alarm_preview_plan)
    }
    val rows = when (content) {
        is DoseAlarmContent.Pending -> content.bundle.items.flatMap { item -> item.medications }.map { medication ->
            DoseAlarmRow(
                title = medicationEntryTitle(medication.medicine, medication.applicationType, context),
                detail = listOfNotNull(
                    medicationRouteLabel(medication.medicine, medication.applicationType, context),
                    doseInstructionText(
                        context = context,
                        medicine = medication.medicine,
                        doseInstruction = medication.doseInstruction,
                        count = medication.count,
                    ),
                ).joinToString(separator = " · ").ifEmpty { null },
            )
        }

        DoseAlarmContent.Preview -> listOf(
            DoseAlarmRow(
                title = stringResource(R.string.dose_alarm_preview_medication),
                detail = stringResource(R.string.dose_alarm_preview_notice),
            )
        )
    }

    val title = stringResource(R.string.reminder_notification_single_title)
    val date = dateLabelFormatter(locale, LocalDate.now())(scheduledAt.toLocalDate())
    val info: @Composable (Modifier, Boolean) -> Unit = { modifier, showsBadge ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (showsBadge) PulsingBadge(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                text = scheduledAt.format(localizedShortTimeFormatter(locale, context.uses24HourTimeFormat())),
                style = MaterialTheme.typography.displayLarge,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "$title · $date",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 16.dp),
            )
            // With details hidden, the plan's name alone, as the notification.
            HrtSection(title = planName.takeUnless { hideMedicationDetails }, topPadding = false) {
                (if (hideMedicationDetails) listOf(DoseAlarmRow(planName, null)) else rows).forEach { row ->
                    item {
                        PreferenceSegmentedListItem(
                            title = row.title,
                            supportingText = row.detail,
                            leadingContent = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_medication),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
    val answers: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HoldButton(
                text = stringResource(R.string.dose_alarm_hold_to_log),
                onHeld = onLog,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = LogButtonMinHeight),
            )
            ButtonPair {
                HoldButton(
                    text = stringResource(R.string.dose_alarm_hold_to_skip),
                    onHeld = onSkip,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = halfWidth(),
                )
                // A tap is enough: the dose rings again.
                if (snoozeMinutes > 0) {
                    FilledTonalButton(
                        onClick = onSnooze,
                        modifier = halfWidth(),
                        contentPadding = ButtonPadding,
                    ) {
                        Text(
                            text = stringResource(R.string.dose_alarm_snooze, snoozeMinutes),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            ButtonPair {
                OutlinedButton(onClick = onDismiss, modifier = halfWidth(), contentPadding = ButtonPadding) {
                    Text(text = stringResource(R.string.dose_alarm_dismiss), textAlign = TextAlign.Center)
                }
                OutlinedButton(onClick = onOpenApp, modifier = halfWidth(), contentPadding = ButtonPadding) {
                    Text(text = stringResource(R.string.dose_alarm_open_app), textAlign = TextAlign.Center)
                }
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Short of height, the dose takes the badge's place.
            val showsBadge = maxHeight >= BadgeMinHeight
            // A phone on its side has no height for both: the answers go beside the dose.
            if (maxWidth > maxHeight && maxHeight < SideBySideMaxHeight) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    info(Modifier.weight(1f), showsBadge)
                    answers(
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .widthIn(max = ContentMaxWidth)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    info(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        showsBadge,
                    )
                    answers(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Buttons side by side, as tall as the tallest: a long label wraps. */
@Composable
private fun ButtonPair(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

private fun RowScope.halfWidth(): Modifier = Modifier
    .weight(1f)
    .fillMaxHeight()
    .heightIn(min = ButtonMinHeight)

/**
 * A button that acts once held for [HOLD_MS], filling from its start edge meanwhile; let go early,
 * it does nothing. Both answers that end a dose's reminders take it, so a stray touch in a pocket
 * can't. A screen reader's double tap, deliberate already, acts at once.
 */
@Composable
private fun HoldButton(
    text: String,
    onHeld: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    val currentOnHeld by rememberUpdatedState(onHeld)
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(containerColor)
            .drawBehind {
                val filled = size.width * progress.value
                drawRect(
                    color = contentColor.copy(alpha = 0.2f),
                    topLeft = Offset(if (isRtl) size.width - filled else 0f, 0f),
                    size = size.copy(width = filled),
                )
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = text) {
                    currentOnHeld()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val fill = scope.launch {
                            progress.animateTo(1f, tween(HOLD_MS, easing = LinearEasing))
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnHeld()
                        }
                        tryAwaitRelease()
                        if (!fill.isCompleted) {
                            fill.cancel()
                            scope.launch { progress.animateTo(0f, tween(200)) }
                        }
                    },
                )
            }
            .padding(ButtonPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            textAlign = TextAlign.Center,
        )
    }
}

/** Breathes gently, so the screen reads as a live alarm. */
@Composable
private fun PulsingBadge(modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "doseAlarm").animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "doseAlarmPulse",
    )
    Box(
        modifier = modifier
            .size(72.dp)
            .graphicsLayer {
                scaleX = pulse.value
                scaleY = pulse.value
            }
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_medication),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(36.dp),
        )
    }
}

private val ContentMaxWidth = 560.dp
private val SideBySideMaxHeight = 560.dp
private val BadgeMinHeight = 640.dp
private val LogButtonMinHeight = 72.dp
private val ButtonMinHeight = 56.dp
private val ButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
private const val HOLD_MS = 700

@Preview(showBackground = true)
@Composable
private fun DoseAlarmScreenPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        DoseAlarmScreen(
            content = DoseAlarmContent.Preview,
            hideMedicationDetails = false,
            onLog = {},
            onSkip = {},
            snoozeMinutes = 15,
            onSnooze = {},
            onDismiss = {},
            onOpenApp = {},
        )
    }
}
