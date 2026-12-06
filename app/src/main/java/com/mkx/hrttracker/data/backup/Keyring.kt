package com.mkx.hrttracker.data.backup

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.io.IOException
import java.util.Base64
import java.util.UUID
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

@JsonClass(generateAdapter = true)
data class Keyring(
    val version: Int,
    val createdAt: Long,
    val mkCheck: String,
    // The recovery key under a key derived from MK, so a phone that unlocked
    // with a passkey can still show it (E1). Null in keyrings from before 1.6.
    val recoveryKeyWrapped: String? = null,
    val slots: List<KeyringSlot>,
)

// The read model: one flat shape for every slot type. Fields this build does
// not know are skipped by Moshi, and slots are picked by [type], so a keyring
// from a newer build still opens with the recovery key. A slot that doesn't fit
// this shape is left out of the read model, not the keyring ([KeyringCrypto.decode]).
// Slot writes edit the stored JSON through [KeyringJson] instead, so nothing
// here needs modelling for a newer build's fields to survive them.
@JsonClass(generateAdapter = true)
data class KeyringSlot(
    val type: String,
    val id: String,
    val createdAt: Long,
    val wrapped: String,
    // Passkey and security-key slots: base64url credential id and base64 GCM
    // nonce, plus the base64 PRF salt (passkey) or hmac-secret salt (security key).
    val rpId: String? = null,
    val credentialId: String? = null,
    val prfSalt: String? = null,
    val nonce: String? = null,
    val hmacSalt: String? = null,
    // Passkey and security-key slots made from 1.7b: base64 nonce || AES-256-GCM
    // under a key derived from MK (aad = slot id) of {"aaguid": "...", "name": "..."},
    // so the keyring, readable in every backup file, names no password manager, key
    // model or key. Null in older slots and where there is neither.
    val meta: String? = null,
    // [meta]'s AAGUID and a security key's name once opened with MK. Never written:
    // only this process sees them.
    @Transient val aaguid: String? = null,
    @Transient val name: String? = null,
)

// Moshi's generated adapter skips names it doesn't know, so a build before `name` reads its AAGUID.
@JsonClass(generateAdapter = true)
internal data class KeyringSlotMeta(val aaguid: String? = null, val name: String? = null)

/** [RecoveryKey.id] of the keyring's recovery key: from the first recovery slot, the one that key opens. */
val Keyring.recoveryKeyId: String?
    get() = slots.firstOrNull { it.type == KeyringCrypto.SLOT_TYPE_RECOVERY }?.keyId

/**
 * A recovery slot's [RecoveryKey.id], a passkey slot's [RecoveryKey.passkeyId]. A security key's
 * slot has none: the key stores no name.
 */
val KeyringSlot.keyId: String?
    get() = when (type) {
        KeyringCrypto.SLOT_TYPE_RECOVERY -> RecoveryKey.id(id)
        KeyringCrypto.SLOT_TYPE_PASSKEY -> RecoveryKey.passkeyId(id)
        else -> null
    }

// The recovery slot's GCM tag failed: the key was typed wrong, not a corrupt file.
class WrongRecoveryKeyException(cause: Throwable) :
    IOException("The recovery key does not unlock this keyring.", cause)

@Singleton
class KeyringCrypto internal constructor(
    private val backupCrypto: BackupCrypto,
    // Fixed only to generate the frozen vectors (crypto-vectors-v4.json).
    private val newRandom: () -> SecureRandom,
    private val newSlotId: () -> String,
) {
    @Inject
    constructor(backupCrypto: BackupCrypto) : this(backupCrypto, ::SecureRandom, { UUID.randomUUID().toString() })

    // Lets a device holding MK recognise its own keyring without unwrapping a
    // slot. Truncated HMAC under a random 256-bit key, so it reveals nothing.
    fun mkCheck(mk: ByteArray): String {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(mk, HMAC_ALGORITHM))
        val digest = mac.doFinal(MK_CHECK_LABEL.toByteArray(Charsets.UTF_8))
        return try {
            Base64.getEncoder().encodeToString(digest.copyOf(MK_CHECK_LENGTH_BYTES))
        } finally {
            digest.fill(0)
        }
    }

    /** Whether [keyring] is [mk]'s. */
    fun mkCheckMatches(mk: ByteArray, keyring: Keyring): Boolean = MessageDigest.isEqual(
        mkCheck(mk).toByteArray(Charsets.UTF_8),
        keyring.mkCheck.toByteArray(Charsets.UTF_8),
    )

    /**
     * An id for a recovery or passkey slot not made yet: the setup names its recovery key by
     * [RecoveryKey.id], and a passkey its password manager entry by [RecoveryKey.passkeyId]
     * ([keyId]), before the slot exists. Made again until [isFree] takes its key ID, so one
     * phone's keys never share one.
     */
    fun freshSlotId(keyId: (slotId: String) -> String = RecoveryKey::id, isFree: (keyId: String) -> Boolean): String {
        // ponytail: 100 tries, then the last is taken. Of 8.4 million IDs, 100 misses in
        // a row need nearly all of them used on one phone.
        var slotId = newSlotId()
        repeat(MAX_SLOT_ID_TRIES - 1) {
            if (isFree(keyId(slotId))) return slotId
            slotId = newSlotId()
        }
        return slotId
    }

    // [recoveryKey] is the canonical form from [RecoveryKey.parse] or [RecoveryKey.generate].
    fun newKeyring(
        mk: ByteArray,
        recoveryKey: String,
        now: Long,
        recoverySlotId: String = newSlotId(),
    ): Keyring {
        val recoveryKeyChars = recoveryKey.toCharArray()
        val wrapped = try {
            backupCrypto.encrypt(plaintext = mk, password = recoveryKeyChars, secureRandom = newRandom())
        } finally {
            recoveryKeyChars.fill(' ')
        }
        return Keyring(
            version = KEYRING_VERSION,
            createdAt = now,
            mkCheck = mkCheck(mk),
            recoveryKeyWrapped = wrapRecoveryKey(mk, recoveryKey),
            slots = listOf(
                KeyringSlot(
                    type = SLOT_TYPE_RECOVERY,
                    id = recoverySlotId,
                    createdAt = now,
                    wrapped = Base64.getEncoder().encodeToString(wrapped),
                )
            ),
        )
    }

    fun unwrapRecovery(
        keyring: Keyring,
        recoveryKey: String,
    ): ByteArray {
        val slot = requireNotNull(keyring.slots.firstOrNull { it.type == SLOT_TYPE_RECOVERY }) {
            "Keyring has no recovery slot."
        }
        val wrapped = Base64.getDecoder().decode(slot.wrapped)
        val recoveryKeyChars = recoveryKey.toCharArray()
        val mk = try {
            backupCrypto.decrypt(encryptedBytes = wrapped, password = recoveryKeyChars)
        } catch (error: IOException) {
            if (error.cause is AEADBadTagException) throw WrongRecoveryKeyException(error)
            throw error
        } finally {
            recoveryKeyChars.fill(' ')
            wrapped.fill(0)
        }
        if (mk.size != MK_LENGTH_BYTES) {
            mk.fill(0)
            throw IllegalArgumentException("Keyring recovery slot holds ${mk.size} bytes, expected $MK_LENGTH_BYTES.")
        }
        return mk
    }

    /** The recovery key from [Keyring.recoveryKeyWrapped]; null when the keyring has none. */
    fun unwrapRecoveryKey(keyring: Keyring, mk: ByteArray): String? {
        val sealed = Base64.getDecoder().decode(keyring.recoveryKeyWrapped ?: return null)
        require(sealed.size > GCM_NONCE_LENGTH_BYTES) { "recoveryKeyWrapped is too short." }
        val key = recoveryWrapKey(mk)
        val plaintext = try {
            gcm(
                Cipher.DECRYPT_MODE, key, sealed.copyOf(GCM_NONCE_LENGTH_BYTES), RECOVERY_WRAP_AAD,
                sealed.copyOfRange(GCM_NONCE_LENGTH_BYTES, sealed.size),
            )
        } finally {
            key.fill(0)
        }
        return try {
            String(plaintext, Charsets.UTF_8)
        } finally {
            plaintext.fill(0)
        }
    }

    /** A passkey slot wrapping [mk] under the 32-byte WebAuthn PRF output. */
    fun wrapPasskeySlot(
        mk: ByteArray,
        prfOutput: ByteArray,
        rpId: String,
        credentialId: String,
        prfSalt: String,
        now: Long,
        aaguid: String? = null,
        // From [freshSlotId] before the passkey was made: its [RecoveryKey.passkeyId] is in the passkey's name.
        slotId: String = newSlotId(),
    ): KeyringSlot = wrapSlot(SLOT_TYPE_PASSKEY, mk, prfOutput, now, slotId).copy(
        rpId = rpId,
        credentialId = credentialId,
        prfSalt = prfSalt,
    ).withMeta(mk, aaguid)

    /** MK from a passkey slot; a wrong PRF output fails the GCM tag. The caller zeroes it. */
    fun unwrapPasskeySlot(slot: KeyringSlot, prfOutput: ByteArray): ByteArray {
        require(slot.type == SLOT_TYPE_PASSKEY) { "Not a passkey slot." }
        return unwrapSlot(slot, prfOutput)
    }

    /** A security-key slot wrapping [mk] under the key's 32-byte hmac-secret output. */
    fun wrapSecurityKeySlot(
        mk: ByteArray,
        hmacOutput: ByteArray,
        rpId: String,
        credentialId: String,
        hmacSalt: String,
        now: Long,
        aaguid: String? = null,
        name: String? = null,
    ): KeyringSlot = wrapSlot(SLOT_TYPE_SECURITY_KEY, mk, hmacOutput, now).copy(
        rpId = rpId,
        credentialId = credentialId,
        hmacSalt = hmacSalt,
    ).withMeta(mk, aaguid, name)

    /** MK from a security-key slot; a wrong hmac-secret output fails the GCM tag. The caller zeroes it. */
    fun unwrapSecurityKeySlot(slot: KeyringSlot, hmacOutput: ByteArray): ByteArray {
        require(slot.type == SLOT_TYPE_SECURITY_KEY) { "Not a security-key slot." }
        return unwrapSlot(slot, hmacOutput)
    }

    /**
     * [slot]'s meta, opened with [mk]; null when it has none or it doesn't
     * open (another MK's, damaged, a newer build's shape).
     */
    internal fun slotMeta(slot: KeyringSlot, mk: ByteArray): KeyringSlotMeta? {
        val sealed = slot.meta ?: return null
        return runCatching { metaAdapter.fromJson(openMeta(sealed, slot.id, mk)) }.getOrNull()
    }

    /** The AAGUID in [slot]'s meta ([slotMeta]). */
    fun slotAaguid(slot: KeyringSlot, mk: ByteArray): String? = slotMeta(slot, mk)?.aaguid

    /** [slots] with each one's [KeyringSlot.aaguid] and [KeyringSlot.name] filled from its meta. */
    fun withOpenedMeta(slots: List<KeyringSlot>, mk: ByteArray): List<KeyringSlot> = slots.map { slot ->
        slot.meta?.let { slotMeta(slot, mk) }?.let { slot.copy(aaguid = it.aaguid, name = it.name) } ?: slot
    }

    /**
     * [keyringJson] with the meta of the slot whose id is [slotId] naming it [name]
     * (null: no name). Every other byte as stored, the meta's other fields too.
     * Throws where the slot's meta doesn't open with [mk].
     */
    fun renameSlot(keyringJson: String, slotId: String, mk: ByteArray, name: String?): String {
        val stored = KeyringJson.parse(keyringJson)
        return stored.withSlots(
            stored.slots.map { slot ->
                if (KeyringJson.stringField(slot, "id") != slotId) return@map slot
                val meta = KeyringJson.stringField(slot, "meta")?.let { openMeta(it, slotId, mk) } ?: "{}"
                val named = KeyringJson.parseMembers(meta).withMember("name", name?.let(stringAdapter::toJson))
                KeyringJson.parseMembers(slot).withMember("meta", stringAdapter.toJson(sealMeta(named, slotId, mk)))
            }
        )
    }

    // [aaguid] and [name] sealed into the slot's meta under [mk], bound to the slot id.
    private fun KeyringSlot.withMeta(mk: ByteArray, aaguid: String?, name: String? = null): KeyringSlot {
        val known = aaguid?.lowercase()?.takeIf { it != ZERO_AAGUID }
        if (known == null && name == null) return this
        val sealed = sealMeta(metaAdapter.toJson(KeyringSlotMeta(known, name)), id, mk)
        return copy(meta = sealed, aaguid = known, name = name)
    }

    // A meta's JSON, as base64 nonce || AES-256-GCM under [metaKey], aad = the slot id.
    private fun sealMeta(json: String, slotId: String, mk: ByteArray): String {
        val key = metaKey(mk)
        val nonce = ByteArray(GCM_NONCE_LENGTH_BYTES).also(newRandom()::nextBytes)
        val sealed = try {
            gcm(Cipher.ENCRYPT_MODE, key, nonce, slotId.toByteArray(Charsets.UTF_8), json.toByteArray(Charsets.UTF_8))
        } finally {
            key.fill(0)
        }
        return Base64.getEncoder().encodeToString(nonce + sealed)
    }

    private fun openMeta(sealed: String, slotId: String, mk: ByteArray): String {
        val bytes = Base64.getDecoder().decode(sealed)
        require(bytes.size > GCM_NONCE_LENGTH_BYTES) { "meta is too short." }
        val key = metaKey(mk)
        val json = try {
            gcm(
                Cipher.DECRYPT_MODE, key, bytes.copyOf(GCM_NONCE_LENGTH_BYTES), slotId.toByteArray(Charsets.UTF_8),
                bytes.copyOfRange(GCM_NONCE_LENGTH_BYTES, bytes.size),
            )
        } finally {
            key.fill(0)
        }
        return String(json, Charsets.UTF_8)
    }

    private fun metaKey(mk: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(mk, HMAC_ALGORITHM))
        return mac.doFinal(SLOT_META_LABEL.toByteArray(Charsets.UTF_8))
    }

    // AES-256-GCM under a 32-byte PRF or hmac-secret output, aad = the slot id.
    private fun wrapSlot(type: String, mk: ByteArray, secret: ByteArray, now: Long, id: String = newSlotId()): KeyringSlot {
        require(secret.size == SLOT_SECRET_LENGTH_BYTES) { "Slot secret must be 32 bytes." }
        val nonce = ByteArray(GCM_NONCE_LENGTH_BYTES).also(newRandom()::nextBytes)
        val wrapped = gcm(Cipher.ENCRYPT_MODE, secret, nonce, id.toByteArray(Charsets.UTF_8), mk)
        val encoder = Base64.getEncoder()
        return KeyringSlot(
            type = type,
            id = id,
            createdAt = now,
            wrapped = encoder.encodeToString(wrapped),
            nonce = encoder.encodeToString(nonce),
        )
    }

    private fun unwrapSlot(slot: KeyringSlot, secret: ByteArray): ByteArray {
        require(secret.size == SLOT_SECRET_LENGTH_BYTES) { "Slot secret must be 32 bytes." }
        val decoder = Base64.getDecoder()
        val mk = gcm(
            Cipher.DECRYPT_MODE, secret, decoder.decode(requireNotNull(slot.nonce)),
            slot.id.toByteArray(Charsets.UTF_8), decoder.decode(slot.wrapped),
        )
        if (mk.size != MK_LENGTH_BYTES) {
            mk.fill(0)
            throw IllegalArgumentException("Slot ${slot.type} holds ${mk.size} bytes, expected $MK_LENGTH_BYTES.")
        }
        return mk
    }

    private fun wrapRecoveryKey(mk: ByteArray, recoveryKey: String): String {
        val key = recoveryWrapKey(mk)
        val nonce = ByteArray(GCM_NONCE_LENGTH_BYTES).also(newRandom()::nextBytes)
        val plaintext = recoveryKey.toByteArray(Charsets.UTF_8)
        return try {
            Base64.getEncoder().encodeToString(nonce + gcm(Cipher.ENCRYPT_MODE, key, nonce, RECOVERY_WRAP_AAD, plaintext))
        } finally {
            key.fill(0)
            plaintext.fill(0)
        }
    }

    private fun recoveryWrapKey(mk: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(mk, HMAC_ALGORITHM))
        return mac.doFinal(RECOVERY_WRAP_LABEL.toByteArray(Charsets.UTF_8))
    }

    private fun gcm(mode: Int, key: ByteArray, nonce: ByteArray, aad: ByteArray, input: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
        cipher.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_LENGTH_BITS, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(input)
    }

    /**
     * Throws [IllegalArgumentException] (or [IOException] from the recovery
     * slot's header) where a field the recovery key needs isn't what this
     * build writes: a damaged file, which Unlock would only call a wrong key.
     * Other slots don't count: [decode] already left out the ones this build
     * can't use. Damage inside a slot's ciphertext still reads as a wrong key:
     * its tag can't tell.
     */
    fun requireIntact(keyring: Keyring) {
        val decoder = Base64.getDecoder()
        require(decoder.decode(keyring.mkCheck).size == MK_CHECK_LENGTH_BYTES) { "mkCheck is malformed." }
        keyring.recoveryKeyWrapped?.let {
            require(decoder.decode(it).size > GCM_NONCE_LENGTH_BYTES) { "recoveryKeyWrapped is malformed." }
        }
        val recovery = requireNotNull(keyring.slots.firstOrNull { it.type == SLOT_TYPE_RECOVERY }) {
            "Keyring has no readable recovery slot."
        }
        val wrapped = try {
            decoder.decode(recovery.wrapped)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Keyring recovery slot is malformed.", error)
        }
        backupCrypto.validateEncryptedBackupContainer(wrapped)
    }

    fun encode(keyring: Keyring): String = adapter.toJson(keyring)

    /** [keyringJson] with [slot] appended; every other byte as stored. */
    fun addSlot(keyringJson: String, slot: KeyringSlot): String {
        val stored = KeyringJson.parse(keyringJson)
        return stored.withSlots(stored.slots + slotAdapter.toJson(slot))
    }

    /** [keyringJson] without the slot whose id is [slotId]; every other byte as stored. */
    fun removeSlot(keyringJson: String, slotId: String): String {
        val stored = KeyringJson.parse(keyringJson)
        return stored.withSlots(stored.slots.filterNot { KeyringJson.stringField(it, "id") == slotId })
    }

    // Input is untrusted (read from a backup header before any tag check), so it
    // is size-capped first and every malformed shape becomes IllegalArgumentException.
    // A newer keyring version is NewerBackupVersionException, checked before
    // anything else: that version may have changed any other member.
    fun decode(json: String): Keyring {
        require(
            json.length <= BackupCrypto.MAX_KEYRING_JSON_BYTES &&
                    json.toByteArray(Charsets.UTF_8).size <= BackupCrypto.MAX_KEYRING_JSON_BYTES
        ) {
            "Keyring exceeds the maximum supported size."
        }
        // Only the top-level object first: a newer version may have changed the slot list too.
        val stored = KeyringJson.parseMembers(json)
        val version = stored.member("version")?.let { runCatching { versionAdapter.fromJson(it) }.getOrNull() }
        requireNotNull(version) { "Keyring has no version." }
        if (version > KEYRING_VERSION) throw NewerBackupVersionException("Keyring version $version is newer.")
        require(version == KEYRING_VERSION) { "Unsupported keyring version: $version." }
        val slots = stored.slots
        // The members with no slots, then each slot on its own: one this build
        // can't read is left out, not the whole keyring.
        val keyring = try {
            adapter.fromJson(stored.withSlots(emptyList()))
        } catch (error: Exception) {
            throw IllegalArgumentException("Keyring is malformed.", error)
        }
        requireNotNull(keyring) { "Keyring is empty." }
        return keyring.copy(slots = slots.mapNotNull(::readableSlot))
    }

    // Readers skip slots they can't use and writers keep them (docs/backup-format.md):
    // null for a slot without an id, createdAt or string wrapped, or a passkey or
    // security-key slot whose fields can't unwrap MK (a credential id that isn't
    // base64url among them: unlock decodes every id in the slot's group). Unknown types pass: every
    // reader picks slots by type, so they are never tried.
    private fun readableSlot(json: String): KeyringSlot? {
        val slot = runCatching { slotAdapter.fromJson(json) }.getOrNull() ?: return null
        if (slot.type != SLOT_TYPE_PASSKEY && slot.type != SLOT_TYPE_SECURITY_KEY) return slot
        return slot.takeIf {
            runCatching {
                val decoder = Base64.getDecoder()
                Base64.getUrlDecoder().decode(requireNotNull(slot.credentialId).trimEnd('='))
                decoder.decode(requireNotNull(if (slot.type == SLOT_TYPE_PASSKEY) slot.prfSalt else slot.hmacSalt))
                require(decoder.decode(requireNotNull(slot.nonce)).size == GCM_NONCE_LENGTH_BYTES)
                require(decoder.decode(slot.wrapped).size == MK_LENGTH_BYTES + GCM_TAG_LENGTH_BITS / Byte.SIZE_BITS)
            }.isSuccess
        }
    }

    companion object {
        private const val KEYRING_VERSION = 1
        const val SLOT_TYPE_RECOVERY = "recovery"
        const val SLOT_TYPE_PASSKEY = "passkey"
        const val SLOT_TYPE_SECURITY_KEY = "securityKey"
        private const val SLOT_SECRET_LENGTH_BYTES = 32
        private const val MAX_SLOT_ID_TRIES = 100
        private const val GCM_NONCE_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val RECOVERY_WRAP_LABEL = "featherline-recovery-wrap-v1"
        private val RECOVERY_WRAP_AAD = "recoveryKeyWrapped".toByteArray(Charsets.UTF_8)
        private const val SLOT_META_LABEL = "featherline-slot-meta-v1"
        private const val ZERO_AAGUID = "00000000-0000-0000-0000-000000000000"
        private const val MK_LENGTH_BYTES = 32
        private const val MK_CHECK_LENGTH_BYTES = 16
        private const val MK_CHECK_LABEL = "featherline-keyring-check-v1"
        private const val HMAC_ALGORITHM = "HmacSHA256"
        private val moshi = Moshi.Builder().build()
        private val adapter: JsonAdapter<Keyring> = moshi.adapter(Keyring::class.java)
        private val versionAdapter: JsonAdapter<Int> = moshi.adapter(Int::class.java)
        private val slotAdapter: JsonAdapter<KeyringSlot> = moshi.adapter(KeyringSlot::class.java)
        private val metaAdapter: JsonAdapter<KeyringSlotMeta> = moshi.adapter(KeyringSlotMeta::class.java)
        private val stringAdapter: JsonAdapter<String> = moshi.adapter(String::class.java)
    }
}
