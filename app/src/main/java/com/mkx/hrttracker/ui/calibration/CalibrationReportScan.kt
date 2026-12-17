package com.mkx.hrttracker.ui.calibration

import com.mkx.hrttracker.ui.components.TopAppBarButton
import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.reportscan.BloodReportScanStage
import com.mkx.hrttracker.ui.components.HrtActionButton
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.HrtStateSheet
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.components.SheetLineEnter
import com.mkx.hrttracker.ui.components.SheetLineExit
import com.mkx.hrttracker.ui.hideBottomSheet
import com.mkx.hrttracker.ui.settings.SettingsLeadingIconSlot
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The top bar's scan button: opens the scan sheet. */
@Composable
internal fun ReportScanButton(onClick: () -> Unit) {
    TopAppBarButton(onClick = onClick) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_add_a_photo),
            contentDescription = stringResource(R.string.calibration_scan_report),
        )
    }
}

/**
 * The scan sheet: what a scan does, the model row while the models are missing, Take photo
 * and Choose images; then reading; then what it filled in, or why not. One [HrtStateSheet]
 * whose head changes. Closing it at any point stops the scan or download and keeps the form
 * as it is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportScanSheet(
    sheet: ReportScanSheetUiState,
    onDownloadModel: () -> Unit,
    onStopDownload: () -> Unit,
    onScan: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onClose: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val hide = { hideBottomSheet(scope, sheetState, onClose) }
    // A scan of several images shows its bar full before the sheet says how it went.
    var isBarFull by remember { mutableStateOf(false) }
    if (sheet.step == ReportScanStep.READING && isBarFull) isBarFull = false
    val isReading = sheet.step == ReportScanStep.READING ||
        (sheet.step == ReportScanStep.DONE && sheet.imageCount > 1 && !isBarFull)
    val result = sheet.result
    val canChoose = sheet.model == null || sheet.model == ReportScanModel.DOWNLOADED
    val isSource = !isReading && sheet.step == ReportScanStep.SOURCE
    val hasBar = isReading && sheet.imageCount > 1
    // A new bar starts empty. Each image counts as reading, then extracting: halfway through one
    // at extracting.
    val barProgress = remember(hasBar) { Animatable(0f) }
    if (hasBar) {
        val finished = sheet.step != ReportScanStep.READING
        val done = when {
            finished -> sheet.imageCount.toFloat()
            sheet.stage == BloodReportScanStage.EXTRACTING -> sheet.image - 0.5f
            else -> sheet.image - 1f
        }
        LaunchedEffect(done, finished) {
            barProgress.animateTo(done / sheet.imageCount, ProgressIndicatorDefaults.ProgressAnimationSpec)
            if (finished) isBarFull = true
        }
    }
    HrtStateSheet(
        sheetState = sheetState,
        onDismiss = onClose,
        icon = ImageVector.vectorResource(
            when {
                isSource || isReading -> R.drawable.ic_add_a_photo
                result is CalibrationScanResult.Filled -> R.drawable.ic_check
                else -> R.drawable.ic_error
            }
        ),
        title = when {
            isSource -> stringResource(R.string.calibration_scan_title)
            isReading -> stringResource(R.string.calibration_scan_reading)
            result is CalibrationScanResult.Filled ->
                pluralStringResource(R.plurals.calibration_scan_filled_count, result.filled, result.filled)
            else -> stringResource(R.string.calibration_scan_failed)
        },
        detail = when {
            isSource -> null
            isReading -> if (sheet.imageCount > 1) {
                stringResource(R.string.calibration_scan_image_count, sheet.image, sheet.imageCount)
            } else {
                null
            }
            result is CalibrationScanResult.Filled -> if (result.skipped == 0) {
                stringResource(R.string.calibration_scan_check)
            } else {
                pluralStringResource(R.plurals.calibration_scan_unused_check, result.skipped, result.skipped)
            }
            result == CalibrationScanResult.NothingFound -> stringResource(R.string.calibration_scan_nothing_found)
            result == CalibrationScanResult.DifferentReports -> stringResource(R.string.calibration_scan_different_reports)
            else -> null
        },
        isWaiting = isReading,
        progress = if (hasBar) { { barProgress.value } } else null,
        buttons = {
            when {
                // The scanner takes the photo, or an image chosen inside it.
                isSource -> button { modifier ->
                    HrtActionButton(
                        text = stringResource(R.string.calibration_scan_scan), onClick = onScan,
                        enabled = canChoose, icon = ImageVector.vectorResource(R.drawable.ic_scan),
                        modifier = modifier,
                    )
                }
                isReading -> button { modifier ->
                    HrtActionButton(
                        // Given up at the tap, as in BackupSlowIoSheet: a scan that ends during the
                        // slide must not fill the form.
                        text = stringResource(R.string.cancel), onClick = { onCancel(); hide() }, tonal = true,
                        // The bar filling after the last image: the form is filled already.
                        blocked = sheet.step == ReportScanStep.DONE,
                        modifier = modifier,
                    )
                }
                result is CalibrationScanResult.Filled -> button { modifier ->
                    HrtActionButton(
                        text = stringResource(R.string.calibration_scan_done), onClick = hide,
                        modifier = modifier,
                    )
                }
                else -> {
                    button { modifier ->
                        HrtActionButton(
                            text = stringResource(R.string.calibration_scan_try_again), onClick = onRetry,
                            modifier = modifier,
                        )
                    }
                    button { modifier ->
                        HrtActionButton(
                            text = stringResource(R.string.calibration_scan_close), onClick = hide, tonal = true,
                            modifier = modifier,
                        )
                    }
                }
            }
        },
    ) {
        // The points and the model row fade out as the reading starts, and back in on Try
        // again, after the sheet has grown to them.
        AnimatedVisibility(
            visible = isSource,
            enter = SheetLineEnter,
            exit = SheetLineExit,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.padding_medium))) {
                HrtSection(title = null, topPadding = false) {
                    item { ReportScanLine(R.drawable.ic_device_swoosh_star, R.string.calibration_scan_point_on_device) }
                    item { ReportScanLine(R.drawable.ic_shield_lock, R.string.calibration_scan_point_local) }
                    item { ReportScanLine(R.drawable.ic_fact_check, R.string.calibration_scan_check) }
                }
                sheet.model?.let { model ->
                    HrtSection(title = null, topPadding = false) {
                        item {
                            ReportScanModelRow(
                                model = model,
                                progress = sheet.modelProgress,
                                onDownload = onDownloadModel,
                                onStop = onStopDownload,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The models, while they are missing: Download, then Stop in a ring that fills, then a check.
 * The app cannot delete them (AICore and Play services own them), so it never offers to.
 */
@Composable
private fun ReportScanModelRow(model: ReportScanModel, progress: Float, onDownload: () -> Unit, onStop: () -> Unit) {
    val percent = (progress * 100).roundToInt()
    val line = when (model) {
        ReportScanModel.NEEDED -> stringResource(R.string.calibration_scan_model_needed)
        ReportScanModel.DOWNLOADING -> stringResource(R.string.calibration_scan_model_downloading, percent)
        ReportScanModel.FAILED -> stringResource(R.string.calibration_scan_model_failed)
        ReportScanModel.DOWNLOADED -> stringResource(R.string.calibration_scan_model_downloaded)
    }
    PreferenceSegmentedListItem(
        title = stringResource(R.string.calibration_scan_model),
        supportingText = line,
        supportingTextColor = MaterialTheme.colorScheme.error.takeIf { model == ReportScanModel.FAILED },
        leadingContent = { SettingsLeadingIconSlot(icon = ImageVector.vectorResource(R.drawable.ic_sdk)) },
        trailingContent = { ReportScanModelButton(model, progress, percent, onDownload, onStop) },
    )
}

/**
 * The model row's end, one 48dp button whose face changes: Download in its circle; the ring
 * filling with Stop inside it; on a failure the ring stays where it stopped, in red, with Try
 * again inside it; then the check in its circle. The ring fades in and out, and each face's
 * icon fades into the next.
 */
@Composable
private fun ReportScanModelButton(
    model: ReportScanModel,
    progress: Float,
    percent: Int,
    onDownload: () -> Unit,
    onStop: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isFailed = model == ReportScanModel.FAILED
    val shown by animateFloatAsState(progress, ProgressIndicatorDefaults.ProgressAnimationSpec)
    val ringColor by animateColorAsState(if (isFailed) scheme.error else scheme.primary, label = "modelRingColor")
    val onClick = when (model) {
        ReportScanModel.NEEDED, ReportScanModel.FAILED -> onDownload
        ReportScanModel.DOWNLOADING -> onStop
        ReportScanModel.DOWNLOADED -> null
    }
    val label = when (model) {
        ReportScanModel.NEEDED -> stringResource(R.string.calibration_scan_model_download)
        ReportScanModel.DOWNLOADING -> stringResource(R.string.calibration_scan_model_stop)
        ReportScanModel.FAILED -> stringResource(R.string.calibration_scan_try_again)
        ReportScanModel.DOWNLOADED -> null
    }
    val progressText = stringResource(R.string.calibration_scan_model_downloading, percent)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                } else {
                    Modifier
                }
            )
            .semantics {
                label?.let { contentDescription = it }
                if (model == ReportScanModel.DOWNLOADING) stateDescription = progressText
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = model == ReportScanModel.DOWNLOADING || isFailed,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            CircularProgressIndicator(progress = { shown }, color = ringColor, modifier = Modifier.size(40.dp))
        }
        // Every face in the same centred 40dp box: Crossfade lays its faces out from the top start,
        // so a small icon fading in beside a circle would sit in the corner until the circle left.
        Crossfade(targetState = model, modifier = Modifier.size(40.dp), label = "modelButtonFace") { face ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (face) {
                    ReportScanModel.NEEDED -> ReportScanModelCircle(R.drawable.ic_file_download, null)
                    ReportScanModel.DOWNLOADING -> ReportScanModelRingIcon(R.drawable.ic_stop, scheme.primary)
                    ReportScanModel.FAILED -> ReportScanModelRingIcon(R.drawable.ic_refresh, scheme.error)
                    ReportScanModel.DOWNLOADED -> ReportScanModelCircle(R.drawable.ic_check, null)
                }
            }
        }
    }
}

// The icon inside the ring: Stop while it fills, Try again when it failed.
@Composable
private fun ReportScanModelRingIcon(icon: Int, tint: Color) {
    Icon(
        imageVector = ImageVector.vectorResource(icon),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(20.dp),
    )
}

/** One of the sheet's lines on what a scan does. */
@Composable
private fun ReportScanLine(icon: Int, text: Int) {
    PreferenceSegmentedListItem(
        title = stringResource(text),
        leadingContent = { SettingsLeadingIconSlot(icon = ImageVector.vectorResource(icon)) },
    )
}

@Composable
private fun ReportScanModelCircle(icon: Int, contentDescription: String?) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(icon),
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(22.dp),
        )
    }
}

internal class ReportScanLaunchers(val scan: () -> Unit)

/**
 * The system's document scanner: it finds the page, flattens it and crops it, from the camera or
 * an image chosen in it, and needs no camera permission of the app's own. Its pages go to [onImages].
 */
@Composable
internal fun rememberReportScanLaunchers(
    isSheetOpen: Boolean,
    onImages: (List<Uri>) -> Unit,
    pageScanIntent: suspend (Activity) -> IntentSender?,
    scannedPages: (Intent?) -> List<Uri>,
): ReportScanLaunchers {
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val latestIsSheetOpen by rememberUpdatedState(isSheetOpen)
    val latestPageScanIntent by rememberUpdatedState(pageScanIntent)
    // The scanner's pages are in the app's cache: the scan deletes them when it ends.
    // From the tap until the scanner returns: a second tap must not open a second scanner.
    val isOpening = remember { mutableStateOf(false) }
    val pendingOpen = remember { mutableStateOf<Job?>(null) }
    val scanPages = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        isOpening.value = false
        onImages(scannedPages(result.data))
    }
    LaunchedEffect(isSheetOpen) {
        if (!isSheetOpen) {
            val job = pendingOpen.value
            if (job != null) {
                pendingOpen.value = null
                isOpening.value = false
                job.cancel()
            }
        }
    }
    return remember(scanPages, activity) {
        ReportScanLaunchers(
            scan = {
                if (activity != null && latestIsSheetOpen && !isOpening.value) {
                    isOpening.value = true
                    lateinit var job: Job
                    job = scope.launch(start = CoroutineStart.LAZY) {
                        var launched = false
                        try {
                            val intent = latestPageScanIntent(activity)
                            if (intent != null && latestIsSheetOpen) {
                                scanPages.launch(IntentSenderRequest.Builder(intent).build())
                                launched = true
                            }
                        } finally {
                            if (pendingOpen.value === job) {
                                pendingOpen.value = null
                                if (!launched) isOpening.value = false
                            }
                        }
                    }
                    pendingOpen.value = job
                    job.start()
                }
            },
        )
    }
}
