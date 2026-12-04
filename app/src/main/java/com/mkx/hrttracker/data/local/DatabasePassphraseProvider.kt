package com.mkx.hrttracker.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The database passphrase can't be read: the stored wrapped passphrase, or the keystore
 * key that unwraps it, is gone, or the key under the alias doesn't unwrap it (another key
 * replaced it, or the stored value is damaged). Thrown instead of generating a new one,
 * which couldn't open a database created with the old one and would replace what is left
 * of it. This does not recover a lost key.
 */
class DatabaseKeyUnavailableException(
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

@Singleton
class DatabasePassphraseProvider internal constructor(
    internal val secret: WrappedSecret,
    private val databaseExists: () -> Boolean,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context
    ) : this(
        KeystoreWrappedSecret(
            context = context,
            keyAlias = MASTER_KEY_ALIAS,
            blobPrefKey = KEY_DATABASE_PASSPHRASE,
            ivPrefKey = KEY_DATABASE_PASSPHRASE_IV
        ),
        databaseExists = { context.getDatabasePath(DATABASE_NAME).exists() },
    )

    @Volatile
    private var cachedPassphrase: ByteArray? = null

    fun getPassphrase(): ByteArray {
        cachedPassphrase?.let { return it.copyOf() }

        val stored = try {
            secret.read()
        } catch (e: WrappedSecretLostException) {
            throw DatabaseKeyUnavailableException(e.message.orEmpty(), e)
        }
        stored?.let { passphrase ->
            try {
                cachePassphrase(passphrase)
                return passphrase.copyOf()
            } finally {
                passphrase.fill(0)
            }
        }

        // Only a database not created yet can take a new passphrase.
        if (databaseExists()) {
            throw DatabaseKeyUnavailableException(
                "The database exists, but its stored passphrase is missing."
            )
        }
        val passphrase = ByteArray(PASSPHRASE_SIZE_BYTES).also(SecureRandom()::nextBytes)
        try {
            secret.write(passphrase)
            cachePassphrase(passphrase)
            return passphrase.copyOf()
        } finally {
            passphrase.fill(0)
        }
    }

    private fun cachePassphrase(passphrase: ByteArray) {
        cachedPassphrase?.fill(0)
        cachedPassphrase = passphrase.copyOf()
    }

    // These three names open every existing database. Never change them.
    private companion object {
        private const val KEY_DATABASE_PASSPHRASE = "database_passphrase"
        private const val KEY_DATABASE_PASSPHRASE_IV = "database_passphrase_iv"
        private const val MASTER_KEY_ALIAS = "hrt_tracker_database_master_key"
        private const val PASSPHRASE_SIZE_BYTES = 32
    }
}
