package com.mkx.hrttracker.data.backup

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPasswordOption
import androidx.credentials.PasswordCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialNoCreateOptionException
import androidx.credentials.exceptions.CreateCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.mkx.hrttracker.BuildConfig
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** The user closed the password manager's sheet. */
class SavedKeyCancelledException(cause: Throwable) : IOException("Password manager request cancelled.", cause)

/** No password manager on this device can save or return a recovery key. */
class SavedKeyUnavailableException(cause: Throwable) : IOException("No password manager is available.", cause)

/**
 * The recovery key as a password manager entry, through Credential Manager.
 * Each call takes the Activity its sheet needs and never keeps it. The key is
 * never logged.
 */
@Singleton
class RecoveryKeyPasswordManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
) {
    // Android has no way to ask whether a password manager is set up, so a
    // call that finds none says so until [retry].
    @Volatile
    private var unavailable = false

    /** Whether Save to password manager is offered: supported, and no call has found none. */
    fun canOffer(): Boolean = !unavailable && isSupported()

    /**
     * Whether Credential Manager can reach a password manager at all: Android 14
     * has it built in; below it only through the Play Services bridge, which
     * only the play flavor carries.
     */
    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            (BuildConfig.FLAVOR == "play" && hasPlayServices())

    // ponytail: installed and enabled is all this asks. The bridge's own
    // check (version, signature) fails the call, which then hides the buttons.
    private fun hasPlayServices(): Boolean = runCatching {
        context.packageManager.getApplicationInfo(PLAY_SERVICES_PACKAGE, 0).enabled
    }.getOrDefault(false)

    /** A password manager set up since a call found none is tried again. */
    fun retry() {
        unavailable = false
    }

    /**
     * Saves [recoveryKey], its bare 16 symbols, as the password of its key's own entry, named
     * with [keyId] ([RecoveryKey.entryName]). An entry saved with dashes before still reads.
     */
    suspend fun save(activity: Activity, recoveryKey: String, keyId: String?) {
        try {
            CredentialManager.create(activity)
                .createCredential(activity, CreatePasswordRequest(id = RecoveryKey.entryName(APP_NAME, keyId), password = recoveryKey))
        } catch (error: CreateCredentialException) {
            diagnosticsLogger.warning(TAG, "saved_key_save_failed type=${error.type}")
            throw when (error) {
                is CreateCredentialCancellationException -> SavedKeyCancelledException(error)
                is CreateCredentialNoCreateOptionException,
                is CreateCredentialProviderConfigurationException -> {
                    unavailable = true
                    SavedKeyUnavailableException(error)
                }
                else -> IOException("Saving the recovery key failed.", error)
            }
        }
    }

    /** The saved entry the user picks, as it was saved; null when there is none. */
    suspend fun read(activity: Activity): String? {
        val credential = try {
            CredentialManager.create(activity)
                .getCredential(activity, GetCredentialRequest(listOf(GetPasswordOption())))
                .credential
        } catch (error: GetCredentialException) {
            diagnosticsLogger.warning(TAG, "saved_key_read_failed type=${error.type}")
            when (error) {
                // Nothing saved, not a missing password manager.
                is NoCredentialException -> return null
                is GetCredentialCancellationException -> throw SavedKeyCancelledException(error)
                is GetCredentialProviderConfigurationException -> {
                    unavailable = true
                    throw SavedKeyUnavailableException(error)
                }
                else -> throw IOException("Reading the saved recovery key failed.", error)
            }
        }
        return (credential as? PasswordCredential)?.password
    }

    private companion object {
        const val TAG = "RecoveryKeyPasswordManager"
        const val PLAY_SERVICES_PACKAGE = "com.google.android.gms"

        // The entry's name starts with the app's, never a translated string: the same key
        // saved after a language change must land on the same entry.
        val APP_NAME = if (BuildConfig.DEBUG) "Featherline Debug" else "Featherline"
    }
}
