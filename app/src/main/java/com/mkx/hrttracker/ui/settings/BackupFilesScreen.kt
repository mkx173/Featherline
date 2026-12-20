@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.mkx.hrttracker.ui.settings

import androidx.compose.ui.text.style.TextOverflow
import com.mkx.hrttracker.ui.components.TopAppBarActions
import com.mkx.hrttracker.ui.components.TopAppBarButton
import com.mkx.hrttracker.ui.components.TopAppBarNavigation
import com.mkx.hrttracker.ui.components.PageTitle
import com.mkx.hrttracker.ui.components.rememberPageTitleState
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mkx.hrttracker.ui.components.HrtConfirmSheet
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.backup.OpenBackupFolder
import com.mkx.hrttracker.data.backup.ScheduledBackupError
import com.mkx.hrttracker.data.backup.ScheduledBackupKind
import com.mkx.hrttracker.data.backup.ScheduledBackupLabel
import com.mkx.hrttracker.data.backup.StoredBackup
import com.mkx.hrttracker.data.backup.backupFolderPickerStartUri
import com.mkx.hrttracker.data.backup.parseScheduledBackupName
import com.mkx.hrttracker.data.backup.scheduledBackupLabel
import com.mkx.hrttracker.ui.components.FlipSlot
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.LocalAppContentBottomInset
import com.mkx.hrttracker.ui.components.NavigationLockEffect
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.rememberShownAtLeast
import com.mkx.hrttracker.ui.components.segmentedRowContainerColor
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.util.dateLabelFormatter
import com.mkx.hrttracker.util.rememberAppLocale
import com.mkx.hrttracker.util.rememberLocalizedShortTimeFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Manage backups page: the folder automatic backup writes to, then its automatic
 * backups and the ones saved there by hand. Tap a backup to restore it; select
 * some, as on History, to delete them: the pull to refresh indicator shows meanwhile, and the
 * page can be left. Pull down to list the folder again. Shares the Backup page's ViewModel.
 */
@Composable
fun BackupFilesScreen(
    onNavigateBack: () -> Unit,
    onErrorMessage: (String) -> Unit,
    onDoneMessage: (String) -> Unit,
    viewModel: BackupSettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val autoBackup by viewModel.autoBackup.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val latestContext by rememberUpdatedState(context)
    val folderLauncher = rememberLauncherForActivityResult(OpenBackupFolder()) { folderUri ->
        viewModel.onAutoBackupFolderChosen(folderUri)
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshAutoBackup()
        onPauseOrDispose {}
    }
    // As on the Backup page, for a restore opened from a row here: Back and deep links wait
    // while the backup is read or restored, a security key's wait ends when the app leaves
    // the screen, and the key's message (the restored key couldn't be kept) is said here.
    NavigationLockEffect(active = uiState.isBackupRestoreInProgress)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onSecurityKeyWaitStopped() }
    val keyMessageRes = uiState.encryptionKey.messageRes
    LaunchedEffect(keyMessageRes) {
        keyMessageRes ?: return@LaunchedEffect
        onErrorMessage(latestContext.getString(keyMessageRes))
        viewModel.consumeEncryptionKeyMessage()
    }
    val messageRes = autoBackup.messageRes
    LaunchedEffect(messageRes) {
        messageRes ?: return@LaunchedEffect
        onErrorMessage(latestContext.getString(messageRes))
        viewModel.consumeAutoBackupMessage()
    }

    val files = autoBackup.files.orEmpty()
    val parsed = remember(files) { files.associateWith { parseScheduledBackupName(it.name) } }
    // When a backup was made: from its name, else (one saved by Backup to file) the file's
    // modified time. ponytail: a provider that reports no time shows the file's name.
    fun madeAt(file: StoredBackup): Instant? =
        parsed[file]?.createdAt ?: file.modifiedAtEpochMillis.takeIf { it > 0 }?.let(Instant::ofEpochMilli)
    // Automatic backup's own files; Back up now's and Backup to file's are kept, and manual.
    val automatic = remember(parsed) {
        files.filter { parsed[it]?.kind == ScheduledBackupKind.AUTO }.sortedByDescending { madeAt(it) }
    }
    val manual = remember(parsed) {
        files.filter { parsed[it]?.kind != ScheduledBackupKind.AUTO }.sortedByDescending { madeAt(it) }
    }
    val namedBackups = remember(parsed) { parsed.values.filterNotNull() }

    // Ids, as SAF addresses files; the ones gone from the folder drop out.
    var selectedIds by rememberSaveable { mutableStateOf(listOf<String>()) }
    val selected = files.filter { it.id in selectedIds }
    val isSelecting = selected.isNotEmpty()
    var isDeleteAsked by rememberSaveable { mutableStateOf(false) }
    fun toggle(file: StoredBackup) {
        selectedIds = if (file.id in selectedIds) selectedIds - file.id else selectedIds + file.id
    }
    // During a delete Back leaves the page, which the delete outlives.
    BackHandler(enabled = isSelecting && !autoBackup.isDeleting) { selectedIds = emptyList() }
    // Save this with the selection: the delete can finish while the screen is being recreated.
    var wasDeleting by rememberSaveable { mutableStateOf(autoBackup.isDeleting) }
    LaunchedEffect(autoBackup.isDeleting) {
        if (wasDeleting && !autoBackup.isDeleting) selectedIds = emptyList()
        wasDeleting = autoBackup.isDeleting
    }
    // The selected files left the folder under the delete sheet: it doesn't come back with the next selection.
    LaunchedEffect(isSelecting) { if (!isSelecting) isDeleteAsked = false }
    // The top bar flips between its two faces, as History's does. The selection face goes on
    // drawing for the first half of the flip out: it keeps the last count and Select all's
    // state, so a cleared selection can't blink "0 selected" on the way.
    var shownSelectedCount by remember { mutableIntStateOf(selected.size) }
    var shownCanSelectAll by remember { mutableStateOf(selected.size < files.size) }
    if (isSelecting) {
        shownSelectedCount = selected.size
        shownCanSelectAll = selected.size < files.size
    }

    // A delete blocks the page too: the rows keep their look, and taps do nothing.
    val isBusy = uiState.isBackupRestoreInProgress || uiState.pendingRestoreRequest != null || autoBackup.isDeleting
    val folderUnreachable = autoBackup.error == ScheduledBackupError.FOLDER
    val locale = rememberAppLocale()
    val timeFormatter = rememberLocalizedShortTimeFormatter(locale)
    val dateLabel = remember(locale) { dateLabelFormatter(locale, LocalDate.now()) }
    fun whenLabel(at: Instant): String {
        val local = at.atZone(ZoneId.systemDefault())
        // As the restore sheet writes it: "Dec 2, 18:07", "12月2日 18:07".
        return context.getString(R.string.settings_backup_restore_details_time, dateLabel(local.toLocalDate()), timeFormatter.format(local))
    }

    val rowTitle: @Composable (StoredBackup) -> String = { file -> madeAt(file)?.let(::whenLabel) ?: file.name }
    // "This device" or the other phone's model, then the size; only the size for one
    // saved by Backup to file, whose name says neither.
    val rowDetail: @Composable (StoredBackup) -> String = { file ->
        val size = Formatter.formatShortFileSize(context, file.sizeBytes)
        val label = parsed[file]?.let { name ->
            when (val label = scheduledBackupLabel(name, namedBackups, autoBackup.deviceId.orEmpty())) {
                ScheduledBackupLabel.ThisDevice -> stringResource(R.string.settings_backup_files_this_device)
                is ScheduledBackupLabel.OtherDevice -> label.idPrefix
                    ?.let { stringResource(R.string.settings_backup_files_model_id, label.model, it) }
                    ?: label.model
            }
        }
        label?.let { "$it · $size" } ?: size
    }

    val scrollState = rememberScrollState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(scrollState = scrollState, state = rememberTopAppBarState())
    val pageTitleText = stringResource(R.string.settings_backup_auto_list)
    val pageTitle = rememberPageTitleState()
    val showLoading = rememberShownAtLeast(!autoBackup.isLoaded)
    // Not saveable, as TopUpdatingIndicator's: a page restored after its work ended would replay
    // the indicator going.
    val pullState = remember { PullToRefreshState() }
    // A delete shows the same indicator. Each holds its minimum in the ViewModel, so the list
    // changes as it leaves.
    val isRefreshing = autoBackup.isRefreshing || autoBackup.isDeleting
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            HazeTopAppBar(
                modifier = Modifier.topAppBarScrollToTop(scrollBehavior, scrollState),
                title = {
                    FlipSlot(
                        flipped = isSelecting,
                        contentAlignment = Alignment.Center,
                        front = {
                            Text(
                                text = stringResource(R.string.settings_backup_auto_list),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        back = {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.history_selected_entries_title,
                                    shownSelectedCount,
                                    shownSelectedCount,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                },
                pageTitle = pageTitle,
                barTitleShown = isSelecting || showLoading,
                navigationIcon = {
                    TopAppBarNavigation {
                        FlipSlot(
                            flipped = isSelecting,
                            front = {
                                TopAppBarButton(onClick = onNavigateBack) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.ic_arrow_back),
                                        contentDescription = stringResource(R.string.navigate_back),
                                    )
                                }
                            },
                            back = {
                                TopAppBarButton(onClick = { if (!isBusy) selectedIds = emptyList() }) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.ic_close),
                                        contentDescription = stringResource(R.string.history_cancel_selection),
                                    )
                                }
                            },
                        )
                    }
                },
                actions = {
                    FlipSlot(
                        flipped = isSelecting,
                        contentAlignment = Alignment.CenterEnd,
                        // Nothing on the page's own face: Select all flips in from blank.
                        front = {},
                        back = {
                            TopAppBarActions {
                                item {
                                    TopAppBarButton(
                                        onClick = { if (!isBusy) selectedIds = files.map { it.id } },
                                        enabled = shownCanSelectAll,
                                    ) {
                                        Icon(
                                            imageVector = ImageVector.vectorResource(R.drawable.ic_select_all),
                                            contentDescription = stringResource(R.string.history_select_all),
                                        )
                                    }
                                }
                            }
                        },
                    )
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            // Scales in from the bottom right as selection starts and out as it ends, as on History.
            FloatingActionButton(
                onClick = { if (isSelecting && !isBusy) isDeleteAsked = true },
                modifier = Modifier
                    // Outside animateFloatingActionButton, or it widens the bounds its pivot is taken from.
                    .padding(bottom = LocalAppContentBottomInset.current)
                    .animateFloatingActionButton(visible = isSelecting, alignment = Alignment.BottomEnd),
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.settings_backup_files_delete_fab),
                )
            }
        },
    ) { innerPadding ->
        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
            // A spinner until the folder has been read, as the Backup page.
            if (showLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingIndicator()
                }
                return@AppContentContainer
            }
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = viewModel::pullRefreshAutoBackup,
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = pullState,
                        isRefreshing = isRefreshing,
                        // Under the top bar, which the page scrolls behind.
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = innerPadding.calculateTopPadding()),
                    )
                },
            ) {
                Column(
                    modifier = Modifier
                        // The whole page takes the pull, however short the list.
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp)),
                ) {
                    PageTitle(text = pageTitleText, state = pageTitle)
                    HrtSection(title = null, topPadding = false) {
                        item {
                            SettingsSegmentedListItem(
                                title = stringResource(R.string.settings_backup_auto_folder),
                                supportingText = if (folderUnreachable) {
                                    stringResource(R.string.settings_backup_auto_error_folder)
                                } else {
                                    autoBackup.folderName
                                },
                                supportingTextColor = MaterialTheme.colorScheme.error.takeIf { folderUnreachable },
                                // Blocked while selecting or opening a backup: keeps its look, does nothing.
                                onClick = {
                                    if (isSelecting || isBusy) return@SettingsSegmentedListItem
                                    try {
                                        folderLauncher.launch(backupFolderPickerStartUri(autoBackup.folderUri, folderUnreachable))
                                    } catch (_: Exception) {
                                        onErrorMessage(context.getString(R.string.settings_backup_auto_error_folder))
                                    }
                                },
                                leadingContent = {
                                    SettingsLeadingIconSlot(
                                        painter = painterResource(R.drawable.ic_folder_open),
                                    )
                                },
                                trailingContent = { SettingsChevronTrailingIcon() },
                            )
                        }
                    }

                    // A folder that can't be listed lists nothing; one not listed yet waits. One that
                    // lists is shown, to restore from, though a backup's folder error stays on the
                    // Folder row until a backup gets through.
                    if (autoBackup.files != null) {
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
                        BackupFilesSection(
                            sectionTitle = stringResource(R.string.settings_backup_files_auto_section),
                            emptyText = stringResource(R.string.settings_backup_files_auto_empty),
                            files = automatic,
                            isAutomatic = true,
                            selectedIds = selectedIds,
                            isSelecting = isSelecting,
                            isBusy = isBusy,
                            rowTitle = rowTitle,
                            detail = rowDetail,
                            onToggle = ::toggle,
                            onOpen = viewModel::openStoredBackup,
                        )
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
                        BackupFilesSection(
                            sectionTitle = stringResource(R.string.settings_backup_files_manual),
                            emptyText = stringResource(R.string.settings_backup_files_manual_empty),
                            files = manual,
                            isAutomatic = false,
                            selectedIds = selectedIds,
                            isSelecting = isSelecting,
                            isBusy = isBusy,
                            rowTitle = rowTitle,
                            detail = rowDetail,
                            onToggle = ::toggle,
                            onOpen = viewModel::openStoredBackup,
                        )
                    }
                }
            }
        }
    }

    if (isDeleteAsked && isSelecting) {
        HrtConfirmSheet(
            icon = ImageVector.vectorResource(R.drawable.ic_delete),
            title = pluralStringResource(R.plurals.settings_backup_files_delete_title, selected.size, selected.size),
            detail = stringResource(R.string.settings_backup_files_delete_message),
            confirmLabel = stringResource(R.string.delete_entries_confirm),
            isDestructive = true,
            // The sheet slides away at once; the pull to refresh indicator shows the delete.
            slidesAwayOnConfirm = true,
            onConfirm = {
                isDeleteAsked = false
                // State may be saved before the first frame showing the delete.
                wasDeleting = true
                viewModel.deleteStoredBackups(selected)
            },
            onDismiss = { isDeleteAsked = false },
        )
    }

    BackupRestorePages(
        viewModel = viewModel,
        onErrorMessage = onErrorMessage,
        onDoneMessage = onDoneMessage,
    )
}

/**
 * One of the page's two sections. A tap restores, or, while selecting, toggles;
 * a long press or a tap on the icon starts selecting.
 */
@Composable
private fun BackupFilesSection(
    sectionTitle: String,
    emptyText: String,
    files: List<StoredBackup>,
    isAutomatic: Boolean,
    selectedIds: List<String>,
    isSelecting: Boolean,
    isBusy: Boolean,
    rowTitle: @Composable (StoredBackup) -> String,
    detail: @Composable (StoredBackup) -> String,
    onToggle: (StoredBackup) -> Unit,
    onOpen: (StoredBackup) -> Unit,
) {
    // Resolved here, in composition: the section's items are added outside it.
    val rows = files.map { file -> Triple(file, rowTitle(file), detail(file)) }
    val selectLabel = stringResource(R.string.settings_backup_files_select)
    val selectedLabel = stringResource(R.string.settings_backup_files_selected)
    val primary = MaterialTheme.colorScheme.primary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val selectedContainer = MaterialTheme.colorScheme.secondaryContainer
    val fileIcon = ImageVector.vectorResource(if (isAutomatic) R.drawable.ic_smartphone else R.drawable.ic_description)
    val checkIcon = ImageVector.vectorResource(R.drawable.ic_check_circle_filled)
    HrtSection(title = sectionTitle) {
        if (rows.isEmpty()) {
            item {
                PreferenceSegmentedListItem(title = emptyText, titleColor = onSurfaceVariant)
            }
        }
        rows.forEach { (file, title, line) ->
            val isSelected = file.id in selectedIds
            item {
                PreferenceSegmentedListItem(
                    title = title,
                    supportingText = line,
                    // Blocked while a backup opens: the rows keep their look, taps do nothing.
                    onClick = { if (!isBusy) { if (isSelecting) onToggle(file) else onOpen(file) } },
                    onLongClick = { if (!isBusy) onToggle(file) },
                    containerColor = if (isSelected) selectedContainer else segmentedRowContainerColor(),
                    // The icon's tap target is its 24dp slot; TalkBack selects through the action.
                    modifier = Modifier.semantics {
                        customActions = listOf(
                            CustomAccessibilityAction(if (isSelected) selectedLabel else selectLabel) {
                                if (!isBusy) onToggle(file)
                                true
                            },
                        )
                    },
                    leadingContent = {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(bounded = false, radius = 20.dp),
                                    onClick = { if (!isBusy) onToggle(file) },
                                )
                                .semantics { contentDescription = if (isSelected) selectedLabel else selectLabel },
                            contentAlignment = Alignment.Center,
                        ) {
                            // Flips over to its check, as a History row's icon does.
                            FlipSlot(
                                flipped = isSelected,
                                front = { Icon(imageVector = fileIcon, contentDescription = null, tint = onSurfaceVariant) },
                                back = { Icon(imageVector = checkIcon, contentDescription = null, tint = primary) },
                            )
                        }
                    },
                )
            }
        }
    }
}
