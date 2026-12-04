package com.mkx.hrttracker.ui.settings

import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.client.android.Intents
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The scanner stays in portrait on a phone, where landscape clips its title; a tablet turns freely. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecoveryKeyScanActivityOrientationTest {
    // As Unlock's Scan launches it: ScanOptions.setOrientationLocked(false).
    private fun scanner() = Robolectric.buildActivity(
        RecoveryKeyScanActivity::class.java,
        Intent(ApplicationProvider.getApplicationContext(), RecoveryKeyScanActivity::class.java)
            .putExtra(Intents.Scan.ORIENTATION_LOCKED, false),
    ).create().get()

    @Test
    @Config(qualifiers = "sw411dp-w891dp-h411dp-land")
    fun aPhone_isPortrait() {
        val activity = scanner()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activity.requestedOrientation)
    }

    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h800dp-land")
    fun aTablet_turnsFreely() {
        val activity = scanner()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, activity.requestedOrientation)
    }
}
