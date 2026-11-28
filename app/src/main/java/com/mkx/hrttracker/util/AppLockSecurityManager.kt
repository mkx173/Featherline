package com.mkx.hrttracker.util

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import com.mkx.hrttracker.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppLockSecurityManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    fun availabilityErrorMessageRes(): Int? {
        return when (BiometricManager.from(context).canAuthenticate(ALLOWED_AUTHENTICATORS)) {
            BiometricManager.BIOMETRIC_SUCCESS -> null
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                R.string.screen_lock_auth_unavailable_no_hardware

            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                R.string.screen_lock_auth_unavailable_hw

            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                R.string.screen_lock_auth_unavailable_none_enrolled

            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                R.string.screen_lock_auth_unavailable_security_update

            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED ->
                R.string.screen_lock_auth_unavailable_generic

            BiometricManager.BIOMETRIC_STATUS_UNKNOWN ->
                R.string.screen_lock_auth_unavailable_generic

            else -> R.string.screen_lock_auth_unavailable_generic
        }
    }

    /** No screen lock is set, so a credential prompt can be skipped rather than failed. */
    fun isScreenLockMissing(): Boolean =
        BiometricManager.from(context).canAuthenticate(ALLOWED_AUTHENTICATORS) ==
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED

    // Before API 30 the device credential screen is an activity of its own, which stops ours.
    fun credentialScreenStopsActivity(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.R

    fun promptErrorMessageRes(errorCode: Int): Int? {
        return when (errorCode) {
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_CANCELED -> null

            BiometricPrompt.ERROR_HW_UNAVAILABLE ->
                R.string.screen_lock_auth_unavailable_hw

            BiometricPrompt.ERROR_NO_BIOMETRICS,
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL ->
                R.string.screen_lock_auth_unavailable_none_enrolled

            BiometricPrompt.ERROR_LOCKOUT,
            BiometricPrompt.ERROR_LOCKOUT_PERMANENT ->
                R.string.screen_lock_auth_locked_out

            else -> R.string.screen_lock_auth_failed
        }
    }

    companion object {
        // On API 29 BiometricPrompt loses a PIN result: when "Use PIN" is tapped, Settings reports
        // ERROR_CANCELED to the app and BiometricService then drops the PIN success. The
        // confirm-credential screen offers the biometric too and returns its result, so API 29
        // prompts with that instead.
        val USES_CONFIRM_CREDENTIAL_SCREEN: Boolean
            get() = Build.VERSION.SDK_INT == Build.VERSION_CODES.Q

        // Used by both the availability check and the prompt. androidx.biometric 1.1.0 rejects
        // BIOMETRIC_STRONG | DEVICE_CREDENTIAL on API 28-29 (canAuthenticate reports UNSUPPORTED,
        // PromptInfo.build() throws), so there any biometric or the device credential unlocks.
        val ALLOWED_AUTHENTICATORS: Int
            get() = if (Build.VERSION.SDK_INT in Build.VERSION_CODES.P..Build.VERSION_CODES.Q) {
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
            } else {
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
            }
    }
}
