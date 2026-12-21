package com.mkx.hrttracker.reminder

import java.time.Duration
import java.time.Instant

// When Dose reminders' line says "Check permissions", with no platform import: the iOS app ports
// these. Exact alarm access is read live; late and missed reminders are a sticky flag, kept as the
// newest failure and the newest sign reminders work, and the newer one wins. A force stop alone is
// no failure: the alarms it wiped stay armed in the store, so one whose time passes shows as missed.

/** A reminder delivered this late, or still undelivered this long after its time, failed. */
internal val REMINDER_LATE_AFTER: Duration = Duration.ofMinutes(15)

/**
 * The newest reminder failure (late or missed) and the newest sign reminders work (one
 * delivered on time, the switch off, or Dismiss on a failure sheet), each by when it happened; null
 * before the first. And whether the user chose "Don’t remind me again": on the exact-alarm sheet,
 * or on a failure sheet, which hides every failure line, reminders' and backup's, for good.
 */
data class ReminderDeliveryHealth(
    val failedAt: Instant? = null,
    val okAt: Instant? = null,
    val exactAlarmLineHidden: Boolean = false,
    val failureLineHidden: Boolean = false,
) {
    val hasFailed: Boolean get() = failedAt != null && (okAt == null || failedAt.isAfter(okAt))

    fun failed(at: Instant) = copy(failedAt = if (failedAt == null || at.isAfter(failedAt)) at else failedAt)

    fun ok(at: Instant) = copy(okAt = if (okAt == null || at.isAfter(okAt)) at else okAt)
}

/**
 * The alarm armed for [alertAt] was delivered at [now]: late fails, on time clears, each as of
 * [alertAt]. One whose time is before [bootAt] says nothing: the phone was off.
 */
internal fun ReminderDeliveryHealth.afterDelivery(alertAt: Instant, now: Instant, bootAt: Instant): ReminderDeliveryHealth =
    when {
        alertAt.isBefore(bootAt) -> this
        Duration.between(alertAt, now) >= REMINDER_LATE_AFTER -> failed(alertAt)
        else -> ok(alertAt)
    }

/**
 * At app start: each alert still armed, with no delivery marked, [REMINDER_LATE_AFTER] past its
 * time and after [bootAt], fails as of its time (a repeat too, as for late ones). With reminders off it clears instead, so
 * a failure from while they were off never shows once on. Run again over the same alerts it
 * changes nothing: failures only move forward.
 */
internal fun ReminderDeliveryHealth.afterStart(
    remindersOn: Boolean,
    armedAlerts: Collection<Instant>,
    now: Instant,
    bootAt: Instant,
): ReminderDeliveryHealth {
    // A time after now means the clock was moved back: it counts as now, so a failure stored
    // ahead can't pin the line until then, past what turning reminders off can clear.
    val health = copy(failedAt = failedAt?.coerceAtMost(now), okAt = okAt?.coerceAtMost(now))
    if (!remindersOn) return health.ok(now)
    val missed = armedAlerts.filter { at ->
        !at.isBefore(bootAt) && Duration.between(at, now) >= REMINDER_LATE_AFTER
    }
    return missed.fold(health) { current, at -> current.failed(at) }
}

/** Why a reminder switch's line says "Check permissions", if it does. */
enum class ReminderCheck {
    NONE,

    /** Exact alarms not allowed: the row splits and its text side opens the exact-alarm sheet. */
    EXACT_ALARM,

    /** Reminders failed: the row splits and its text side opens the reminders sheet. */
    FAILED,
}

/**
 * Only while the switch is on. With both causes, the exact-alarm one: its sheet comes first.
 * Each sheet's "Don’t remind me again" hides only its own: the exact-alarm one that cause, a
 * failure sheet's every failure.
 */
internal fun reminderCheck(
    remindersOn: Boolean,
    hasExactAlarmAccess: Boolean,
    health: ReminderDeliveryHealth,
): ReminderCheck = when {
    !remindersOn -> ReminderCheck.NONE
    !hasExactAlarmAccess && !health.exactAlarmLineHidden -> ReminderCheck.EXACT_ALARM
    health.hasFailed && !health.failureLineHidden -> ReminderCheck.FAILED
    else -> ReminderCheck.NONE
}

/** Home's "didn't arrive" icon, if any: one for both failures, reminders' first. */
enum class HomeCheck { NONE, REMINDERS, BACKUP }

/**
 * Reminders failed (on, not dismissed, not hidden), else the backup's line would show
 * ([backupCheckShows]). Exact alarms alone show nothing here, and don't hide a failure.
 */
internal fun homeCheck(remindersOn: Boolean, health: ReminderDeliveryHealth, backupCheckShows: Boolean): HomeCheck = when {
    reminderCheck(remindersOn, hasExactAlarmAccess = true, health = health) == ReminderCheck.FAILED -> HomeCheck.REMINDERS
    backupCheckShows -> HomeCheck.BACKUP
    else -> HomeCheck.NONE
}
