package com.mkx.hrttracker.data.backup

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.mkx.hrttracker.BuildConfig
import com.mkx.hrttracker.data.local.KeystoreWrappedSecret
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What a backup says about the device that made it ([BackupSnapshot.deviceName],
 * [BackupSnapshot.deviceId], [BackupSnapshot.appVersion]), inside the encrypted
 * snapshot only.
 */
@Singleton
class BackupDevice @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    // The backup key's own prefs file, kept out of Auto Backup and device
    // transfer, so a restored or transferred install makes its own id.
    private val prefs by lazy { context.getSharedPreferences(KeystoreWrappedSecret.PREFS_NAME, Context.MODE_PRIVATE) }

    /**
     * This install's id: 8 random hex characters, made on first use and kept.
     * Scheduled backups (step 1.8) put the same id in their file names.
     */
    @Synchronized
    fun id(): String {
        prefs.getString(PREF_DEVICE_ID, null)?.takeIf { ID_PATTERN.matches(it) }?.let { return it }
        val id = ByteArray(ID_LENGTH_BYTES).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        prefs.edit().putString(PREF_DEVICE_ID, id).commit()
        return id
    }

    /**
     * The name the user gave the device (Settings › About), else its model.
     * Settings.Global.DEVICE_NAME is public and readable without a permission
     * from API 25; a model code alone can be unreadable (a Redmi K Pad 2
     * reports `26048RP6AC`), so the model is only the fallback.
     */
    fun name(): String? = listOf(
        runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull(),
        Build.MODEL,
    ).firstNotNullOfOrNull { name -> name?.trim()?.takeIf { it.isNotEmpty() }?.capped() }

    fun appVersion(): String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    // At most MAX_NAME_CODE_POINTS, never splitting a surrogate pair.
    private fun String.capped(): String =
        if (codePointCount(0, length) <= MAX_NAME_CODE_POINTS) this else substring(0, offsetByCodePoints(0, MAX_NAME_CODE_POINTS))

    private companion object {
        const val PREF_DEVICE_ID = "backup_device_id"
        const val ID_LENGTH_BYTES = 4
        const val MAX_NAME_CODE_POINTS = 64
        val ID_PATTERN = Regex("[0-9a-f]{8}")
    }
}
