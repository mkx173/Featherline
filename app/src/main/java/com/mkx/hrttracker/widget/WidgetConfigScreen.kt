package com.mkx.hrttracker.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isFinite
import androidx.compose.ui.viewinterop.AndroidView
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.journal.PrideFlag
import com.mkx.hrttracker.model.settings.DarkModeOption
import com.mkx.hrttracker.ui.components.AppContentContainer
import com.mkx.hrttracker.ui.components.EditorSegmentedListItem
import com.mkx.hrttracker.ui.components.HazeTopAppBar
import com.mkx.hrttracker.ui.components.HrtDropdownMenu
import com.mkx.hrttracker.ui.components.HrtDropdownMenuItem
import com.mkx.hrttracker.ui.components.HrtSection
import com.mkx.hrttracker.ui.components.PageTitle
import com.mkx.hrttracker.ui.components.PreferenceSegmentedListItem
import com.mkx.hrttracker.ui.components.TopAppBarActions
import com.mkx.hrttracker.ui.components.TopAppBarButton
import com.mkx.hrttracker.ui.components.TopAppBarButtonDefaults
import com.mkx.hrttracker.ui.components.TopAppBarNavigation
import com.mkx.hrttracker.ui.components.UnsavedChangesAlert
import com.mkx.hrttracker.ui.components.appContentPaddingValuesBehindTopAppBar
import com.mkx.hrttracker.ui.components.paddingBehindTopAppBar
import com.mkx.hrttracker.ui.components.pinnedTopAppBarScrollBehavior
import com.mkx.hrttracker.ui.components.rememberPageTitleState
import com.mkx.hrttracker.ui.components.topAppBarScrollToTop
import com.mkx.hrttracker.ui.journal.AddDateSheet
import com.mkx.hrttracker.ui.journal.AnchorSelectorSheet
import com.mkx.hrttracker.ui.journal.FlagSwatch
import com.mkx.hrttracker.ui.journal.HeroBackgroundColors
import com.mkx.hrttracker.ui.journal.NoneSwatch
import com.mkx.hrttracker.ui.journal.prideFlagLabelRes
import com.mkx.hrttracker.ui.settings.labelRes
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.rememberUses24HourTimeFormat
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.conflate

// Full-screen launcher-reconfigure layout: an opaque scaffold whose "wallpaper window"
// is a transparent hole (BlendMode.Clear punch-out) showing the system wallpaper —
// supplied by windowShowWallpaper in Theme.HrtTracker.WidgetConfig — with the live
// widget preview centered in it, and the appearance controls as HrtSection rows below.
// With [editsDefault] (Settings › Widgets) it edits the default style: Back and a More menu
// (Reset to default) in the bar, no date or gradient, the window a plain plate instead of the
// wallpaper, and a swap button in it that steps the preview through each widget type.

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun WidgetConfigScreen(
    initialAppearance: WidgetAppearance,
    configType: WidgetConfigType,
    appWidgetId: Int,
    editsDefault: Boolean = false,
    snapshot: WidgetSnapshotRecord?,
    anchors: List<com.mkx.hrttracker.model.journal.TrackedDate> = emptyList(),
    initialAnchorId: String? = null,
    initialBackgroundFlag: PrideFlag? = null,
    today: java.time.LocalDate = java.time.LocalDate.now(),
    onSaveAnchor: (
        appearance: WidgetAppearance,
        anchorId: String,
        backgroundFlag: PrideFlag?,
    ) -> Unit = { _, _, _ -> },
    onAddAnchor: (
        name: String,
        icon: String,
        date: java.time.LocalDate,
        paletteKey: String?,
        pinned: Boolean,
    ) -> Unit = { _, _, _, _, _ -> },
    onSave: (WidgetAppearance) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    isSaving: Boolean = false,
    handleUnsavedChangesInternally: Boolean = true,
    onHasChangesChange: ((Boolean) -> Unit)? = null,
) {
    // On the default style the swap button steps the preview through every widget type.
    var previewType by rememberSaveable { mutableStateOf(configType) }
    val previewConfigType = if (editsDefault) previewType else configType
    val isMediumWidget = previewConfigType == WidgetConfigType.MEDIUM
    val sanitizedInitial = remember(initialAppearance) { initialAppearance.sanitized() }
    var seedHue by rememberSaveable { mutableStateOf(sanitizedInitial.seedHue) }
    var saturation by rememberSaveable {
        mutableStateOf(snapToWholePercent(sanitizedInitial.saturation))
    }
    var balance by rememberSaveable {
        mutableStateOf(snapToWholePercent(sanitizedInitial.balance))
    }
    var contentScale by rememberSaveable {
        mutableStateOf(snapToWholePercent(sanitizedInitial.contentScale))
    }
    var backgroundAlpha by rememberSaveable {
        mutableStateOf(snapToWholePercent(sanitizedInitial.backgroundAlpha))
    }
    var darkModeOption by rememberSaveable { mutableStateOf(sanitizedInitial.darkMode) }
    var isDarkModeMenuExpanded by rememberSaveable { mutableStateOf(false) }
    // The hue the system's palette would give, where the hue slider starts.
    val restingHue = remember { defaultSeedHue() }
    var isMoreMenuExpanded by rememberSaveable { mutableStateOf(false) }
    // Only the controls: nothing is saved until Save.
    val resetToDefault = {
        val default = WidgetAppearance.Default
        seedHue = default.seedHue
        saturation = default.saturation
        balance = default.balance
        contentScale = default.contentScale
        backgroundAlpha = default.backgroundAlpha
        darkModeOption = default.darkMode
    }

    // Preview-only light/dark flip, shown only while darkMode == FOLLOW_SYSTEM. Seeded
    // once from the system appearance at first composition; the saveable preserves the
    // user's flip across config changes. This NEVER touches darkModeOption / the saved
    // appearance — it only overrides the PREVIEW's resolved darkMode below.
    // Deliberately NOT isSystemInDarkTheme(): this AppCompat activity's configuration is
    // overridden by AppCompatDelegate.setDefaultNightMode() (the APP's dark-mode setting),
    // while the home-screen widget under FOLLOW_SYSTEM tracks the SYSTEM appearance —
    // which Resources.getSystem() reports unaffected by the per-activity override.
    val initialSystemDark = remember {
        Resources.getSystem().configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }
    var previewDark by rememberSaveable { mutableStateOf(initialSystemDark) }

    // ANCHOR mode only: the per-instance anchor selection (null until chosen — Save stays
    // disabled meanwhile) plus the picker-sheet plumbing. Inert/unused in MEDIUM/LARGE.
    var selectedAnchorId by rememberSaveable { mutableStateOf(initialAnchorId) }
    var isAnchorSheetOpen by rememberSaveable { mutableStateOf(false) }
    // A persisted id can be DANGLING — its anchor was deleted in-app after the widget was
    // configured — in which case this resolves to null: the selector row shows no
    // selection AND Save stays disabled (below), so a stale id can never be rewritten to
    // leave the widget stuck on its empty state.
    val selectedAnchor = resolveSelectedAnchor(anchors, selectedAnchorId)
    LaunchedEffect(configType, anchors, selectedAnchorId) {
        // Intentional for both a newly created date and one pre-existing date: when
        // there is no choice to make, select it so Save is immediately available.
        val automaticSelection = autoSelectSingleAnchorId(
            configType = configType,
            anchors = anchors,
            selectedAnchorId = selectedAnchorId,
        )
        if (automaticSelection != selectedAnchorId) {
            selectedAnchorId = automaticSelection
        }
    }
    // Gradient-flag selection (ANCHOR mode). Non-null = a pride-flag wash layered over the
    // seeded card; null = plain card. Stored by name so rememberSaveable can persist it.
    var selectedFlagName by rememberSaveable { mutableStateOf(initialBackgroundFlag?.name) }
    val selectedFlag = selectedFlagName?.let { n -> PrideFlag.entries.firstOrNull { it.name == n } }
    // Fold state for the gradient swatch grid; collapsed by default so the common case
    // (no gradient) stays one row tall.
    var isGradientExpanded by rememberSaveable { mutableStateOf(false) }

    val liveAppearance = WidgetAppearance(
        seedHue = seedHue,
        saturation = saturation,
        balance = balance,
        contentScale = contentScale,
        backgroundAlpha = backgroundAlpha,
        darkMode = darkModeOption,
    )
    // Not isSaving: Save keeps its look while it runs (blocked, not disabled), or it blinks gray.
    val canSave = configType != WidgetConfigType.ANCHOR || selectedAnchor != null
    val save: () -> Unit = {
        if (canSave && !isSaving) {
            if (configType == WidgetConfigType.ANCHOR) {
                selectedAnchor?.let { onSaveAnchor(liveAppearance, it.id, selectedFlag) }
            } else {
                onSave(liveAppearance)
            }
        }
    }
    // Unsaved: anything other than what the window opened with (the date it picks by itself,
    // the only one there is, doesn't count). Leaving then asks first, as the plan editor does.
    val hasChanges = hasWidgetConfigChanges(
        liveAppearance = liveAppearance,
        initialAppearance = sanitizedInitial,
        configType = configType,
        anchors = anchors,
        initialAnchorId = initialAnchorId,
        selectedAnchorId = selectedAnchorId,
        initialBackgroundFlag = initialBackgroundFlag,
        selectedFlagName = selectedFlagName,
    )
    if (onHasChangesChange != null) {
        SideEffect { onHasChangesChange(hasChanges) }
    }
    var isAskingToDiscard by rememberSaveable { mutableStateOf(false) }
    val leave: () -> Unit = {
        if (!isSaving) {
            if (handleUnsavedChangesInternally && hasChanges) {
                isAskingToDiscard = true
            } else {
                onCancel()
            }
        }
    }
    if (handleUnsavedChangesInternally) {
        BackHandler(enabled = hasChanges || isSaving) {
            if (!isSaving) isAskingToDiscard = true
        }
    }

    val context = LocalContext.current
    // The default style's window is a plain plate instead of the wallpaper.
    val windowPlateColor = if (editsDefault) MaterialTheme.colorScheme.surfaceContainerLow else null
    // Resolved through the same path the render itself uses, so the wallpaper window
    // can reserve the preview's final footprint on the first frame — before the first
    // async render lands — without the two sizes ever diverging.
    val referenceSizeDp = remember(previewConfigType, appWidgetId) {
        previewSizeDp(context, previewConfigType, appWidgetId)
    }
    // The default style has no widget to take a size from: every type at the size a phone
    // launcher's default grid gives it, so it has the shape it has on the home screen.
    val portraitWidthDp = LocalConfiguration.current.run { min(screenWidthDp, screenHeightDp) }
    val defaultStyleSizesDp = remember(editsDefault, portraitWidthDp) {
        if (editsDefault) {
            WidgetConfigType.entries.associateWith { defaultGridWidgetSizeDp(portraitWidthDp.toFloat(), it) }
        } else {
            emptyMap()
        }
    }
    val previewSizeOverrideDp = defaultStyleSizesDp[previewConfigType]
    val previewPlaceholderSizeDp = previewSizeOverrideDp ?: referenceSizeDp
    // The default style has no date or gradient of its own: the Timeline previews the first date, plain.
    val previewAnchor = if (editsDefault) anchors.firstOrNull() else selectedAnchor
    val previewFlag = if (editsDefault) null else selectedFlag
    // A very tall widget (e.g. a large instance on a tall layout) would otherwise scale the
    // pinned preview up until it crowds the controls out. Cap the pinned window so it never
    // exceeds a fraction of the screen; the scrolling default-style preview needs no cap.
    val maxPreviewHeightDp = if (editsDefault) {
        Dp.Infinity
    } else {
        LocalConfiguration.current.screenHeightDp.dp * PREVIEW_MAX_HEIGHT_FRACTION
    }
    // The example's times (no snapshot) read the system's 12/24-hour choice when they render:
    // a key, so changing it in system settings redraws the preview, as the app's own times do.
    val uses24HourFormat = rememberUses24HourTimeFormat()
    val previewRender by produceState<WidgetConfigPreviewRender?>(
        initialValue = null,
        // anchors is a key (not just selectedAnchorId) because this producer's closure
        // captures the RESOLVED selectedAnchor: the live anchor list can rename/delete
        // the selected anchor without its id changing, and without a restart the running
        // producer would keep rendering the stale capture even on appearance emissions.
        previewConfigType, previewSizeOverrideDp, appWidgetId, snapshot, anchors, selectedAnchorId,
        selectedFlagName, uses24HourFormat,
    ) {
        // Conflated live rendering: always render the LATEST control values, but never
        // queue more than one render. While a render is in flight, slider ticks only
        // overwrite the pending value, so a fast drag costs a few renders instead of one
        // full widget composition per tick — and no in-flight render is ever cancelled,
        // so the preview keeps updating continuously THROUGH the drag.
        // Read the state delegates INSIDE the lambda: snapshotFlow only re-emits for
        // snapshot state read in its block — a captured composition-local value would
        // freeze the preview at the first composition's appearance.
        snapshotFlow {
            WidgetAppearance(
                seedHue = seedHue,
                saturation = saturation,
                balance = balance,
                contentScale = contentScale,
                backgroundAlpha = backgroundAlpha,
                // Preview-only override: an explicit LIGHT/DARK selection renders as
                // chosen, but a FOLLOW_SYSTEM selection follows the previewDark flip so
                // the user can inspect both appearances without changing the saved value.
                darkMode = if (darkModeOption == DarkModeOption.FOLLOW_SYSTEM) {
                    if (previewDark) DarkModeOption.DARK else DarkModeOption.LIGHT
                } else {
                    darkModeOption
                },
            )
        }
            .conflate()
            .collect { appearance ->
                value = try {
                    if (previewConfigType == WidgetConfigType.ANCHOR) {
                        composeAnchorRemoteViews(
                            context = context.applicationContext,
                            appearance = appearance,
                            anchor = previewAnchor,
                            backgroundFlag = previewFlag,
                            appWidgetId = appWidgetId,
                            sizeDp = previewSizeOverrideDp,
                        )
                    } else {
                        composeWidgetPreviewRemoteViews(
                            context = context.applicationContext,
                            isMedium = isMediumWidget,
                            appearance = appearance,
                            snapshot = snapshot,
                            appWidgetId = appWidgetId,
                            sizeDp = previewSizeOverrideDp,
                        )
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // The compose helper deliberately propagates failures; for a live
                    // preview the right policy is graceful degradation — keep the last
                    // good render rather than crashing the config UI on a transient
                    // composition failure.
                    value
                }
            }
    }

    val scrollState = rememberScrollState()
    val scrollBehavior = pinnedTopAppBarScrollBehavior(
        scrollState = scrollState,
        state = rememberTopAppBarState(),
    )
    val pageTitleText = stringResource(
        if (editsDefault) R.string.settings_widget_appearance else R.string.widget_config_title,
    )
    val pageTitle = rememberPageTitleState()
    val previewSizes = if (editsDefault) defaultStyleSizesDp.values else listOf(previewPlaceholderSizeDp)
    // Back leaves without saving, as Cancel did; Save is the bar's main action.
    val barNavigation: @Composable () -> Unit = {
        TopAppBarNavigation {
            TopAppBarButton(onClick = leave) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.cancel),
                )
            }
        }
    }
    val barActions: @Composable RowScope.() -> Unit = {
        val saveAction: @Composable () -> Unit = {
            TopAppBarButton(
                onClick = save,
                enabled = canSave,
                colors = TopAppBarButtonDefaults.filledColors(),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = stringResource(R.string.save),
                )
            }
        }
        if (!editsDefault) {
            TopAppBarActions(main = saveAction)
        } else {
            TopAppBarActions(main = saveAction, more = {
                Box {
                    TopAppBarButton(
                        onClick = { isMoreMenuExpanded = true },
                        expanded = isMoreMenuExpanded,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.more_options),
                        )
                    }
                    HrtDropdownMenu(
                        expanded = isMoreMenuExpanded,
                        onDismissRequest = { isMoreMenuExpanded = false },
                        items = listOf(
                            HrtDropdownMenuItem(
                                text = stringResource(R.string.widget_config_reset_default),
                                enabled = liveAppearance != WidgetAppearance.Default,
                                onClick = resetToDefault,
                            ),
                        ),
                    )
                }
            })
        }
    }
    val previewWindow: @Composable () -> Unit = {
        // Each type at one scale in one window height (on the default style, the
        // tallest's), so the rows below stay put as the preview swaps.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val layout = previewWindowLayout(previewSizes, maxWidth, maxPreviewHeightDp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(layout.windowHeight)
                    .drawBehind {
                        drawRoundRect(
                            color = windowPlateColor ?: Color.Black,
                            cornerRadius = CornerRadius(
                                WALLPAPER_WINDOW_CORNER_DP.dp.toPx(),
                            ),
                            blendMode = if (windowPlateColor != null) {
                                BlendMode.SrcOver
                            } else {
                                BlendMode.Clear
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                WidgetPreview(
                    render = previewRender,
                    placeholderSizeDp = previewPlaceholderSizeDp,
                    scale = layout.scale,
                    shadowElevation = WIDGET_SHADOW_ELEVATION,
                    modifier = Modifier.padding(WIDGET_PREVIEW_WINDOW_INSET),
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        // 10 = window corner (28) − button radius (18): concentric.
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // The default style's swap to the next widget type.
                    if (editsDefault) {
                        FilledTonalIconButton(
                            onClick = {
                                val types = WidgetConfigType.entries
                                previewType = types[(previewType.ordinal + 1) % types.size]
                            },
                            modifier = Modifier
                                .shadow(WINDOW_BUTTON_SHADOW_ELEVATION, CircleShape)
                                .size(36.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_sync_alt),
                                contentDescription = stringResource(R.string.widget_config_preview_next),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    // Preview-only light/dark flip, only meaningful while the saved
                    // selection follows the system. The icon shows the appearance the
                    // tap switches TO: a light preview offers the moon (→ dark), a
                    // dark preview offers the sun (→ light).
                    if (darkModeOption == DarkModeOption.FOLLOW_SYSTEM) {
                        FilledTonalIconButton(
                            onClick = { previewDark = !previewDark },
                            modifier = Modifier
                                .shadow(WINDOW_BUTTON_SHADOW_ELEVATION, CircleShape)
                                .size(36.dp),
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (previewDark) {
                                        R.drawable.ic_sunny
                                    } else {
                                        R.drawable.ic_moon_stars
                                    },
                                ),
                                contentDescription = stringResource(
                                    R.string.widget_config_preview_toggle,
                                ),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    val rows: @Composable () -> Unit = {
        // The Timeline widget's own settings first, then the style every widget shares.
        if (configType == WidgetConfigType.ANCHOR) {
            HrtSection(title = stringResource(R.string.widget_anchor_description)) {
                item {
                    GradientCard(
                        flag = selectedFlag,
                        expanded = isGradientExpanded,
                        onExpandedChange = { isGradientExpanded = it },
                        onFlagChange = { selectedFlagName = it?.name },
                    )
                }
                item {
                    PreferenceSegmentedListItem(
                        title = stringResource(
                            R.string.anchor_config_row_title,
                        ),
                        // With no dates yet the row opens AddDateSheet, not the
                        // selector, so it must promise the action it performs.
                        supportingText = selectedAnchor?.name ?: stringResource(
                            if (anchors.isEmpty()) {
                                R.string.journal_add_date
                            } else {
                                R.string.anchor_config_choose
                            },
                        ),
                        onClick = { isAnchorSheetOpen = true },
                        leadingContent = {
                            RowLeadingIcon(
                                painterResource(R.drawable.ic_event),
                                size = 24.dp,
                            )
                        },
                    )
                }
            }
            // As between the Settings page's sections.
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
        }

        HrtSection(title = stringResource(R.string.settings_appearance)) {
            item {
                Box {
                    PreferenceSegmentedListItem(
                        title = stringResource(
                            R.string.settings_widget_dark_mode,
                        ),
                        supportingText = stringResource(darkModeOption.labelRes),
                        onClick = { isDarkModeMenuExpanded = true },
                        leadingContent = {
                            RowLeadingIcon(
                                painterResource(R.drawable.ic_dark_mode),
                                size = 24.dp,
                            )
                        },
                    )
                    HrtDropdownMenu(
                        expanded = isDarkModeMenuExpanded,
                        onDismissRequest = { isDarkModeMenuExpanded = false },
                        modifier = Modifier.width(IntrinsicSize.Min),
                        items = DarkModeOption.entries.map { option ->
                            HrtDropdownMenuItem(
                                text = stringResource(option.labelRes),
                                onClick = { darkModeOption = option },
                            )
                        },
                    )
                }
            }
            // On: the system's palette (seedHue null). Off: a hue of one's own,
            // picked on the slider below it, which starts where the system's is.
            item {
                AdaptiveColorCard(
                    hue = seedHue,
                    restingHue = restingHue,
                    onHueChange = { seedHue = it },
                )
            }
            item {
                SliderRow(
                    label = stringResource(
                        R.string.settings_widget_content_scale,
                    ),
                    icon = painterResource(R.drawable.ic_loupe),
                    iconSize = 18.dp,
                    value = contentScale,
                    valueRange = 0.5f..1.5f,
                    onValueChange = { contentScale = snapToWholePercent(it) },
                )
            }
            item {
                SliderRow(
                    label = stringResource(
                        R.string.settings_widget_background_opacity,
                    ),
                    icon = painterResource(R.drawable.ic_deblur),
                    iconSize = 18.dp,
                    value = backgroundAlpha,
                    valueRange = 0.5f..1f,
                    onValueChange = { backgroundAlpha = snapToWholePercent(it) },
                )
            }
            item {
                SliderRow(
                    label = stringResource(R.string.widget_config_saturation),
                    icon = painterResource(R.drawable.ic_colors),
                    iconSize = 18.dp,
                    value = saturation,
                    valueRange = 0f..1f,
                    onValueChange = { saturation = snapToWholePercent(it) },
                )
            }
            item {
                SliderRow(
                    label = stringResource(R.string.widget_config_balance),
                    icon = painterResource(R.drawable.ic_contrast_circle),
                    iconSize = 18.dp,
                    value = balance,
                    valueRange = 0f..1f,
                    onValueChange = { balance = snapToWholePercent(it) },
                    centered = true,
                )
            }
        }
    }
    // Offscreen compositing (launcher editor only) so the wallpaper window's BlendMode.Clear
    // punches a real transparent hole in the opaque background instead of painting black over it.
    // The opaque background stays full-bleed; AppContentContainer caps/centers only the body
    // on wide screens.
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (editsDefault) {
                    Modifier
                } else {
                    Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                },
            )
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (editsDefault) {
            // Settings › Widgets, as the app's other pages: the title at the top of the page,
            // handed to the bar as it scrolls under it, the preview scrolling with the rows.
            Scaffold(
                modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                containerColor = Color.Transparent,
                topBar = {
                    HazeTopAppBar(
                        modifier = Modifier.topAppBarScrollToTop(scrollBehavior, scrollState),
                        title = {
                            Text(
                                text = pageTitleText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        pageTitle = pageTitle,
                        scrollBehavior = scrollBehavior,
                        navigationIcon = barNavigation,
                        actions = barActions,
                    )
                },
            ) { innerPadding ->
                AppContentContainer(modifier = Modifier.paddingBehindTopAppBar(innerPadding)) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(scrollState)
                            .padding(appContentPaddingValuesBehindTopAppBar(innerPadding, top = 0.dp)),
                    ) {
                        PageTitle(text = pageTitleText, state = pageTitle)
                        previewWindow()
                        Spacer(modifier = Modifier.height(16.dp))
                        rows()
                    }
                }
            }
        } else {
            // The launcher's editor for one widget: the title in a plain bar and the preview
            // pinned under it, over the wallpaper, while only the rows scroll. The bottom inset
            // is the rows' last space, so they scroll to the screen's edge.
            Column(modifier = Modifier.fillMaxSize()) {
                HazeTopAppBar(
                    title = { Text(text = pageTitleText) },
                    scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(),
                    navigationIcon = barNavigation,
                    actions = barActions,
                )
                AppContentContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                            .padding(
                                start = dimensionResource(R.dimen.padding_medium),
                                top = dimensionResource(R.dimen.padding_medium),
                                end = dimensionResource(R.dimen.padding_medium),
                            ),
                    ) {
                        previewWindow()
                        Spacer(modifier = Modifier.height(16.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            rows()
                            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.padding_medium)))
                            Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
                        }
                    }
                }
            }
        }
    }

    if (handleUnsavedChangesInternally && isAskingToDiscard) {
        UnsavedChangesAlert(
            onDiscard = {
                isAskingToDiscard = false
                onCancel()
            },
            onKeepEditing = { isAskingToDiscard = false },
        )
    }

    if (isAnchorSheetOpen) {
        // Freeze the sheet type for this open session. The repository can emit the
        // newly added date before AddDateSheet finishes hiding; switching branches at
        // that point would briefly animate AnchorSelectorSheet into its place.
        val showAddSheet = remember { anchors.isEmpty() }
        if (showAddSheet) {
            AddDateSheet(
                today = today,
                anchor = null,
                initiallyPinned = true,
                onDismissRequest = { isAnchorSheetOpen = false },
                onConfirm = { name, icon, date, paletteKey, pinned ->
                    onAddAnchor(name, icon, date, paletteKey, pinned)
                },
            )
        } else {
            AnchorSelectorSheet(
                title = stringResource(R.string.anchor_config_choose),
                anchors = anchors,
                today = today,
                onDismissRequest = { isAnchorSheetOpen = false },
                onSelect = { id -> selectedAnchorId = id },
            )
        }
    }
}

// A static (non-clickable) segmented row hosting a labelled slider, matching the
// label/percentage layout of the in-app dialog but as an HrtSection row.
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SliderRow(
    label: String,
    icon: Painter,
    iconSize: Dp = 22.dp,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    // When true this is a bidirectional axis anchored at the midpoint of valueRange
    // (light balance: 0.5 in 0..1). Renders the Material 3 Expressive centered track —
    // the active indicator grows from the midpoint out to the thumb — and shows the
    // readout as a signed offset from neutral (−50..+50) instead of 0..100%. The thumb
    // still moves freely.
    centered: Boolean = false,
) {
    EditorSegmentedListItem {
        Column {
            // Bidirectional axes read as a signed offset from neutral (e.g. +30 / 0 / -20);
            // ordinary axes read as a plain percentage of the value.
            val readout = if (centered) {
                centeredOffsetReadout(value, valueRange)
            } else {
                "${(value * 100).roundToInt()}%"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowLeadingIcon(icon, size = iconSize)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = readout,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Normal,
                )
            }
            TrackSlider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                track = { sliderState ->
                    if (centered) {
                        WidgetCenteredSliderTrack(sliderState)
                    } else {
                        SliderDefaults.Track(sliderState = sliderState)
                    }
                },
            )
        }
    }
}

// A settings row whose card grows in place to show [below] under it. The title line is the row,
// laid out as PreferenceSegmentedListItem's (its padding, Material's 56dp one-line minimum, so the
// card is that row's height closed and the line holds still as it opens), and takes the row's tap:
// [rowTap] with [rowInteractions], whose ripple fills the line edge to edge and whose press rounds
// the card's corners, as a clickable row's does. [below] sits at the row's side and bottom insets.
@Composable
private fun ExpandingCard(
    expanded: Boolean,
    rowInteractions: MutableInteractionSource,
    rowTap: Modifier,
    row: @Composable RowScope.() -> Unit,
    below: @Composable () -> Unit,
) {
    val padding = ListItemDefaults.ContentPadding
    val layoutDirection = LocalLayoutDirection.current
    EditorSegmentedListItem(contentPadding = PaddingValues(0.dp), pressInteractions = rowInteractions) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ONE_LINE_ROW_HEIGHT)
                    .then(rowTap)
                    .padding(padding),
                verticalAlignment = Alignment.CenterVertically,
                content = row,
            )
            AnimatedVisibility(visible = expanded) {
                Box(
                    modifier = Modifier.padding(
                        start = padding.calculateStartPadding(layoutDirection),
                        end = padding.calculateEndPadding(layoutDirection),
                        bottom = padding.calculateBottomPadding(),
                    ),
                ) { below() }
            }
        }
    }
}

// Accent color, as a settings row with a switch: on, adaptive, the system's palette ([hue] null);
// off, a hue of one's own, on a slider the card grows to show, starting where the system's hue is.
// As SplitSwitchListItem's off row, a tap on the line ripples it and leaves the switch alone, and
// a tap on the switch presses its thumb alone. The track is the hue spectrum and the thumb takes
// the chosen colour.
@Composable
private fun AdaptiveColorCard(hue: Float?, restingHue: Float, onHueChange: (Float?) -> Unit) {
    val adaptive = hue == null
    val onAdaptiveChange = { on: Boolean -> onHueChange(if (on) null else restingHue) }
    val rowInteractions = remember { MutableInteractionSource() }
    val switchInteractions = remember { MutableInteractionSource() }
    val sliderDescription = stringResource(R.string.widget_config_seed_hue)
    // Hold the last custom hue across the collapse animation so the thumb doesn't jump to
    // restingHue while the card closes; opening custom again still starts at restingHue.
    var displayedHue by remember { mutableFloatStateOf(hue ?: restingHue) }
    if (hue != null) {
        displayedHue = hue
    }
    ExpandingCard(
        expanded = !adaptive,
        rowInteractions = rowInteractions,
        rowTap = Modifier.toggleable(
            value = adaptive,
            interactionSource = rowInteractions,
            indication = ripple(),
            role = Role.Switch,
            onValueChange = onAdaptiveChange,
        ),
        row = {
            RowLeadingIcon(painterResource(R.drawable.ic_palette), size = 22.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.widget_config_seed_hue),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Normal,
                )
                Text(
                    text = stringResource(
                        if (adaptive) R.string.widget_config_accent_adaptive else R.string.widget_config_accent_custom,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            // Its own taps, with its own press; the row's toggle above is the one stop for
            // TalkBack and the keyboard.
            Switch(
                checked = adaptive,
                onCheckedChange = onAdaptiveChange,
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .focusProperties { canFocus = false },
                interactionSource = switchInteractions,
            )
        },
        below = {
            TrackSlider(
                value = displayedHue,
                onValueChange = onHueChange,
                // Ends at 359 so the canonical mod-360 stored value round-trips to the
                // same thumb position (360 would alias to 0 and snap the handle far-left).
                valueRange = 0f..359f,
                track = { sliderState -> WidgetHueSpectrumTrack(sliderState) },
                thumbColor = hueSwatchColor(displayedHue),
                modifier = Modifier.semantics { contentDescription = sliderDescription },
            )
        },
    )
}

// The Timeline widget's gradient: the row shows the chosen flag (or none) and opens the card on
// its swatches, None and the nine flags in a centred 2×5 grid.
@Composable
private fun GradientCard(
    flag: PrideFlag?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onFlagChange: (PrideFlag?) -> Unit,
) {
    val rowInteractions = remember { MutableInteractionSource() }
    val selectionLabel = stringResource(
        flag?.let(::prideFlagLabelRes) ?: R.string.journal_hero_background_none,
    )
    val expandStateLabel = stringResource(
        if (expanded) R.string.home_low_stock_expanded_state else R.string.home_low_stock_collapsed_state,
    )
    val rowStateDescription = "$selectionLabel, $expandStateLabel"
    ExpandingCard(
        expanded = expanded,
        rowInteractions = rowInteractions,
        rowTap = Modifier
            .clickable(
                interactionSource = rowInteractions,
                indication = ripple(),
                onClick = { onExpandedChange(!expanded) },
            )
            .semantics { stateDescription = rowStateDescription },
        row = {
            RowLeadingIcon(painterResource(R.drawable.ic_format_paint), size = 24.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.widget_config_bg_gradient),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Normal,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            // Same rotating chevron as MainLowStockSection's expandable header.
            val chevronRotation by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                label = "GradientExpandChevronRotation",
            )
            GradientSelectionSwatch(flag)
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
            )
        },
        below = {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .selectableGroup(),
                maxItemsInEachRow = 5,
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NoneSwatch(selected = flag == null, onClick = { onFlagChange(null) })
                PrideFlag.entries.forEach { entry ->
                    FlagSwatch(
                        flag = entry,
                        selected = entry == flag,
                        onClick = { onFlagChange(entry) },
                    )
                }
            }
        },
    )
}

// The Gradient row's trailing "current selection" indicator: the selected flag's chromatic
// strips in a circle (same paletteSeeds as the grid's FlagSwatch so the two never diverge),
// or the None swatch's block glyph when no flag is set. Purely indicative — the row itself
// toggles the fold.
private val GradientSelectionSwatchSize = 22.dp

@Composable
private fun GradientSelectionSwatch(flag: PrideFlag?) {
    if (flag == null) {
        Box(
            modifier = Modifier
                .size(GradientSelectionSwatchSize)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_block),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(16.dp),
            )
        }
    } else {
        val strips = remember(flag) {
            HeroBackgroundColors.paletteSeeds(flag.seeds).map { Color(it) }
        }
        Row(
            modifier = Modifier
                .size(GradientSelectionSwatchSize)
                .clip(CircleShape),
        ) {
            strips.forEach { color ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(color),
                )
            }
        }
    }
}

// Mirrors SettingsScreen's SettingsLeadingIconSlot (private there) for this screen's rows.
@Composable
private fun RowLeadingIcon(painter: Painter, size: Dp) {
    Box(
        modifier = Modifier.size(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painter,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size)
        )
    }
}

// Hosts the composed RemoteViews, fully inert: intercepted touches, blocked descendant
// focus, and hidden a11y descendants, so the widget's quick-log / navigation
// PendingIntents can never fire from the preview (a touch overlay alone would still
// leak d-pad and accessibility activations). Laid out at the composed widget size and
// visually fit-scaled about its center without changing the composed widget's scale. Until
// the first render lands it reserves the placeholder footprint but draws nothing (the
// window just shows wallpaper meanwhile), so the wallpaper window is already at its
// final size on the first frame instead of blinking in with the first render.
@Composable
private fun WidgetPreview(
    render: WidgetConfigPreviewRender?,
    placeholderSizeDp: DpSize,
    modifier: Modifier = Modifier,
    // The default style's one scale for every type; else fit to the constraints.
    scale: Float? = null,
    // Lifts the widget off the preview window's plate or wallpaper.
    shadowElevation: Dp = 0.dp,
) {
    val sizeDp = render?.sizeDp ?: placeholderSizeDp
    BoxWithConstraints(modifier = modifier) {
        // Fit inside the constraints (the breathing-room inset is now this composable's outer
        // padding, so maxWidth/maxHeight already exclude it); never scale UP past the true
        // size. With the window hugging its content the height is loosely constrained — fall
        // back to a width-only fit if maxHeight is unbounded so a requiredSize child can't
        // overflow the screen.
        val widthFit = maxWidth / sizeDp.width
        val fit = scale ?: if (maxHeight.isFinite) {
            min(1f, min(widthFit, maxHeight / sizeDp.height))
        } else {
            min(1f, widthFit)
        }
        Box(
            modifier = Modifier.size(sizeDp.width * fit, sizeDp.height * fit),
            contentAlignment = Alignment.Center,
        ) {
            if (render != null) {
                val remoteViews = render.remoteViews
                // One-shot fade-in: this branch first composes when the FIRST render lands
                // (until then nothing draws inside the reserved footprint), so the alpha
                // animates 0→1 exactly once; later re-renders swap views in place at full
                // opacity.
                val appearAlpha = remember { Animatable(0f) }
                LaunchedEffect(Unit) { appearAlpha.animateTo(1f, tween()) }
                if (shadowElevation > 0.dp) {
                    OutlineShadow(
                        elevation = shadowElevation,
                        shape = RoundedCornerShape(WidgetRoundedShape.Shell.radius * fit),
                        size = DpSize(sizeDp.width * fit, sizeDp.height * fit),
                        alpha = appearAlpha.value,
                    )
                }
                AndroidView(
                    modifier = Modifier
                        .requiredSize(sizeDp.width, sizeDp.height)
                        .graphicsLayer {
                            alpha = appearAlpha.value
                            scaleX = fit
                            scaleY = fit
                        },
                    factory = { viewContext ->
                        object : FrameLayout(viewContext) {
                            override fun onInterceptTouchEvent(ev: MotionEvent?) = true
                        }.apply {
                            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                            isFocusable = false
                            importantForAccessibility =
                                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        }
                    },
                    update = { container ->
                        // Skip no-op reapplies on unrelated recompositions: only rebuild when a
                        // new RemoteViews instance arrives (every real preview change is a new
                        // instance).
                        if (container.tag !== remoteViews) {
                            container.tag = remoteViews
                            container.removeAllViews()
                            // Apply with the application context, NOT the activity context: the
                            // AppCompat activity's LayoutInflater factory would inflate ImageView
                            // as AppCompatImageView, whose setters lack @RemotableViewMethod,
                            // crashing RemoteViews actions. The launcher applies these
                            // RemoteViews with a non-AppCompat context too.
                            container.addView(
                                remoteViews.apply(container.context.applicationContext, container)
                            )
                        }
                    },
                )
            }
        }
    }
}

private fun previewSizeDp(context: Context, type: WidgetConfigType, appWidgetId: Int): DpSize =
    if (type == WidgetConfigType.ANCHOR) {
        anchorWidgetPreviewSizeDp(context, appWidgetId)
    } else {
        widgetPreviewSizeDp(context, type == WidgetConfigType.MEDIUM, appWidgetId)
    }

// A phone launcher's default grid, for the default style's preview: four columns across the
// portrait screen, fitted to the Pixel launcher (on a 427dp screen a 2×2 widget is about 186 × 208dp
// and a 2×1 about 186 × 98dp): 20dp side margins, 15dp between columns, rows 1.1 columns tall with
// 12dp between them. The spans are the targetCellWidth/Height in res/xml/hrt_widget_*_info.xml.
// ponytail: a phone's grid; a tablet launcher has more columns, so its preview comes out larger.
internal fun defaultGridWidgetSizeDp(portraitWidthDp: Float, type: WidgetConfigType): DpSize {
    val (columns, rows) = when (type) {
        WidgetConfigType.MEDIUM -> 2 to 2
        WidgetConfigType.LARGE -> 4 to 2
        WidgetConfigType.ANCHOR -> 2 to 1
    }
    val columnPitch = (portraitWidthDp - 2 * 20f + 15f) / 4
    val rowPitch = columnPitch * 1.1f
    return DpSize((columns * columnPitch - 15f).dp, (rows * rowPitch - 12f).dp)
}

internal data class PreviewWindowLayout(val scale: Float, val windowHeight: Dp)

// The preview window for widgets of [sizesDp] (the default style: every type, so the text keeps
// its size as the preview swaps; a widget's own editor: that widget): the largest scale, at most 1,
// at which every size fits the window ([windowWidth] by at most [maxWindowHeight], less the inset
// on each side), and the window as tall as the tallest.
internal fun previewWindowLayout(
    sizesDp: Collection<DpSize>,
    windowWidth: Dp,
    maxWindowHeight: Dp,
): PreviewWindowLayout {
    val inset = WIDGET_PREVIEW_WINDOW_INSET * 2
    val widest = sizesDp.maxOf { it.width }
    val tallest = sizesDp.maxOf { it.height }
    val widthScale = (windowWidth - inset) / widest
    val heightScale = if (maxWindowHeight.isFinite) {
        (maxWindowHeight - inset) / tallest
    } else {
        Float.POSITIVE_INFINITY
    }
    val scale = minOf(1f, widthScale, heightScale).coerceAtLeast(0f)
    val rawHeight = tallest * scale + inset
    val windowHeight = if (maxWindowHeight.isFinite) {
        rawHeight.coerceAtMost(maxWindowHeight).coerceAtLeast(0.dp)
    } else {
        rawHeight
    }
    return PreviewWindowLayout(scale = scale, windowHeight = windowHeight)
}

// An elevation shadow that stops at the outline: under a widget whose background is less than
// opaque, a plain shadow shows through as a darker patch. Drawn into a layer with room for the
// shadow around [size], then the shape's own area cleared.
@Composable
private fun OutlineShadow(
    elevation: Dp,
    shape: Shape,
    size: DpSize,
    alpha: Float = 1f,
) {
    val room = OUTLINE_SHADOW_ROOM
    Box(
        modifier = Modifier
            .requiredSize(size.width + room * 2, size.height + room * 2)
            .graphicsLayer {
                this.alpha = alpha
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                val inset = room.toPx()
                translate(inset, inset) {
                    val shapeSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
                    drawOutline(
                        shape.createOutline(shapeSize, layoutDirection, this),
                        Color.Black,
                        blendMode = BlendMode.Clear,
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.requiredSize(size).shadow(elevation, shape))
    }
}

// Keeps the saved value identical to the displayed "NN%" label.
private fun snapToWholePercent(value: Float): Float = (value * 100).roundToInt() / 100f

internal fun hasWidgetConfigChanges(
    liveAppearance: WidgetAppearance,
    initialAppearance: WidgetAppearance,
    configType: WidgetConfigType,
    anchors: List<com.mkx.hrttracker.model.journal.TrackedDate> = emptyList(),
    initialAnchorId: String? = null,
    selectedAnchorId: String? = null,
    initialBackgroundFlag: PrideFlag? = null,
    selectedFlagName: String? = null,
): Boolean {
    val snappedInitial = initialAppearance.sanitized().let { sanitized ->
        sanitized.copy(
            saturation = snapToWholePercent(sanitized.saturation),
            balance = snapToWholePercent(sanitized.balance),
            contentScale = snapToWholePercent(sanitized.contentScale),
            backgroundAlpha = snapToWholePercent(sanitized.backgroundAlpha),
        )
    }
    return liveAppearance != snappedInitial || (
        configType == WidgetConfigType.ANCHOR && (
            selectedAnchorId != autoSelectSingleAnchorId(configType, anchors, initialAnchorId) ||
                selectedFlagName != initialBackgroundFlag?.name
            )
        )
}

// Resolves a persisted per-widget anchor id against the currently loaded anchors. A
// dangling id (its anchor was deleted after the widget was configured) resolves to null,
// which both leaves the selector unselected and keeps Save disabled — so a stale id can
// never be rewritten to leave the widget stuck on its empty state.
internal fun resolveSelectedAnchor(
    anchors: List<com.mkx.hrttracker.model.journal.TrackedDate>,
    selectedAnchorId: String?,
): com.mkx.hrttracker.model.journal.TrackedDate? =
    anchors.firstOrNull { it.id == selectedAnchorId }

internal fun autoSelectSingleAnchorId(
    configType: WidgetConfigType,
    anchors: List<com.mkx.hrttracker.model.journal.TrackedDate>,
    selectedAnchorId: String?,
): String? =
    if (
        configType == WidgetConfigType.ANCHOR &&
        selectedAnchorId == null &&
        anchors.size == 1
    ) {
        anchors.single().id
    } else {
        selectedAnchorId
    }

private const val WALLPAPER_WINDOW_CORNER_DP = 28

// Breathing-room inset applied as the preview's outer padding, so the wallpaper window
// (which hugs this composable) stands off the fit-scaled preview on every side.
private val WIDGET_PREVIEW_WINDOW_INSET = 24.dp

// Material 3's one-line list item height (ListTokens.ItemOneLineContainerHeight), which a
// PreferenceSegmentedListItem of one line is.
private val ONE_LINE_ROW_HEIGHT = 56.dp

// The window's buttons sit over the widget and the plate or wallpaper: Material 3's elevation
// level 2, as the app's other floating labels.
private val WINDOW_BUTTON_SHADOW_ELEVATION = 3.dp

// The widget on the window's plate or wallpaper: Material 3's elevation level 1.
private val WIDGET_SHADOW_ELEVATION = 1.dp

// Room around the widget for its shadow inside OutlineShadow's layer.
private val OUTLINE_SHADOW_ROOM = 8.dp

// Upper bound on the pinned preview window as a fraction of the screen height, so a tall
// widget can't crowd out the scrolling controls beneath it. The preview still hugs its
// fitted height when shorter than this.
private const val PREVIEW_MAX_HEIGHT_FRACTION = 0.33f

// The window region renders as an empty reference-size hole here: no RemoteViews can be
// composed in inspection mode (and on-device the hole shows the wallpaper anyway).
@Preview(
    name = "Widget Config Screen",
    showBackground = true,
    widthDp = 420,
    heightDp = 920,
)
@Composable
private fun WidgetConfigScreenPreview() {
    HrtTrackerTheme(dynamicColor = false) {
        WidgetConfigScreen(
            initialAppearance = WidgetAppearance.Default.copy(backgroundAlpha = 0.8f),
            configType = WidgetConfigType.MEDIUM,
            appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID,
            snapshot = null,
            onSave = {},
            onCancel = {},
        )
    }
}
