package com.mkx.hrttracker.ui.main

import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import com.mkx.hrttracker.ui.calibration.CalibrationUnitMenuGroup
import com.mkx.hrttracker.ui.components.StopScrollingOffScreen
import com.mkx.hrttracker.ui.components.CheckPermissionsSheet
import com.mkx.hrttracker.reminder.HomeCheck
import com.mkx.hrttracker.ui.components.TopAppBarButton
import com.mkx.hrttracker.ui.components.TopAppBarButtonDefaults
import com.mkx.hrttracker.ui.components.TopAppBarActions
import com.mkx.hrttracker.ui.components.TopAppBarNavigation
import com.mkx.hrttracker.ui.components.PageTitle
import com.mkx.hrttracker.ui.components.rememberPageTitleState
import com.mkx.hrttracker.ui.calibration.PkCalibrationRoutesSheet
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.components.MedicalDisclaimerKind
import com.mkx.hrttracker.data.repository.HomeInputSource
import com.mkx.hrttracker.model.bloodtest.AllowedAnalyteUnit
import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.startup.StartupTiming
import com.mkx.hrttracker.ui.calibration.smallShareRoutes
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.HazeCenterAlignedTopAppBar
import com.mkx.hrttracker.ui.components.HrtDropdownMenuPopup
import com.mkx.hrttracker.ui.components.ScrollToTopSignalEffect
import com.mkx.hrttracker.ui.components.TopUpdatingIndicator
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import kotlinx.coroutines.delay
import java.util.UUID

private const val DoseRowHighlightClearDelayMillis = 2_000L
private const val DoseRowHighlightPreFlashDelayMillis = 75L
private const val DoseRowHighlightScrollSettleFrameCount = 2

internal suspend fun runDoseRowHighlightLifecycle(
    setFlashReady: (Boolean) -> Unit,
    awaitFirstLayoutFrame: suspend () -> Unit,
    awaitScrollSettled: suspend () -> Unit,
    preFlashDelayMillis: Long,
    clearDelayMillis: Long,
    consumeHighlightRequest: () -> Unit,
) {
    try {
        setFlashReady(false)
        awaitFirstLayoutFrame()
        awaitScrollSettled()
        // Let the row settle in view for a beat before the highlight fires, so
        // the flash reads as a deliberate cue rather than firing mid-arrival.
        delay(preFlashDelayMillis)
        setFlashReady(true)
        delay(clearDelayMillis)
    } finally {
        // Consume on normal completion AND on cancellation. Leaving the Home
        // tab disposes MainScreen, cancelling this coroutine before the clear
        // delay elapses; without this the request would survive in the
        // (activity-scoped) ViewModel and replay the highlight on return.
        consumeHighlightRequest()
    }
}

// Assumes the target row's bringIntoView() registers isScrollInProgress (or
// moves scrollValue) within the first awaitFrame, i.e. the scroll begins the
// same frame the settle poll starts. If the poll observed stillness for
// stableFrameCount frames before the scroll animation registered, the flash
// would fire before the scroll lands. Held off in practice by the caller's
// first-layout-frame wait, the >1 stableFrameCount, and a real off-screen
// scroll spanning many frames.
internal suspend fun awaitDoseRowHighlightScrollSettled(
    isScrollInProgress: () -> Boolean,
    scrollValue: () -> Int,
    awaitFrame: suspend () -> Unit,
    stableFrameCount: Int = DoseRowHighlightScrollSettleFrameCount,
) {
    require(stableFrameCount > 0) { "stableFrameCount must be greater than zero." }

    var lastValue = scrollValue()
    var stableFrames = 0
    while (stableFrames < stableFrameCount) {
        awaitFrame()
        val currentValue = scrollValue()
        stableFrames = if (!isScrollInProgress() && currentValue == lastValue) {
            stableFrames + 1
        } else {
            0
        }
        lastValue = currentValue
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    scrollToTopSignal: Int = 0,
    highlightEffectsEnabled: Boolean = true,
    onQuickLogDoseClick: (MainQuickLogDoseRequest) -> Unit = { },
    onEntryClick: (MainEditEntryRequest) -> Unit = { },
    onMedicineDetailClick: (UUID) -> Unit = { },
    onAddEntryClick: () -> Unit = { },
    onOpenTimeline: () -> Unit = { },
    onPatchClick: (MainPatchCardItem) -> Unit = { },
    viewModel: MainViewModel = hiltViewModel(
        viewModelStoreOwner = LocalActivity.current as ComponentActivity
    )
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val highlightRequest by viewModel.highlightRequest.collectAsStateWithLifecycle()
    // Resumed, not started: off screen in the top-level pager, Home stays started.
    LifecycleResumeEffect(viewModel) {
        viewModel.setScreenVisible(true)
        onPauseOrDispose { viewModel.setScreenVisible(false) }
    }
    val scrollState = rememberScrollState()
    StopScrollingOffScreen(scrollState)
    var highlightFlashReady by remember { mutableStateOf(false) }
    var showCardLayoutDialog by remember { mutableStateOf(false) }
    val pkCalibrationSheetState by viewModel.pkCalibrationSheetState.collectAsStateWithLifecycle()
    var showCalibrationRoutesSheet by remember { mutableStateOf(false) }
    val homeCheck = rememberHomeCheck()
    // The cause the sheet was opened for: it keeps its title while its icon goes.
    var checkSheetFor by rememberSaveable { mutableStateOf<HomeCheck?>(null) }

    LaunchedEffect(highlightRequest, highlightEffectsEnabled) {
        val activeRequest = highlightRequest
        if (activeRequest == null || !highlightEffectsEnabled) {
            highlightFlashReady = false
            return@LaunchedEffect
        }

        runDoseRowHighlightLifecycle(
            setFlashReady = { ready -> highlightFlashReady = ready },
            awaitFirstLayoutFrame = { withFrameNanos { } },
            awaitScrollSettled = {
                awaitDoseRowHighlightScrollSettled(
                    isScrollInProgress = { scrollState.isScrollInProgress },
                    scrollValue = { scrollState.value },
                    awaitFrame = { withFrameNanos { } },
                )
            },
            preFlashDelayMillis = DoseRowHighlightPreFlashDelayMillis,
            clearDelayMillis = DoseRowHighlightClearDelayMillis,
            consumeHighlightRequest = { viewModel.consumeHighlightRequest(activeRequest) },
        )
    }

    ReportDrawnWhen {
        uiState.splashReady
    }
    LaunchedEffect(uiState.homeSource) {
        when (uiState.homeSource) {
            HomeInputSource.SNAPSHOT -> {
                withFrameNanos { }
                StartupTiming.mark("home_snapshot_rendered")
            }

            HomeInputSource.ROOM -> {
                withFrameNanos { }
                StartupTiming.mark("home_room_takeover_rendered")
            }

            null -> Unit
        }
    }
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(
        scrollState = scrollState,
        state = topAppBarState
    )
    ScrollToTopSignalEffect(
        signal = scrollToTopSignal,
        topAppBarState = topAppBarState,
        scrollState = scrollState,
    )

    val title = stringResource(R.string.tab_main)
    val pageTitle = rememberPageTitleState()
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            HazeCenterAlignedTopAppBar(
                modifier = Modifier.topAppBarScrollToTop(scrollBehavior, scrollState),
                title = {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                pageTitle = pageTitle,
                // Reminders or automatic backup failed: one icon, its sheet says which.
                navigationIcon = {
                    if (homeCheck.check != HomeCheck.NONE) {
                        TopAppBarNavigation {
                            // Rose, the app's "needs attention" (a dose due soon, low stock): a
                            // status, not a shortcut, and never red (DESIGN.md: Red Means Loss).
                            TopAppBarButton(
                                onClick = { checkSheetFor = homeCheck.check },
                                colors = TopAppBarButtonDefaults.colors(
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                ),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_settings_alert),
                                    contentDescription = stringResource(
                                        if (homeCheck.check == HomeCheck.REMINDERS) {
                                            R.string.check_permissions_reminders_title
                                        } else {
                                            R.string.check_permissions_backup_title
                                        }
                                    ),
                                )
                            }
                        }
                    }
                },
                actions = {
                    TopAppBarActions(more = {
                        HomeMoreOptionsMenu(
                            analyteKey = when (uiState.activeHormone) {
                                PkHormone.ESTRADIOL -> BloodAnalyteKey.E2
                                PkHormone.TESTOSTERONE -> BloodAnalyteKey.T
                            },
                            selectedUnit = uiState.homeE2DisplayUnit,
                            onUnitSelected = viewModel::setHomeDisplayUnit,
                            onCustomizeCards = { showCardLayoutDialog = true },
                        )
                    }) {
                        item {
                            TopAppBarButton(onClick = onAddEntryClick) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_edit_square_alt),
                                    contentDescription = stringResource(R.string.fab_add_entry),
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
            MainContent(
                uiState = uiState,
                scrollState = scrollState,
                header = { PageTitle(text = title, state = pageTitle) },
                contentPadding = appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp),
                highlightRequest = highlightRequest,
                highlightEffectsEnabled = highlightEffectsEnabled,
                highlightFlashReady = highlightFlashReady,
                onQuickLogDoseClick = onQuickLogDoseClick,
                onEntryClick = { request ->
                    val patch = request.entryUuids.singleOrNull()
                        ?.let { uuid -> uiState.patches.firstOrNull { it.record.uuid == uuid } }
                    onEntryClick(request.copy(patchRemoval = patch?.laterRemoval))
                },
                onMedicineDetailClick = onMedicineDetailClick,
                onDismissTimeZoneChangeNotice = viewModel::dismissTimeZoneChangeNotice,
                onE2ChartWindowOptionSelected = viewModel::setHomeE2ChartWindowOption,
                onLowStockSectionExpandedChange = viewModel::setLowStockSectionExpanded,
                onOpenTimeline = onOpenTimeline,
                onPatchClick = onPatchClick,
                onCalibrationClick = { showCalibrationRoutesSheet = true },
                claimE2ChartIntroAnimation = viewModel::claimHomeE2ChartIntroAnimation,
                modifier = Modifier.fillMaxSize(),
            )
            TopUpdatingIndicator(isUpdating = uiState.isUpdating, innerPadding = innerPadding)
        }
    }

    checkSheetFor?.let { cause ->
        CheckPermissionsSheet(
            forBackup = cause == HomeCheck.BACKUP,
            onDismissCheck = { forever -> homeCheck.dismiss(cause, forever) },
            onDismiss = { checkSheetFor = null },
        )
    }

    if (showCardLayoutDialog) {
        HomeCardLayoutDialog(
            layout = uiState.homeCardLayout,
            hrtMode = uiState.hrtMode,
            onConfirm = { order, hidden ->
                viewModel.setHomeCardLayout(order, hidden)
                showCardLayoutDialog = false
            },
            onDismiss = { showCardLayoutDialog = false },
        )
    }
    // The hero icon's sheet is the calibration page's routes sheet over the
    // page's own estimate, titled for the estimate and carrying its
    // disclaimer; null (before it is derived) is its loading state. The "small
    // share" rows come from the hero's own estimate, not the page's render: the
    // two are judged over different ranges and the sheet explains the icon.
    if (showCalibrationRoutesSheet) {
        val home = uiState.pkCalibration
        // After a mode change the page's estimate can land after Home's: the
        // other hormone's stays out, as on the calibration page.
        val sheetState = pkCalibrationSheetState?.takeIf { state -> state.hormone == uiState.activeHormone }
        PkCalibrationRoutesSheet(
            uiState = sheetState,
            onDismissRequest = { showCalibrationRoutesSheet = false },
            title = stringResource(R.string.main_e2_estimate_sheet_title),
            disclaimerKinds = listOf(MedicalDisclaimerKind.PLASMA_CONCENTRATION_ESTIMATES),
            smallShareRoutes = home?.smallShareRoutes(sheetState)
                ?: sheetState?.smallShareRoutes.orEmpty(),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomeMoreOptionsMenu(
    analyteKey: BloodAnalyteKey = BloodAnalyteKey.E2,
    selectedUnit: BloodUnitKey,
    onUnitSelected: (AllowedAnalyteUnit) -> Unit,
    onCustomizeCards: () -> Unit,
) {
    // Deliberately not rememberSaveable: the menu is transient chrome and must
    // not re-present on tab return / restoration (PR #60 finding 10).
    var expanded by remember { mutableStateOf(false) }
    // The display unit's own menu, cascading beside its item over the open menu.
    var unitMenuOpen by remember { mutableStateOf(false) }
    // Opened from a keyboard, the unit menu takes focus so the keys can reach its units; from a
    // touch it leaves focus with the menu under it, as M3's cascading menus do.
    var unitMenuByKeys by remember { mutableStateOf(false) }
    val inputModeManager = LocalInputModeManager.current
    // Apply the picked unit only after the menu has finished dismissing. Switching it
    // immediately re-renders the chart underneath the menu on the same frame, which
    // janks and swallows the dropdown's short dismiss animation. Held with its hormone: Home's
    // can change while the menu closes, and the pick belongs to the one the menu listed.
    var pendingUnit by remember { mutableStateOf<AllowedAnalyteUnit?>(null) }

    fun dismissMenus() {
        expanded = false
        unitMenuOpen = false
    }

    Box {
        TopAppBarButton(
            onClick = { expanded = true },
            expanded = expanded,
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.main_more_options),
            )
        }

        HrtDropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = ::dismissMenus,
            onExitFinished = {
                pendingUnit?.let(onUnitSelected)
                pendingUnit = null
            },
        ) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(0, 1),
            ) {
                Box {
                    // Shared with the unit menu's group, so a pointer moving onto it keeps it open.
                    val unitItemInteractions = remember { MutableInteractionSource() }
                    val unitItemHovered by unitItemInteractions.collectIsHoveredAsState()
                    val unitMenuState = stringResource(
                        if (unitMenuOpen) R.string.home_low_stock_expanded_state else R.string.home_low_stock_collapsed_state
                    )
                    DropdownMenuItem(
                        onClick = {
                            unitMenuByKeys = inputModeManager.inputMode == InputMode.Keyboard
                            unitMenuOpen = !unitMenuOpen
                        },
                        text = { Text(text = stringResource(R.string.main_display_unit)) },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.semantics { stateDescription = unitMenuState },
                        trailingContent = {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(MenuDefaults.TrailingIconSize),
                            )
                        },
                        interactionSource = unitItemInteractions,
                    )
                    DropdownMenuPopup(
                        expanded = unitMenuOpen || unitItemHovered,
                        onDismissRequest = { unitMenuOpen = false },
                        popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(
                            MenuAnchorPosition.End,
                        ),
                        // From a touch or a hover, the menu under it keeps focus, Back and a tap
                        // outside, and closes both. Opened from the keys, it has them, and Back
                        // closes it alone. Only while that click holds it open: a hover later
                        // gets a touch's.
                        properties = PopupProperties(
                            focusable = unitMenuByKeys && unitMenuOpen,
                            dismissOnClickOutside = unitMenuByKeys && unitMenuOpen,
                        ),
                    ) {
                        CalibrationUnitMenuGroup(
                            analyteKey = analyteKey,
                            selectedUnit = selectedUnit,
                            interactionSource = unitItemInteractions,
                            onUnitSelected = { unit ->
                                pendingUnit = AllowedAnalyteUnit.of(analyteKey, unit)
                                dismissMenus()
                            },
                        )
                    }
                }

                DropdownMenuItem(
                    onClick = {
                        dismissMenus()
                        onCustomizeCards()
                    },
                    text = { Text(text = stringResource(R.string.home_card_layout_menu)) },
                    shape = MaterialTheme.shapes.medium,
                )
            }
        }
    }
}
