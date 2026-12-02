package com.mkx.hrttracker.data.backup

import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The wait for a key, against the activity that hosts its sheet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecurityKeySlotsActivityTest {
    // A recreation (a font size change, say) destroys the activity the wait was
    // given. Nobody cancelled the caller, so it must hear a failure it reports,
    // not a CancellationException it would take for the sheet's Cancel.
    @Test
    fun an_activity_destroyed_under_the_wait_fails_it_instead_of_cancelling() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_USB_HOST, true)
        val slots = SecurityKeySlots(context, KeyringCrypto(BackupCrypto(TestBackupArgon2KeyDeriver())))
        // Started, not resumed: the wait for a resumed activity is where it sits.
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).create().start()
        var failure: Throwable? = null
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                slots.unlock(controller.get(), emptyList(), CharArray(0))
            } catch (error: Throwable) {
                failure = error
            }
        }
        shadowOf(Looper.getMainLooper()).idle()

        controller.stop().destroy()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("got $failure", failure is SecurityKeyException)
        assertFalse(failure is CancellationException)
    }
}
