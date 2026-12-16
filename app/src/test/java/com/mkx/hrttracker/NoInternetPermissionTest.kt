package com.mkx.hrttracker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * docs/privacy.md promises no INTERNET permission. A library can add it to the merged manifest
 * (ML Kit's usage logging does, in the play flavor), so check the merged one, every flavor.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoInternetPermissionTest {
    @Test
    fun the_merged_manifest_asks_for_no_internet() {
        val context: Context = RuntimeEnvironment.getApplication()
        val requested = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty()

        assertFalse(requested.joinToString(), Manifest.permission.INTERNET in requested)
    }
}
