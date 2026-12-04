package com.mkx.hrttracker.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.ProviderException
import java.security.Security
import java.security.UnrecoverableKeyException

/**
 * A Keystore key that won't load: lost, and replaced, only for a secret that asks for it
 * (the backup key) and only while the Keystore itself works.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KeystoreWrappedSecretTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val first = ByteArray(32) { 1 }
    private val second = ByteArray(32) { 2 }

    @Before
    fun setUp() {
        Security.addProvider(FakeAndroidKeyStore)
        context.getSharedPreferences(KeystoreWrappedSecret.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        Security.removeProvider(FakeAndroidKeyStore.name)
        FakeAndroidKeyStore.reset()
    }

    private fun secret(replacesUnrecoverableKey: Boolean = true) =
        KeystoreWrappedSecret(context, ALIAS, "blob", "iv", replacesUnrecoverableKey)

    @Test
    fun a_key_that_wont_load_while_the_keystore_works_is_lost_and_the_next_write_replaces_it() {
        val secret = secret()
        secret.write(first)
        FakeAndroidKeyStore.unloadableAliases += ALIAS

        assertTrue(runCatching { secret.read() }.exceptionOrNull() is WrappedSecretLostException)

        secret.write(second)
        assertArrayEquals(second, secret.read())
        assertFalse(FakeAndroidKeyStore.storedKeys.containsKey("$ALIAS.probe"))
    }

    @Test
    fun a_keystore_that_is_down_loses_and_replaces_nothing() {
        val secret = secret()
        secret.write(first)
        val key = FakeAndroidKeyStore.storedKeys[ALIAS]
        FakeAndroidKeyStore.isDown = true

        assertTrue(runCatching { secret.read() }.exceptionOrNull() is UnrecoverableKeyException)
        assertTrue(runCatching { secret.write(second) }.exceptionOrNull() is UnrecoverableKeyException)

        FakeAndroidKeyStore.isDown = false
        assertSame(key, FakeAndroidKeyStore.storedKeys[ALIAS])
        assertArrayEquals(first, secret.read())
    }

    @Test
    fun a_load_that_failed_a_moment_ago_is_tried_again_before_the_key_counts_as_lost() {
        val secret = secret()
        secret.write(first)
        FakeAndroidKeyStore.failingLoads.set(1)

        assertArrayEquals(first, secret.read())
    }

    @Test
    fun a_keystore_that_is_down_and_answers_no_such_key_loses_nothing() {
        val secret = secret()
        secret.write(first)
        FakeAndroidKeyStore.failedLoadsFindNoKey = true
        FakeAndroidKeyStore.isDown = true

        val error = runCatching { secret.read() }.exceptionOrNull()
        assertTrue("$error", error is ProviderException)

        // Back for a moment's lookup only: found on the second try.
        FakeAndroidKeyStore.isDown = false
        FakeAndroidKeyStore.failingLoads.set(1)
        assertArrayEquals(first, secret.read())
    }

    @Test
    fun a_secret_that_doesnt_ask_for_it_keeps_the_failure_untyped_and_its_key() {
        val secret = secret(replacesUnrecoverableKey = false)
        secret.write(first)
        val key = FakeAndroidKeyStore.storedKeys[ALIAS]
        FakeAndroidKeyStore.unloadableAliases += ALIAS

        assertTrue(runCatching { secret.read() }.exceptionOrNull() is UnrecoverableKeyException)
        assertTrue(runCatching { secret.write(second) }.exceptionOrNull() is UnrecoverableKeyException)
        assertSame(key, FakeAndroidKeyStore.storedKeys[ALIAS])
    }

    private companion object {
        const val ALIAS = "test_wrapping_key"
    }
}
