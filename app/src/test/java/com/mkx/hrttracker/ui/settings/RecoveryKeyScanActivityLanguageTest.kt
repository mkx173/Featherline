package com.mkx.hrttracker.ui.settings

import android.content.Context
import android.content.res.Configuration
import android.widget.TextView
import android.view.View
import android.view.ViewGroup
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.util.setAppLocales
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** Below Android 13 the scanner, not an AppCompat activity, still shows the language chosen in the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class RecoveryKeyScanActivityLanguageTest {
    @After
    fun tearDown() = setAppLocales(LocaleListCompat.getEmptyLocaleList())

    @Test
    fun scanner_shows_the_app_language_not_the_phones() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val chinese = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("zh-Hans")) }
        ).getString(R.string.settings_backup_key_scan_prompt)
        assertNotEquals(chinese, context.getString(R.string.settings_backup_key_scan_prompt))
        setAppLocales(LocaleListCompat.forLanguageTags("zh-Hans"))

        val activity = Robolectric.buildActivity(RecoveryKeyScanActivity::class.java).create().get()

        val shown = activity.findViewById<ViewGroup>(R.id.recovery_key_scan_text).texts()
        assertTrue("shown: $shown", chinese in shown)
        assertEquals(chinese, activity.getString(R.string.settings_backup_key_scan_prompt))
    }

    private fun View.texts(): List<String> = when (this) {
        is TextView -> listOf(text.toString())
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).texts() }
        else -> emptyList()
    }
}
