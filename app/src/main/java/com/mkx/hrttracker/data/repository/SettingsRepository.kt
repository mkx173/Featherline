package com.mkx.hrttracker.data.repository

import android.content.Context
import androidx.core.os.LocaleListCompat
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.mkx.hrttracker.data.local.DATABASE_NAME
import com.mkx.hrttracker.model.bloodtest.AllowedAnalyteUnit
import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.bloodtest.BloodTestCatalog
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.home.HomeCardLayout
import com.mkx.hrttracker.model.home.HomeCardType
import com.mkx.hrttracker.model.medication.MedicineStockState
import com.mkx.hrttracker.model.pk.HomeE2ChartWindowOption
import com.mkx.hrttracker.model.settings.AppLanguageOption
import com.mkx.hrttracker.model.settings.AppLockGracePeriodOption
import com.mkx.hrttracker.model.settings.DEFAULT_REMINDER_SNOOZE_MINUTES
import com.mkx.hrttracker.model.settings.DarkModeOption
import com.mkx.hrttracker.model.settings.DoseAlarmSettings
import com.mkx.hrttracker.model.settings.DoseAlarmVibrationPattern
import com.mkx.hrttracker.model.settings.FirstDayOfWeekOption
import com.mkx.hrttracker.model.settings.REMINDER_SNOOZE_MINUTES
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.model.settings.SecuritySettingsState
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import com.mkx.hrttracker.util.AppLockSecurityManager
import com.mkx.hrttracker.util.appLanguageLocale
import com.mkx.hrttracker.util.appLocales
import com.mkx.hrttracker.util.setAppLocales
import com.mkx.hrttracker.util.systemAppLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SECURITY_SETTINGS_RETRY_DELAY_MILLIS = 1_000L
private const val SETTINGS_READ_RETRY_DELAY_MILLIS = 1_000L
private const val TAG = "SettingsRepository"

private val hideScreenContentKey = booleanPreferencesKey("hide_screen_content")
private val screenLockProtectionKey = booleanPreferencesKey("screen_lock_protection")
private val onboardingCompletedKey = booleanPreferencesKey("onboarding_completed")

/**
 * What a settings file that can't be parsed is replaced with. Over an existing database the
 * replacement has Hide screen content on, and the app lock on when the phone can unlock it: the
 * lock uses the phone's own credential, so turning it on loses nothing. On a phone with none it
 * stays off, as Settings won't turn it on there; the user couldn't get in. Onboarding counts as
 * done, so the user isn't walked through setup again over their data, and its first frame doesn't
 * store reminders off. Everything else comes back as defaults.
 */
internal fun settingsCorruptionHandler(
    databaseExists: () -> Boolean,
    appLockCanAuthenticate: () -> Boolean,
) = ReplaceFileCorruptionHandler {
    if (databaseExists()) {
        preferencesOf(
            screenLockProtectionKey to appLockCanAuthenticate(),
            hideScreenContentKey to true,
            // ponytail: the database file exists from the first launch, so a corruption before
            // onboarding first finished would skip its disclaimer too. It needs a parse failure
            // of a file seconds old.
            onboardingCompletedKey to true,
        )
    } else {
        emptyPreferences()
    }
}

// One store per process for the file, as preferencesDataStore's delegate keeps it; built here
// because the corruption handler needs the Context to find the database.
@Volatile
private var settingsDataStore: DataStore<Preferences>? = null
private val settingsDataStoreLock = Any()

private val Context.dataStore: DataStore<Preferences>
    get() = settingsDataStore ?: synchronized(settingsDataStoreLock) {
        settingsDataStore ?: applicationContext.let { app ->
            PreferenceDataStoreFactory.create(
                corruptionHandler = settingsCorruptionHandler(
                    databaseExists = { app.getDatabasePath(DATABASE_NAME).exists() },
                    // The check App Lock and Settings use.
                    appLockCanAuthenticate = {
                        // A throw here would fail every start with the file still corrupt.
                        runCatching { AppLockSecurityManager(app).availabilityErrorMessageRes() == null }
                            .getOrDefault(false)
                    },
                ),
                scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                produceFile = { app.preferencesDataStoreFile("settings") },
            )
        }.also { settingsDataStore = it }
    }

@Singleton
class SettingsRepository internal constructor(
    private val preferencesDataStore: DataStore<Preferences>,
    private val diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
    ) : this(context.dataStore, diagnosticsLogger)

    private val repositoryScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val appLockGracePeriodKey = stringPreferencesKey("app_lock_grace_period")
    private val calibrationDefaultUnitKeys = BloodAnalyteKey.entries.associateWith { analyteKey ->
        stringPreferencesKey("calibration_default_unit_${analyteKey.storageValue}")
    }
    private val homeE2DisplayUnitKey = stringPreferencesKey("home_e2_display_unit")
    private val homeE2ChartWindowKey = stringPreferencesKey("home_e2_chart_window")
    private val darkModeKey = stringPreferencesKey("dark_mode")
    private val adaptiveColorKey = booleanPreferencesKey("adaptive_color")
    private val pureBlackKey = booleanPreferencesKey("pure_black")
    private val hazeBlurKey = booleanPreferencesKey("haze_blur")
    private val classicNavigationBarKey = booleanPreferencesKey("classic_navigation_bar")
    private val remindersEnabledKey = booleanPreferencesKey("reminders_enabled")
    private val reminderRepeatCountKey = intPreferencesKey("reminder_repeat_count")
    private val reminderRepeatLastCountKey = intPreferencesKey("reminder_repeat_last_count")
    private val reminderRepeatIntervalKey = intPreferencesKey("reminder_repeat_interval_minutes")
    private val reminderSnoozeMinutesKey = intPreferencesKey("reminder_snooze_minutes")
    private val doseAlarmEnabledKey = booleanPreferencesKey("dose_alarm_enabled")
    private val doseAlarmSoundEnabledKey = booleanPreferencesKey("dose_alarm_sound_enabled")
    private val doseAlarmSoundUriKey = stringPreferencesKey("dose_alarm_sound_uri")
    private val doseAlarmVibrationEnabledKey = booleanPreferencesKey("dose_alarm_vibration_enabled")
    private val doseAlarmVibrationPatternKey = stringPreferencesKey("dose_alarm_vibration_pattern")
    private val doseAlarmRingSecondsKey = intPreferencesKey("dose_alarm_ring_seconds")
    private val doseAlarmExcludedGroupsKey = stringSetPreferencesKey("dose_alarm_excluded_groups")
    private val healthConnectWeightSyncEnabledKey =
        booleanPreferencesKey("health_connect_weight_sync_enabled")
    private val showArchivedGroupRecordsKey = booleanPreferencesKey("show_archived_group_records")
    private val hideReferenceRangesKey = booleanPreferencesKey("hide_reference_ranges")
    private val pkCalibrationIntroSeenKey = booleanPreferencesKey("pk_calibration_intro_seen")
    private val homeLowStockSectionExpandedKey =
        booleanPreferencesKey("home_low_stock_section_expanded")
    private val homeLowStockAcknowledgedWarningStatesKey =
        stringSetPreferencesKey("home_low_stock_acknowledged_warning_states")
    private val homeCardOrderKey = stringPreferencesKey("home_card_order")
    private val homeCardHiddenKey = stringSetPreferencesKey("home_card_hidden")
    private val stockNudgeEnabledKey = booleanPreferencesKey("stock_nudge_enabled")
    private val stockNudgeDismissCountKey = intPreferencesKey("stock_nudge_dismiss_count")
    private val stockNudgeUserEnabledKey = booleanPreferencesKey("stock_nudge_user_enabled")
    private val lastSeenTimeZoneIdKey = stringPreferencesKey("last_seen_time_zone_id")
    private val hideMedicationDetailsKey = booleanPreferencesKey("hide_medication_details")
    private val widgetContentScaleKey = floatPreferencesKey("widget_content_scale")
    private val widgetBackgroundAlphaKey = floatPreferencesKey("widget_background_alpha")
    private val widgetDarkModeKey = stringPreferencesKey("widget_dark_mode")
    private val groupNameCounterKey = intPreferencesKey("group_name_counter")
    private val firstDayOfWeekKey = stringPreferencesKey("first_day_of_week")
    // The language last shown: the chosen tags, or the phone's language mapped when following it.
    // Only the next start reads it, to tell whether the language changed while the app was closed.
    private val appLanguageTagKey = stringPreferencesKey("app_language_tag")

    private data class AppLanguage(val shown: AppLanguageOption, val followsSystem: Boolean)

    // appLocales() knows the choice with or without an activity, on every API level.
    private val appLanguage = MutableStateFlow(
        AppLanguage(
            shown = AppLanguageOption.fromLocale(appLanguageLocale()),
            followsSystem = appLocales().isEmpty,
        )
    )

    /** The language shown. */
    val shownAppLanguage: Flow<AppLanguageOption> = appLanguage.map { it.shown }

    // From settingsState's first read, started at construction (Application.onCreate), before
    // the activity's first refresh stores this run's language. A failed read is retried, so
    // this waits for the first one that succeeds.
    private val lastRunAppLanguageTagRead = CompletableDeferred<String?>()

    // The language tag last stored in this process, which a read never overwrites.
    @Volatile
    private var requestedAppLanguageTag: String? = null
    private val appLanguageStoreLock = Any()

    private fun activeDataStore(): DataStore<Preferences> = preferencesDataStore

    // A failed read (an IOException: low memory, EBUSY during fsync) is retried, never shown as
    // defaults: those would say onboarding isn't done and, through settingsState, which shares
    // its first collection for the process, would stay on screen after the disk reads again.
    private val storedPreferences: Flow<Preferences> = flow {
        emitAll(activeDataStore().data)
    }.retryWhen { cause, _ ->
        if (cause !is IOException) return@retryWhen false
        diagnosticsLogger.warning(TAG, "settings_read_failed_retrying", cause)
        // ponytail: fixed delay, as securitySettingsState's
        delay(SETTINGS_READ_RETRY_DELAY_MILLIS)
        true
    }

    val onboardingCompleted: Flow<Boolean> = storedPreferences
        .map { it[onboardingCompletedKey] ?: false }
        .distinctUntilChanged()

    /** Whether the lab-adjustment intro sheet has been shown on the calibration screen. */
    val pkCalibrationIntroSeen: Flow<Boolean> = storedPreferences
        .map { it[pkCalibrationIntroSeenKey] ?: false }
        .distinctUntilChanged()

    val homeLowStockSectionExpandedFlow: Flow<Boolean> = storedPreferences
        .map { it[homeLowStockSectionExpandedKey] ?: true }
        .distinctUntilChanged()

    val homeCardLayoutFlow: Flow<HomeCardLayout> = storedPreferences
        .map { preferences ->
            val orderNames = preferences[homeCardOrderKey]
                ?.split(",")
                ?.filter { it.isNotEmpty() }
                ?: emptyList()
            HomeCardLayout.decode(orderNames, preferences[homeCardHiddenKey].orEmpty())
        }
        .distinctUntilChanged()

    val homeLowStockAcknowledgedWarningStatesFlow: Flow<Map<String, MedicineStockState>> =
        storedPreferences
            .map { preferences ->
                decodeHomeLowStockAcknowledgedWarningStates(
                    preferences[homeLowStockAcknowledgedWarningStatesKey].orEmpty()
                )
            }
            .distinctUntilChanged()

    val stockNudgeEnabledFlow: Flow<Boolean> = storedPreferences
        .map { it[stockNudgeEnabledKey] ?: true }
        .distinctUntilChanged()

    // True once the user has explicitly switched the nudge on via the menu
    // toggle. While set, [recordStockNudgeDismissal] never auto-disables: a
    // voluntary opt-in outranks the dismiss-threshold policy. Persisted and
    // carried through backup/restore so the choice survives across devices.
    val stockNudgeUserEnabledFlow: Flow<Boolean> = storedPreferences
        .map { it[stockNudgeUserEnabledKey] ?: false }
        .distinctUntilChanged()

    // Raw DataStore-backed flow that intentionally bypasses [settingsState]'s
    // eager `initialValue` so consumers can distinguish the persisted option
    // from the SEVEN_DAYS placeholder used while DataStore is still loading.
    // Required by HomeSnapshotRepository's worker, which publishes the option
    // with the E2 inputs, and by HomeRepository's snapshot and Room paths.
    val homeE2ChartWindowOptionFlow: Flow<HomeE2ChartWindowOption> = storedPreferences
        .map { preferences ->
            HomeE2ChartWindowOption.fromStorageValue(preferences[homeE2ChartWindowKey])
        }
        .distinctUntilChanged()

    val homeE2DisplayUnitFlow: Flow<AllowedAnalyteUnit> = storedPreferences
        .map { preferences -> resolveHomeE2DisplayUnit(preferences[homeE2DisplayUnitKey]) }
        .distinctUntilChanged()

    val settingsState: StateFlow<SettingsState> = combine(
        storedPreferences.map { preferences ->
            // Once read, the language this run starts in is stored for the next start, also in a
            // process no activity attaches to: one an alarm woke after the language changed
            // reposts once, not at every start until the app is opened.
            if (lastRunAppLanguageTagRead.complete(preferences[appLanguageTagKey])) {
                storeStartAppLanguage()
            }
            preferencesToStoredSettingsState(preferences)
        },
        appLanguage
    ) { storedSettingsState, currentAppLanguage ->
        storedSettingsState.withAppLanguage(currentAppLanguage)
    }
        .stateIn(
            scope = repositoryScope,
            started = SharingStarted.Eagerly,
            initialValue = SettingsState().withAppLanguage(appLanguage.value)
        )

    private fun SettingsState.withAppLanguage(language: AppLanguage) = copy(
        appLanguageOption = language.shown,
        appLanguageFollowsSystem = language.followsSystem,
    )

    // The lock and hide-content settings bypass [storedPreferences] and [settingsState]: the
    // first only waits through a failed read, the second starts from defaults (lock off,
    // content visible). Here a failed read is reported as Error, so the app lock can fail
    // closed, and is retried. Cold: each collector runs its own reads.
    val securitySettingsState: Flow<SecuritySettingsState> = activeDataStore().data
        .map<Preferences, SecuritySettingsState> { preferences ->
            val stored = preferencesToStoredSettingsState(preferences)
            SecuritySettingsState.Loaded(
                screenLockProtectionEnabled = stored.screenLockProtectionEnabled,
                appLockGracePeriodOption = stored.appLockGracePeriodOption,
                hideScreenContentEnabled = stored.hideScreenContentEnabled,
            )
        }
        .retryWhen { cause, _ ->
            if (cause !is IOException) return@retryWhen false
            emit(SecuritySettingsState.Error)
            // ponytail: fixed delay, add backoff if a persistently failing disk shows up in logs
            delay(SECURITY_SETTINGS_RETRY_DELAY_MILLIS)
            true
        }

    suspend fun getCurrentSettings(): SettingsState {
        val preferences = activeDataStore().data.first()
        return preferencesToStoredSettingsState(preferences).withAppLanguage(appLanguage.value)
    }

    /** The app language tag the last run stored, or null if none was; waits for a read to succeed. */
    suspend fun lastRunAppLanguageTag(): String? = lastRunAppLanguageTagRead.await()

    /**
     * The app language for text posted outside an activity, mapped to a supported one as the
     * screens show it (the application context's own may be another): the chosen one, or the
     * phone's.
     */
    fun appLanguageTag(): String = appLanguageLocale().toLanguageTag()

    suspend fun setDarkModeOption(option: DarkModeOption) {
        activeDataStore().edit { preferences ->
            preferences[darkModeKey] = option.name
        }
    }

    suspend fun setAdaptiveColorEnabled(enabled: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[adaptiveColorKey] = enabled
        }
    }

    suspend fun setPureBlackEnabled(enabled: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[pureBlackKey] = enabled
        }
    }

    suspend fun setHazeBlurEnabled(enabled: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[hazeBlurKey] = enabled
        }
    }

    suspend fun setClassicNavigationBarEnabled(enabled: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[classicNavigationBarKey] = enabled
        }
    }

    suspend fun setCalibrationDefaultUnit(choice: AllowedAnalyteUnit) {
        activeDataStore().edit { preferences ->
            val key = calibrationDefaultUnitKeys.getValue(choice.analyte)
            if (choice.unit == BloodTestCatalog.canonicalUnitFor(choice.analyte)) {
                preferences.remove(key)
            } else {
                preferences[key] = choice.unit.storageValue
            }
        }
    }

    suspend fun setHomeE2DisplayUnit(choice: AllowedAnalyteUnit) {
        require(choice.analyte == BloodAnalyteKey.E2) {
            "Home E2 display unit must reference analyte E2; got ${choice.analyte.storageValue}."
        }

        activeDataStore().edit { preferences ->
            if (choice.unit == BloodTestCatalog.canonicalUnitFor(BloodAnalyteKey.E2)) {
                preferences.remove(homeE2DisplayUnitKey)
            } else {
                preferences[homeE2DisplayUnitKey] = choice.unit.storageValue
            }
        }
    }

    suspend fun setHomeE2ChartWindowOption(option: HomeE2ChartWindowOption) {
        activeDataStore().edit { preferences ->
            if (option == HomeE2ChartWindowOption.SEVEN_DAYS) {
                preferences.remove(homeE2ChartWindowKey)
            } else {
                preferences[homeE2ChartWindowKey] = option.name
            }
        }
    }

    suspend fun setHomeLowStockSectionFoldState(
        expanded: Boolean,
        acknowledgedWarningStates: Map<String, MedicineStockState> = emptyMap(),
    ) {
        activeDataStore().edit { preferences ->
            preferences[homeLowStockSectionExpandedKey] = expanded
            val encodedWarningStates = encodeHomeLowStockAcknowledgedWarningStates(
                acknowledgedWarningStates
            )
            if (encodedWarningStates.isEmpty()) {
                preferences.remove(homeLowStockAcknowledgedWarningStatesKey)
            } else {
                preferences[homeLowStockAcknowledgedWarningStatesKey] = encodedWarningStates
            }
        }
    }

    suspend fun setHomeCardLayout(order: List<HomeCardType>, hidden: Set<HomeCardType>) {
        activeDataStore().edit { preferences ->
            preferences[homeCardOrderKey] = order.joinToString(",") { it.name }
            preferences[homeCardHiddenKey] = hidden.map { it.name }.toSet()
        }
    }

    suspend fun clearHomeLowStockAcknowledgedWarningStates() {
        activeDataStore().edit { preferences ->
            preferences.remove(homeLowStockAcknowledgedWarningStatesKey)
        }
    }

    suspend fun setStockNudgeEnabled(enabled: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[stockNudgeEnabledKey] = enabled
            if (enabled) {
                preferences.remove(stockNudgeDismissCountKey)
                // Switching the nudge on via the menu is a voluntary opt-in;
                // record it so the dismiss-threshold policy stops auto-disabling
                // it. Sticky once set — re-asserted on every enable, untouched on
                // disable (it's moot while the nudge is off).
                preferences[stockNudgeUserEnabledKey] = true
            }
        }
    }

    /**
     * Atomically records an explicit nudge dismissal and, when the running count
     * reaches [dismissLimit], disables the nudge in the same edit. Returns true iff
     * this dismissal crossed the threshold (just disabled the nudge), so the caller
     * can fire a one-shot notice. Combining both writes in a single edit avoids a
     * torn state — count persisted but the disable lost to process death — which
     * would otherwise leave the nudge unable to ever auto-disable.
     *
     * Once the user has voluntarily enabled the nudge ([stockNudgeUserEnabledKey]),
     * the threshold policy is suppressed entirely: the dismissal is a no-op here
     * (the caller still hides the current nudge), and it can never auto-disable.
     */
    suspend fun recordStockNudgeDismissal(dismissLimit: Int): Boolean {
        var justDisabled = false
        activeDataStore().edit { preferences ->
            if (preferences[stockNudgeUserEnabledKey] == true) return@edit
            val next = (preferences[stockNudgeDismissCountKey] ?: 0) + 1
            preferences[stockNudgeDismissCountKey] = next
            if (next == dismissLimit) {
                preferences[stockNudgeEnabledKey] = false
                justDisabled = true
            }
        }
        return justDisabled
    }

    suspend fun setRemindersEnabled(enabled: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[remindersEnabledKey] = enabled
        }
    }

    /**
     * Turns reminders off unless [allowed] is true by the time this write runs. The check sits
     * inside the write, so a grant's own setRemindersEnabled(true) is ordered with it: that write
     * comes after this one, or this one sees the grant and leaves the switch alone.
     */
    suspend fun turnRemindersOffUnless(allowed: () -> Boolean): Boolean {
        var turnedOff = false
        activeDataStore().edit { preferences ->
            if ((preferences[remindersEnabledKey] ?: true) && !allowed()) {
                preferences[remindersEnabledKey] = false
                turnedOff = true
            }
        }
        return turnedOff
    }

    suspend fun setReminderRepeats(repeats: ReminderRepeats) {
        require(repeats.isValid()) { "Unsupported reminder repeats: $repeats" }
        activeDataStore().edit { preferences ->
            preferences[reminderRepeatCountKey] = repeats.count
            preferences[reminderRepeatIntervalKey] = repeats.intervalMinutes
            if (repeats.count != 0) preferences[reminderRepeatLastCountKey] = repeats.count
        }
    }

    suspend fun setReminderSnoozeMinutes(minutes: Int) {
        require(minutes in REMINDER_SNOOZE_MINUTES) { "Unsupported snooze: $minutes" }
        activeDataStore().edit { preferences -> preferences[reminderSnoozeMinutesKey] = minutes }
    }

    /** Changes the full-screen alarm's settings from what is stored, so two quick changes both land. */
    suspend fun updateDoseAlarm(transform: (DoseAlarmSettings) -> DoseAlarmSettings) {
        activeDataStore().edit { preferences ->
            val alarm = transform(doseAlarmFrom(preferences))
            preferences[doseAlarmEnabledKey] = alarm.enabled
            preferences[doseAlarmSoundEnabledKey] = alarm.soundEnabled
            alarm.soundUri?.let { uri -> preferences[doseAlarmSoundUriKey] = uri }
                ?: preferences.remove(doseAlarmSoundUriKey)
            preferences[doseAlarmVibrationEnabledKey] = alarm.vibrationEnabled
            preferences[doseAlarmVibrationPatternKey] = alarm.vibrationPattern.name
            preferences[doseAlarmRingSecondsKey] = alarm.ringSeconds
            preferences[doseAlarmExcludedGroupsKey] = alarm.excludedGroupUuids.map(UUID::toString).toSet()
        }
    }

    private fun doseAlarmFrom(preferences: Preferences): DoseAlarmSettings = DoseAlarmSettings(
        enabled = preferences[doseAlarmEnabledKey] ?: false,
        soundEnabled = preferences[doseAlarmSoundEnabledKey] ?: false,
        soundUri = preferences[doseAlarmSoundUriKey],
        vibrationEnabled = preferences[doseAlarmVibrationEnabledKey] ?: true,
        vibrationPattern = DoseAlarmVibrationPattern.fromStorageValue(preferences[doseAlarmVibrationPatternKey]),
        ringSeconds = preferences[doseAlarmRingSecondsKey]
            ?.takeIf { it in DoseAlarmSettings.RING_SECONDS }
            ?: DoseAlarmSettings.DEFAULT_RING_SECONDS,
        excludedGroupUuids = preferences[doseAlarmExcludedGroupsKey].orEmpty()
            .mapNotNull { value -> runCatching { UUID.fromString(value) }.getOrNull() }
            .toSet(),
    )

    suspend fun setHealthConnectWeightSyncEnabled(enabled: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[healthConnectWeightSyncEnabledKey] = enabled
        }
    }

    suspend fun setShowArchivedGroupRecords(enabled: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[showArchivedGroupRecordsKey] = enabled
        }
    }

    suspend fun setHideReferenceRanges(enabled: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[hideReferenceRangesKey] = enabled
        }
    }

    suspend fun setScreenLockProtectionEnabled(enabled: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[screenLockProtectionKey] = enabled
        }
    }

    suspend fun setFirstDayOfWeekOption(option: FirstDayOfWeekOption) {
        activeDataStore().edit { preferences ->
            if (option == FirstDayOfWeekOption.FOLLOW_SYSTEM) {
                preferences.remove(firstDayOfWeekKey)
            } else {
                preferences[firstDayOfWeekKey] = option.name
            }
        }
    }

    suspend fun setAppLockGracePeriodOption(option: AppLockGracePeriodOption) {
        activeDataStore().edit { preferences ->
            preferences[appLockGracePeriodKey] = option.name
        }
    }

    suspend fun setHideScreenContentEnabled(enabled: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[hideScreenContentKey] = enabled
        }
    }

    suspend fun setHideMedicationDetails(hidden: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[hideMedicationDetailsKey] = hidden
        }
    }

    // Legacy widget-appearance keys, retained ONLY for the one-time migration into
    // WidgetAppearanceStore (WidgetAppearanceRepository.migrateFromLegacySettingsIfNeeded).
    // Returns null once the keys are gone, which ends the migration permanently.
    suspend fun readLegacyWidgetAppearance(): LegacyWidgetAppearance? {
        val preferences = activeDataStore().data.first()
        val scale = preferences[widgetContentScaleKey]
        val alpha = preferences[widgetBackgroundAlphaKey]
        val dark = preferences[widgetDarkModeKey]
        if (scale == null && alpha == null && dark == null) return null
        return LegacyWidgetAppearance(
            contentScale = scale ?: 1.0f,
            backgroundAlpha = (alpha ?: 1.0f).coerceIn(0.5f, 1.0f),
            darkMode = DarkModeOption.fromStorageValue(dark),
        )
    }

    suspend fun clearLegacyWidgetAppearanceKeys() {
        activeDataStore().edit { preferences ->
            preferences.remove(widgetContentScaleKey)
            preferences.remove(widgetBackgroundAlphaKey)
            preferences.remove(widgetDarkModeKey)
        }
    }

    suspend fun peekNextGroupNameIndex(): Int {
        return (activeDataStore().data.first()[groupNameCounterKey] ?: 0) + 1
    }

    suspend fun consumeNextGroupNameIndex(): Int {
        var result = 0
        activeDataStore().edit { preferences ->
            val next = (preferences[groupNameCounterKey] ?: 0) + 1
            preferences[groupNameCounterKey] = next
            result = next
        }
        return result
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[onboardingCompletedKey] = completed
        }
    }

    suspend fun setPkCalibrationIntroSeen(seen: Boolean) {
        activeDataStore().edit { preferences ->
            preferences[pkCalibrationIntroSeenKey] = seen
        }
    }

    suspend fun acknowledgeTimeZone(zoneId: String) {
        activeDataStore().edit { preferences ->
            preferences[lastSeenTimeZoneIdKey] = zoneId
        }
    }

    suspend fun restoreSettings(
        darkModeOption: DarkModeOption,
        adaptiveColorEnabled: Boolean,
        pureBlackEnabled: Boolean,
        hazeBlurEnabled: Boolean = true,
        remindersEnabled: Boolean,
        showArchivedGroupRecords: Boolean,
        hideReferenceRanges: Boolean,
        appLanguageOption: AppLanguageOption?,
        calibrationDefaultUnits: Set<AllowedAnalyteUnit>,
        homeE2DisplayUnit: AllowedAnalyteUnit,
        homeE2ChartWindowOption: HomeE2ChartWindowOption,
        lastSeenTimeZoneId: String? = null,
        hideMedicationDetails: Boolean = false,
        groupNameCounter: Int = 0,
        firstDayOfWeekOption: FirstDayOfWeekOption = FirstDayOfWeekOption.FOLLOW_SYSTEM,
        stockNudgeEnabled: Boolean = true,
        stockNudgeUserEnabled: Boolean = false,
        homeCardLayout: HomeCardLayout = HomeCardLayout(),
        pkCalibrationIntroSeen: Boolean = false,
        // Null keeps the device's setting.
        healthConnectWeightSyncEnabled: Boolean? = null,
        classicNavigationBarEnabled: Boolean = false,
        // Null keeps the device's setting, as from a backup made before repeats.
        reminderRepeats: ReminderRepeats? = null,
    ) {
        require(homeE2DisplayUnit.analyte == BloodAnalyteKey.E2) {
            "Home E2 display unit must reference analyte E2; got ${homeE2DisplayUnit.analyte.storageValue}."
        }

        activeDataStore().edit { preferences ->
            preferences[darkModeKey] = darkModeOption.name
            preferences[adaptiveColorKey] = adaptiveColorEnabled
            preferences[pureBlackKey] = pureBlackEnabled
            preferences[hazeBlurKey] = hazeBlurEnabled
            preferences[classicNavigationBarKey] = classicNavigationBarEnabled
            preferences[remindersEnabledKey] = remindersEnabled
            healthConnectWeightSyncEnabled?.let { preferences[healthConnectWeightSyncEnabledKey] = it }
            reminderRepeats?.let { repeats ->
                preferences[reminderRepeatCountKey] = repeats.count
                preferences[reminderRepeatIntervalKey] = repeats.intervalMinutes
                if (repeats.count != 0) preferences[reminderRepeatLastCountKey] = repeats.count
            }
            preferences[showArchivedGroupRecordsKey] = showArchivedGroupRecords
            preferences[hideReferenceRangesKey] = hideReferenceRanges
            // The lock, its grace period and hide screen content stay local: a backup can't loosen them.
            // Onboarding stays local too: a backup made before it finished would show it again.
            preferences[pkCalibrationIntroSeenKey] = pkCalibrationIntroSeen

            calibrationDefaultUnitKeys.values.forEach(preferences::remove)
            calibrationDefaultUnits.forEach { choice ->
                if (choice.unit != BloodTestCatalog.canonicalUnitFor(choice.analyte)) {
                    preferences[calibrationDefaultUnitKeys.getValue(choice.analyte)] =
                        choice.unit.storageValue
                }
            }
            if (homeE2DisplayUnit.unit == BloodTestCatalog.canonicalUnitFor(BloodAnalyteKey.E2)) {
                preferences.remove(homeE2DisplayUnitKey)
            } else {
                preferences[homeE2DisplayUnitKey] = homeE2DisplayUnit.unit.storageValue
            }

            if (homeE2ChartWindowOption == HomeE2ChartWindowOption.SEVEN_DAYS) {
                preferences.remove(homeE2ChartWindowKey)
            } else {
                preferences[homeE2ChartWindowKey] = homeE2ChartWindowOption.name
            }

            if (lastSeenTimeZoneId == null) {
                preferences.remove(lastSeenTimeZoneIdKey)
            } else {
                preferences[lastSeenTimeZoneIdKey] = lastSeenTimeZoneId
            }

            preferences[hideMedicationDetailsKey] = hideMedicationDetails
            preferences[groupNameCounterKey] = groupNameCounter

            if (firstDayOfWeekOption == FirstDayOfWeekOption.FOLLOW_SYSTEM) {
                preferences.remove(firstDayOfWeekKey)
            } else {
                preferences[firstDayOfWeekKey] = firstDayOfWeekOption.name
            }
            preferences[stockNudgeEnabledKey] = stockNudgeEnabled
            preferences[stockNudgeUserEnabledKey] = stockNudgeUserEnabled
            preferences.remove(stockNudgeDismissCountKey)

            preferences.remove(homeLowStockAcknowledgedWarningStatesKey)

            preferences[homeCardOrderKey] = homeCardLayout.order.joinToString(",") { it.name }
            preferences[homeCardHiddenKey] = homeCardLayout.hidden.map { it.name }.toSet()
            preferences[appLanguageTagKey] = (appLanguageOption ?: systemAppLanguage()).languageTag
        }

        // setApplicationLocales must be called on the main thread; restore runs on IO.
        withContext(Dispatchers.Main) { setAppLanguageOption(appLanguageOption) }
    }

    /** Sets the app language, or with null clears it to follow the phone's. */
    fun setAppLanguageOption(option: AppLanguageOption?) {
        val shown = option ?: systemAppLanguage()
        appLanguage.value = AppLanguage(shown, followsSystem = option == null)
        // Number formatters (e.g. medicationDoseText) read Locale.getDefault() directly,
        // so syncing it here keeps formatted doses aligned with the UI language.
        Locale.setDefault(Locale.forLanguageTag(shown.languageTag))
        setAppLocales(
            option?.let { LocaleListCompat.forLanguageTags(it.languageTag) }
                ?: LocaleListCompat.getEmptyLocaleList()
        )
        storeAppLanguage(shown.languageTag)
    }

    /**
     * Reads the app language back ([appLocales]): an empty list follows the system, whichever
     * screen emptied it (the picker, or "System default" in Android's per-app setting).
     */
    fun refreshAppLanguageOption() {
        val chosen = appLocales()
            .takeUnless(LocaleListCompat::isEmpty)?.toLanguageTags()
        val shown = AppLanguageOption.fromLocale(appLanguageLocale())
        appLanguage.value = AppLanguage(shown, followsSystem = chosen == null)
        // Also stores one chosen before the tag was kept or in Android's setting, and when
        // following the system the language it resolves to, which the next start compares with.
        storeAppLanguage(chosen ?: shown.languageTag)
    }

    // Unless this run has stored one already. Only stores: run off the main thread, a read here
    // could overwrite the language a picker tap set meanwhile.
    private fun storeStartAppLanguage() = synchronized(appLanguageStoreLock) {
        if (requestedAppLanguageTag == null) storeAppLanguage(appLanguage.value.shown.languageTag)
    }

    private fun storeAppLanguage(tag: String) {
        synchronized(appLanguageStoreLock) { requestedAppLanguageTag = tag }
        repositoryScope.launch {
            try {
                // Not before the last run's tag is read: settingsState's first read may come
                // after this write, and would then take this run's tag for the last one.
                lastRunAppLanguageTagRead.await()
                // The latest one asked for, not this call's: of quick changes, the write that
                // runs last stores the last one. DataStore skips a write that changes nothing.
                activeDataStore().edit { preferences ->
                    requestedAppLanguageTag?.let { latest -> preferences[appLanguageTagKey] = latest }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Read back only by the next start; the next change or app start writes it.
                diagnosticsLogger.warning(TAG, "app_language_tag_store_failed tag=$tag", error)
            }
        }
    }

    private fun preferencesToStoredSettingsState(preferences: Preferences): SettingsState {
        return SettingsState(
            darkModeOption = DarkModeOption.fromStorageValue(preferences[darkModeKey]),
            adaptiveColorEnabled = preferences[adaptiveColorKey] ?: true,
            pureBlackEnabled = preferences[pureBlackKey] ?: false,
            hazeBlurEnabled = preferences[hazeBlurKey] ?: true,
            classicNavigationBarEnabled = preferences[classicNavigationBarKey] ?: false,
            calibrationDefaultUnits = BloodAnalyteKey.entries.mapNotNull { analyteKey ->
                preferences[calibrationDefaultUnitKeys.getValue(analyteKey)]
                    ?.let(BloodUnitKey::fromStorageValue)
                    ?.takeIf { unit -> BloodTestCatalog.isUnitAllowed(analyteKey, unit) }
                    ?.let { unit -> analyteKey to unit }
            }.toMap(),
            homeE2DisplayUnit = resolveHomeE2DisplayUnit(preferences[homeE2DisplayUnitKey]).unit,
            homeE2ChartWindowOption = HomeE2ChartWindowOption
                .fromStorageValue(preferences[homeE2ChartWindowKey]),
            remindersEnabled = preferences[remindersEnabledKey] ?: true,
            reminderRepeats = ReminderRepeats(
                count = preferences[reminderRepeatCountKey] ?: ReminderRepeats.DEFAULT_COUNT,
                intervalMinutes = preferences[reminderRepeatIntervalKey]
                    ?: ReminderRepeats.DEFAULT_INTERVAL_MINUTES,
            ).withShortIntervalRaised().takeIf(ReminderRepeats::isValid) ?: ReminderRepeats(),
            // Unset before this key existed: the count itself if repeats are on.
            reminderRepeatLastCount = (
                preferences[reminderRepeatLastCountKey]
                    ?: preferences[reminderRepeatCountKey]
                ).takeIf { it != null && it != 0 && it in ReminderRepeats.COUNTS }
                ?: ReminderRepeats.DEFAULT_COUNT,
            reminderSnoozeMinutes = preferences[reminderSnoozeMinutesKey]
                ?.takeIf { it in REMINDER_SNOOZE_MINUTES }
                ?: DEFAULT_REMINDER_SNOOZE_MINUTES,
            doseAlarm = doseAlarmFrom(preferences),
            healthConnectWeightSyncEnabled = preferences[healthConnectWeightSyncEnabledKey] ?: false,
            showArchivedGroupRecords = preferences[showArchivedGroupRecordsKey] ?: true,
            hideReferenceRanges = preferences[hideReferenceRangesKey] ?: false,
            appLockGracePeriodOption = AppLockGracePeriodOption.fromStorageValue(
                preferences[appLockGracePeriodKey]
            ),
            hideScreenContentEnabled = preferences[hideScreenContentKey] ?: false,
            screenLockProtectionEnabled = preferences[screenLockProtectionKey] ?: false,
            lastSeenTimeZoneId = preferences[lastSeenTimeZoneIdKey],
            hideMedicationDetails = preferences[hideMedicationDetailsKey] ?: false,
            groupNameCounter = preferences[groupNameCounterKey] ?: 0,
            firstDayOfWeekOption = FirstDayOfWeekOption.fromStorageValue(preferences[firstDayOfWeekKey]),
        )
    }

    private fun encodeHomeLowStockAcknowledgedWarningStates(
        acknowledgedWarningStates: Map<String, MedicineStockState>,
    ): Set<String> {
        return acknowledgedWarningStates.mapNotNull { (uuid, state) ->
            val canonicalUuid = uuid.toCanonicalUuidOrNull() ?: return@mapNotNull null
            state.takeIf { warningState -> warningState.isHomeLowStockWarningState() }
                ?.let { warningState -> "$canonicalUuid|${warningState.name}" }
        }.toSet()
    }

    private fun decodeHomeLowStockAcknowledgedWarningStates(
        encodedWarningStates: Set<String>,
    ): Map<String, MedicineStockState> {
        return encodedWarningStates.mapNotNull { encodedValue ->
            val separatorIndex = encodedValue.indexOf('|')
            if (separatorIndex <= 0 || separatorIndex == encodedValue.lastIndex) {
                return@mapNotNull null
            }
            val uuid = encodedValue
                .substring(startIndex = 0, endIndex = separatorIndex)
                .toCanonicalUuidOrNull()
                ?: return@mapNotNull null
            val state = runCatching {
                MedicineStockState.valueOf(encodedValue.substring(startIndex = separatorIndex + 1))
            }.getOrNull()
                ?.takeIf { state -> state.isHomeLowStockWarningState() }
                ?: return@mapNotNull null

            uuid to state
        }.toMap()
    }

    private fun String.toCanonicalUuidOrNull(): String? {
        return runCatching { UUID.fromString(this).toString() }.getOrNull()
    }

    private fun MedicineStockState.isHomeLowStockWarningState(): Boolean {
        return this == MedicineStockState.USER_LOW ||
                this == MedicineStockState.IMMINENT ||
                this == MedicineStockState.OUT
    }

    private fun resolveHomeE2DisplayUnit(storedValue: String?): AllowedAnalyteUnit {
        val unit = storedValue
            ?.let(BloodUnitKey::fromStorageValue)
            ?.takeIf { unit -> BloodTestCatalog.isUnitAllowed(BloodAnalyteKey.E2, unit) }
            ?: BloodTestCatalog.canonicalUnitFor(BloodAnalyteKey.E2)
        return AllowedAnalyteUnit.of(BloodAnalyteKey.E2, unit)
    }
}

data class LegacyWidgetAppearance(
    val contentScale: Float,
    val backgroundAlpha: Float,
    val darkMode: DarkModeOption,
)
