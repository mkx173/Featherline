package com.mkx.hrttracker.widget

import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.pk.PkConcentrationUnit
import com.mkx.hrttracker.model.pk.PkDoseMarker
import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.model.pk.PkProjectionResult
import com.mkx.hrttracker.model.settings.SettingsState
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

enum class WidgetDoseStatus { DONE, DUE_SOON, OVERDUE, UPCOMING, LOGGED_OUT_OF_WINDOW }

enum class WidgetDoseChip { LAST_NIGHT, COMING_UP }

data class WidgetDoseRow(
    val medicationName: String,
    val groupName: String,
    val colorKey: MedicationGroupColorKey?,
    val routeLabel: String,
    val doseText: String,
    val status: WidgetDoseStatus,
    val scheduledAt: LocalDateTime,
    val trailingText: String?,
    val isManualRecord: Boolean,
    /** [scheduledAt] falls in the small hours of the night it is listed under; its time shows the night owl moon. */
    val isPastMidnight: Boolean = false,
    val isFromArchivedGroup: Boolean = false,
    val contextChip: WidgetDoseChip?,
    val groupUuid: String?,
    val scheduleTimeUuid: String?,
    val medicationUuid: String? = null,
    val entryUuid: String? = null,
    /** What the row shows the dose asks for (askedText). Null in a row an older version drew. */
    val asked: String? = null,
)

data class WidgetPkDoseMarkerRecord(
    val timeH: Double,
    val concentration: Double,
    val isPlanned: Boolean,
)

data class WidgetPkProjectionRecord(
    val generatedAtEpochMillis: Long,
    val windowStartEpochMillis: Long,
    val windowEndEpochMillis: Long,
    // Always the window end now, so it changes nothing the widget renders; drop it at the next schema bump.
    val pkProjectionExpiresAtEpochMillis: Long,
    val concentrationUnit: String,
    val timeH: List<Double>,
    val concentrations: List<Double>,
    val doseMarkers: List<WidgetPkDoseMarkerRecord>,
    val hormone: String = PkHormone.ESTRADIOL.name,
) {
    fun toPkProjectionResult(
        now: LocalDateTime,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): PkProjectionResult? {
        val nowEpochMillis = now.atZone(zoneId).toInstant().toEpochMilli()
        if (nowEpochMillis >= pkProjectionExpiresAtEpochMillis) return null
        return runCatching {
            PkProjectionResult(
                windowStartEpochMillis = windowStartEpochMillis,
                windowEndEpochMillis = windowEndEpochMillis,
                concentrationUnit = PkConcentrationUnit.valueOf(concentrationUnit),
                timeH = timeH,
                concentrations = concentrations,
                doseMarkers = doseMarkers.map { marker ->
                    PkDoseMarker(
                        timeH = marker.timeH,
                        concentration = marker.concentration,
                        isPlanned = marker.isPlanned,
                    )
                },
            )
        }.getOrNull()
    }
}

data class WidgetSnapshotRecord(
    val schemaVersion: Int,
    val zoneId: String,
    /** The calendar date the rows were built for. */
    val anchorDateEpochDay: Long,
    /**
     * The medication day at 04:00 the rows were built on: a night-owl plan's rows
     * leave Today at 04:00, so a build that day's 04:00 run missed is stale too.
     */
    val fourAmAnchorDateEpochDay: Long,
    /**
     * When the rows were built. Noon and 18:00 change the sections without
     * moving either date, so the rows are stale too once the next section
     * start after it passes.
     */
    val builtAt: LocalDateTime,
    val doneCount: Int,
    val totalCount: Int,
    val manualCount: Int,
    val hasActiveGroups: Boolean,
    val hideMedicationDetails: Boolean,
    val adaptiveColorEnabled: Boolean,
    val e2DisplayUnit: String,
    // The app UI language (BCP-47 tag) captured when the snapshot was built. The
    // live-rendered widget chrome (section headers, "done" label, E2 label) resolves
    // its strings against this so it matches the medication/dose strings already baked
    // into the snapshot. Persisted so the chrome renders from the snapshot alone, in the
    // language it was built in.
    val appLanguageTag: String,
    val doseRows: List<WidgetDoseRow>,
    val pkProjection: WidgetPkProjectionRecord?,
    /**
     * The Home data's `generatedAtEpochMillis` the rows were built from: the 15-minute
     * worker rewrites a record whose stamp isn't the current state's. Null when
     * unknown (a record from before the field), which never matches.
     */
    val sourceGeneratedAtEpochMillis: Long? = null,
    val hormone: String = PkHormone.ESTRADIOL.name,
    /**
     * The settings the record was built from ([widgetSettingsKey]): the 15-minute worker rewrites
     * one built from others. Null when unknown, as [sourceGeneratedAtEpochMillis] is.
     */
    val settingsKey: String? = null,
)

/** What the widget's record is built from in Settings: it is rewritten when any of them changes. */
internal fun SettingsState.widgetSettings(): List<Any> = listOf(
    hideMedicationDetails,
    adaptiveColorEnabled,
    homeE2DisplayUnit,
    homeTDisplayUnit,
    hrtMode,
    appLanguageOption,
    showArchivedGroupRecords,
)

/** [widgetSettings] and the phone's 12- or 24-hour clock, as [WidgetSnapshotRecord.settingsKey] keeps them. */
internal fun widgetSettingsKey(settings: SettingsState, uses24HourFormat: Boolean): String =
    (settings.widgetSettings() + uses24HourFormat).joinToString()
