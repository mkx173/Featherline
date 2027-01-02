package com.mkx.hrttracker.ui.navigation

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuite
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScope
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.DoseInstructionKind
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicationSelectionKind
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicinePreparationType
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.reminder.PostLogStockWarning
import com.mkx.hrttracker.ui.calibration.CalibrationEditorScreen
import com.mkx.hrttracker.ui.calibration.CalibrationEditorViewModel
import com.mkx.hrttracker.ui.calibration.CalibrationScreen
import com.mkx.hrttracker.ui.calibration.CalibrationUnitsScreen
import com.mkx.hrttracker.ui.catalog.AdjustSheetTab
import com.mkx.hrttracker.ui.catalog.MedicineDetailScreen
import com.mkx.hrttracker.ui.catalog.MedicineDetailViewModel
import com.mkx.hrttracker.ui.catalog.MedicineManagerLaunchMode
import com.mkx.hrttracker.ui.catalog.MedicinesScreen
import com.mkx.hrttracker.ui.catalog.medicineManagerLaunchMode
import com.mkx.hrttracker.ui.catalog.nudge.StockTrackingNudgeViewModel
import com.mkx.hrttracker.ui.catalog.stock.AdjustStockSheet
import com.mkx.hrttracker.ui.components.DismissSnackbarOnPageChange
import com.mkx.hrttracker.ui.components.HrtSnackbar
import com.mkx.hrttracker.ui.components.LocalAppContentBottomInset
import com.mkx.hrttracker.ui.components.LocalAppMessages
import com.mkx.hrttracker.ui.components.LocalAppContentStartInset
import com.mkx.hrttracker.ui.components.LocalTopAppBarBackdrop
import com.mkx.hrttracker.ui.components.TopAppBarBackdrop
import com.mkx.hrttracker.ui.components.LocalAppLocked
import com.mkx.hrttracker.ui.components.LocalChromeHazeState
import com.mkx.hrttracker.ui.components.LocalModalHostIsCurrentDestination
import com.mkx.hrttracker.ui.components.LocalNavigationLock
import com.mkx.hrttracker.ui.components.LocalUnsavedChanges
import com.mkx.hrttracker.ui.components.PagerSwipeExemption
import com.mkx.hrttracker.ui.components.DoneMessageVisuals
import com.mkx.hrttracker.ui.components.ErrorMessageVisuals
import com.mkx.hrttracker.ui.components.InfoMessageVisuals
import com.mkx.hrttracker.ui.components.StockNudgeVisuals
import com.mkx.hrttracker.ui.components.UnsavedChangesDialog
import com.mkx.hrttracker.ui.components.UnsavedChangesState
import com.mkx.hrttracker.ui.components.consumeTapsClosingMenus
import com.mkx.hrttracker.ui.components.goesWithPage
import com.mkx.hrttracker.ui.components.hasBeenInSight
import com.mkx.hrttracker.ui.components.hazeChrome
import com.mkx.hrttracker.ui.components.hazeNavigationSuiteColors
import com.mkx.hrttracker.ui.components.redrawWhilePagesMove
import com.mkx.hrttracker.ui.components.rememberChromeHazeState
import com.mkx.hrttracker.ui.components.showOnOpenPage
import com.mkx.hrttracker.ui.components.springToPage
import com.mkx.hrttracker.ui.components.stockInventoryCountText
import com.mkx.hrttracker.ui.history.HistoryScreen
import com.mkx.hrttracker.ui.journal.AllNotesScreen
import com.mkx.hrttracker.ui.journal.JournalScreen
import com.mkx.hrttracker.ui.journal.MilestonesScreen
import com.mkx.hrttracker.ui.log.MedicationLogEntryEditSnapshot
import com.mkx.hrttracker.ui.log.MedicationLogEntryQuickLogRequest
import com.mkx.hrttracker.ui.log.MedicationLogEntryScreen
import com.mkx.hrttracker.ui.main.MainEditEntryRequest
import com.mkx.hrttracker.ui.main.MainScreen
import com.mkx.hrttracker.ui.plan.ArchivedMedicationGroupsScreen
import com.mkx.hrttracker.ui.plan.MedicationGroupEditorScreen
import com.mkx.hrttracker.ui.plan.MedicationGroupEditorViewModel
import com.mkx.hrttracker.ui.plan.PlanBatchAddScreen
import com.mkx.hrttracker.ui.plan.toDraftGroupReferences
import com.mkx.hrttracker.ui.plan.PlanScreen
import com.mkx.hrttracker.ui.postLogStockWarningDestination
import com.mkx.hrttracker.ui.postLogStockWarningSnackbarMessage
import com.mkx.hrttracker.ui.settings.BackupFilesScreen
import com.mkx.hrttracker.ui.settings.BackupKeysScreen
import com.mkx.hrttracker.ui.settings.BackupSettingsScreen
import com.mkx.hrttracker.ui.settings.SettingsScreen
import com.mkx.hrttracker.util.medicineDisplayName
import com.mkx.hrttracker.widget.WidgetStyleScreen
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

sealed class Screen(val route: String, @get:StringRes val label: Int) {
    data object Main : Screen("main", R.string.tab_main)
    data object Plan : Screen("plan", R.string.tab_plan)
    data object Journal : Screen("journal", R.string.tab_journal)
    data object JournalMilestones : Screen(
        "journal_milestones?$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}&$OPEN_ADD_DATE_ARG={$OPEN_ADD_DATE_ARG}",
        R.string.journal_since_you_started
    ) {
        const val baseRoute = "journal_milestones"

        fun createRoute(
            topLevelParentRoute: String = Journal.route,
            openAddDate: Boolean = false,
        ): String =
            "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute&$OPEN_ADD_DATE_ARG=$openAddDate"
    }

    data object JournalAllNotes : Screen(
        "journal_all_notes?$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}",
        R.string.journal_all_notes
    ) {
        const val baseRoute = "journal_all_notes"

        fun createRoute(topLevelParentRoute: String = Journal.route): String =
            "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
    }

    data object PlanBatchAdd : Screen(
        "plan_batch_add?$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}",
        R.string.plan_batch_add_title
    ) {
        const val baseRoute = "plan_batch_add"

        fun createRoute(topLevelParentRoute: String = Plan.route): String {
            return "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
        }
    }

    data object PlanArchivedGroups : Screen(
        "plan_archived_groups?$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}",
        R.string.plan_archived_groups
    ) {
        const val baseRoute = "plan_archived_groups"

        fun createRoute(topLevelParentRoute: String = Plan.route): String {
            return "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
        }
    }

    data object History : Screen(
        "history?$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}",
        R.string.tab_history
    ) {
        const val baseRoute = "history"

        fun createRoute(topLevelParentRoute: String = Plan.route): String {
            return "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
        }
    }

    data object Settings : Screen("settings", R.string.tab_settings)
    data object SettingsCalibration : Screen(
        "settings_calibration?$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}",
        R.string.settings_personalization_calibration
    ) {
        const val baseRoute = "settings_calibration"

        fun createRoute(
            topLevelParentRoute: String,
        ): String {
            return "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
        }
    }

    data object SettingsBackup : Screen(
        "settings_backup?$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}",
        R.string.settings_backup_restore
    ) {
        const val baseRoute = "settings_backup"

        fun createRoute(
            topLevelParentRoute: String,
        ): String {
            return "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
        }
    }

    data object SettingsBackupFiles : Screen(
        "settings_backup_files?$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}",
        R.string.settings_backup_auto_list
    ) {
        const val baseRoute = "settings_backup_files"

        fun createRoute(
            topLevelParentRoute: String,
        ): String {
            return "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
        }
    }

    data object SettingsBackupKeys : Screen(
        "settings_backup_keys?$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}",
        R.string.settings_backup_passkeys
    ) {
        const val baseRoute = "settings_backup_keys"

        fun createRoute(
            topLevelParentRoute: String,
        ): String {
            return "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
        }
    }

    data object SettingsWidgets : Screen(
        "settings_widgets?$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}",
        R.string.settings_widget_appearance
    ) {
        const val baseRoute = "settings_widgets"

        fun createRoute(
            topLevelParentRoute: String,
        ): String {
            return "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
        }
    }

    data object SettingsCalibrationUnits : Screen(
        "settings_calibration_units?$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}",
        R.string.settings_calibration_settings
    ) {
        const val baseRoute = "settings_calibration_units"

        fun createRoute(
            topLevelParentRoute: String,
        ): String {
            return "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
        }
    }

    data object SettingsCalibrationEntry : Screen(
        "settings_calibration_entry?" +
                "${CalibrationEditorViewModel.PANEL_ID_ARG}={${CalibrationEditorViewModel.PANEL_ID_ARG}}" +
                "&$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}",
        R.string.settings_calibration_add_result
    ) {
        const val baseRoute = "settings_calibration_entry"

        fun createRoute(
            topLevelParentRoute: String,
            panelId: String? = null,
        ): String {
            return if (panelId == null) {
                "$baseRoute?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
            } else {
                "$baseRoute?${CalibrationEditorViewModel.PANEL_ID_ARG}=$panelId&$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute"
            }
        }
    }

    data object Medicines : Screen(
        "medicines/{$TOP_LEVEL_PARENT_ARG}?" +
                "$SLOT_RESULT_KEY_ARG={$SLOT_RESULT_KEY_ARG}",
        R.string.medicines_title,
    ) {
        const val baseRoute = "medicines"

        // Route template stripped of its query string — matches what
        // NavigationTransitions.normalizeNavigationRoute() yields.
        const val motionRoute = "$baseRoute/{$TOP_LEVEL_PARENT_ARG}"

        // `slotResultKey` carries a complete slot Bundle
        // (medicine + dose + count + applicationType) back to the caller via
        // the previous back-stack entry's savedStateHandle.
        fun createRoute(
            topLevelParentRoute: String = Plan.route,
            slotResultKey: String? = null,
        ): String {
            return buildString {
                append(baseRoute)
                append("/")
                append(topLevelParentRoute)
                if (slotResultKey != null) {
                    append("?$SLOT_RESULT_KEY_ARG=$slotResultKey")
                }
            }
        }
    }

    data object MedicineDetail : Screen(
        "medicine_detail/{${MedicineDetailViewModel.MEDICINE_ID_ARG}}?" +
                "$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}" +
                "&${MedicineDetailViewModel.OPEN_OPT_IN_ARG}={${MedicineDetailViewModel.OPEN_OPT_IN_ARG}}",
        R.string.medicine_detail_title,
    ) {
        const val baseRoute = "medicine_detail"

        // Route template stripped of its query string — matches what
        // NavigationTransitions.normalizeNavigationRoute() yields.
        const val motionRoute = "$baseRoute/{${MedicineDetailViewModel.MEDICINE_ID_ARG}}"

        fun createRoute(
            medicineId: String,
            topLevelParentRoute: String = Plan.route,
            openOptIn: Boolean = false,
        ): String {
            return buildString {
                append(baseRoute)
                append("/")
                append(medicineId)
                append("?$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute")
                if (openOptIn) {
                    append("&${MedicineDetailViewModel.OPEN_OPT_IN_ARG}=true")
                }
            }
        }
    }

    data object EditMedicationGroup : Screen(
        "edit_medication_group?" +
                "${MedicationGroupEditorViewModel.GROUP_ID_ARG}={${MedicationGroupEditorViewModel.GROUP_ID_ARG}}" +
                "&$TOP_LEVEL_PARENT_ARG={$TOP_LEVEL_PARENT_ARG}" +
                "&$MEDICATION_GROUP_EDITOR_SOURCE_ARG={$MEDICATION_GROUP_EDITOR_SOURCE_ARG}",
        R.string.add_medication_group
    ) {
        const val baseRoute = "edit_medication_group"

        fun createRoute(
            topLevelParentRoute: String,
            groupId: String? = null,
            source: String? = null,
        ): String {
            val queryParameters = buildList {
                groupId?.let { add("${MedicationGroupEditorViewModel.GROUP_ID_ARG}=$it") }
                add("$TOP_LEVEL_PARENT_ARG=$topLevelParentRoute")
                source?.let { add("$MEDICATION_GROUP_EDITOR_SOURCE_ARG=$it") }
            }
            return "$baseRoute?${queryParameters.joinToString("&")}"
        }
    }

    companion object {
        fun topLevelScreenForRoute(route: String?): Screen? {
            return when (route) {
                Main.route -> Main
                Plan.route -> Plan
                Journal.route -> Journal
                Settings.route -> Settings
                else -> null
            }
        }
    }
}

internal data class NavigationItemContent(
    val screen: Screen,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val iconAlt: Int,
)

internal val topLevelNavigationItems = listOf(
    NavigationItemContent(Screen.Main, R.drawable.ic_home, R.drawable.ic_home_alt),
    NavigationItemContent(Screen.Plan, R.drawable.ic_calendar_month, R.drawable.ic_calendar_month_alt),
    NavigationItemContent(Screen.Journal, R.drawable.ic_book_ribbon, R.drawable.ic_book_ribbon_alt),
    NavigationItemContent(Screen.Settings, R.drawable.ic_settings, R.drawable.ic_settings_alt),
)

// The classic bottom bar's items; the classic rail lists the same items as WideNavigationRailItems.
private fun topLevelNavigationSuiteItems(
    selectedScreen: Screen,
    onItemClick: (Screen) -> Unit,
): NavigationSuiteScope.() -> Unit = {
    topLevelNavigationItems.forEach { navItem ->
        val isSelected = selectedScreen == navItem.screen
        item(
            selected = isSelected,
            onClick = { onItemClick(navItem.screen) },
            icon = {
                Icon(
                    painter = painterResource(
                        if (isSelected) navItem.icon else navItem.iconAlt
                    ),
                    // The label below already names it.
                    contentDescription = null,
                )
            },
            label = {
                Text(text = stringResource(navItem.screen.label))
            }
        )
    }
}

// The top-level pages' navigation: the floating pill, along the bottom or with a rail
// [layoutType] upright at the side, or with the classic navigation bar setting on, the stock
// Material bar spanning the bottom edge; [classic] with a rail [layoutType], the rail.
@Composable
private fun TopLevelNavigationBar(
    classic: Boolean,
    layoutType: NavigationSuiteType,
    selectedScreen: Screen,
    onItemClick: (Screen) -> Unit,
    hazeState: HazeState?,
    pagerState: PagerState? = null,
    pagerDragInteractions: InteractionSource? = null,
    askBeforeSwitching: Boolean = false,
) {
    if (classic && !layoutType.isBottomBar) {
        // The items centred on the window's full height, as the upright pill is: the rail's
        // own vertical insets, the status bar's taller than the navigation bar's, would sit
        // them low.
        WideNavigationRail(
            windowInsets = WideNavigationRailDefaults.windowInsets.only(WindowInsetsSides.Start),
            arrangement = Arrangement.Center,
        ) {
            topLevelNavigationItems.forEach { navItem ->
                val isSelected = selectedScreen == navItem.screen
                WideNavigationRailItem(
                    selected = isSelected,
                    onClick = { onItemClick(navItem.screen) },
                    icon = {
                        Icon(
                            painter = painterResource(if (isSelected) navItem.icon else navItem.iconAlt),
                            contentDescription = null,
                        )
                    },
                    label = { Text(text = stringResource(navItem.screen.label)) },
                    railExpanded = false,
                )
            }
        }
    } else if (classic) {
        // The opaque container stays under the blur, as on the pill (see PillNavigationBar):
        // Haze's first frame after blur turns on draws nothing here.
        Box(
            Modifier
                .background(NavigationBarDefaults.containerColor)
                .hazeChrome(hazeState)
                .redrawWhilePagesMove(pagerState)
                .drawBehind { selectedScreen },
        ) {
            NavigationSuite(
                layoutType = layoutType,
                colors = hazeNavigationSuiteColors(hazeState),
                content = topLevelNavigationSuiteItems(selectedScreen, onItemClick),
            )
        }
    } else if (!layoutType.isBottomBar) {
        PillNavigationBar(
            items = topLevelNavigationItems,
            selectedScreen = selectedScreen,
            onItemClick = onItemClick,
            hazeState = hazeState,
            // Beside the pages, which are not swiped between, so it has no swipe to follow.
            vertical = true,
            askBeforeSwitching = askBeforeSwitching,
        )
    } else {
        PillNavigationBar(
            items = topLevelNavigationItems,
            selectedScreen = selectedScreen,
            onItemClick = onItemClick,
            hazeState = hazeState,
            pagerState = pagerState,
            pagerDragInteractions = pagerDragInteractions,
        )
    }
}

// The top-level pager's page showing this screen.
private val Screen.topLevelPage: Int
    get() = topLevelNavigationItems.indexOfFirst { item -> item.screen == this }

internal enum class TopLevelNavigationTapAction {
    NAVIGATE,
    POP_TO_TOP_LEVEL,
    SCROLL_TO_TOP,
    NONE,
}

internal enum class TopLevelRootBackAction {
    NAVIGATE_HOME,
    NONE,
}

internal fun topLevelNavigationTapAction(
    tappedScreen: Screen,
    selectedBottomScreen: Screen?,
    currentRoute: String?,
): TopLevelNavigationTapAction {
    val isOnChildOfSelectedTopLevel =
        selectedBottomScreen == tappedScreen &&
                currentRoute != null &&
                currentRoute != tappedScreen.route

    return when {
        isOnChildOfSelectedTopLevel -> TopLevelNavigationTapAction.POP_TO_TOP_LEVEL
        currentRoute == tappedScreen.route -> TopLevelNavigationTapAction.SCROLL_TO_TOP
        currentRoute != tappedScreen.route -> TopLevelNavigationTapAction.NAVIGATE
        else -> TopLevelNavigationTapAction.NONE
    }
}

internal fun topLevelRootBackAction(
    selectedBottomScreen: Screen?,
    currentRoute: String?,
): TopLevelRootBackAction {
    return if (
        selectedBottomScreen != null &&
        selectedBottomScreen != Screen.Main &&
        currentRoute == selectedBottomScreen.route
    ) {
        TopLevelRootBackAction.NAVIGATE_HOME
    } else {
        TopLevelRootBackAction.NONE
    }
}

internal enum class HomeDeepLinkNavigationAction {
    AWAIT_ROUTE,
    NAVIGATE_HOME,
    NONE,
}

// [isBusy]: a save or other write in flight, which the deep link waits for rather than leave.
// [isAppLocked]: the app lock screen up, which it waits for too, rather than ask over it.
internal fun homeDeepLinkNavigationAction(
    homeDeepLinkSignal: Int,
    lastHandledHomeDeepLinkSignal: Int,
    currentRoute: String?,
    isBusy: Boolean = false,
    isAppLocked: Boolean = false,
): HomeDeepLinkNavigationAction {
    if (homeDeepLinkSignal <= lastHandledHomeDeepLinkSignal) {
        return HomeDeepLinkNavigationAction.NONE
    }
    if (isBusy || isAppLocked) return HomeDeepLinkNavigationAction.AWAIT_ROUTE

    return when (normalizeNavigationRoute(currentRoute)) {
        null -> HomeDeepLinkNavigationAction.AWAIT_ROUTE
        Screen.Main.route -> HomeDeepLinkNavigationAction.NONE
        else -> HomeDeepLinkNavigationAction.NAVIGATE_HOME
    }
}

// Whether the milestones deep link waits before it leaves: for a save in flight, which pops its
// editor once written and would pop milestones instead, and for the app lock, rather than close
// the windows hidden under it, drafts and all.
internal fun milestonesDeepLinkWaits(isBusy: Boolean, isAppLocked: Boolean): Boolean =
    isBusy || isAppLocked

// Whether a Home deep link whose discard prompt is gone still goes home: with nothing left to
// discard, as once the editor asking finished, rather than kept editing, replaced by another
// leave, or lost with a recreation ([waitingLeave] null), which drop it.
internal fun waitingHomeDeepLinkStillGoesHome(
    unsavedChanges: UnsavedChangesState,
    waitingLeave: UnsavedChangesState.Leave?,
): Boolean = waitingLeave != null &&
        unsavedChanges.pendingLeave == null &&
        waitingLeave.editors.none(unsavedChanges::asks)

// The calibration editor under the current page, as under milestones a widget opened over it.
// ponytail: only the entry right below; milestones, the one page pushed over the editor, is a leaf.
internal fun NavController.coveredCalibrationEditorEntry(): NavBackStackEntry? =
    previousBackStackEntry?.takeIf { it.destination.route == Screen.SettingsCalibrationEntry.route }

internal fun homeDeepLinkHighlightEffectsEnabled(
    shellHighlightEffectsEnabled: Boolean,
    homeDeepLinkSignal: Int,
    readyHomeDeepLinkHighlightSignal: Int,
): Boolean =
    shellHighlightEffectsEnabled && homeDeepLinkSignal <= readyHomeDeepLinkHighlightSignal

// The bottom navigation bar a top-level destination draws over its own bottom edge, and
// where its measured height goes besides the content's inset.
internal class RoutedBottomBar(
    val onHeightChange: (Dp) -> Unit,
    val content: @Composable () -> Unit,
)

// The room the upright pill takes at the page's start edge, the body and snackbar centred beside it.
@Composable
private fun verticalPillStartInset(): Dp = dimensionResource(R.dimen.padding_medium) + VerticalPillNavigationBarWidth

// How far each page of the NavHost has faded in or out, by its entry's id, for what fades with a
// page but isn't in it: the snackbar. A predictive back's gesture included.
private class PageFades {
    val alphas = mutableStateMapOf<String, State<Float>>()

    // Whether the pages now changing fade at all: where they don't, one still running its alpha
    // would keep the page left on screen until it ended.
    var isFading = true
}

@Composable
private fun AnimatedVisibilityScope.RoutedTopChromeHazeProvider(
    navController: NavHostController,
    backStackEntry: NavBackStackEntry,
    pageFades: PageFades,
    bottomBar: RoutedBottomBar? = null,
    content: @Composable () -> Unit,
) {
    val routeTopChromeHazeState = rememberChromeHazeState()
    // The page's own fade, run and sought by its transition.
    val pageAlpha = transition.animateFloat(
        transitionSpec = {
            if (pageFades.isFading) {
                tween(
                    durationMillis = sharedAxisXTransitionDurationMillis,
                    easing = if (targetState == EnterExitState.PostExit) sharedAxisXExitFadeEasing else sharedAxisXEnterFadeEasing,
                )
            } else {
                snap()
            }
        },
        label = "pageAlpha",
    ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
    DisposableEffect(pageFades, backStackEntry.id) {
        pageFades.alphas[backStackEntry.id] = pageAlpha
        onDispose { pageFades.alphas -= backStackEntry.id }
    }
    // Live back-queue read, not currentBackStackEntryAsState(): the State lags
    // navigate()'s synchronous lifecycle drop by a frame (see
    // canOpenOverlaySheetFrom), which is exactly the window the modal gate's
    // drop-on-leave decision needs to see.
    val isCurrentDestination = remember(navController, backStackEntry) {
        { navController.currentBackStackEntry == backStackEntry }
    }
    CompositionLocalProvider(
        LocalChromeHazeState provides routeTopChromeHazeState,
        LocalModalHostIsCurrentDestination provides isCurrentDestination,
        LocalTopAppBarBackdrop provides remember { TopAppBarBackdrop() },
    ) {
        // Consumed per destination rather than on the NavHost, so the bottom bar drawn
        // beside the page still pads itself for the gesture area.
        val page = @Composable {
            Box(
                Modifier.consumeWindowInsets(WindowInsets.navigationBars),
                propagateMinConstraints = true,
            ) {
                content()
            }
        }
        if (bottomBar == null) {
            page()
        } else {
            BottomBarOverPage(
                bar = bottomBar.content,
                onBarHeightChange = bottomBar.onHeightChange,
                page = page,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HrtTrackerNavHost(
    navController: NavHostController,
    homeDeepLinkSignal: Int = 0,
    milestonesDeepLinkSignal: Int = 0,
    onConsumeMilestonesDeepLink: () -> Boolean = { false },
    onMilestonesDeepLinkSettled: () -> Unit = {},
    // A Home deep link dropped for an editor's unsaved changes takes its highlight with it, the
    // link named by its signal, so that a newer one keeps its own.
    onDropHomeDeepLinkHighlight: (Int) -> Unit = {},
    highlightEffectsEnabled: Boolean = true,
    classicNavigationBar: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var medicationLogEntrySheetRequest by rememberSaveable(stateSaver = MedicationLogEntrySheetRequestSaver) {
        mutableStateOf<MedicationLogEntrySheetRequest?>(null)
    }
    val navigationLock = LocalNavigationLock.current
    val unsavedChanges = LocalUnsavedChanges.current
    var mainScrollToTopSignal by remember { mutableIntStateOf(0) }
    var planScrollToTopSignal by remember { mutableIntStateOf(0) }
    var journalScrollToTopSignal by remember { mutableIntStateOf(0) }
    var settingsScrollToTopSignal by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    // Post-log stock snackbar. Hosted inside the navigation scaffold's content
    // region (below) so it rides above the app's bottom navigation bar rather
    // than overlapping it. Lives above the log sheets so it survives their
    // teardown; the saved-warning callbacks fire it after the sheet/back-stack
    // is cleared.
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val snackbarContext = LocalContext.current
    // The app switches UI language in place via composition locals without
    // recreating the Activity (see MainActivity), so LocalContext.current is
    // rebuilt on a language change. These flow collectors live in
    // LaunchedEffect(Unit) blocks that never restart, which would otherwise
    // freeze the captured context on the language active when first launched and
    // emit toasts in the stale language. rememberUpdatedState keeps the latest
    // localized context available to the long-lived collectors.
    val latestSnackbarContext by rememberUpdatedState(snackbarContext)
    val stockNudgeViewModel: StockTrackingNudgeViewModel = hiltViewModel()
    val stockNudgeEnabled by stockNudgeViewModel.enabled
        .collectAsStateWithLifecycle(initialValue = true)
    val pendingNudge by stockNudgeViewModel.pendingNudge.collectAsStateWithLifecycle()
    val optInTarget by stockNudgeViewModel.optInTarget.collectAsStateWithLifecycle()
    val optInResolving by stockNudgeViewModel.optInResolving.collectAsStateWithLifecycle()
    val layoutDirection = LocalLayoutDirection.current
    val currentBackStackEntry = navController.currentBackStackEntryAsState().value
    val currentDestination = currentBackStackEntry?.destination
    // The four top-level pages share one destination, a pager registered as Screen.Main.route.
    // On it, the current route is that of the page the pager shows or is heading to.
    val topLevelPagerState = rememberPagerState { topLevelNavigationItems.size }
    // A code-only switch, so it never changes while composed: with it on the pager holds the page,
    // with it off nonPagerSelectedPage does, and each is saved and restored on its own.
    val bodySwipeAndSlideEnabled = TopLevelNavigationExperiments.bodySwipeAndSlideEnabled
    var nonPagerSelectedPage by rememberSaveable { mutableIntStateOf(0) }
    val latestNonPagerSelectedPage by rememberUpdatedState(nonPagerSelectedPage)
    val topLevelPagerDrags = remember { MutableInteractionSource() }
    val topLevelPagerSwipeExemption = remember { PagerSwipeExemption() }
    val topLevelPagerDragged by topLevelPagerDrags.collectIsDraggedAsState()
    val currentRoute = if (currentDestination?.route == Screen.Main.route) {
        // Under a dragging finger, the page nearest the middle: the target page follows the
        // drag's direction, so a wiggle would flip it back and forth.
        val page = if (!bodySwipeAndSlideEnabled) {
            nonPagerSelectedPage
        } else if (topLevelPagerDragged) {
            topLevelPagerState.currentPage
        } else {
            topLevelPagerState.targetPage
        }
        topLevelNavigationItems[page].screen.route
    } else {
        currentDestination?.route
    }
    // Whether a NavHost-hosted overlay sheet may open from [entry] right now —
    // see canOpenOverlaySheetFrom. Captured once so the five row/quick-log call
    // sites stay in lockstep and none skips the current-destination check.
    //
    // is-current must read the *live* back queue, not the captured
    // currentBackStackEntry State: navigate() drops the outgoing entry's
    // lifecycle to STARTED synchronously (NavControllerImpl.updateBackStackLifecycle)
    // but currentBackStackEntryAsState() only catches up a frame later via its
    // collector. Using the State here would leave a one-frame window where the
    // outgoing entry reads stale-current AND already-STARTED — re-opening the
    // sheet over the destination, the exact race this guard closes. The live
    // getter moves in lockstep with that lifecycle drop, so the window is gone.
    val canOpenOverlaySheet: (NavBackStackEntry) -> Boolean = { entry ->
        canOpenOverlaySheetFrom(
            originState = entry.lifecycle.currentState,
            isCurrentDestination = entry == navController.currentBackStackEntry,
        )
    }
    val explicitParentRoute = currentBackStackEntry?.arguments?.getString(TOP_LEVEL_PARENT_ARG)
    val selectedBottomScreen =
        Screen.topLevelScreenForRoute(explicitParentRoute)
            ?: Screen.topLevelScreenForRoute(currentRoute)
            ?: Screen.Main
    val latestSelectedBottomScreen by rememberUpdatedState(selectedBottomScreen)
    val navigationSuiteType = rememberNavigationSuiteType(classic = classicNavigationBar)
    val pagerScope = rememberCoroutineScope()
    // Back on the pager, on [screen]'s page: slid to when already there with the bottom bar
    // and body swipe/slide is enabled, else shown immediately (with optional fade-through).
    // Returns whether it got there, for a discard to mark the editors it left.
    fun showTopLevelPage(screen: Screen): Boolean {
        val onPager = navController.currentDestination?.route == Screen.Main.route
        nonPagerSelectedPage = screen.topLevelPage
        if (onPager && navigationSuiteType.isBottomBar && bodySwipeAndSlideEnabled) {
            pagerScope.launch { topLevelPagerState.springToPage(screen.topLevelPage) }
            return true
        }
        val left = onPager || navController.popBackStack(Screen.Main.route, inclusive = false)
        if (bodySwipeAndSlideEnabled) {
            topLevelPagerState.requestScrollToPage(screen.topLevelPage)
        }
        return left
    }
    // actionLabel is resolved at snackbar time off the localized snackbarContext;
    // stringResource() isn't callable in this callback, so the
    // LocalContextGetResourceValueCall lint false-positives here.
    @Suppress("LocalContextGetResourceValueCall")
    val showPostLogStockWarning: (PostLogStockWarning) -> Unit = { warning ->
        val message = postLogStockWarningSnackbarMessage(warning, snackbarContext)
        val actionLabel = snackbarContext.getString(R.string.stock_snackbar_action_view)
        snackbarScope.launch {
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = actionLabel,
                withDismissAction = true,
                // HrtSnackbar owns the 5s countdown/dismissal; keep the host
                // from auto-dismissing on its own timer.
                duration = SnackbarDuration.Indefinite,
            )
            if (result == SnackbarResult.ActionPerformed) {
                // Root the destination under the tab the user is on now, read at the
                // tap: pages swipe without navigating, so the one the snackbar
                // appeared over may be gone.
                navController.openPostLogStockWarning(warning, latestSelectedBottomScreen.route)
            }
        }
    }

    // How a page posts to this host: the message, resolved by the page in the current language,
    // shown for HrtSnackbar's five seconds. In this scope, so it outlives the page. Each waits for
    // a page closing with it to have gone, then goes to the full-screen page open over this host,
    // which has its own queue, or else to this one. A page's own message goes with that page.
    // [outlivesPage], the result of work that isn't the page's: still waiting its turn when the
    // page closes, it is shown on the page left.
    val showMessage: (SnackbarVisuals, Boolean) -> Unit = { visuals, outlivesPage ->
        snackbarScope.launch {
            do {
                navigationLock.awaitWindowsClosed()
            } while (!snackbarHostState.showOnOpenPage(visuals) && outlivesPage)
        }
    }
    // Led by a check for something done.
    val showDoneMessage: (String) -> Unit = { message -> showMessage(DoneMessageVisuals(message), false) }
    // Led by the error icon for something that failed.
    val showErrorMessage: (String) -> Unit = { message -> showMessage(ErrorMessageVisuals(message), false) }
    // Information, with no icon (Your backups stay in the folder).
    val showInfoMessage: (String) -> Unit = { message -> showMessage(InfoMessageVisuals(message), false) }
    // Posted by work that outlived its page (Delete on Manage backups), shown on the page open now.
    val appMessages = LocalAppMessages.current
    LaunchedEffect(appMessages) {
        appMessages.messages.collect { message ->
            val text = message.text(latestSnackbarContext)
            showMessage(if (message.isError) ErrorMessageVisuals(text) else DoneMessageVisuals(text), true)
        }
    }

    LaunchedEffect(pendingNudge) {
        val medicine = pendingNudge ?: return@LaunchedEffect
        val displayName = medicineDisplayName(medicine, snackbarContext)
        // Resolved off the localized snackbarContext at emit time; stringResource()
        // isn't callable inside LaunchedEffect, so the
        // LocalContextGetResourceValueCall lint false-positives here.
        @Suppress("LocalContextGetResourceValueCall")
        val nudgeMessage = snackbarContext.getString(R.string.stock_nudge_message, displayName)

        @Suppress("LocalContextGetResourceValueCall")
        val nudgeActionLabel = snackbarContext.getString(R.string.stock_nudge_action_enable)
        val result = snackbarHostState.showSnackbar(
            StockNudgeVisuals(
                message = nudgeMessage,
                actionLabel = nudgeActionLabel,
                onDismissTapped = { stockNudgeViewModel.onNudgeDismissedViaX() },
            ),
        )
        when (result) {
            SnackbarResult.ActionPerformed -> stockNudgeViewModel.onNudgeActionTapped()
            SnackbarResult.Dismissed -> stockNudgeViewModel.onNudgeTimedOut()
        }
    }

    LaunchedEffect(Unit) {
        stockNudgeViewModel.autoDisabledEvents.collect {
            Toast.makeText(
                latestSnackbarContext,
                R.string.stock_nudge_disabled_toast,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    LaunchedEffect(Unit) {
        stockNudgeViewModel.optInFailureEvents.collect {
            Toast.makeText(
                latestSnackbarContext,
                R.string.medicine_stock_update_failure,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    LaunchedEffect(Unit) {
        stockNudgeViewModel.optInAddedEvents.collect { confirmation ->
            val countText = stockInventoryCountText(
                context = latestSnackbarContext,
                preparation = confirmation.preparation,
                count = confirmation.amount,
                category = confirmation.category,
            ) ?: return@collect
            Toast.makeText(
                latestSnackbarContext,
                latestSnackbarContext.getString(R.string.stock_nudge_added_toast, countText),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // After process death, a calibration editor under milestones is neither composed nor has a
    // ViewModel to report the draft it restores, and a pop to the pager would lose that draft
    // without asking. Created here, its ViewModel compares the draft with where it started, and
    // asks as it did before the process died. Read live, as the entry may be gone a frame before
    // currentBackStackEntry follows.
    navController.coveredCalibrationEditorEntry()?.let { entry ->
        key(entry.id) {
            val editor: CalibrationEditorViewModel = hiltViewModel(entry)
            SideEffect { unsavedChanges.hostInBackStack(editor) }
        }
    }

    var lastHandledHomeDeepLinkSignal by rememberSaveable { mutableIntStateOf(0) }
    var pendingHomeDeepLinkHighlightSignal by rememberSaveable { mutableIntStateOf(0) }
    var readyHomeDeepLinkHighlightSignal by rememberSaveable { mutableIntStateOf(0) }
    // The Home deep link the discard dialog asks about, saved, for one a recreation drops to be
    // settled too, and its leave, which goes with the composition.
    var waitingHomeDeepLinkSignal by rememberSaveable { mutableIntStateOf(0) }
    var waitingHomeDeepLinkLeave by remember { mutableStateOf<UnsavedChangesState.Leave?>(null) }
    // The Home deep link let go, discarded or with nothing to, until it's home: saved, as its
    // handled marker is, for a recreation while the modals over the page close to see it through.
    var leavingHomeDeepLinkSignal by rememberSaveable { mutableIntStateOf(0) }

    val appLocked = LocalAppLocked.current
    val latestAppLocked by rememberUpdatedState(appLocked)
    LaunchedEffect(homeDeepLinkSignal, currentRoute, navigationLock.isBusy, appLocked) {
        val hasUnhandledSignal = homeDeepLinkSignal > lastHandledHomeDeepLinkSignal
        when (
            homeDeepLinkNavigationAction(
                homeDeepLinkSignal = homeDeepLinkSignal,
                lastHandledHomeDeepLinkSignal = lastHandledHomeDeepLinkSignal,
                currentRoute = currentRoute,
                isBusy = navigationLock.isBusy,
                isAppLocked = appLocked,
            )
        ) {
            HomeDeepLinkNavigationAction.AWAIT_ROUTE -> Unit
            HomeDeepLinkNavigationAction.NONE -> {
                if (hasUnhandledSignal) {
                    // Already home: close what's open over it, for the highlight to show.
                    navigationLock.dismissModals()
                    pendingHomeDeepLinkHighlightSignal = homeDeepLinkSignal
                }
                lastHandledHomeDeepLinkSignal = maxOf(
                    lastHandledHomeDeepLinkSignal,
                    homeDeepLinkSignal,
                )
            }

            HomeDeepLinkNavigationAction.NAVIGATE_HOME -> {
                lastHandledHomeDeepLinkSignal = homeDeepLinkSignal
                // An editor's unsaved changes ask first, over whatever sheet or dialog is open,
                // which closes only once the user discards; keeping them drops the deep link.
                // Home comes once those have closed, not under them (below); the leave counts as
                // navigating, its editors marked at once, since that sees it through.
                val signal = homeDeepLinkSignal
                val leave = unsavedChanges.leaveBackStack {
                    waitingHomeDeepLinkSignal = 0
                    pendingHomeDeepLinkHighlightSignal = signal
                    leavingHomeDeepLinkSignal = signal
                    true
                }
                waitingHomeDeepLinkLeave = leave
                if (leave != null) waitingHomeDeepLinkSignal = signal
            }
        }
    }

    // Kept editing, replaced by another leave, or lost with a recreation: the deep link is
    // dropped, its highlight with it, and Home's highlights, held off for it, turn back on. With
    // nothing left to discard instead, it goes home as it would have had nothing asked.
    val waitingSignal = waitingHomeDeepLinkSignal
    val waitingLeave = waitingHomeDeepLinkLeave
    if (waitingSignal != 0 && (waitingLeave == null || unsavedChanges.pendingLeave !== waitingLeave)) {
        LaunchedEffect(waitingSignal) {
            waitingHomeDeepLinkSignal = 0
            waitingHomeDeepLinkLeave = null
            if (waitingHomeDeepLinkStillGoesHome(unsavedChanges, waitingLeave)) {
                waitingLeave?.action?.invoke()
                return@LaunchedEffect
            }
            onDropHomeDeepLinkHighlight(waitingSignal)
            readyHomeDeepLinkHighlightSignal = maxOf(readyHomeDeepLinkHighlightSignal, waitingSignal)
        }
    }

    LaunchedEffect(leavingHomeDeepLinkSignal) {
        if (leavingHomeDeepLinkSignal == 0) return@LaunchedEffect
        navigationLock.dismissModalsAndAwait { latestAppLocked }
        showTopLevelPage(Screen.Main)
        leavingHomeDeepLinkSignal = 0
    }

    // The milestones deep link consumed, until it has settled: saved, as the ViewModel's handled
    // marker outlives a recreation, for one while the modals over the page close to see it through.
    var leavingForMilestones by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(milestonesDeepLinkSignal, navigationLock.isBusy, appLocked) {
        // Waits, like the Home deep link, before consuming the signal.
        if (milestonesDeepLinkWaits(isBusy = navigationLock.isBusy, isAppLocked = appLocked)) {
            return@LaunchedEffect
        }
        // The dedup marker lives in the ViewModel (consumeMilestonesDeepLink), not
        // rememberSaveable here: it must share the signal's exact lifetime so a
        // process-death re-tap navigates and a config-change recreation doesn't
        // replay. See MainViewModel.lastHandledMilestonesSignal.
        if (!onConsumeMilestonesDeepLink()) return@LaunchedEffect
        leavingForMilestones = true
    }

    // Apart, keyed by its flag alone: a save starting while the modals close won't restart it.
    LaunchedEffect(leavingForMilestones) {
        if (!leavingForMilestones) return@LaunchedEffect
        // Pushed over whatever is open, which loses nothing, but not under a sheet or dialog:
        // once those have closed.
        navigationLock.dismissModalsAndAwait { latestAppLocked }
        // Read the destination live from the controller: the composition-captured
        // currentRoute is still null when this effect fires on the cold-start first
        // composition (currentBackStackEntryAsState hasn't delivered its first value),
        // which would silently skip the journal synthesis below.
        val liveRoute = navController.currentDestination?.route
        // Avoid stacking duplicates if the user re-taps while already on the screen.
        // The route is the registered *pattern* — it carries the query-arg template
        // ("journal_milestones?top_level_parent={…}&open_add_date={…}"), so a
        // `!= baseRoute` check never matches and the guard would be dead. Compare with
        // startsWith against the bare baseRoute instead.
        if (liveRoute?.startsWith(Screen.JournalMilestones.baseRoute) != true) {
            // From the top-level pager (the cold-start case), turn it to the journal page
            // first, so back walks down the hierarchy — milestones → journal → home —
            // instead of jumping straight to home. At cold start all of this composes
            // beneath the splash screen, which MainActivity holds until the settle
            // callback below, so neither home nor the push transition is ever visible.
            if (liveRoute == Screen.Main.route) {
                nonPagerSelectedPage = Screen.Journal.topLevelPage
                if (bodySwipeAndSlideEnabled) {
                    topLevelPagerState.requestScrollToPage(Screen.Journal.topLevelPage)
                }
            }
            navController.navigate(Screen.JournalMilestones.createRoute())
        }
        // Settled = the transition finished and milestones is the only visible entry;
        // dismissing the splash on that frame shows real content, not a mid-flight
        // animation. The timeout is insurance against a stuck splash if the
        // transition never settles (e.g. navigation interrupted).
        withTimeoutOrNull(MILESTONES_DEEP_LINK_SETTLE_TIMEOUT_MILLIS) {
            navController.visibleEntries.first { entries ->
                entries.size == 1 &&
                        entries.last().destination.route
                            ?.startsWith(Screen.JournalMilestones.baseRoute) == true
            }
            withFrameNanos { }
        }
        onMilestonesDeepLinkSettled()
        leavingForMilestones = false
    }

    LaunchedEffect(
        pendingHomeDeepLinkHighlightSignal,
        currentRoute,
        highlightEffectsEnabled,
    ) {
        val pendingSignal = pendingHomeDeepLinkHighlightSignal
        if (
            pendingSignal <= 0 ||
            !highlightEffectsEnabled ||
            normalizeNavigationRoute(currentRoute) != Screen.Main.route
        ) {
            return@LaunchedEffect
        }

        withFrameNanos { }
        withFrameNanos { }

        if (pendingHomeDeepLinkHighlightSignal == pendingSignal) {
            readyHomeDeepLinkHighlightSignal = maxOf(
                readyHomeDeepLinkHighlightSignal,
                pendingSignal,
            )
            pendingHomeDeepLinkHighlightSignal = 0
        }
    }

    val homeDeepLinkHighlightEffectsEnabled = homeDeepLinkHighlightEffectsEnabled(
        shellHighlightEffectsEnabled = highlightEffectsEnabled,
        homeDeepLinkSignal = homeDeepLinkSignal,
        readyHomeDeepLinkHighlightSignal = readyHomeDeepLinkHighlightSignal,
    )

    BackHandler(
        enabled = topLevelRootBackAction(
            selectedBottomScreen = selectedBottomScreen,
            currentRoute = currentRoute,
        ) == TopLevelRootBackAction.NAVIGATE_HOME
    ) {
        showTopLevelPage(Screen.Main)
    }

    val topLevelNavigationChromeLocked = isTopLevelNavigationChromeLocked(
        isNavigationLockHeld = navigationLock.isLocked,
        hasPendingLogEntrySheetRequest = medicationLogEntrySheetRequest != null,
        hasPendingStockOptInSheet = optInTarget != null || optInResolving,
    )

    val navigationChromeHazeState = rememberChromeHazeState()

    // Re-evaluates the chrome lock at tap time (not captured at composition) so a row tap
    // that just requested a sheet in this same frame already locks the chrome.
    val onTopLevelItemClick: (Screen) -> Unit = { tappedScreen ->
        val chromeLocked = isTopLevelNavigationChromeLocked(
            isNavigationLockHeld = navigationLock.isLocked,
            hasPendingLogEntrySheetRequest = medicationLogEntrySheetRequest != null,
            hasPendingStockOptInSheet = optInTarget != null || optInResolving,
        )
        val tapAction = if (chromeLocked) {
            TopLevelNavigationTapAction.NONE
        } else {
            topLevelNavigationTapAction(
                tappedScreen = tappedScreen,
                selectedBottomScreen = selectedBottomScreen,
                currentRoute = currentRoute,
            )
        }
        when (tapAction) {
            TopLevelNavigationTapAction.POP_TO_TOP_LEVEL -> unsavedChanges.leaveBackStack {
                navController.popBackStackSafely(Screen.Main.route, inclusive = false).also { left ->
                    if (left) {
                        nonPagerSelectedPage = tappedScreen.topLevelPage
                        if (bodySwipeAndSlideEnabled) {
                            topLevelPagerState.requestScrollToPage(tappedScreen.topLevelPage)
                        }
                    }
                }
            }

            TopLevelNavigationTapAction.SCROLL_TO_TOP -> {
                when (tappedScreen) {
                    Screen.Main -> mainScrollToTopSignal++
                    Screen.Plan -> planScrollToTopSignal++
                    Screen.Journal -> journalScrollToTopSignal++
                    Screen.Settings -> settingsScrollToTopSignal++
                    else -> Unit
                }
            }

            TopLevelNavigationTapAction.NAVIGATE -> unsavedChanges.leaveBackStack {
                showTopLevelPage(tappedScreen)
            }

            TopLevelNavigationTapAction.NONE -> Unit
        }
    }

    // NavHost rebuilds its graph whenever a value its builder captures changes, so the builder
    // reads the ones that change with every page switch or sheet through State instead.
    val latestOnTopLevelItemClick by rememberUpdatedState(onTopLevelItemClick)
    val latestShowPostLogStockWarning by rememberUpdatedState(showPostLogStockWarning)
    val latestTopLevelNavigationChromeLocked by rememberUpdatedState(topLevelNavigationChromeLocked)
    // Also the bar's layout and style, which a rotation, window resize or setting changes.
    val latestNavigationSuiteType by rememberUpdatedState(navigationSuiteType)
    val latestClassicNavigationBar by rememberUpdatedState(classicNavigationBar)
    val latestHomeDeepLinkHighlightEffectsEnabled by rememberUpdatedState(homeDeepLinkHighlightEffectsEnabled)

    // For the snackbar, which rides above the bar on the top-level pages; their own content gets
    // it in the frame the bar is measured.
    var topLevelBottomBarHeight by remember { mutableStateOf(0.dp) }
    // How far the pill has faded in: 1 on the top-level pages, 0 on a sub page, and in between
    // as the page transition runs, a predictive back's gesture included. The snackbar follows it.
    var topLevelPillShown by remember { mutableFloatStateOf(0f) }
    val pageFades = remember { PageFades() }
    // Side navigation beside every page, its destinations picked from it on sub pages too. On a
    // sub page it shows the tab the page was opened from.
    val sideNavigation = !navigationSuiteType.isBottomBar
    EdgeToEdgeNavigationSuiteScaffold(
        modifier = modifier,
        navigationChromeHazeState = navigationChromeHazeState,
        rail = if (sideNavigation && classicNavigationBar) {
            {
                TopLevelNavigationBar(
                    classic = true,
                    layoutType = navigationSuiteType,
                    selectedScreen = selectedBottomScreen,
                    onItemClick = onTopLevelItemClick,
                    hazeState = null,
                )
            }
        } else {
            null
        },
        pill = if (sideNavigation && !classicNavigationBar) {
            {
                TopLevelNavigationBar(
                    classic = false,
                    layoutType = navigationSuiteType,
                    selectedScreen = selectedBottomScreen,
                    onItemClick = onTopLevelItemClick,
                    hazeState = navigationChromeHazeState,
                    askBeforeSwitching = unsavedChanges.backStackHasUnsavedChanges,
                )
            }
        } else {
            null
        },
        pillStartInset = verticalPillStartInset(),
    ) {
        // Over the pages and what sits beside them, the bar, the rail and the snackbar alike.
        Box(modifier = Modifier.fillMaxSize().consumeTapsClosingMenus(topLevelPagerSwipeExemption)) {
            NavHost(
                navController = navController,
                startDestination = Screen.Main.route,
                enterTransition = { hrtNavHostEnterTransition(density, layoutDirection) },
                exitTransition = {
                    hrtNavHostExitTransition(density, layoutDirection).also { pageFades.isFading = it != ExitTransition.None }
                },
                popEnterTransition = { hrtNavHostPopEnterTransition(density, layoutDirection) },
                popExitTransition = {
                    hrtNavHostPopExitTransition(density, layoutDirection).also { pageFades.isFading = it != ExitTransition.None }
                },
            ) {
                composable(Screen.Main.route) { backStackEntry ->
                    // The pages' own enter and exit, which a predictive back seeks with the gesture;
                    // mapped as the page's fade-in, so the snackbar rises as the pill appears.
                    val pageShown = transition.animateFloat(
                        transitionSpec = { tween(sharedAxisXTransitionDurationMillis, easing = LinearEasing) },
                        label = "topLevelPillShown",
                    ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
                    LaunchedEffect(pageShown) {
                        snapshotFlow { navigationFadeThroughAppearingAlphaProgress(pageShown.value) }
                            .collect { shown -> topLevelPillShown = shown }
                    }
                    // Passed beside side navigation too, empty, so a switch between the two keeps
                    // the pages where they are in the composition and with them their state.
                    val isBottomBar = latestNavigationSuiteType.isBottomBar
                    val bottomBar = RoutedBottomBar(onHeightChange = { height -> topLevelBottomBarHeight = height }) {
                        if (isBottomBar) {
                            TopLevelNavigationBar(
                                classic = latestClassicNavigationBar,
                                layoutType = latestNavigationSuiteType,
                                selectedScreen = latestSelectedBottomScreen,
                                onItemClick = { screen -> latestOnTopLevelItemClick(screen) },
                                hazeState = LocalChromeHazeState.current,
                                pagerState = topLevelPagerState.takeIf { bodySwipeAndSlideEnabled },
                                pagerDragInteractions = topLevelPagerDrags.takeIf { bodySwipeAndSlideEnabled },
                            )
                        }
                    }
                    RoutedTopChromeHazeProvider(navController, backStackEntry, pageFades, bottomBar) {
                        TopLevelPager(
                            state = topLevelPagerState,
                            dragInteractions = topLevelPagerDrags,
                            swipeExemption = topLevelPagerSwipeExemption,
                            // Side navigation's destinations are picked from it, not swiped.
                            swipeEnabled = bodySwipeAndSlideEnabled && isBottomBar && !latestTopLevelNavigationChromeLocked,
                            pagerMode = bodySwipeAndSlideEnabled,
                            activePage = latestNonPagerSelectedPage,
                        ) { screen ->
                            when (screen) {
                                Screen.Main -> MainScreen(
                                    modifier,
                                    scrollToTopSignal = mainScrollToTopSignal,
                                    highlightEffectsEnabled = latestHomeDeepLinkHighlightEffectsEnabled,
                                    onEntryClick = { request ->
                                        if (canOpenOverlaySheet(backStackEntry)) {
                                            // One patch put on: the patch sheet, as from History.
                                            val isPatch = request.entryUuids.size == 1 &&
                                                request.snapshotEntries.singleOrNull()?.applicationType ==
                                                MedicationApplicationType.PATCH_ON
                                            medicationLogEntrySheetRequest = MedicationLogEntrySheetRequest(
                                                entryIds = request.entryUuids.map(UUID::toString),
                                                editSnapshot = request.toMedicationLogEntryEditSnapshot(),
                                                patchSheet = isPatch,
                                            )
                                        }
                                    },
                                    onPatchClick = { item ->
                                        if (canOpenOverlaySheet(backStackEntry)) {
                                            medicationLogEntrySheetRequest = patchSheetRequest(
                                                record = item.patch.record,
                                                groupName = item.groupName,
                                                groupColorKey = item.groupColorKey,
                                            )
                                        }
                                    },
                                    onMedicineDetailClick = { medicineId ->
                                        // Root the detail under the current tab (Home) so the
                                        // highlighted tab stays put and back returns straight
                                        // here, instead of stacking under a different tab.
                                        navController.navigate(
                                            Screen.MedicineDetail.createRoute(
                                                medicineId = medicineId.toString(),
                                                topLevelParentRoute = Screen.Main.route,
                                            ),
                                        )
                                    },
                                    onAddEntryClick = {
                                        // Jump straight to the manager; its dose sheet saves
                                        // the manual log directly in manual-log mode.
                                        navController.navigate(
                                            Screen.Medicines.createRoute(
                                                topLevelParentRoute = Screen.Main.route,
                                                slotResultKey = ADD_ENTRY_SLOT_RESULT_KEY,
                                            ),
                                        )
                                    },
                                    onOpenTimeline = {
                                        // Open the timeline (Milestones) page on top of the current
                                        // home tab rather than switching to the Journal tab, so the
                                        // bottom bar stays on Home and Back returns here.
                                        navController.navigate(
                                            Screen.JournalMilestones.createRoute(
                                                topLevelParentRoute = Screen.Main.route,
                                            ),
                                        )
                                    },
                                    onQuickLogDoseClick = { request ->
                                        if (
                                            request.medicationCount > 0 &&
                                            canOpenOverlaySheet(backStackEntry)
                                        ) {
                                            medicationLogEntrySheetRequest = MedicationLogEntrySheetRequest(
                                                quickLogRequest = MedicationLogEntryQuickLogRequest(
                                                    groupId = request.groupUuid,
                                                    scheduleTimeUuid = request.scheduleTimeUuid,
                                                    scheduledFor = request.scheduledAt,
                                                    medicine = request.medicine,
                                                    applicationType = request.applicationType,
                                                    doseInstruction = request.doseInstruction,
                                                    medicationCount = request.medicationCount,
                                                    patchWearHours = request.patchWearHours,
                                                    isSubcutaneous = request.isSubcutaneous,
                                                    sourceGroupName = request.sourceGroupName,
                                                    sourceGroupColorKey = request.sourceGroupColorKey,
                                                    sourceGroupIsArchived = request.sourceGroupIsArchived,
                                                    sourceGroupPreviousScheduledFor = request.sourceGroupPreviousScheduledFor,
                                                    sourceGroupNextScheduledFor = request.sourceGroupNextScheduledFor,
                                                )
                                            )
                                        }
                                    }
                                )
                                Screen.Plan -> PlanScreen(
                                    modifier = modifier,
                                    scrollToTopSignal = planScrollToTopSignal,
                                    onGroupClick = { groupId ->
                                        navController.navigate(
                                            Screen.EditMedicationGroup.createRoute(
                                                topLevelParentRoute = Screen.Plan.route,
                                                groupId = groupId.toString()
                                            )
                                        )
                                    },
                                    onEntryClick = { entryIds ->
                                        if (canOpenOverlaySheet(backStackEntry)) {
                                            medicationLogEntrySheetRequest = MedicationLogEntrySheetRequest(
                                                entryIds = entryIds.map(UUID::toString)
                                            )
                                        }
                                    },
                                    onPatchClick = { record, group ->
                                        if (canOpenOverlaySheet(backStackEntry)) {
                                            medicationLogEntrySheetRequest = patchSheetRequest(
                                                record = record,
                                                groupName = group?.name,
                                                groupColorKey = group?.colorKey,
                                            )
                                        }
                                    },
                                    onQuickLogClick = { groupId, scheduleTimeUuid, scheduledAt, medication, medicationCount ->
                                        if (
                                            medicationCount > 0 &&
                                            canOpenOverlaySheet(backStackEntry)
                                        ) {
                                            medicationLogEntrySheetRequest = MedicationLogEntrySheetRequest(
                                                quickLogRequest = MedicationLogEntryQuickLogRequest(
                                                    groupId = groupId,
                                                    scheduleTimeUuid = scheduleTimeUuid,
                                                    scheduledFor = scheduledAt,
                                                    medicine = medication.medicine,
                                                    applicationType = medication.applicationType,
                                                    doseInstruction = medication.doseInstruction,
                                                    medicationCount = medicationCount,
                                                    patchWearHours = medication.patchWearHours,
                                                    isSubcutaneous = medication.isSubcutaneous,
                                                )
                                            )
                                        }
                                    },
                                    onAddGroupClick = {
                                        navController.navigate(
                                            Screen.EditMedicationGroup.createRoute(
                                                topLevelParentRoute = Screen.Plan.route
                                            )
                                        )
                                    },
                                    onHistoryClick = {
                                        navController.navigate(Screen.History.createRoute(Screen.Plan.route)) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onBatchAddClick = {
                                        navController.navigate(Screen.PlanBatchAdd.createRoute(Screen.Plan.route)) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onArchivedGroupsClick = {
                                        navController.navigate(Screen.PlanArchivedGroups.createRoute(Screen.Plan.route)) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onMedicinesClick = {
                                        navController.navigate(Screen.Medicines.createRoute(Screen.Plan.route)) {
                                            launchSingleTop = true
                                        }
                                    }
                                )
                                Screen.Journal -> JournalScreen(
                                    onOpenMilestones = {
                                        navController.navigate(
                                            Screen.JournalMilestones.createRoute(Screen.Journal.route)
                                        )
                                    },
                                    onAddDate = {
                                        navController.navigate(
                                            Screen.JournalMilestones.createRoute(
                                                Screen.Journal.route,
                                                openAddDate = true,
                                            )
                                        )
                                    },
                                    onOpenAllNotes = {
                                        navController.navigate(
                                            Screen.JournalAllNotes.createRoute(Screen.Journal.route)
                                        )
                                    },
                                    scrollToTopSignal = journalScrollToTopSignal,
                                    modifier = modifier,
                                )
                                Screen.Settings -> SettingsScreen(
                                    modifier = modifier,
                                    scrollToTopSignal = settingsScrollToTopSignal,
                                    onCalibrationClick = {
                                        navController.navigate(
                                            Screen.SettingsCalibration.createRoute(Screen.Settings.route)
                                        )
                                    },
                                    onBackupRestoreClick = {
                                        navController.navigate(
                                            Screen.SettingsBackup.createRoute(Screen.Settings.route)
                                        )
                                    },
                                    onWidgetsClick = {
                                        navController.navigate(
                                            Screen.SettingsWidgets.createRoute(Screen.Settings.route)
                                        )
                                    },
                                )
                                else -> Unit
                            }
                        }
                    }
                }
                composable(
                    route = Screen.PlanBatchAdd.route,
                    arguments = listOf(
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Plan.route
                        }
                    )
                ) {
                    RoutedTopChromeHazeProvider(navController, it, pageFades) {
                        PlanBatchAddScreen(
                            modifier = modifier,
                            onNavigateBack = { navController.popBackStackSafely() },
                            onStockWarning = { warning -> latestShowPostLogStockWarning(warning) },
                        )
                    }
                }
                composable(
                    route = Screen.PlanArchivedGroups.route,
                    arguments = listOf(
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Plan.route
                        }
                    )
                ) {
                    RoutedTopChromeHazeProvider(navController, it, pageFades) {
                        ArchivedMedicationGroupsScreen(
                            modifier = modifier,
                            onNavigateBack = { navController.popBackStackSafely() },
                            onGroupClick = { groupId ->
                                navController.navigate(
                                    Screen.EditMedicationGroup.createRoute(
                                        topLevelParentRoute = Screen.Plan.route,
                                        groupId = groupId.toString(),
                                        source = MEDICATION_GROUP_EDITOR_SOURCE_ARCHIVED_GROUPS,
                                    )
                                )
                            }
                        )
                    }
                }
                composable(
                    route = Screen.History.route,
                    arguments = listOf(
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Plan.route
                        }
                    )
                ) { backStackEntry ->
                    RoutedTopChromeHazeProvider(navController, backStackEntry, pageFades) {
                        HistoryScreen(
                            modifier = modifier,
                            onNavigateBack = { navController.popBackStackSafely() },
                            onEntryClick = { entryIds ->
                                if (canOpenOverlaySheet(backStackEntry)) {
                                    medicationLogEntrySheetRequest = MedicationLogEntrySheetRequest(
                                        entryIds = entryIds.map(UUID::toString)
                                    )
                                }
                            },
                            onPatchClick = { recordUuid ->
                                if (canOpenOverlaySheet(backStackEntry)) {
                                    medicationLogEntrySheetRequest = MedicationLogEntrySheetRequest(
                                        entryIds = listOf(recordUuid.toString()),
                                        patchSheet = true,
                                    )
                                }
                            },
                        )
                    }
                }
                composable(
                    route = Screen.JournalMilestones.route,
                    arguments = topLevelParentArgs(Screen.Journal.route) + navArgument(OPEN_ADD_DATE_ARG) {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                ) {
                    RoutedTopChromeHazeProvider(navController, it, pageFades) {
                        MilestonesScreen(
                            onNavigateBack = { navController.popBackStackSafely() },
                            openAddDateOnLaunch = it.arguments?.getBoolean(OPEN_ADD_DATE_ARG) == true,
                            modifier = modifier,
                        )
                    }
                }
                composable(
                    route = Screen.JournalAllNotes.route,
                    arguments = topLevelParentArgs(Screen.Journal.route),
                ) {
                    RoutedTopChromeHazeProvider(navController, it, pageFades) {
                        AllNotesScreen(
                            onNavigateBack = { navController.popBackStackSafely() },
                            modifier = modifier,
                        )
                    }
                }
                composable(
                    route = Screen.SettingsBackup.route,
                    arguments = listOf(
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Settings.route
                        }
                    )
                ) { backStackEntry ->
                    // Scope the ViewModel to the Main entry, whose pager hosts Settings,
                    // as when this state lived in SettingsViewModel: popping this page
                    // (back, a Settings tab re-tap, back behind the app-lock screen) must
                    // not cancel an in-flight restore or import running in its viewModelScope.
                    val settingsEntry = remember(backStackEntry) {
                        runCatching { navController.getBackStackEntry(Screen.Main.route) }
                            .getOrNull() ?: backStackEntry
                    }
                    RoutedTopChromeHazeProvider(navController, backStackEntry, pageFades) {
                        BackupSettingsScreen(
                            modifier = modifier,
                            // The arrow waits as system Back does while the page holds the lock.
                            onNavigateBack = { if (!navigationLock.isLocked) navController.popBackStackSafely() },
                            onPasskeysClick = {
                                navController.navigate(
                                    Screen.SettingsBackupKeys.createRoute(Screen.Settings.route)
                                )
                            },
                            onBackupsClick = {
                                navController.navigate(
                                    Screen.SettingsBackupFiles.createRoute(Screen.Settings.route)
                                )
                            },
                            onErrorMessage = showErrorMessage,
                            onDoneMessage = showDoneMessage,
                            onInfoMessage = showInfoMessage,
                            viewModel = hiltViewModel(settingsEntry),
                        )
                    }
                }
                composable(
                    route = Screen.SettingsBackupFiles.route,
                    arguments = listOf(
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Settings.route
                        }
                    )
                ) { backStackEntry ->
                    // The Backup page's ViewModel, scoped as there: a restore opened here
                    // runs in it, as from the Backup page.
                    val settingsEntry = remember(backStackEntry) {
                        runCatching { navController.getBackStackEntry(Screen.Main.route) }
                            .getOrNull() ?: backStackEntry
                    }
                    RoutedTopChromeHazeProvider(navController, backStackEntry, pageFades) {
                        BackupFilesScreen(
                            modifier = modifier,
                            onNavigateBack = { if (!navigationLock.isLocked) navController.popBackStackSafely() },
                            onErrorMessage = showErrorMessage,
                            onDoneMessage = showDoneMessage,
                            viewModel = hiltViewModel(settingsEntry),
                        )
                    }
                }
                composable(
                    route = Screen.SettingsBackupKeys.route,
                    arguments = listOf(
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Settings.route
                        }
                    )
                ) { backStackEntry ->
                    // The Backup page's ViewModel, scoped as there.
                    val settingsEntry = remember(backStackEntry) {
                        runCatching { navController.getBackStackEntry(Screen.Main.route) }
                            .getOrNull() ?: backStackEntry
                    }
                    RoutedTopChromeHazeProvider(navController, backStackEntry, pageFades) {
                        BackupKeysScreen(
                            modifier = modifier,
                            onNavigateBack = { if (!navigationLock.isLocked) navController.popBackStackSafely() },
                            onErrorMessage = showErrorMessage,
                            onDoneMessage = showDoneMessage,
                            viewModel = hiltViewModel(settingsEntry),
                        )
                    }
                }
                composable(
                    route = Screen.SettingsWidgets.route,
                    arguments = listOf(
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Settings.route
                        }
                    )
                ) {
                    RoutedTopChromeHazeProvider(navController, it, pageFades) {
                        WidgetStyleScreen(
                            modifier = modifier,
                            onNavigateBack = { navController.popBackStackSafely() },
                            onSaved = { navController.popBackStack() },
                        )
                    }
                }
                composable(
                    route = Screen.SettingsCalibration.route,
                    arguments = listOf(
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Settings.route
                        }
                    )
                ) {
                    RoutedTopChromeHazeProvider(navController, it, pageFades) {
                        CalibrationScreen(
                            modifier = modifier,
                            onNavigateBack = { navController.popBackStackSafely() },
                            onUnitsClick = {
                                navController.navigate(
                                    Screen.SettingsCalibrationUnits.createRoute(Screen.Settings.route)
                                )
                            },
                            onAddClick = {
                                navController.navigate(
                                    Screen.SettingsCalibrationEntry.createRoute(Screen.Settings.route)
                                )
                            },
                            onPanelClick = { panelUuid ->
                                navController.navigate(
                                    Screen.SettingsCalibrationEntry.createRoute(
                                        topLevelParentRoute = Screen.Settings.route,
                                        panelId = panelUuid.toString()
                                    )
                                )
                            }
                        )
                    }
                }
                composable(
                    route = Screen.SettingsCalibrationUnits.route,
                    arguments = listOf(
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Settings.route
                        }
                    )
                ) {
                    RoutedTopChromeHazeProvider(navController, it, pageFades) {
                        CalibrationUnitsScreen(
                            modifier = modifier,
                            onNavigateBack = { navController.popBackStackSafely() },
                        )
                    }
                }
                composable(
                    route = Screen.SettingsCalibrationEntry.route,
                    arguments = listOf(
                        navArgument(CalibrationEditorViewModel.PANEL_ID_ARG) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Settings.route
                        }
                    )
                ) {
                    RoutedTopChromeHazeProvider(navController, it, pageFades) {
                        CalibrationEditorScreen(
                            modifier = modifier,
                            onNavigateBack = { navController.popBackStackSafely() },
                            // Raw pop, not popBackStackSafely: the RESUMED gate
                            // exists to debounce rapid double-back taps, which
                            // can't apply to a one-shot programmatic pop fired
                            // off a consumed flag under the held nav lock.
                            onSaved = { navController.popBackStack() }
                        )
                    }
                }
                composable(
                    route = Screen.Medicines.route,
                    arguments = listOf(
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Plan.route
                        },
                        navArgument(SLOT_RESULT_KEY_ARG) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { backStackEntry ->
                    RoutedTopChromeHazeProvider(navController, backStackEntry, pageFades) {
                        val topLevelParentRoute =
                            backStackEntry.arguments?.getString(TOP_LEVEL_PARENT_ARG)
                                ?: Screen.Plan.route
                        val slotResultKey =
                            backStackEntry.arguments?.getString(SLOT_RESULT_KEY_ARG)
                        val launchMode = medicineManagerLaunchMode(
                            slotResultKey = slotResultKey,
                            manualLogResultKey = ADD_ENTRY_SLOT_RESULT_KEY,
                        )
                        // A group-slot pick comes from the plan editor right
                        // below; count its unsaved draft so a slot removed
                        // there no longer shows as a plan using that medicine.
                        val groupSlotMode = launchMode as? MedicineManagerLaunchMode.GroupSlot
                        val groupEditorEntry = remember(backStackEntry) {
                            navController.previousBackStackEntry?.takeIf {
                                groupSlotMode != null &&
                                    it.destination.route == Screen.EditMedicationGroup.route
                            }
                        }
                        val draftGroup = if (groupSlotMode != null && groupEditorEntry != null) {
                            val groupEditorViewModel: MedicationGroupEditorViewModel =
                                hiltViewModel(groupEditorEntry)
                            val editorState by groupEditorViewModel.uiState
                                .collectAsStateWithLifecycle()
                            editorState.toDraftGroupReferences(
                                pickingLocalId = groupSlotMode.resultKey
                                    .removePrefix(GROUP_SLOT_MEDICINE_RESULT_KEY_PREFIX),
                            )
                        } else {
                            null
                        }
                        // Sheet-completion pops below fire after the sheet's
                        // hide animation and can race an in-flight navigation,
                        // which silently drops the pop and strands the user on
                        // this screen. Wait for the entry to be RESUMED; if the
                        // user actually navigated elsewhere this scope is
                        // disposed with the route and the pop is abandoned.
                        // A resume can be followed by an immediate pause that
                        // drops the pop on the re-dispatch hop (the entry dips
                        // below RESUMED between withResumed firing and the pop
                        // running), so retry on the next resume instead of
                        // silently giving up.
                        val sheetCompletionPopScope = rememberCoroutineScope()
                        val popBackStackWhenResumed: () -> Unit = {
                            sheetCompletionPopScope.launch {
                                do {
                                    backStackEntry.lifecycle.withResumed { }
                                } while (!navController.popBackStackSafely())
                            }
                        }
                        MedicinesScreen(
                            modifier = modifier,
                            onNavigateBack = { navController.popBackStackSafely() },
                            onMedicineClick = { medicineId ->
                                // Slot-result mode: MedicinesScreen hosts the dose
                                // sheet itself and returns the completed slot via
                                // onSlotResolved below — don't open the detail
                                // screen in that case.
                                if (launchMode == MedicineManagerLaunchMode.Manager) {
                                    navController.navigate(
                                        Screen.MedicineDetail.createRoute(
                                            medicineId = medicineId.toString(),
                                            topLevelParentRoute = topLevelParentRoute,
                                        ),
                                    )
                                }
                            },
                            launchMode = launchMode,
                            onSlotResolved = { slotResult ->
                                val groupSlotMode =
                                    launchMode as? MedicineManagerLaunchMode.GroupSlot
                                        ?: return@MedicinesScreen
                                navController.previousBackStackEntry
                                    ?.savedStateHandle
                                    ?.set(groupSlotMode.resultKey, slotResult.toBundle())
                                popBackStackWhenResumed()
                            },
                            onManualLogSaved = { warning ->
                                popBackStackWhenResumed()
                                warning?.let { latestShowPostLogStockWarning(it) }
                            },
                            onNewMedicineCreated = stockNudgeViewModel::onNewMedicineCreated,
                            stockNudgeEnabled = stockNudgeEnabled,
                            onSetStockNudgeEnabled = stockNudgeViewModel::setEnabled,
                            draftGroup = draftGroup,
                        )
                    }
                }
                composable(
                    route = Screen.MedicineDetail.route,
                    arguments = listOf(
                        navArgument(MedicineDetailViewModel.MEDICINE_ID_ARG) {
                            type = NavType.StringType
                        },
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Plan.route
                        },
                        navArgument(MedicineDetailViewModel.OPEN_OPT_IN_ARG) {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    ),
                ) {
                    RoutedTopChromeHazeProvider(navController, it, pageFades) {
                        MedicineDetailScreen(
                            modifier = modifier,
                            onNavigateBack = { navController.popBackStackSafely() },
                            // Raw pop for the post-archive exit: a one-shot
                            // programmatic pop under the held nav lock needs no
                            // double-tap debounce, and must not be droppable.
                            onArchiveExit = { navController.popBackStack() },
                            onGroupClick = { groupId ->
                                navController.navigate(
                                    Screen.EditMedicationGroup.createRoute(
                                        topLevelParentRoute = Screen.Plan.route,
                                        groupId = groupId.toString(),
                                    ),
                                )
                            },
                        )
                    }
                }
                composable(
                    route = Screen.EditMedicationGroup.route,
                    arguments = listOf(
                        navArgument(MedicationGroupEditorViewModel.GROUP_ID_ARG) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument(TOP_LEVEL_PARENT_ARG) {
                            type = NavType.StringType
                            defaultValue = Screen.Plan.route
                        },
                        navArgument(MEDICATION_GROUP_EDITOR_SOURCE_ARG) {
                            type = NavType.StringType
                            defaultValue = ""
                        }
                    )
                ) { backStackEntry ->
                    RoutedTopChromeHazeProvider(navController, backStackEntry, pageFades) {
                        val openedFromArchivedGroupsPage =
                            backStackEntry.arguments?.getString(MEDICATION_GROUP_EDITOR_SOURCE_ARG) ==
                                    MEDICATION_GROUP_EDITOR_SOURCE_ARCHIVED_GROUPS
                        val topLevelParentRoute =
                            backStackEntry.arguments?.getString(TOP_LEVEL_PARENT_ARG)
                                ?: Screen.Plan.route
                        val groupEditorViewModel: MedicationGroupEditorViewModel =
                            hiltViewModel(backStackEntry)
                        var pendingSlotResultKey by rememberSaveable {
                            mutableStateOf<String?>(null)
                        }
                        var pendingSlotLocalId by rememberSaveable {
                            mutableStateOf<String?>(null)
                        }
                        val pendingResultKey = pendingSlotResultKey
                        val groupSlotResultBundle by if (pendingResultKey != null) {
                            backStackEntry.savedStateHandle
                                .getStateFlow<android.os.Bundle?>(pendingResultKey, null)
                                .collectAsStateWithLifecycle()
                        } else {
                            remember { mutableStateOf<android.os.Bundle?>(null) }
                        }
                        LaunchedEffect(pendingResultKey, groupSlotResultBundle) {
                            val key = pendingResultKey ?: return@LaunchedEffect
                            val localId = pendingSlotLocalId ?: return@LaunchedEffect
                            val bundle = groupSlotResultBundle ?: return@LaunchedEffect
                            com.mkx.hrttracker.ui.catalog.MedicineSlotResult.fromBundle(bundle)
                                ?.let { slotResult ->
                                    groupEditorViewModel.addCompletedMedicationSlot(
                                        localId = localId,
                                        slot = slotResult,
                                    )
                                }
                            backStackEntry.savedStateHandle.remove<android.os.Bundle>(key)
                            pendingSlotResultKey = null
                            pendingSlotLocalId = null
                        }
                        MedicationGroupEditorScreen(
                            modifier = modifier,
                            onNavigateBack = { navController.popBackStackSafely() },
                            // Raw pops for the finishing exits: one-shot
                            // programmatic pops under the held nav lock need no
                            // double-tap debounce, and must not be droppable.
                            // Returning whether the exit happened lets the
                            // screen consume its finishing flags only after a
                            // confirmed pop.
                            onGroupSaved = { navController.popBackStack() },
                            onGroupSavedToPlan = {
                                showTopLevelPage(Screen.Plan)
                                true
                            },
                            openedFromArchivedGroupsPage = openedFromArchivedGroupsPage,
                            viewModel = groupEditorViewModel,
                            onErrorMessage = showErrorMessage,
                            onInfoMessage = showInfoMessage,
                            // The screen still asks the host to "open the picker"
                            // with a slot localId; the host now navigates to the
                            // manager with a slotResultKey so the manager hosts the
                            // dose sheet and returns a complete slot Bundle.
                            onOpenMedicinePicker = { localId ->
                                val resultKey = "$GROUP_SLOT_MEDICINE_RESULT_KEY_PREFIX$localId"
                                pendingSlotResultKey = resultKey
                                pendingSlotLocalId = localId
                                navController.navigate(
                                    Screen.Medicines.createRoute(
                                        topLevelParentRoute = topLevelParentRoute,
                                        slotResultKey = resultKey,
                                    ),
                                )
                            },
                        )
                    }
                }
            }
            // Above the pill on the top-level pages, which draw it over their content; on a sub
            // page, with no pill, at the bottom, clear of the gesture inset; in between with the
            // pill as Back brings it back (NavHostSnackbarHost).
            val snackbarRestBottom = LocalAppContentBottomInset.current
            // A sub page opened or left. Not a tab: the four are one entry.
            DismissSnackbarOnPageChange(snackbarHostState, page = currentBackStackEntry?.id)
            NavHostSnackbarHost(
                snackbarHostState = snackbarHostState,
                restBottom = snackbarRestBottom,
                pillBottom = maxOf(topLevelBottomBarHeight, snackbarRestBottom).takeIf { navigationSuiteType.isBottomBar },
                pillShown = { topLevelPillShown },
                page = currentBackStackEntry?.id,
                pageAlpha = { id -> pageFades.alphas[id]?.value ?: 1f },
            )
            UnsavedChangesDialog(hazeState = navigationChromeHazeState, state = unsavedChanges)
            optInTarget?.let { projection ->
                CompositionLocalProvider(
                    LocalChromeHazeState provides navigationChromeHazeState
                ) {
                    val optInSaving by stockNudgeViewModel.optInSaving.collectAsStateWithLifecycle()
                    AdjustStockSheet(
                        projection = projection,
                        initialTab = AdjustSheetTab.RECEIVED,
                        receivedOnly = true,
                        isSaving = optInSaving,
                        previewRunway = { hypothetical ->
                            stockNudgeViewModel.previewRunway(
                                medicineId = projection.medicine.uuid,
                                hypotheticalStock = hypothetical,
                            )
                        },
                        onRecount = { },
                        onReceived = { received ->
                            stockNudgeViewModel.submitOptInReceived(
                                medicineId = projection.medicine.uuid,
                                unitsReceived = received.unitsReceived,
                            )
                        },
                        onDismissRequest = stockNudgeViewModel::dismissOptInSheet,
                    )
                }
            }
            medicationLogEntrySheetRequest?.let { request ->
                CompositionLocalProvider(
                    LocalChromeHazeState provides navigationChromeHazeState
                ) {
                    MedicationLogEntryScreen(
                        entryIds = request.entryIds,
                        quickLogRequest = request.quickLogRequest,
                        editSnapshot = request.editSnapshot,
                        patchSheet = request.patchSheet,
                        onDismissRequest = { medicationLogEntrySheetRequest = null },
                        onEntrySaved = { warning ->
                            medicationLogEntrySheetRequest = null
                            warning?.let(showPostLogStockWarning)
                        },
                        // "Patch removed" or "Removal confirmed", after a patch sheet action.
                        onPatchChanged = { message ->
                            medicationLogEntrySheetRequest = null
                            showDoneMessage(snackbarContext.getString(message))
                        },
                    )
                }
            }
            // Swallow back while navigation is locked. Open modal windows
            // dispatch back to their own window (this handler never sees it), so
            // this only absorbs back during the in-flight mutation windows —
            // e.g. between a delete-confirm dialog closing and the editor's exit
            // pop — where a pop would race the pending work. Registered as the
            // last child inside the NavHost's Box so its OnBackPressedCallback is
            // added after NavHost's own PredictiveBackHandler and therefore wins
            // dispatch precedence; placed at the shell level it lost to that
            // handler on every pushed route (backstack > 1) and was dead there.
            BackHandler(enabled = topLevelNavigationChromeLocked) { }
        }
    }
}

// Its own recomposition scope, and the height is read in layout, so the snackbar following the
// pill each frame neither recomposes the NavHost nor itself.
@Composable
internal fun BoxScope.NavHostSnackbarHost(
    snackbarHostState: SnackbarHostState,
    restBottom: Dp,
    // Null without the pill (side navigation).
    pillBottom: Dp?,
    pillShown: () -> Float,
    // The page open now, and how far a page has faded in or out: a snackbar that goes with its
    // page fades with it.
    page: String? = null,
    pageAlpha: (String?) -> Float = { 1f },
) {
    val navigationLock = LocalNavigationLock.current
    val latestTarget by rememberUpdatedState {
        if (pillBottom == null) restBottom else lerp(restBottom, pillBottom, pillShown())
    }
    val latestPageAlpha by rememberUpdatedState(pageAlpha)
    // Each snackbar starts where the page puts it and never drops below that: it follows the pill
    // up as Back brings it, and back down only with a predictive back that is cancelled; once the
    // pill is all the way up, that is its new floor. The one leaving, as a page change makes it,
    // keeps its place as it fades.
    val reached = remember { SnackbarReach() }
    val ime = WindowInsets.ime
    val shownSnackbar = snackbarHostState.currentSnackbarData
    // In composition, before its first frame is placed: the one before may have climbed higher.
    if (shownSnackbar != null && shownSnackbar !== reached.snackbar) {
        reached.snackbar = shownSnackbar
        reached.bottom = latestTarget()
        reached.ime = Int.MAX_VALUE
    }
    // Whether a keyboard opened over it. The inset is the state this follows; the reach is as last
    // placed, or not yet (MAX_VALUE) for one shown with the keyboard up, which sits above it.
    val density = LocalDensity.current
    val isUnderKeyboard by remember(shownSnackbar, density) {
        derivedStateOf {
            val floor = with(density) { maxOf(reached.bottom, latestTarget()).roundToPx() }
            ime.getBottom(density) > maxOf(floor, reached.ime)
        }
    }
    SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            // Centred on the body beside the pill; the rail sits beside this already.
            .padding(start = LocalAppContentStartInset.current)
            .offset {
                val target = latestTarget()
                if (target >= (pillBottom ?: restBottom)) reached.bottom = maxOf(reached.bottom, target)
                // A keyboard opening leaves it where it is, under the keyboard; one shown with the
                // keyboard up sits just above it, and goes down with it as it closes. The keyboard's
                // inset counts from the screen's edge, so it replaces the floor, not adds to it.
                reached.ime = minOf(reached.ime, ime.getBottom(this))
                IntOffset(0, -maxOf(maxOf(reached.bottom, target).roundToPx(), reached.ime))
            },
        // One shown under a sheet or a dialog, as a delete's result arriving while one is open, waits
        // for it to close; so does one under a full-screen page, which shows its own messages from
        // its own queue, and one under a write that holds the navigation lock, for a moment. One with
        // an action also waits out a keyboard over it; one without runs out there.
        snackbar = { snackbarData ->
            // Its page: the one it is in sight on. One posted as the page changes takes the new one,
            // as does one that stays through the change.
            val ownPage = remember(snackbarData) { arrayOf(page) }
            if (!snackbarData.goesWithPage) ownPage[0] = page
            // Whether it fades with its page, settled as that starts to fade, so that it can't jump
            // partway; null at rest. One in sight that stays doesn't.
            val fades = remember(snackbarData) { arrayOf<Boolean?>(null) }
            Box(
                Modifier.graphicsLayer {
                    val pageAlpha = latestPageAlpha(ownPage[0])
                    if (pageAlpha == 1f) {
                        fades[0] = null
                    } else if (fades[0] == null) {
                        fades[0] = snackbarData.goesWithPage || !snackbarData.hasBeenInSight
                    }
                    alpha = if (fades[0] == true) pageAlpha else 1f
                },
            ) {
                HrtSnackbar(
                    snackbarData,
                    isHeld = navigationLock.isLocked ||
                        (snackbarData.visuals.actionLabel != null && isUnderKeyboard),
                )
            }
        },
    )
}

// The snackbar on screen, its floor and the keyboard under it: plain fields, written as it is placed.
private class SnackbarReach {
    var snackbar: SnackbarData? = null
    var bottom: Dp = 0.dp
    // The keyboard's height it sits above, in px.
    var ime: Int = 0
}

// Tap-debounced popBackStack: only fires while the current entry is RESUMED.
// Compose Navigation drops the outgoing entry's lifecycle to STARTED the
// moment a pop begins, so a rapid second tap on the same back button sees a
// non-RESUMED state and is dropped. Without this guard the second tap pops
// past the destination, leaving the previous screen blank.
private fun NavHostController.popBackStackSafely(): Boolean {
    val entry = currentBackStackEntry ?: return false
    if (!entry.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
        return false
    }
    return popBackStack()
}

private fun NavHostController.popBackStackSafely(
    route: String,
    inclusive: Boolean,
): Boolean {
    val entry = currentBackStackEntry ?: return false
    if (!entry.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
        return false
    }
    return popBackStack(route = route, inclusive = inclusive)
}

// Top-level chrome (nav bar/rail taps, back during in-flight work) is ignored
// while a modal is open or a mutation is being written. The NavHost-hosted
// sheet requests are checked directly rather than through the
// composition-reported lock: they become non-null synchronously inside the row
// tap that opens the sheet, before the sheet's window exists to block chrome
// taps itself.
internal fun isTopLevelNavigationChromeLocked(
    isNavigationLockHeld: Boolean,
    hasPendingLogEntrySheetRequest: Boolean,
    hasPendingStockOptInSheet: Boolean,
): Boolean =
    isNavigationLockHeld || hasPendingLogEntrySheetRequest || hasPendingStockOptInSheet

// Tap-debounced overlay-sheet open, mirroring popBackStackSafely: a row tap can
// race a simultaneous navigation tap, and the NavHost-hosted log sheet would
// then open over the destination page. Compose Navigation drops an entry's
// lifecycle to STARTED both while it animates *out* (the racing navigation —
// drop the sheet) and while a freshly pushed entry animates *in* (still
// settling, but a legitimate place to open a sheet). Keying off RESUMED alone
// conflated the two and silently dropped taps for the whole ~300 ms enter
// transition. They are told apart by whether the entry is still the current
// back-stack destination: navigate() updates the back queue synchronously, so
// an outgoing entry stops being current the instant the race is lost, while an
// incoming entry is current from the first frame of its transition.
internal fun canOpenOverlaySheetFrom(
    originState: androidx.lifecycle.Lifecycle.State,
    isCurrentDestination: Boolean,
): Boolean =
    isCurrentDestination && originState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)

/**
 * Opens what [warning] is about, unless it is the page open now. Another medication's page or the
 * medication picker gets it on top: launchSingleTop would give that page the new arguments and keep
 * its ViewModel, and so its medication.
 */
internal fun NavController.openPostLogStockWarning(warning: PostLogStockWarning, topLevelParentRoute: String) {
    val entry = currentBackStackEntry
    val isOpen = when (warning) {
        is PostLogStockWarning.Single -> entry?.destination?.route == Screen.MedicineDetail.route &&
            entry.arguments?.getString(MedicineDetailViewModel.MEDICINE_ID_ARG) == warning.medicine.uuid.toString()
        is PostLogStockWarning.Many -> entry?.destination?.route == Screen.Medicines.route &&
            entry.arguments?.getString(SLOT_RESULT_KEY_ARG) == null
    }
    if (!isOpen) navigate(postLogStockWarningDestination(warning, topLevelParentRoute))
}

private fun topLevelParentArgs(defaultValue: String) = listOf(
    navArgument(TOP_LEVEL_PARENT_ARG) {
        type = NavType.StringType
        this.defaultValue = defaultValue
    }
)

internal const val TOP_LEVEL_PARENT_ARG = "topLevelParent"
internal const val OPEN_ADD_DATE_ARG = "openAddDate"
private const val SLOT_RESULT_KEY_ARG = "slotResultKey"
private const val ADD_ENTRY_SLOT_RESULT_KEY = "addEntrySlotResult"
private const val GROUP_SLOT_MEDICINE_RESULT_KEY_PREFIX = "groupSlot_"
private const val MEDICATION_GROUP_EDITOR_SOURCE_ARG = "source"
private const val MEDICATION_GROUP_EDITOR_SOURCE_ARCHIVED_GROUPS = "archivedGroups"

internal data class MedicationLogEntrySheetRequest(
    val entryIds: List<String> = emptyList(),
    val quickLogRequest: MedicationLogEntryQuickLogRequest? = null,
    val editSnapshot: MedicationLogEntryEditSnapshot? = null,
    val patchSheet: Boolean = false,
)

internal val MedicationLogEntrySheetRequestSaver: Saver<MedicationLogEntrySheetRequest?, Any> =
    Saver(
        save = { request ->
            request?.let(::saveMedicationLogEntrySheetRequest) ?: SAVED_REQUEST_ABSENT
        },
        restore = { saved ->
            if (saved == SAVED_REQUEST_ABSENT) null else restoreMedicationLogEntrySheetRequest(saved)
        }
    )

private const val SAVED_REQUEST_ABSENT = "absent"
private const val MILESTONES_DEEP_LINK_SETTLE_TIMEOUT_MILLIS = 2_000L

private fun saveMedicationLogEntrySheetRequest(request: MedicationLogEntrySheetRequest): ArrayList<Any?> {
    return arrayListOf<Any?>(
        ArrayList(request.entryIds),
        request.quickLogRequest?.let(::saveQuickLogRequest),
        request.editSnapshot?.let(::saveEditSnapshot),
        request.patchSheet,
    )
}

@Suppress("UNCHECKED_CAST")
private fun restoreMedicationLogEntrySheetRequest(saved: Any): MedicationLogEntrySheetRequest {
    val list = saved as ArrayList<Any?>
    return MedicationLogEntrySheetRequest(
        entryIds = (list[0] as? ArrayList<String>).orEmpty().toList(),
        quickLogRequest = list[1]?.let(::restoreQuickLogRequest),
        editSnapshot = list.getOrNull(2)?.let(::restoreEditSnapshot),
        patchSheet = list.getOrNull(3) as? Boolean ?: false,
    )
}

/** The patch sheet on [record], shown at once from what the caller has while Room is read. */
private fun patchSheetRequest(
    record: MedicationLogEntry,
    groupName: String?,
    groupColorKey: MedicationGroupColorKey?,
) = MedicationLogEntrySheetRequest(
    entryIds = listOf(record.uuid.toString()),
    editSnapshot = MedicationLogEntryEditSnapshot(
        entries = listOf(record),
        sourceGroupName = groupName,
        sourceGroupColorKey = groupColorKey,
    ),
    patchSheet = true,
)

private fun MainEditEntryRequest.toMedicationLogEntryEditSnapshot(): MedicationLogEntryEditSnapshot? {
    if (snapshotEntries.isEmpty()) {
        return null
    }

    return MedicationLogEntryEditSnapshot(
        entries = snapshotEntries,
        sourceGroupName = sourceGroupName,
        sourceGroupColorKey = sourceGroupColorKey,
        sourceGroupIsArchived = sourceGroupIsArchived,
        sourceGroupPreviousScheduledFor = sourceGroupPreviousScheduledFor,
        sourceGroupNextScheduledFor = sourceGroupNextScheduledFor,
    )
}

private fun saveQuickLogRequest(request: MedicationLogEntryQuickLogRequest): ArrayList<Any?> {
    return arrayListOf(
        request.groupId.toString(),
        request.scheduleTimeUuid?.toString(),
        request.scheduledFor.toString(),
        // medicine is null for a PATCH_OFF quick-log; the Saver carries that null.
        request.medicine?.let(::saveMedicine),
        request.applicationType.name,
        saveDoseInstruction(request.doseInstruction),
        request.medicationCount,
        request.sourceGroupName,
        request.sourceGroupColorKey?.name,
        request.sourceGroupPreviousScheduledFor?.toString(),
        request.sourceGroupNextScheduledFor?.toString(),
        request.sourceGroupIsArchived,
        request.patchWearHours,
        request.isSubcutaneous,
    )
}

@Suppress("UNCHECKED_CAST")
private fun restoreQuickLogRequest(saved: Any): MedicationLogEntryQuickLogRequest {
    val list = saved as ArrayList<Any?>
    return MedicationLogEntryQuickLogRequest(
        groupId = UUID.fromString(list[0] as String),
        scheduleTimeUuid = (list[1] as? String)?.let(UUID::fromString),
        scheduledFor = LocalDateTime.parse(list[2] as String),
        medicine = list[3]?.let(::restoreMedicine),
        applicationType = MedicationApplicationType.fromStorageValue(list[4] as String),
        doseInstruction = restoreDoseInstruction(list[5]!!),
        medicationCount = list[6] as Int,
        sourceGroupName = list.getOrNull(7) as? String,
        sourceGroupColorKey = (list.getOrNull(8) as? String)?.let(::restoreMedicationGroupColorKey),
        sourceGroupPreviousScheduledFor = (list.getOrNull(9) as? String)?.let(LocalDateTime::parse),
        sourceGroupNextScheduledFor = (list.getOrNull(10) as? String)?.let(LocalDateTime::parse),
        sourceGroupIsArchived = (list.getOrNull(11) as? Boolean) ?: false,
        patchWearHours = list.getOrNull(12) as? Double,
        isSubcutaneous = list.getOrNull(13) as? Boolean,
    )
}

private fun restoreMedicationGroupColorKey(value: String): MedicationGroupColorKey? {
    return MedicationGroupColorKey.entries.firstOrNull { colorKey -> colorKey.name == value }
}

private fun saveEditSnapshot(snapshot: MedicationLogEntryEditSnapshot): ArrayList<Any?> {
    return arrayListOf(
        ArrayList(snapshot.entries.map(::saveMedicationLogEntry)),
        snapshot.sourceGroupName,
        snapshot.sourceGroupColorKey?.name,
        snapshot.sourceGroupPreviousScheduledFor?.toString(),
        snapshot.sourceGroupNextScheduledFor?.toString(),
        snapshot.sourceGroupIsArchived,
    )
}

private fun restoreEditSnapshot(saved: Any): MedicationLogEntryEditSnapshot {
    val list = saved as ArrayList<Any?>
    return MedicationLogEntryEditSnapshot(
        entries = (list[0] as? ArrayList<*>)
            .orEmpty()
            .mapNotNull { entry -> entry?.let(::restoreMedicationLogEntry) },
        sourceGroupName = list.getOrNull(1) as? String,
        sourceGroupColorKey = (list.getOrNull(2) as? String)?.let(::restoreMedicationGroupColorKey),
        sourceGroupPreviousScheduledFor = (list.getOrNull(3) as? String)?.let(LocalDateTime::parse),
        sourceGroupNextScheduledFor = (list.getOrNull(4) as? String)?.let(LocalDateTime::parse),
        sourceGroupIsArchived = (list.getOrNull(5) as? Boolean) ?: false,
    )
}

private fun saveMedicationLogEntry(entry: MedicationLogEntry): ArrayList<Any?> {
    return arrayListOf(
        entry.uuid.toString(),
        // medicine is null for a PATCH_OFF log.
        entry.medicine?.let(::saveMedicine),
        entry.category.name,
        entry.applicationType.name,
        saveDoseInstruction(entry.doseInstruction),
        entry.equivalentE2Mg,
        entry.sourceGroupUuid?.toString(),
        entry.appliedAt.toEpochMilli(),
        entry.appliedAtTimeZoneId,
        entry.scheduledFor?.toString(),
        entry.count,
        entry.scheduleTimeUuid?.toString(),
        entry.patchWearHours,
        entry.patchRemovedAt?.toEpochMilli(),
        entry.isSubcutaneous,
    )
}

@Suppress("UNCHECKED_CAST")
private fun restoreMedicationLogEntry(saved: Any): MedicationLogEntry {
    val list = saved as ArrayList<Any?>
    return MedicationLogEntry(
        uuid = UUID.fromString(list[0] as String),
        medicine = list[1]?.let(::restoreMedicine),
        category = MedicationCategory.fromStorageValue(list[2] as String),
        applicationType = MedicationApplicationType.fromStorageValue(list[3] as String),
        doseInstruction = restoreDoseInstruction(list[4]!!),
        equivalentE2Mg = list[5] as? Double,
        sourceGroupUuid = (list[6] as? String)?.let(UUID::fromString),
        appliedAt = Instant.ofEpochMilli(list[7] as Long),
        appliedAtTimeZoneId = list[8] as String,
        scheduledFor = (list[9] as? String)?.let(LocalDateTime::parse),
        count = list[10] as Int,
        scheduleTimeUuid = (list[11] as? String)?.let(UUID::fromString),
        patchWearHours = list.getOrNull(12) as? Double,
        patchRemovedAt = (list.getOrNull(13) as? Long)?.let(Instant::ofEpochMilli),
        isSubcutaneous = list.getOrNull(14) as? Boolean,
    )
}

// Serializes a Medicine for nav-arg Savers. A medicine is a finite value type;
// carrying it whole survives process death without a repository round-trip.
private fun saveMedicine(medicine: Medicine): ArrayList<Any?> {
    return arrayListOf(
        medicine.uuid.toString(),
        medicine.selection.kind.name,
        (medicine.selection as? MedicineSelection.Catalog)?.medicationKey?.name,
        (medicine.selection as? MedicineSelection.Custom)?.medicationName,
        medicine.category.name,
        savePreparation(medicine.preparation),
        medicine.displayName,
        medicine.identityKey,
        medicine.createdAt.toEpochMilli(),
        medicine.updatedAt.toEpochMilli(),
        medicine.archivedAt?.toEpochMilli(),
        medicine.stock.trackingEnabled,
        medicine.stock.unitsRemaining,
        medicine.stock.unitsLastTotal,
        medicine.stock.openContainerAmount,
        medicine.stock.warnAtDaysRemaining,
        medicine.stock.generation,
        medicine.importedFromExternalTracker,
    )
}

@Suppress("UNCHECKED_CAST")
private fun restoreMedicine(saved: Any): Medicine {
    val list = saved as ArrayList<Any?>
    val preparation = restorePreparation(list[5]!!)
    // PATCH_OFF reuses CATALOG selectionKind for storage; the preparation type
    // is the discriminator on the way back in. Mirrors MedicineEntityMappers.
    val selection = if (preparation is MedicinePreparation.PatchOff) {
        MedicineSelection.PatchOff
    } else {
        when (MedicationSelectionKind.fromStorageValue(list[1] as String)) {
            MedicationSelectionKind.CATALOG -> MedicineSelection.Catalog(
                medicationKey = MedicationKey.fromStorageValue(list[2] as String)
                    ?: error("Unknown medication key: ${list[2]}"),
            )

            MedicationSelectionKind.CUSTOM -> MedicineSelection.Custom(
                medicationName = list[3] as String,
            )
        }
    }
    return Medicine(
        uuid = UUID.fromString(list[0] as String),
        selection = selection,
        category = MedicationCategory.fromStorageValue(list[4] as String),
        preparation = preparation,
        displayName = list[6] as? String,
        identityKey = list[7] as String,
        createdAt = Instant.ofEpochMilli(list[8] as Long),
        updatedAt = Instant.ofEpochMilli(list[9] as Long),
        archivedAt = (list[10] as? Long)?.let(Instant::ofEpochMilli),
        stock = restoreMedicineStock(list),
        importedFromExternalTracker = (list.getOrNull(17) as? Boolean) ?: false,
    )
}

private fun restoreMedicineStock(list: ArrayList<Any?>): MedicineStock {
    if (list.size < 17) {
        return MedicineStock()
    }
    return MedicineStock(
        trackingEnabled = list[11] as Boolean,
        unitsRemaining = list[12] as? Double,
        unitsLastTotal = list[13] as? Double,
        openContainerAmount = list[14] as? Double,
        warnAtDaysRemaining = list[15] as Int,
        generation = list[16] as Long,
    )
}

private fun savePreparation(preparation: MedicinePreparation): ArrayList<Any?> {
    return when (preparation) {
        is MedicinePreparation.Pill ->
            arrayListOf(preparation.type.name, preparation.strengthMgPerTablet)

        is MedicinePreparation.Capsule ->
            arrayListOf(preparation.type.name, preparation.strengthMgPerCapsule)

        is MedicinePreparation.InjectionSingleUseVial ->
            arrayListOf(preparation.type.name, preparation.strengthMgPerVial)

        is MedicinePreparation.InjectionMultiUseVial -> arrayListOf(
            preparation.type.name,
            preparation.concentrationMgPerMl,
            preparation.vialVolumeMl,
        )

        is MedicinePreparation.GelSachet -> arrayListOf(
            preparation.type.name,
            preparation.concentrationPercent,
            preparation.sachetWeightGrams,
        )

        is MedicinePreparation.GelContainer -> arrayListOf(
            preparation.type.name,
            preparation.concentrationPercent,
            preparation.containerWeightGrams,
        )

        is MedicinePreparation.ImportedInjection -> arrayListOf(
            preparation.type.name,
            preparation.administeredMg,
            preparation.ester.name,
        )

        is MedicinePreparation.ImportedGel -> arrayListOf(
            preparation.type.name,
            preparation.appliedEstradiolMg,
        )

        is MedicinePreparation.Patch -> when (val spec = preparation.specification) {
            is MedicinePreparation.PatchSpecification.TotalMg ->
                arrayListOf(preparation.type.name, "TOTAL", spec.valueMg)

            is MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay ->
                arrayListOf(preparation.type.name, "RATE", spec.valueMcgPerDay)
        }

        // PATCH_OFF carries no numeric fields; the type tag is the whole payload.
        is MedicinePreparation.PatchOff -> arrayListOf(preparation.type.name)
    }
}

@Suppress("UNCHECKED_CAST")
private fun restorePreparation(saved: Any): MedicinePreparation {
    val list = saved as ArrayList<Any?>
    return when (MedicinePreparationType.fromStorageValue(list[0] as String)) {
        MedicinePreparationType.PILL ->
            MedicinePreparation.Pill(strengthMgPerTablet = list[1] as Double)

        MedicinePreparationType.CAPSULE ->
            MedicinePreparation.Capsule(strengthMgPerCapsule = list[1] as Double)

        MedicinePreparationType.INJECTION_SINGLE_USE_VIAL ->
            MedicinePreparation.InjectionSingleUseVial(strengthMgPerVial = list[1] as Double)

        MedicinePreparationType.INJECTION_MULTI_USE_VIAL -> MedicinePreparation.InjectionMultiUseVial(
            concentrationMgPerMl = list[1] as Double,
            vialVolumeMl = list[2] as Double,
        )

        MedicinePreparationType.GEL_SACHET -> MedicinePreparation.GelSachet(
            concentrationPercent = list[1] as Double,
            sachetWeightGrams = list[2] as Double,
        )

        MedicinePreparationType.GEL_CONTAINER -> MedicinePreparation.GelContainer(
            concentrationPercent = list[1] as Double,
            containerWeightGrams = list[2] as Double,
        )

        MedicinePreparationType.IMPORTED_INJECTION -> MedicinePreparation.ImportedInjection(
            administeredMg = list[1] as Double,
            ester = MedicationKey.fromStorageValue(list[2] as String)
                ?: error("Unknown imported injection ester key: ${list[2]}"),
        )

        MedicinePreparationType.IMPORTED_GEL -> MedicinePreparation.ImportedGel(
            appliedEstradiolMg = list[1] as Double,
        )

        MedicinePreparationType.PATCH -> MedicinePreparation.Patch(
            specification = if (list[1] == "TOTAL") {
                MedicinePreparation.PatchSpecification.TotalMg(valueMg = list[2] as Double)
            } else {
                MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(
                    valueMcgPerDay = list[2] as Double,
                )
            },
        )

        MedicinePreparationType.PATCH_OFF -> MedicinePreparation.PatchOff
    }
}

private fun saveDoseInstruction(instruction: DoseInstruction): ArrayList<Any?> {
    return when (instruction) {
        is DoseInstruction.TabletFraction ->
            arrayListOf(instruction.kind.name, instruction.numerator, instruction.denominator)

        DoseInstruction.WholeUnit -> arrayListOf(instruction.kind.name)
        is DoseInstruction.VolumeMl -> arrayListOf(instruction.kind.name, instruction.valueMl)
        is DoseInstruction.WeightGrams ->
            arrayListOf(instruction.kind.name, instruction.valueGrams)

        DoseInstruction.Noop -> arrayListOf(instruction.kind.name)
    }
}

@Suppress("UNCHECKED_CAST")
private fun restoreDoseInstruction(saved: Any): DoseInstruction {
    val list = saved as ArrayList<Any?>
    return when (DoseInstructionKind.fromStorageValue(list[0] as String)) {
        DoseInstructionKind.TABLET_FRACTION -> DoseInstruction.TabletFraction(
            numerator = list[1] as Int,
            denominator = list[2] as Int,
        )

        DoseInstructionKind.WHOLE_UNIT -> DoseInstruction.WholeUnit
        DoseInstructionKind.VOLUME_ML -> DoseInstruction.VolumeMl(valueMl = list[1] as Double)
        DoseInstructionKind.WEIGHT_GRAMS ->
            DoseInstruction.WeightGrams(valueGrams = list[1] as Double)

        DoseInstructionKind.NOOP -> DoseInstruction.Noop
    }
}
