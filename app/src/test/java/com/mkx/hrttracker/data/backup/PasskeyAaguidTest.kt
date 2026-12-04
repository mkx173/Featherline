package com.mkx.hrttracker.data.backup

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PasskeyAaguidTest {
    private fun registration(flags: Int, aaguid: ByteArray): String {
        val authData = ByteArray(32) + byteArrayOf(flags.toByte()) + ByteArray(4) + aaguid + ByteArray(2)
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(authData)
        return JSONObject().put("response", JSONObject().put("authenticatorData", encoded)).toString()
    }

    @Test
    fun readsTheAaguidWhenAttestedDataIsPresent() {
        assertEquals(
            "584d4354-4150-2d30-3030-303030303033",
            PasskeySlots.aaguidOf(registration(0x45, "XMCTAP-000000003".toByteArray())),
        )
    }

    // A registration from [aaguid] whose clientExtensionResults carry [prf].
    private fun registration(aaguid: String, prf: JSONObject?): String {
        val json = JSONObject(registration(0x45, aaguid.toByteArray()))
        prf?.let { json.put("clientExtensionResults", JSONObject().put("prf", it)) }
        return json.toString()
    }

    private fun aaguidOf(ascii: String) = PasskeySlots.aaguidOf(registration(0x45, ascii.toByteArray()))!!

    @Test
    fun prfAtCreation_resultIsUsed_noneAsksOnce_aKnownOrRememberedProviderFailsAtOnce() {
        val samsung = "SAMSUNG\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000"
        val output = ByteArray(32) { 7 }
        val withResult = JSONObject().put(
            "results",
            JSONObject().put("first", Base64.getUrlEncoder().withoutPadding().encodeToString(output)),
        )
        val enabledOnly = JSONObject().put("enabled", true)
        // Google: the result at creation.
        assertArrayEquals(output, PasskeySlots.prfAtCreation(registration(samsung, withResult), failedAaguid = null))
        assertArrayEquals(
            output,
            PasskeySlots.prfAtCreation(registration(samsung, withResult), failedAaguid = aaguidOf(samsung)),
        )
        // Samsung Pass: enabled only, so one assertion asks.
        assertNull(PasskeySlots.prfAtCreation(registration(samsung, enabledOnly), failedAaguid = null))
        assertNull(PasskeySlots.prfAtCreation(registration(samsung, enabledOnly), failedAaguid = "other"))
        // The same provider after it failed: at once, naming it.
        assertEquals(
            aaguidOf(samsung),
            assertThrows(PasskeyPrfUnsupportedException::class.java) {
                PasskeySlots.prfAtCreation(registration(samsung, enabledOnly), failedAaguid = aaguidOf(samsung))
            }.aaguid,
        )
        // Xiaomi, and enabled false.
        assertThrows(PasskeyPrfUnsupportedException::class.java) {
            PasskeySlots.prfAtCreation(registration("XMCTAP-000000003", null), failedAaguid = null)
        }
        assertThrows(PasskeyPrfUnsupportedException::class.java) {
            PasskeySlots.prfAtCreation(registration(samsung, JSONObject().put("enabled", false)), failedAaguid = null)
        }
    }

    @Test
    fun noAttestedDataOrNoAuthenticatorDataGivesNull() {
        assertNull(PasskeySlots.aaguidOf(registration(0x05, ByteArray(16))))
        assertNull(PasskeySlots.aaguidOf("""{"response":{}}"""))
    }
}
