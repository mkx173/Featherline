package com.mkx.hrttracker.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mkx.hrttracker.ui.components.HrtConfirmSheet
import com.mkx.hrttracker.R
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import com.mkx.hrttracker.data.importer.ExternalImportParseResult
import com.mkx.hrttracker.data.importer.ExternalImportPreview
import com.mkx.hrttracker.data.importer.ExternalImportWarning
import com.mkx.hrttracker.data.importer.ExternalImportWarningMessageKey
import com.mkx.hrttracker.data.importer.ExternalImportWarningReason
import com.mkx.hrttracker.data.importer.ExternalTrackerSourceApp
import com.mkx.hrttracker.data.importer.skippedRows
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme

/**
 * Import's review: where the file is from and what it adds. The sheet stays
 * until the import is done; a failed import closes it, and the snackbar says so.
 */
@Composable
fun ExternalImportReviewSheet(
    preview: ExternalImportPreview,
    isImporting: Boolean,
    onDismissRequest: () -> Unit,
    onImportClick: () -> Unit,
) {
    HrtConfirmSheet(
        icon = ImageVector.vectorResource(R.drawable.ic_file_download),
        title = stringResource(R.string.external_import_review_title),
        detail = stringResource(R.string.external_import_source, preview.sourceAppLabel),
        confirmLabel = stringResource(R.string.external_import_confirm),
        isInProgress = isImporting,
        onConfirm = onImportClick,
        onDismiss = onDismissRequest,
    ) {
        ExternalImportReviewSheetContent(preview = preview)
    }
}

@Composable
private fun ExternalImportReviewSheetContent(preview: ExternalImportPreview) {
    val skippedWarnings = preview.warnings.skippedRows()
    val hasIgnoredGelSites = preview.warnings.any { warning ->
        warning.reason == ExternalImportWarningReason.GEL_APPLICATION_SITE_IGNORED
    }

    HrtSection(title = null, topPadding = false) {
        item {
            ExternalImportCountRow(
                label = stringResource(R.string.external_import_medication_label),
                value = externalImportRowSummary(
                    newText = stringResource(R.string.external_import_summary_new, preview.medicationRowsToCreate),
                    updatedText = stringResource(R.string.external_import_summary_updated, preview.medicationRowsToUpdate),
                    updatedCount = preview.medicationRowsToUpdate,
                    existingText = stringResource(R.string.external_import_summary_existing, preview.medicationRowsUnchanged),
                    existingCount = preview.medicationRowsUnchanged,
                    removedText = stringResource(R.string.external_import_summary_removed, preview.medicationRowsToRemove),
                    removedCount = preview.medicationRowsToRemove,
                ),
            )
        }
        item {
            ExternalImportCountRow(
                label = stringResource(R.string.external_import_lab_label),
                value = externalImportRowSummary(
                    newText = stringResource(R.string.external_import_summary_new, preview.labRowsToCreate),
                    updatedText = stringResource(R.string.external_import_summary_updated, preview.labRowsToUpdate),
                    updatedCount = preview.labRowsToUpdate,
                    existingText = stringResource(R.string.external_import_summary_existing, preview.labRowsUnchanged),
                    existingCount = preview.labRowsUnchanged,
                    removedText = stringResource(R.string.external_import_summary_removed, preview.labRowsToRemove),
                    removedCount = preview.labRowsToRemove,
                ),
            )
        }
        preview.overlap?.let { overlap ->
            item {
                PreferenceSegmentedListItem(
                    title = pluralStringResource(
                        R.plurals.external_import_overlap,
                        overlap.rows,
                        overlap.rows,
                        overlap.sourceAppLabel,
                    ),
                    supportingText = stringResource(R.string.external_import_overlap_detail),
                    leadingContent = {
                        SettingsLeadingIconSlot(painter = painterResource(R.drawable.ic_info_filled), iconSize = 22.dp)
                    },
                )
            }
        }
        if (preview.rowsAlreadyInApp > 0) {
            item {
                PreferenceSegmentedListItem(
                    title = pluralStringResource(
                        R.plurals.external_import_overlap_in_app,
                        preview.rowsAlreadyInApp,
                        preview.rowsAlreadyInApp,
                    ),
                    supportingText = stringResource(R.string.external_import_overlap_detail),
                    leadingContent = {
                        SettingsLeadingIconSlot(painter = painterResource(R.drawable.ic_info_filled), iconSize = 22.dp)
                    },
                )
            }
        }
        if (hasIgnoredGelSites) {
            item {
                PreferenceSegmentedListItem(
                    title = stringResource(R.string.external_import_gel_sites_ignored),
                    leadingContent = {
                        SettingsLeadingIconSlot(painter = painterResource(R.drawable.ic_info_filled), iconSize = 22.dp)
                    },
                )
            }
        }
        if (skippedWarnings.isNotEmpty()) {
            item {
                ExternalImportSkippedRowsItem(skippedWarnings = skippedWarnings)
            }
        }
    }
}

@Composable
private fun ExternalImportCountRow(label: String, value: String) {
    PreferenceSegmentedListItem(
        title = label,
        trailingContent = {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

// Copy puts the skipped records' {id, reason} JSON on the clipboard; "copied"
// shows in the row, as a snackbar would sit under the sheet.
@Composable
private fun ExternalImportSkippedRowsItem(skippedWarnings: List<ExternalImportWarning>) {
    val context = LocalContext.current
    val clipLabel = stringResource(R.string.external_import_skipped_rows_title)
    var copied by remember { mutableStateOf(false) }

    PreferenceSegmentedListItem(
        title = pluralStringResource(
            R.plurals.external_import_skipped_rows_count,
            skippedWarnings.size,
            skippedWarnings.size,
        ),
        supportingText = if (copied) stringResource(R.string.external_import_skipped_rows_copied) else null,
        leadingContent = {
            SettingsLeadingIconSlot(painter = painterResource(R.drawable.ic_info_filled), iconSize = 22.dp)
        },
        trailingContent = {
            IconButton(
                onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(
                            ClipData.newPlainText(clipLabel, externalImportSkippedRowsJson(skippedWarnings)),
                        )
                    copied = true
                },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_content_copy),
                    contentDescription = stringResource(R.string.external_import_skipped_rows_copy),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
    )
}

@Preview(
    name = "Review sheet · with skipped rows",
    showBackground = true,
    widthDp = 420,
    heightDp = 560,
)
@Composable
private fun ExternalImportReviewSheetPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        ExternalImportReviewSheet(
            preview = externalImportSamplePreview(externalImportSampleWarnings()),
            isImporting = false,
            onDismissRequest = {},
            onImportClick = {},
        )
    }
}

@Preview(
    name = "Review sheet · no skipped rows",
    showBackground = true,
    widthDp = 420,
    heightDp = 560,
)
@Composable
private fun ExternalImportReviewSheetNoSkippedPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        ExternalImportReviewSheet(
            preview = externalImportSamplePreview(warnings = emptyList()),
            isImporting = false,
            onDismissRequest = {},
            onImportClick = {},
        )
    }
}

private fun externalImportSamplePreview(
    warnings: List<ExternalImportWarning>,
): ExternalImportPreview {
    val parseResult = ExternalImportParseResult(
        sourceApp = ExternalTrackerSourceApp.TRANSMTF,
        exportVersion = "1",
        exportedAt = null,
        medicationDoses = emptyList(),
        labResults = emptyList(),
        warnings = warnings,
    )
    return ExternalImportPreview(
        parseResult = parseResult,
        sourceAppLabel = "TransMTF",
        medicationRowsToCreate = 12,
        medicationRowsToUpdate = 3,
        medicationRowsUnchanged = 2,
        labRowsToCreate = 5,
        labRowsToUpdate = 1,
        labRowsUnchanged = 4,
        importedMedicinesToCreate = emptyList(),
        importedMedicinesToReuse = emptyList(),
        warnings = warnings,
    )
}

// A SOURCE_FALLBACK notice (filtered out by skippedRows) plus four skipped rows that feed
// the "Skipped rows" count and the copyable {id, reason} JSON.
private fun externalImportSampleWarnings(): List<ExternalImportWarning> = listOf(
    ExternalImportWarning(
        reason = ExternalImportWarningReason.SOURCE_FALLBACK,
        externalId = null,
        rowIndex = null,
        message = "Unrecognized source; parsed as TransMTF-compatible.",
        messageKey = ExternalImportWarningMessageKey.SOURCE_FALLBACK,
    ),
    ExternalImportWarning(
        reason = ExternalImportWarningReason.UNSUPPORTED_ROUTE,
        externalId = "med-1042",
        rowIndex = 2,
        message = "Unsupported medication route.",
        messageKey = ExternalImportWarningMessageKey.MEDICATION_UNSUPPORTED_ROUTE,
    ),
    ExternalImportWarning(
        reason = ExternalImportWarningReason.LAB_ANALYTE_CONFLICT,
        externalId = "lab-88",
        rowIndex = 7,
        message = "Conflicts with an existing lab result.",
        messageKey = ExternalImportWarningMessageKey.LAB_ANALYTE_CONFLICT,
    ),
    ExternalImportWarning(
        reason = ExternalImportWarningReason.MALFORMED_ROW,
        externalId = null,
        rowIndex = 4,
        message = "Malformed medication row.",
        messageKey = ExternalImportWarningMessageKey.MEDICATION_NON_OBJECT_ROW,
    ),
    ExternalImportWarning(
        reason = ExternalImportWarningReason.DUPLICATE_EXTERNAL_ID,
        externalId = "med-1042",
        rowIndex = null,
        message = "Duplicate external id.",
        messageKey = ExternalImportWarningMessageKey.MEDICATION_DUPLICATE_ID,
    ),
)

private const val EXTERNAL_IMPORT_SUMMARY_SEPARATOR = " · "

/**
 * Builds the per-section row summary. The new count is always shown — an import
 * that adds nothing should still say so — while the updated, removed and existing
 * segments are dropped when their count is zero, so the line lists only what happened.
 * Removed: "Remove patch" records imported before, now a patch's removal time.
 */
internal fun externalImportRowSummary(
    newText: String,
    updatedText: String,
    updatedCount: Int,
    existingText: String,
    existingCount: Int,
    removedText: String = "",
    removedCount: Int = 0,
): String = buildList {
    add(newText)
    if (updatedCount > 0) add(updatedText)
    if (removedCount > 0) add(removedText)
    if (existingCount > 0) add(existingText)
}.joinToString(EXTERNAL_IMPORT_SUMMARY_SEPARATOR)
