package com.mkx.hrttracker.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import androidx.test.core.app.ApplicationProvider
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.ProviderException
import java.security.SecureRandom
import java.security.Security
import java.security.UnrecoverableKeyException
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * The database opens only with the passphrase it was created with. When that passphrase,
 * or the keystore key wrapping it, is gone, a new one can't open the database: the
 * provider must fail, not generate one over what is left.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabasePassphraseProviderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs
        get() = context.getSharedPreferences("hrt_tracker_secure_storage", Context.MODE_PRIVATE)
    private val databaseFile
        get() = context.getDatabasePath("hrt_tracker.db")

    @Before
    fun setUp() {
        Security.addProvider(FakeAndroidKeyStore)
        prefs.edit().clear().commit()
        databaseFile.delete()
    }

    @After
    fun tearDown() {
        Security.removeProvider(FakeAndroidKeyStore.name)
        FakeAndroidKeyStore.storedKeys.clear()
        databaseFile.delete()
    }

    @Test
    fun aFreshInstallGeneratesAPassphraseAndReadsTheSameOneBack() {
        val generated = DatabasePassphraseProvider(context).getPassphrase()
        createDatabaseFile()

        assertArrayEquals(generated, DatabasePassphraseProvider(context).getPassphrase())
    }

    @Test
    fun aLostStoredPassphraseFailsWithoutGeneratingOneOverTheDatabase() {
        DatabasePassphraseProvider(context).getPassphrase()
        createDatabaseFile()
        // The wrapped passphrase is gone; the database it opens is still there.
        prefs.edit().clear().commit()

        val result = runCatching { DatabasePassphraseProvider(context).getPassphrase() }

        assertFalse(
            "a new passphrase was stored over the existing database",
            prefs.contains("database_passphrase"),
        )
        assertTrue(
            "fails with ${result.exceptionOrNull()}",
            result.exceptionOrNull() is DatabaseKeyUnavailableException,
        )
    }

    @Test
    fun aLostKeystoreKeyFailsWithoutCreatingANewOne() {
        DatabasePassphraseProvider(context).getPassphrase()
        createDatabaseFile()
        // The keystore lost the key that wraps the stored passphrase.
        FakeAndroidKeyStore.storedKeys.clear()

        val result = runCatching { DatabasePassphraseProvider(context).getPassphrase() }

        assertTrue(
            "unwrapping created keys ${FakeAndroidKeyStore.storedKeys.keys} in the keystore",
            FakeAndroidKeyStore.storedKeys.isEmpty(),
        )
        assertTrue(
            "fails with ${result.exceptionOrNull()}",
            result.exceptionOrNull() is DatabaseKeyUnavailableException,
        )
    }

    // These names open every existing user database: a change here locks users out.
    @Test
    fun storage_names_are_pinned() {
        val provider = DatabasePassphraseProvider(mockk<Context>())
        val secret = provider.secret as KeystoreWrappedSecret

        assertEquals("hrt_tracker_secure_storage", KeystoreWrappedSecret.PREFS_NAME)
        assertEquals("hrt_tracker_database_master_key", secret.keyAlias)
        assertEquals("database_passphrase", secret.blobPrefKey)
        assertEquals("database_passphrase_iv", secret.ivPrefKey)
    }

    @Test
    fun generate_on_miss_writes_once_then_reads_back_the_same_bytes() {
        val secret = FakeWrappedSecret()

        val generated = DatabasePassphraseProvider(secret, databaseExists = { false }).getPassphrase()
        assertEquals(32, generated.size)
        assertEquals(1, secret.writes)
        assertArrayEquals(generated, secret.value)

        // A fresh provider (new process) has no cache and must read, not regenerate.
        val reread = DatabasePassphraseProvider(secret, databaseExists = { false }).getPassphrase()
        assertArrayEquals(generated, reread)
        assertEquals(1, secret.writes)
    }
    private fun createDatabaseFile() {
        databaseFile.parentFile?.mkdirs()
        databaseFile.writeText("encrypted database")
    }
}

/** Robolectric has no AndroidKeyStore; this keeps its AES keys in memory instead. */
@Suppress("DEPRECATION")
object FakeAndroidKeyStore : Provider("AndroidKeyStore", 1.0, "In-memory AndroidKeyStore") {
    val storedKeys = ConcurrentHashMap<String, SecretKey>()

    /** Aliases whose key won't load, as a damaged Keystore entry. */
    val unloadableAliases: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** The Keystore service is out: no key loads and none can be made. */
    @Volatile
    var isDown = false

    /** This many loads fail before the Keystore answers again. */
    val failingLoads = AtomicInteger(0)

    /** A failed load answers "no such key", as before Android 12, where it throws since. */
    @Volatile
    var failedLoadsFindNoKey = false

    fun reset() {
        storedKeys.clear()
        unloadableAliases.clear()
        isDown = false
        failingLoads.set(0)
        failedLoadsFindNoKey = false
    }

    init {
        put("KeyStore.AndroidKeyStore", FakeKeyStoreSpi::class.java.name)
        put("KeyGenerator.AES", FakeAesKeyGeneratorSpi::class.java.name)
    }
}

class FakeKeyStoreSpi : KeyStoreSpi() {
    private val keys get() = FakeAndroidKeyStore.storedKeys

    override fun engineGetKey(alias: String, password: CharArray?): Key? {
        if (
            FakeAndroidKeyStore.isDown ||
            alias in FakeAndroidKeyStore.unloadableAliases ||
            FakeAndroidKeyStore.failingLoads.getAndUpdate { (it - 1).coerceAtLeast(0) } > 0
        ) {
            if (FakeAndroidKeyStore.failedLoadsFindNoKey) return null
            throw UnrecoverableKeyException("Failed to obtain information about key")
        }
        return keys[alias]
    }

    override fun engineContainsAlias(alias: String): Boolean = keys.containsKey(alias)
    override fun engineDeleteEntry(alias: String) {
        keys.remove(alias)
        FakeAndroidKeyStore.unloadableAliases.remove(alias)
    }

    override fun engineAliases(): Enumeration<String> = Collections.enumeration(keys.keys)
    override fun engineSize(): Int = keys.size
    override fun engineIsKeyEntry(alias: String): Boolean = keys.containsKey(alias)
    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
    override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null
    override fun engineGetCertificate(alias: String): Certificate? = null
    override fun engineGetCreationDate(alias: String): Date? = null
    override fun engineIsCertificateEntry(alias: String): Boolean = false
    override fun engineGetCertificateAlias(cert: Certificate): String? = null
    override fun engineSetKeyEntry(
        alias: String,
        key: Key,
        password: CharArray?,
        chain: Array<out Certificate>?,
    ) = throw UnsupportedOperationException()

    override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) =
        throw UnsupportedOperationException()

    override fun engineSetCertificateEntry(alias: String, cert: Certificate) =
        throw UnsupportedOperationException()

    override fun engineStore(stream: OutputStream?, password: CharArray?) =
        throw UnsupportedOperationException()
}

class FakeAesKeyGeneratorSpi : KeyGeneratorSpi() {
    private var alias: String? = null

    override fun engineInit(params: AlgorithmParameterSpec, random: SecureRandom?) {
        alias = (params as KeyGenParameterSpec).keystoreAlias
    }

    override fun engineInit(random: SecureRandom?) = throw UnsupportedOperationException()
    override fun engineInit(keysize: Int, random: SecureRandom?) =
        throw UnsupportedOperationException()

    override fun engineGenerateKey(): SecretKey {
        if (FakeAndroidKeyStore.isDown) throw ProviderException("Keystore is down")
        val key = SecretKeySpec(ByteArray(32).also(SecureRandom()::nextBytes), "AES")
        FakeAndroidKeyStore.storedKeys[checkNotNull(alias)] = key
        return key
    }
}

class FakeWrappedSecret(var value: ByteArray? = null) : WrappedSecret {
    var writes = 0
        private set

    var readError: Throwable? = null

    override fun read(): ByteArray? {
        readError?.let { throw it }
        return value?.copyOf()
    }

    var writeError: Throwable? = null

    // As SharedPreferences.commit(): the value changes, then the write reports failure.
    var writeErrorAfterChange: Throwable? = null

    override fun write(clearBytes: ByteArray) {
        writeError?.let { throw it }
        writes++
        value = clearBytes.copyOf()
        writeErrorAfterChange?.let { throw it }
    }

    override fun clear() {
        value = null
    }
}
