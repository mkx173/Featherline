package com.mkx.hrttracker.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.util.appLanguageLocale
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Locale

/** The count repeat reminders come back on with, kept apart from Off's count of 0. */
class SettingsRepositoryReminderRepeatsTest {
    @get:Rule
    val tmpFolder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    @Before
    fun setUp() {
        mockkStatic("com.mkx.hrttracker.util.LocalizationKt")
        every { appLanguageLocale() } returns Locale.ENGLISH
    }

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
        unmockkAll()
    }

    private fun store(file: File): DataStore<Preferences> {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also(scopes::add)
        return PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
    }

    private fun newFile(): File = tmpFolder.newFile("settings_${scopes.size}.preferences_pb").also { it.delete() }

    // Turned off, then the app restarts: the count it had is still the one to come back with.
    @Test
    fun theLastCount_outlivesOffAndARestart() = runBlocking {
        val file = newFile()
        val repository = SettingsRepository(store(file))
        repository.setReminderRepeats(ReminderRepeats(count = 2, intervalMinutes = 15))
        repository.setReminderRepeats(ReminderRepeats(count = 0, intervalMinutes = 15))
        assertEquals(2, repository.getCurrentSettings().reminderRepeatLastCount)

        // Waited for: a store still closing would hold the file, and fail the one opened next.
        scopes.forEach { it.coroutineContext.job.cancelAndJoin() }
        val restarted = SettingsRepository(store(file))
        assertEquals(0, restarted.getCurrentSettings().reminderRepeats.count)
        assertEquals(2, restarted.getCurrentSettings().reminderRepeatLastCount)
    }

    // Stored before the last count was: repeats that are on give their own count, off gives 3.
    @Test
    fun aStoreFromBeforeTheKey_readsTheCountOrTheDefault() = runBlocking {
        val countKey = intPreferencesKey("reminder_repeat_count")
        val on = store(newFile()).also { s -> s.edit { it[countKey] = 4 } }
        assertEquals(4, SettingsRepository(on).getCurrentSettings().reminderRepeatLastCount)

        val off = store(newFile()).also { s -> s.edit { it[countKey] = 0 } }
        assertEquals(ReminderRepeats.DEFAULT_COUNT, SettingsRepository(off).getCurrentSettings().reminderRepeatLastCount)
    }
}
