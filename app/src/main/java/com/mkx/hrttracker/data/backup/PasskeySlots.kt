package com.mkx.hrttracker.data.backup

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.credentials.CreateCredentialResponse
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialNoCreateOptionException
import androidx.credentials.exceptions.CreateCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.mkx.hrttracker.BuildConfig
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.local.KeystoreWrappedSecret
import com.mkx.hrttracker.util.AppDiagnosticsLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/** No provider on this phone can create or return the passkey. */
class PasskeyProviderUnavailableException(cause: Throwable?) :
    IOException("No passkey provider is available.", cause)

/** A sign-in found none of the passkeys asked for on this phone, whether or not it has a provider. */
class PasskeyNotFoundException(cause: Throwable) : IOException("No passkey here matches.", cause)

/** The user closed the Credential Manager sheet. */
class PasskeyCancelledException(cause: Throwable) : IOException("Passkey request cancelled.", cause)

/** The provider returned no WebAuthn PRF result, so the passkey can't wrap a key. */
class PasskeyPrfUnsupportedException(
    /** The provider's, where the creation said; null on unlock. */
    val aaguid: String? = null,
) : IOException("The passkey provider does not support PRF.")

/**
 * A passkey [PasskeySlots.create] made. [prfOutput] is its PRF result from
 * the creation; null when the password manager gave none (Samsung Pass), and
 * [PasskeySlots.finish] then asks for it with a second sheet.
 */
class CreatedPasskey(
    // The id its keyring slot gets, chosen before: the passkey's name carries its [RecoveryKey.id].
    val slotId: String,
    val credentialId: String,
    val prfSalt: ByteArray,
    val aaguid: String?,
    val prfOutput: ByteArray?,
)

/**
 * Passkey slots (WebAuthn PRF) through Credential Manager. The only class that
 * talks to it; each call takes the Activity its sheet needs and never keeps it.
 * The assertion signature is never checked: the PRF output is all that's used.
 */
@Singleton
class PasskeySlots @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val keyringCrypto: KeyringCrypto,
    private val diagnosticsLogger: AppDiagnosticsLogger = AppDiagnosticsLogger(),
) {
    /**
     * Whether key setup offers a passkey: Android 14 has Credential Manager
     * built in; Android 9–13 only through the Play Services bridge, which only
     * the play flavor carries.
     */
    fun canOffer(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && BuildConfig.FLAVOR == "play")

    /** The AAGUID of the password manager whose last passkey couldn't do PRF, or null. */
    var failedProviderAaguid: String?
        // ponytail: a synchronous prefs read; BackupKeyStore has the file loaded by then.
        get() = prefs.getString(PREF_FAILED_AAGUID, null)
        set(value) {
            if (value == failedProviderAaguid) return
            prefs.edit().apply { if (value == null) remove(PREF_FAILED_AAGUID) else putString(PREF_FAILED_AAGUID, value) }.apply()
        }

    // The backup key's own prefs file, kept out of Auto Backup: the AAGUID is this phone's provider.
    private val prefs by lazy { context.getSharedPreferences(KeystoreWrappedSecret.PREFS_NAME, Context.MODE_PRIVATE) }

    /**
     * Creates a passkey: the first system sheet. [sharedPrfSalt] is the base64
     * salt of the keyring's other passkey slots, null for its first: with one
     * salt, [unlock] offers every passkey in one sheet. Each passkey's PRF
     * output differs whatever the salt. [finish] then wraps the MK under it,
     * in a slot of [slotId] ([KeyringCrypto.freshSlotId]).
     */
    suspend fun create(activity: Activity, slotId: String, sharedPrfSalt: String? = null): CreatedPasskey {
        // Credential Manager has no passkeys below Android 9.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) throw PasskeyProviderUnavailableException(null)
        val random = SecureRandom()
        // The line a password manager shows under the site: the app's own name
        // and the slot's ID, so a debug build's passkey reads "Featherline Debug
        // backup (7ad3f1)", and the app's row finds its entry.
        val userName = RecoveryKey.entryName("${activity.getString(R.string.app_name)} backup", RecoveryKey.passkeyId(slotId))
        // An adopted keyring's salt that isn't one this build would write is not shared.
        val prfSalt = sharedPrfSalt
            ?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            ?.takeIf { it.size == PRF_SALT_LENGTH_BYTES }
            ?: ByteArray(PRF_SALT_LENGTH_BYTES).also(random::nextBytes)
        val createJson = JSONObject()
            .put("rp", JSONObject().put("id", RP_ID).put("name", RP_NAME))
            .put(
                "user",
                JSONObject()
                    .put("id", base64Url(ByteArray(16).also(random::nextBytes)))
                    .put("name", userName)
                    .put("displayName", userName),
            )
            .put("challenge", base64Url(ByteArray(32).also(random::nextBytes)))
            .put(
                "pubKeyCredParams",
                JSONArray()
                    .put(JSONObject().put("type", "public-key").put("alg", -7))
                    .put(JSONObject().put("type", "public-key").put("alg", -257)),
            )
            .put(
                "authenticatorSelection",
                JSONObject()
                    // Platform passkeys only: GPM's "save to a security key"
                    // route can't deliver PRF on Android (security keys have
                    // their own slots).
                    .put("authenticatorAttachment", "platform")
                    .put("residentKey", "required")
                    .put("requireResidentKey", true)
                    .put("userVerification", "required"),
            )
            .put("extensions", prfExtension(prfSalt))
            .toString()
        val response: CreateCredentialResponse = try {
            CredentialManager.create(activity)
                .createCredential(activity, CreatePublicKeyCredentialRequest(createJson))
        } catch (error: CreateCredentialException) {
            diagnosticsLogger.warning(
                TAG,
                "passkey_create_failed type=${error.type} message=${error.errorMessage}",
                error,
            )
            throw mapCreateError(error)
        }
        val registrationJson = (response as? CreatePublicKeyCredentialResponse)?.registrationResponseJson
            ?: throw IOException("Credential Manager returned no passkey.")
        val registrationExtensions = JSONObject(registrationJson).optJSONObject("clientExtensionResults")
        // Key names only: the values would include the PRF output.
        diagnosticsLogger.info(
            TAG,
            "passkey_created aaguid=${aaguidOf(registrationJson)} prfKeys=${registrationExtensions?.optJSONObject("prf")?.keys()?.asSequence()?.toList()}",
        )
        return CreatedPasskey(
            slotId = slotId,
            credentialId = JSONObject(registrationJson).getString("id"),
            prfSalt = prfSalt,
            aaguid = aaguidOf(registrationJson),
            prfOutput = prfAtCreation(registrationJson, failedProviderAaguid)
                ?.also { diagnosticsLogger.info(TAG, "passkey_prf_from_creation") },
        )
    }

    /**
     * Wraps [mk] under [created]. Without a PRF result from the creation this
     * asserts it once (the second system sheet) for one. Zeroes the output.
     */
    suspend fun finish(activity: Activity, created: CreatedPasskey, mk: ByteArray): KeyringSlot {
        val prfOutput = created.prfOutput ?: assertCreated(activity, created)
        return try {
            keyringCrypto.wrapPasskeySlot(
                mk = mk,
                prfOutput = prfOutput,
                rpId = RP_ID,
                credentialId = created.credentialId,
                prfSalt = Base64.getEncoder().encodeToString(created.prfSalt),
                now = System.currentTimeMillis(),
                aaguid = created.aaguid,
                slotId = created.slotId,
            )
        } finally {
            prfOutput.fill(0)
        }
    }

    /** Unlocks MK from whichever of [slots] the user picks. The caller zeroes the MK. */
    suspend fun unlock(activity: Activity, slots: List<KeyringSlot>): Pair<KeyringSlot, ByteArray> {
        val passkeySlots = slots.filter { it.type == KeyringCrypto.SLOT_TYPE_PASSKEY }
        require(passkeySlots.isNotEmpty()) { "No passkey slot." }
        // One request per salt. A keyring's passkey slots share theirs (see
        // [add]), so in practice this is one sheet listing all of them.
        var lastError: IOException? = null
        for ((salt, group) in passkeySlots.groupBy { requireNotNull(it.prfSalt) }) {
            val (credentialId, prfOutput) = try {
                assert(activity, group.map { requireNotNull(it.credentialId) }, Base64.getDecoder().decode(salt))
            } catch (error: PasskeyNotFoundException) {
                // None of this group's passkeys is on the phone; try the next salt.
                lastError = error
                continue
            } catch (error: PasskeyProviderUnavailableException) {
                lastError = error
                continue
            }
            try {
                val slot = group.firstOrNull { sameId(it.credentialId, credentialId) }
                    ?: throw IOException("The passkey returned is not in this keyring.")
                return slot to unwrap(slot, prfOutput)
            } finally {
                prfOutput.fill(0)
            }
        }
        throw checkNotNull(lastError)
    }

    /** E2 re-link: the same passkey and salt, wrapping [newMk] in a new slot. */
    suspend fun rewrap(activity: Activity, slot: KeyringSlot, newMk: ByteArray): KeyringSlot {
        val credentialId = requireNotNull(slot.credentialId)
        val prfSalt = requireNotNull(slot.prfSalt)
        val (_, prfOutput) = assert(activity, listOf(credentialId), Base64.getDecoder().decode(prfSalt))
        return try {
            // Proves it's the same passkey before the new MK goes under it: a
            // provider may hand back another one with the same name. The old
            // MK also opens the slot's meta, which moves to the new one.
            val oldMk = unwrap(slot, prfOutput)
            val aaguid = try {
                keyringCrypto.slotAaguid(slot, oldMk)
            } finally {
                oldMk.fill(0)
            }
            keyringCrypto.wrapPasskeySlot(
                mk = newMk,
                prfOutput = prfOutput,
                rpId = slot.rpId ?: RP_ID,
                credentialId = credentialId,
                prfSalt = prfSalt,
                now = System.currentTimeMillis(),
                aaguid = aaguid,
                // The same id, so the passkey keeps the ID its name carries.
                slotId = slot.id,
            )
        } finally {
            prfOutput.fill(0)
        }
    }

    // The PRF output of the passkey just created, by assertion.
    private suspend fun assertCreated(activity: Activity, created: CreatedPasskey): ByteArray {
        // Google Password Manager doesn't list a passkey for an allow list
        // until minutes after creating it; it returns the PRF result at
        // creation, so it never gets here.
        val (assertedId, prfOutput) = try {
            assert(activity, listOf(created.credentialId), created.prfSalt)
        } catch (_: PasskeyPrfUnsupportedException) {
            // No PRF on get either: this provider can't do it.
            throw PasskeyPrfUnsupportedException(created.aaguid)
        }
        if (!sameId(assertedId, created.credentialId)) {
            prfOutput.fill(0)
            throw IOException("The passkey returned is not the one just created.")
        }
        return prfOutput
    }

    private fun unwrap(slot: KeyringSlot, prfOutput: ByteArray): ByteArray = try {
        keyringCrypto.unwrapPasskeySlot(slot, prfOutput)
    } catch (error: Exception) {
        throw IOException("The passkey does not unlock its slot.", error)
    }

    // Returns the asserted credential id and its 32-byte PRF output.
    private suspend fun assert(
        activity: Activity,
        credentialIds: List<String>,
        prfSalt: ByteArray,
    ): Pair<String, ByteArray> {
        // Credential Manager has no passkeys below Android 9.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) throw PasskeyProviderUnavailableException(null)
        val allowCredentials = JSONArray()
        credentialIds.forEach { allowCredentials.put(JSONObject().put("type", "public-key").put("id", it)) }
        val getJson = JSONObject()
            .put("rpId", RP_ID)
            .put("challenge", base64Url(ByteArray(32).also(SecureRandom()::nextBytes)))
            .apply { if (credentialIds.isNotEmpty()) put("allowCredentials", allowCredentials) }
            .put("userVerification", "required")
            .put("extensions", prfExtension(prfSalt))
            .toString()
        diagnosticsLogger.info(TAG, "passkey_assert_start allow=${credentialIds.size}")
        val credential = try {
            CredentialManager.create(activity).getCredential(
                activity,
                GetCredentialRequest(listOf(GetPublicKeyCredentialOption(getJson))),
            ).credential
        } catch (error: GetCredentialException) {
            diagnosticsLogger.warning(
                TAG,
                "passkey_assert_failed type=${error.type} message=${error.errorMessage}",
                error,
            )
            throw when (error) {
                is GetCredentialCancellationException -> PasskeyCancelledException(error)
                is NoCredentialException -> PasskeyNotFoundException(error)
                is GetCredentialProviderConfigurationException -> PasskeyProviderUnavailableException(error)
                else -> IOException("Passkey assertion failed.", error)
            }
        }
        val assertionJson = (credential as? PublicKeyCredential)?.authenticationResponseJson
            ?: throw IOException("Credential Manager returned no passkey.")
        val assertion = JSONObject(assertionJson)
        val extensionResults = assertion.optJSONObject("clientExtensionResults")
        val first = extensionResults
            ?.optJSONObject("prf")
            ?.optJSONObject("results")
            ?.optString("first")
            ?.takeIf { it.isNotEmpty() }
            ?: run {
                // Key names only: the values would be the PRF output.
                diagnosticsLogger.warning(
                    TAG,
                    "passkey_prf_missing extensionKeys=${extensionResults?.keys()?.asSequence()?.toList()}",
                )
                throw PasskeyPrfUnsupportedException()
            }
        val prfOutput = decodeBase64Url(first)
        if (prfOutput.size != PRF_OUTPUT_LENGTH_BYTES) {
            prfOutput.fill(0)
            throw PasskeyPrfUnsupportedException()
        }
        return assertion.getString("id") to prfOutput
    }

    private fun mapCreateError(error: CreateCredentialException): IOException = when (error) {
        is CreateCredentialCancellationException -> PasskeyCancelledException(error)
        is CreateCredentialProviderConfigurationException,
        is CreateCredentialNoCreateOptionException -> PasskeyProviderUnavailableException(error)
        else -> IOException("Passkey creation failed.", error)
    }

    private fun prfExtension(prfSalt: ByteArray) = JSONObject().put(
        "prf",
        JSONObject().put("eval", JSONObject().put("first", base64Url(prfSalt))),
    )

    private fun sameId(a: String?, b: String): Boolean =
        a != null && a.trimEnd('=') == b.trimEnd('=')

    private fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    companion object {
        private const val TAG = "PasskeySlots"

        // The provider's AAGUID from the registration's authenticatorData
        // (bytes 37..52, present when the attested-data flag 0x40 is set).
        internal fun aaguidOf(registrationJson: String): String? = runCatching {
            val authData = Base64.getUrlDecoder().decode(
                JSONObject(registrationJson).getJSONObject("response").getString("authenticatorData").trimEnd('='),
            )
            if (authData.size < 53 || authData[32].toInt() and 0x40 == 0) return@runCatching null
            val hex = authData.copyOfRange(37, 53).joinToString("") { "%02x".format(it) }
            "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
        }.getOrNull()

        /**
         * The PRF output a registration carries, or null when it has none and
         * one assertion must ask (Samsung Pass gives only `enabled: true`).
         * Throws where asking can't help: `enabled: false`, or no result from
         * a provider known to ignore PRF or [failedAaguid], the one that
         * failed last time.
         */
        internal fun prfAtCreation(registrationJson: String, failedAaguid: String?): ByteArray? {
            val aaguid = aaguidOf(registrationJson)
            val prf = JSONObject(registrationJson).optJSONObject("clientExtensionResults")?.optJSONObject("prf")
            if (prf?.has("enabled") == true && !prf.optBoolean("enabled")) throw PasskeyPrfUnsupportedException(aaguid)
            val output = prf?.optJSONObject("results")?.optString("first")?.takeIf { it.isNotEmpty() }?.let { first ->
                val bytes = decodeBase64Url(first)
                if (bytes.size == PRF_OUTPUT_LENGTH_BYTES) bytes else null.also { bytes.fill(0) }
            }
            if (output == null && aaguid != null && (aaguid in NO_PRF_AAGUIDS || aaguid == failedAaguid)) {
                throw PasskeyPrfUnsupportedException(aaguid)
            }
            return output
        }

        // Providers send base64url; tolerate padding or the standard alphabet.
        private fun decodeBase64Url(value: String): ByteArray =
            Base64.getUrlDecoder().decode(value.trimEnd('=').replace('+', '-').replace('/', '_'))

        private const val PREF_FAILED_AAGUID = "passkey_failed_provider_aaguid"

        /** "Change password manager": the system's own settings for them, Android 14 and later. */
        val canOpenProviderSettings: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

        fun openProviderSettings(context: Context) {
            if (!canOpenProviderSettings) return
            // ponytail: a cancelled PendingIntent does nothing; the chip stays for another tap.
            runCatching { CredentialManager.create(context).createSettingsPendingIntent().send() }
        }

        // Providers measured to ignore PRF on both create and get, so Add
        // fails at once instead of asking for a second sign-in. Xiaomi's
        // own provider (ASCII "XMCTAP-000000003"), HyperOS, 2026-12-01.
        private val NO_PRF_AAGUIDS = setOf("584d4354-4150-2d30-3030-303030303033")

        // What a password manager lists the passkey under. It must serve
        // /.well-known/assetlinks.json itself, with no redirect.
        const val RP_ID = "featherline.asterismlabs.io"
        private const val RP_NAME = "Featherline"
        private const val PRF_SALT_LENGTH_BYTES = 32
        private const val PRF_OUTPUT_LENGTH_BYTES = 32
    }
}
