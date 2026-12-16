package com.mkx.hrttracker.ui.calibration

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.activity.compose.LocalActivityResultRegistryOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class CalibrationReportScanLaunchersTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun testIntentSender(activity: Activity): IntentSender =
        PendingIntent.getActivity(activity, 0, Intent(), PendingIntent.FLAG_IMMUTABLE).intentSender

    @Test
    fun closingSheetWhileRequestIsPending_cancelsLaunch_andReopeningCanLaunchAgain() {
        var isSheetOpen by mutableStateOf(true)
        var launchedCount = 0
        var firstRequest = CompletableDeferred<IntentSender?>()
        var requestCount = 0
        lateinit var launchers: ReportScanLaunchers

        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                launchedCount++
                dispatchResult(requestCode, androidx.activity.result.ActivityResult(Activity.RESULT_CANCELED, null))
            }
        }
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registry
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                launchers = rememberReportScanLaunchers(
                    isSheetOpen = isSheetOpen,
                    onImages = {},
                    pageScanIntent = { activity ->
                        requestCount++
                        if (requestCount == 1) firstRequest.await() else testIntentSender(activity)
                    },
                    scannedPages = { emptyList() },
                )
            }
        }
        composeRule.waitForIdle()

        // Start a scanner launch, then close the sheet before Play services returns an IntentSender.
        composeRule.runOnIdle { launchers.scan() }
        composeRule.waitForIdle()
        assertEquals(1, requestCount)
        assertEquals(0, launchedCount)

        composeRule.runOnIdle { isSheetOpen = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { firstRequest.complete(testIntentSender(composeRule.activity)) }
        composeRule.waitForIdle()
        assertEquals("Closing the sheet must prevent the pending scanner from launching", 0, launchedCount)

        // Reopening the sheet allows a fresh Scan tap to launch the scanner.
        composeRule.runOnIdle { isSheetOpen = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle { launchers.scan() }
        composeRule.waitForIdle()
        assertEquals(2, requestCount)
        assertEquals(1, launchedCount)
    }

    @Test
    fun canceledIntentRequest_clearsIsOpening_soNextTapCanLaunch() {
        var launchedCount = 0
        var requestCount = 0
        lateinit var launchers: ReportScanLaunchers

        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                launchedCount++
                dispatchResult(requestCode, androidx.activity.result.ActivityResult(Activity.RESULT_CANCELED, null))
            }
        }
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registry
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                launchers = rememberReportScanLaunchers(
                    isSheetOpen = true,
                    onImages = {},
                    pageScanIntent = { activity ->
                        requestCount++
                        if (requestCount == 1) throw CancellationException("canceled")
                        testIntentSender(activity)
                    },
                    scannedPages = { emptyList() },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle { launchers.scan() }
        composeRule.waitForIdle()
        assertEquals(1, requestCount)
        assertEquals(0, launchedCount)

        composeRule.runOnIdle { launchers.scan() }
        composeRule.waitForIdle()
        assertEquals(2, requestCount)
        assertEquals(1, launchedCount)
    }
}
