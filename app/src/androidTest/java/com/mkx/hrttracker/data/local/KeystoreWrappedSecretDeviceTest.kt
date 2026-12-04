package com.mkx.hrttracker.data.local

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyStore

/**
 * The backup key's wrapper against the device's own Keystore, which the JVM tests fake:
 * the round trip, the probe that tells a lost key from a Keystore that is down, and the
 * replacement of a key that is gone.
 */
class KeystoreWrappedSecretDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val keyStore: KeyStore
        get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val secret = KeystoreWrappedSecret(context, ALIAS, BLOB, IV, replacesUnrecoverableKey = true)

    @After
    fun tearDown() {
        keyStore.deleteEntry(ALIAS)
        keyStore.deleteEntry("$ALIAS.probe")
        context.getSharedPreferences(KeystoreWrappedSecret.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(BLOB).remove(IV).commit()
    }

    @Test
    fun wraps_and_unwraps_and_the_probe_leaves_the_key_and_no_alias_of_its_own() {
        val bytes = ByteArray(32) { it.toByte() }
        secret.write(bytes)

        assertTrue(secret.keystoreWorks())

        assertFalse(keyStore.containsAlias("$ALIAS.probe"))
        assertArrayEquals(bytes, secret.read())
    }

    @Test
    fun a_key_that_is_gone_is_lost_and_the_next_write_makes_a_new_one() {
        secret.write(ByteArray(32) { 1 })
        keyStore.deleteEntry(ALIAS)

        assertTrue(runCatching { secret.read() }.exceptionOrNull() is WrappedSecretLostException)

        val replacement = ByteArray(32) { 2 }
        secret.write(replacement)
        assertArrayEquals(replacement, secret.read())
    }

    private companion object {
        const val ALIAS = "featherline_device_test_key"
        const val BLOB = "device_test_secret"
        const val IV = "device_test_secret_iv"
    }
}
