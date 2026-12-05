package com.mkx.hrttracker.data.backup

import android.app.Activity
import androidx.credentials.CreateCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import com.mkx.hrttracker.R
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PasskeyNameTest {
    @After
    fun tearDown() = unmockkObject(CredentialManager.Companion)

    @Test
    fun a_new_passkey_is_named_by_the_id_of_the_slot_it_goes_into() = runTest {
        val request = slot<CreateCredentialRequest>()
        val manager = mockk<CredentialManager>()
        // A registration with its PRF result, as Google Password Manager gives it.
        val prf = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 9 })
        val registration = JSONObject()
            .put("id", "Y3JlZA")
            .put("clientExtensionResults", JSONObject().put("prf", JSONObject().put("results", JSONObject().put("first", prf))))
        coEvery { manager.createCredential(any(), capture(request)) } returns CreatePublicKeyCredentialResponse(registration.toString())
        mockkObject(CredentialManager.Companion)
        every { CredentialManager.create(any()) } returns manager
        val activity = mockk<Activity> { every { getString(R.string.app_name) } returns "Featherline" }
        val passkeySlots = PasskeySlots(RuntimeEnvironment.getApplication(), KeyringCrypto(BackupCrypto(TestBackupArgon2KeyDeriver())))

        val created = passkeySlots.create(activity, "00000000-0000-4000-8000-000000000001")
        val slot = passkeySlots.finish(activity, created, ByteArray(32) { 3 })

        val user = JSONObject((request.captured as CreatePublicKeyCredentialRequest).requestJson).getJSONObject("user")
        assertEquals("Featherline backup (Ball-2ca)", user.getString("name"))
        assertEquals("Featherline backup (Ball-2ca)", user.getString("displayName"))
        assertEquals("00000000-0000-4000-8000-000000000001", slot.id)
        assertEquals("Ball-2ca", slot.keyId)
    }
}
