package com.mkx.hrttracker.ui.calibration

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.reportscan.BloodReportScanStage
import com.mkx.hrttracker.ui.components.HrtActionButton
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.HrtSheetButtons
import com.mkx.hrttracker.ui.components.HrtSheetScaffold
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.settings.SettingsLeadingIconSlot
import com.mkx.hrttracker.ui.hideBottomSheet
import com.mkx.hrttracker.ui.settings.BackupSheetState
import java.io.File
import kotlin.math.roundToInt

/** The top bar's scan button: opens the scan sheet. */
@Composable
internal fun ReportScanButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_add_a_photo),
            contentDescription = stringResource(R.string.calibration_scan_report),
        )
    }
}

/**
 * The scan sheet: what a scan does, the model row while the models
 * are missing, Take photo and Choose images; then reading; then what it filled in, or why not.
 * Closing it at any point stops the scan or download and keeps the form as it is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportScanSheet(
    sheet: ReportScanSheetUiState,
    onDownloadModel: () -> Unit,
    onStopDownload: () -> Unit,
    onTakePhoto: () -> Unit,
    onChooseImages: () -> Unit,
    onRetry: () -> Unit,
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
    val takePhoto = stringResource(R.string.calibration_scan_take_photo)
    val chooseImages = stringResource(R.string.calibration_scan_choose_images)
    val cancel = stringResource(R.string.cancel)
    val done = stringResource(R.string.calibration_scan_done)
    val tryAgain = stringResource(R.string.calibration_scan_try_again)
    val close = stringResource(R.string.calibration_scan_close)
    val isSource = !isReading && sheet.step == ReportScanStep.SOURCE
    // HrtSheetScaffold: the title row's Cancel on the first step, the sheet's own buttons below.
    HrtSheetScaffold(
        title = if (isSource) stringResource(R.string.calibration_scan_title) else null,
        sheetState = sheetState,
        confirmButtonText = null,
        onDismissRequest = onClose,
        onCloseClick = if (isSource) hide else null,
        fillAvailableHeight = false,
        isSaving = false,
        bottomRow = {
            if (isSource) {
                // Stacked, each with its icon: two ways in, neither the main one.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HrtActionButton(
                        text = takePhoto, onClick = onTakePhoto, enabled = canChoose,
                        icon = ImageVector.vectorResource(R.drawable.ic_photo_camera),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HrtActionButton(
                        text = chooseImages, onClick = onChooseImages, enabled = canChoose, tonal = true,
                        icon = ImageVector.vectorResource(R.drawable.ic_photo_library),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                HrtSheetButtons {
                    when {
                        isReading -> button { modifier ->
                            HrtActionButton(text = cancel, onClick = hide, tonal = true, modifier = modifier)
                        }
                        result is CalibrationScanResult.Filled -> button { modifier ->
                            HrtActionButton(text = done, onClick = hide, modifier = modifier)
                        }
                        else -> {
                            button { modifier ->
                                HrtActionButton(text = tryAgain, onClick = onRetry, modifier = modifier)
                            }
                            button { modifier ->
                                HrtActionButton(text = close, onClick = hide, tonal = true, modifier = modifier)
                            }
                        }
                    }
                }
            }
        },
    ) {
        if (isSource) {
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
        } else {
            // One state circle from reading to the result: only its face changes.
            ReportScanState(sheet = sheet, isReading = isReading, onBarFull = { isBarFull = true })
        }
    }
}

/**
 * Reading, then how it went, in one state circle. With several images, a bar under it fills,
 * then calls [onBarFull].
 */
@Composable
private fun ReportScanState(sheet: ReportScanSheetUiState, isReading: Boolean, onBarFull: () -> Unit) {
    val result = sheet.result
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BackupSheetState(
            icon = ImageVector.vectorResource(
                when {
                    isReading -> R.drawable.ic_add_a_photo
                    result is CalibrationScanResult.Filled -> R.drawable.ic_check
                    else -> R.drawable.ic_error
                }
            ),
            line = when {
                isReading -> stringResource(R.string.calibration_scan_reading)
                result is CalibrationScanResult.Filled ->
                    pluralStringResource(R.plurals.calibration_scan_filled_count, result.filled, result.filled)
                else -> stringResource(R.string.calibration_scan_failed)
            },
            detail = when {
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
                else -> null
            },
            hasSpinner = isReading,
        )
        if (isReading && sheet.imageCount > 1) {
            // Each image counts as reading, then extracting: halfway through one at extracting.
            val finished = sheet.step != ReportScanStep.READING
            val done = when {
                finished -> sheet.imageCount.toFloat()
                sheet.stage == BloodReportScanStage.EXTRACTING -> sheet.image - 0.5f
                else -> sheet.image - 1f
            }
            val progress = remember { Animatable(0f) }
            val currentOnBarFull by rememberUpdatedState(onBarFull)
            LaunchedEffect(done, finished) {
                progress.animateTo(done / sheet.imageCount, ProgressIndicatorDefaults.ProgressAnimationSpec)
                if (finished) currentOnBarFull()
            }
            LinearProgressIndicator(
                progress = { progress.value },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp),
            )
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
        leadingContent = { SettingsLeadingIconSlot(icon = ImageVector.vectorResource(R.drawable.ic_view_in_ar)) },
        trailingContent = { ReportScanModelButton(model, progress, percent, onDownload, onStop) },
    )
}

@Composable
private fun ReportScanModelButton(
    model: ReportScanModel,
    progress: Float,
    percent: Int,
    onDownload: () -> Unit,
    onStop: () -> Unit,
) {
    when (model) {
        ReportScanModel.NEEDED, ReportScanModel.FAILED -> IconButton(onClick = onDownload) {
            ReportScanModelCircle(R.drawable.ic_file_download, stringResource(R.string.calibration_scan_model_download))
        }
        ReportScanModel.DOWNLOADING -> {
            val shown by animateFloatAsState(progress, ProgressIndicatorDefaults.ProgressAnimationSpec)
            val progressText = stringResource(R.string.calibration_scan_model_downloading, percent)
            IconButton(onClick = onStop, modifier = Modifier.semantics { stateDescription = progressText }) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { shown }, modifier = Modifier.size(40.dp))
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_stop),
                        contentDescription = stringResource(R.string.calibration_scan_model_stop),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        ReportScanModel.DOWNLOADED -> Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            ReportScanModelCircle(R.drawable.ic_check, null)
        }
    }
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

internal class ReportScanLaunchers(val takePhoto: () -> Unit, val chooseImages: () -> Unit)

/**
 * The camera, after asking for its permission (the app declares CAMERA for QR scanning, so the
 * camera app will not open without it), and the photo picker for several images. What comes
 * back goes to [onImages].
 */
@Composable
internal fun rememberReportScanLaunchers(onImages: (List<Uri>) -> Unit, isScanning: Boolean): ReportScanLaunchers {
    val context = LocalContext.current
    val photoFile = remember { File(context.cacheDir, "report_scan/report.jpg") }
    val photoUri = remember {
        photoFile.parentFile?.mkdirs()
        FileProvider.getUriForFile(context, "${context.packageName}.reportscan", photoFile)
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken) onImages(listOf(photoUri))
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) takePicture.launch(photoUri)
    }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { images ->
        onImages(images)
    }
    // A report shows a name and a record number: the photo goes once a scan of it ends. Not on
    // a first composition, which can come before the camera's result after a recreation.
    var wasScanning by remember { mutableStateOf(false) }
    LaunchedEffect(isScanning) {
        if (wasScanning && !isScanning) photoFile.delete()
        wasScanning = isScanning
    }
    return remember(cameraPermission, pickImages) {
        ReportScanLaunchers(
            takePhoto = { cameraPermission.launch(Manifest.permission.CAMERA) },
            chooseImages = {
                pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
        )
    }
}
