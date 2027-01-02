package com.mkx.hrttracker.ui.journal

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.BuildConfig
import com.mkx.hrttracker.data.repository.JournalRepository
import com.mkx.hrttracker.data.repository.retryDatabaseRead
import com.mkx.hrttracker.model.journal.Note
import com.mkx.hrttracker.model.journal.TrackedDate
import com.mkx.hrttracker.util.AppTimeSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class JournalViewModel @Inject constructor(
    private val journalRepository: JournalRepository,
    private val appTimeSource: AppTimeSource,
) : ViewModel() {
    private fun today(): LocalDate = appTimeSource.currentMinute.value.toLocalDate()

    private val noteMutationError = MutableStateFlow<JournalNoteMutation?>(null)
    val noteSaves = NoteSaves()

    val uiState: StateFlow<JournalUiState> = run {
        val initialToday = today()
        val todayFlow: Flow<LocalDate> = appTimeSource.currentMinute
            .map { it.toLocalDate() }
            .distinctUntilChanged()
        val core = combine(
            journalRepository.observeTrackedDates(),
            journalRepository.observePinnedTrackedDates().retryDatabaseRead(),
            todayFlow.flatMapLatest { today ->
                // ponytail: the window's oldest row leaves the timeline at a date change even with
                // an unsaved draft open on it, which is then dropped. Keep an open or held row
                // listed until its session ends if that ever matters.
                val windowStart = recentNotesWindowStart(today)
                combine(
                    journalRepository.observeNotesOnOrAfter(windowStart),
                    journalRepository.observeNoteForDate(today),
                    journalRepository.observeNotesCountBefore(windowStart),
                ) { recent, todayNote, olderNotesCount ->
                    JournalDateUiState(
                        today = today,
                        recentNotes = recent,
                        todayNote = todayNote,
                        olderNotesCount = olderNotesCount,
                    )
                }
            },
        ) { trackedDates, pinned, dateState ->
            JournalUiState(
                isLoading = false,
                today = dateState.today,
                hasTrackedDates = trackedDates.isNotEmpty(),
                pinnedAnchors = pinned.map { it.toAnchorRowUiState(dateState.today) },
                heroNextMilestone = pinned.firstOrNull()?.let {
                    nextMilestoneUiState(it.date, dateState.today)
                },
                recentNotes = dateState.recentNotes,
                todayNote = dateState.todayNote,
                olderNotesCount = dateState.olderNotesCount,
            )
        }
        combine(core, noteMutationError) { state, error ->
            state.copy(noteMutationError = error)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            // Seed the first frame from the repository's warm caches (loaded at
            // app start) so an already-ready database renders real data instead
            // of flashing the loading indicator for the frames until the cold
            // combine above lands its first emission.
            initialValue = buildSeedUiState(
                trackedDatesOrNull = journalRepository.getCachedTrackedDates(),
                pinnedOrNull = journalRepository.getCachedPinnedTrackedDates(),
                notesOrNull = journalRepository.getCachedNotes(),
                today = initialToday,
            ),
        )
    }

    // Mirrors the live combine's mapping, but derives the date-windowed note
    // values in memory from the full cached note list. A null cache means that
    // source has not loaded yet, so the seed stays in the loading state.
    private fun buildSeedUiState(
        trackedDatesOrNull: List<TrackedDate>?,
        pinnedOrNull: List<TrackedDate>?,
        notesOrNull: List<Note>?,
        today: LocalDate,
    ): JournalUiState {
        if (trackedDatesOrNull == null || pinnedOrNull == null || notesOrNull == null) {
            return JournalUiState(today = today)
        }
        val windowStart = recentNotesWindowStart(today)
        return JournalUiState(
            isLoading = false,
            today = today,
            hasTrackedDates = trackedDatesOrNull.isNotEmpty(),
            pinnedAnchors = pinnedOrNull.map { it.toAnchorRowUiState(today) },
            heroNextMilestone = pinnedOrNull.firstOrNull()?.let {
                nextMilestoneUiState(it.date, today)
            },
            recentNotes = notesOrNull.filter { !it.date.isBefore(windowStart) },
            todayNote = notesOrNull.firstOrNull { it.date == today },
            olderNotesCount = notesOrNull.count { it.date.isBefore(windowStart) },
        )
    }

    // The Today composer's note for a day it holds, which can be older than the 30-day window.
    fun observeNoteForDate(date: LocalDate): Flow<Note?> = journalRepository.observeNoteForDate(date)

    // The Today composer saves and deletes through these too, with the day it shows: resolving
    // today here at write time would file an edit begun before a date rollover under the new day.
    // Returns the save's id in [noteSaves], where the card that sent it follows its outcome.
    fun saveNote(date: LocalDate, text: String): Long {
        val id = noteSaves.start()
        viewModelScope.launch {
            runCatching { withContext(NonCancellable) { journalRepository.saveNoteForDate(date, text) } }
                .onSuccess { noteSaves.settle(id, landed = true) }
                .onFailure {
                    failNoteWrite(it, JournalNoteMutation.SAVE)
                    noteSaves.settle(id, landed = false)
                }
        }
        return id
    }

    fun deleteNote(date: LocalDate) = viewModelScope.launch {
        runCatching { withContext(NonCancellable) { journalRepository.deleteNoteForDate(date) } }
            .onFailure { failNoteWrite(it, JournalNoteMutation.DELETE) }
    }

    fun consumeNoteMutationError() {
        noteMutationError.value = null
    }

    // A confirmed note write either persists or surfaces a one-shot error event; the repository
    // keeps throwing (read flows recover separately). CancellationException is structural and must
    // propagate. A failed SAVE is also settled in [noteSaves], so its card recovers the draft.
    private fun failNoteWrite(error: Throwable, mutation: JournalNoteMutation) {
        if (error is CancellationException) throw error
        if (error !is Exception) throw error
        noteMutationError.value = mutation
    }

    // Debug-only: seed date-stamped sample notes across the recent window, the previous few
    // months, and prior years, so the notes timeline, the "see all earlier notes" count, and the
    // All Notes month grouping can be exercised without hand-entering data. Reachable only from a
    // BuildConfig.DEBUG-gated long-press in the journal notes header; guarded here too so it stays
    // inert in release. Re-running overwrites the same dates (saveNoteForDate upserts).
    fun addDebugSampleNotes() = viewModelScope.launch {
        if (!BuildConfig.DEBUG) return@launch
        val today = today()
        val dates = buildList {
            listOf(1L, 3L, 8L, 15L, 27L).forEach { add(today.minusDays(it)) }
            (2L..7L).forEach { add(today.minusMonths(it).withDayOfMonth(15)) }
            (1..3).forEach { add(LocalDate.of(today.year - it, 6, 15)) }
        }
        runCatching {
            withContext(NonCancellable) {
                dates.forEach { date ->
                    journalRepository.saveNoteForDate(date, "Sample note for $date")
                }
            }
        }.onFailure {
            if (it is CancellationException) throw it
            if (it !is Exception) throw it
        }
    }
}

// The first day of the Journal's 30-day window of recent notes, ending [today].
internal fun recentNotesWindowStart(today: LocalDate): LocalDate = today.minusDays(29)

private data class JournalDateUiState(
    val today: LocalDate,
    val recentNotes: List<Note>,
    val todayNote: Note?,
    val olderNotesCount: Int,
)

enum class NoteSaveOutcome { InFlight, Landed, Failed }

// The note saves a screen's ViewModel has sent, each under its own id, so the note card that sent
// one follows that save's outcome: not another card's, and not an earlier save of its own. Snapshot
// state, so a card reads a save's outcome in the frame it sends it. Shared by JournalViewModel and
// AllNotesViewModel.
// ponytail: an outcome stays for the ViewModel's life, one entry per save.
@Stable
class NoteSaves {
    // Random, so ids from a process that died (restored in a card's saved state) don't collide
    // with the ones a new ViewModel sends.
    private var nextId = Random.nextLong()
    private val outcomes = mutableStateMapOf<Long, NoteSaveOutcome>()

    fun start(): Long = nextId++.also { outcomes[it] = NoteSaveOutcome.InFlight }

    fun settle(id: Long, landed: Boolean) {
        outcomes[id] = if (landed) NoteSaveOutcome.Landed else NoteSaveOutcome.Failed
    }

    // An id this instance never sent came from a process that has since died, and its save with it.
    fun outcome(id: Long): NoteSaveOutcome = outcomes[id] ?: NoteSaveOutcome.Failed
}
