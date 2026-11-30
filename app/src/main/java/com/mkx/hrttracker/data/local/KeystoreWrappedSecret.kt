package com.mkx.hrttracker.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.VisibleForTesting
import java.security.KeyStore
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * A value is stored but can't be unwrapped: the Keystore key is gone, or isn't the one
 * that wrapped it, or the stored value is damaged. Retrying doesn't heal it.
 */
class WrappedSecretLostException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

/** A small secret stored in prefs, encrypted under a Keystore key. Seam for JVM tests. */
interface WrappedSecret {
    /**
     * The clear bytes, or null when nothing is stored. The caller zeroes them.
     * Throws [WrappedSecretLostException] when a stored value can't be unwrapped.
     */
    fun read(): ByteArray?

    fun write(clearBytes: ByteArray)

    fun clear()
}

/**
 * Stores [blobPrefKey]/[ivPrefKey] in [PREFS_NAME] as Base64, AES-256-GCM
 * encrypted under the Keystore key [keyAlias] (created on first use, no user
 * authentication). Several instances may share one alias.
 *
 * [replacesUnrecoverableKey]: a Keystore key that can't be loaded
 * ([UnrecoverableKeyException]) or found while the Keystore itself works
 * counts as lost, and [write] makes a new one under the alias. For a secret the app can
 * make again (the backup key); without it the failure stays untyped and
 * nothing is replaced.
 */
class KeystoreWrappedSecret(
    private val context: Context,
    internal val keyAlias: String,
    internal val blobPrefKey: String,
    internal val ivPrefKey: String,
    private val replacesUnrecoverableKey: Boolean = false,
) : WrappedSecret {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    override fun read(): ByteArray? {
        val encryptedBytes = prefs.getString(blobPrefKey, null)
        val iv = prefs.getString(ivPrefKey, null)
        if (encryptedBytes == null || iv == null) return null

        return try {
            decrypt(
                encryptedBytes = Base64.decode(encryptedBytes, Base64.NO_WRAP),
                iv = Base64.decode(iv, Base64.NO_WRAP)
            )
        } catch (e: AEADBadTagException) {
            // Not the key that wrapped it: v1.4.2 created a new one under the alias when
            // the old one was lost. Or the stored value is damaged. Neither heals by retrying.
            throw WrappedSecretLostException("The keystore key doesn't unwrap $blobPrefKey.", e)
        } catch (e: IllegalArgumentException) {
            // Base64.decode: the stored value isn't Base64.
            throw WrappedSecretLostException("The stored $blobPrefKey is damaged.", e)
        }
        // ponytail: other keystore failures stay untyped; they may be transient, and the
        // database's lost-key toast tells the user to clear data.
    }

    override fun write(clearBytes: ByteArray) {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        }
        val encryptedBytes = cipher.doFinal(clearBytes)

        val committed = prefs.edit()
            .putString(blobPrefKey, Base64.encodeToString(encryptedBytes, Base64.NO_WRAP))
            .putString(ivPrefKey, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .commit()
        check(committed) { "Failed to persist $blobPrefKey." }
    }

    override fun clear() {
        val committed = prefs.edit()
            .remove(blobPrefKey)
            .remove(ivPrefKey)
            .commit()
        check(committed) { "Failed to clear $blobPrefKey." }
    }

    private fun decrypt(encryptedBytes: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(
                Cipher.DECRYPT_MODE,
                // Read only: a key created here couldn't unwrap what the lost one wrapped.
                keyOfStoredValue(),
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            )
        }

        return cipher.doFinal(encryptedBytes)
    }

    /**
     * The Keystore key, or null when there is none. With
     * [replacesUnrecoverableKey], one that can't be loaded is
     * [WrappedSecretLostException], but only once the Keystore has made a key
     * and still won't load this one: the same exception also reports a
     * Keystore that is down for a moment, which loses nothing.
     */
    private fun findMasterKey(): SecretKey? = try {
        loadKey()
    } catch (e: UnrecoverableKeyException) {
        if (!replacesUnrecoverableKey || !keystoreWorks()) throw e
        try {
            loadKey()
        } catch (again: UnrecoverableKeyException) {
            throw WrappedSecretLostException("The keystore key $keyAlias can't be loaded.", again)
        }
    }

    /**
     * The key a stored value was wrapped under; none is a lost one. With
     * [replacesUnrecoverableKey], only once the Keystore has made a key and
     * still finds none here: before Android 12 a lookup that can't reach the
     * Keystore answers "no such key" too (KeyStore.contains returns false).
     */
    private fun keyOfStoredValue(): SecretKey {
        findMasterKey()?.let { return it }
        if (replacesUnrecoverableKey) {
            if (!keystoreWorks()) throw ProviderException("The Keystore isn't answering.")
            findMasterKey()?.let { return it }
        }
        throw WrappedSecretLostException("The keystore key that unwraps $blobPrefKey is missing.")
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    private fun loadKey(): SecretKey? = keyStore().getKey(keyAlias, null) as? SecretKey

    @VisibleForTesting
    internal fun keystoreWorks(): Boolean = runCatching {
        generateKey("$keyAlias.probe")
        keyStore().deleteEntry("$keyAlias.probe")
    }.isSuccess

    private fun getOrCreateMasterKey(): SecretKey {
        val existingKey = try {
            findMasterKey()
        } catch (_: WrappedSecretLostException) {
            // What it wrapped is lost either way; the new key takes the alias.
            keyStore().deleteEntry(keyAlias)
            null
        }
        return existingKey ?: generateKey(keyAlias)
    }

    private fun generateKey(alias: String): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEY_STORE
        )

        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(KEY_SIZE_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(false)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    internal companion object {
        internal const val PREFS_NAME = "hrt_tracker_secure_storage"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_SIZE_BITS = 256
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}
