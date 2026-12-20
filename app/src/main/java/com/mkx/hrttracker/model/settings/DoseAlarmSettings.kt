package com.mkx.hrttracker.model.settings

import java.util.UUID

/**
 * The full-screen dose alarm: whether a dose reminder wakes the screen and shows over the lock
 * screen, and how it rings there. Off by default. It changes only how an alert is shown, never
 * when: the alerts are [ReminderRepeats]'. Kept on the device only, not in a backup: the sound is
 * this device's, and full-screen access is granted per device.
 */
data class DoseAlarmSettings(
    val enabled: Boolean = false,
    /** Ring at alarm volume, so silent mode doesn't mute it. Off, the reminder's own sound plays once. */
    val soundEnabled: Boolean = false,
    /** The sound picked to ring; null rings the device's alarm tone. */
    val soundUri: String? = null,
    val vibrationEnabled: Boolean = true,
    val vibrationPattern: DoseAlarmVibrationPattern = DoseAlarmVibrationPattern.CONTINUOUS,
    /** How long an unanswered alarm rings before it closes; one of [RING_SECONDS]. */
    val ringSeconds: Int = DEFAULT_RING_SECONDS,
    /** Plans left out. Stored as exclusions, so a new plan takes part until it is turned off. */
    val excludedGroupUuids: Set<UUID> = emptySet(),
) {
    fun appliesTo(groupUuid: UUID): Boolean = enabled && groupUuid !in excludedGroupUuids

    companion object {
        const val DEFAULT_RING_SECONDS = 60

        // Under the shortest repeat interval (15 min), so one alert's alarm is over before the next.
        val RING_SECONDS: List<Int> = listOf(30, 60, 120, 300, 600)
    }
}

enum class DoseAlarmVibrationPattern {
    /** Buzzes until the alarm is answered or times out. */
    CONTINUOUS,

    /** Three buzzes, then still. */
    THREE_PULSES;

    companion object {
        fun fromStorageValue(value: String?): DoseAlarmVibrationPattern =
            entries.firstOrNull { it.name == value } ?: CONTINUOUS
    }
}
