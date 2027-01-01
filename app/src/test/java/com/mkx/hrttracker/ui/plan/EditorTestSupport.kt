package com.mkx.hrttracker.ui.plan

import java.time.LocalDateTime

/** Whether saving this draft at [now] changes the doses of a plan with a past, so from then on. */
internal fun MedicationGroupEditorUiState.changesFromNowOn(now: LocalDateTime): Boolean =
    planOnceSaved(now).let { plan -> plan != null && plan !== savedPlan }
