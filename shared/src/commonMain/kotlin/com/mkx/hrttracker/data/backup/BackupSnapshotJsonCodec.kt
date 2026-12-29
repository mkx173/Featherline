@file:UseSerializers(SnapshotInt::class, SnapshotLong::class, SnapshotString::class)

package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.shared.IOException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.Json

object BackupSnapshotJsonCodec {
    private val writer = Json { encodeDefaults = true }

    @OptIn(ExperimentalSerializationApi::class)
    private val reader = Json {
        ignoreUnknownKeys = true
        // Reading only: a nullable field that isn't there is null.
        explicitNulls = false
    }

    fun encode(snapshot: BackupSnapshot): String {
        return writer.encodeToString(BackupSnapshot.serializer(), snapshot)
            // Up to 1.5.1 these two were written escaped. They can only be inside a string.
            .replace("\u2028", "\\u2028")
            .replace("\u2029", "\\u2029")
    }

    fun decode(json: String): BackupSnapshot? = read(BackupSnapshot.serializer(), json)

    // Read just `snapshotVersion` without touching the rest of the payload, so
    // older backups whose shape no longer matches the current `BackupSnapshot`
    // schema still surface a clean unsupported-version error instead of a
    // missing-field failure.
    fun peekSnapshotVersion(json: String): Int? = read(BackupVersionEnvelope.serializer(), json)?.snapshotVersion

    // As above, only the fields that say which device made the backup and when.
    fun peekDetails(json: String): BackupDetails? = read(BackupDetails.serializer(), json)

    // The library's exceptions are IllegalArgumentExceptions, which to the callers mean a
    // readable snapshot this app refuses.
    private fun <T : Any> read(serializer: KSerializer<T>, json: String): T? = try {
        reader.decodeFromString(serializer.nullable, json)
    } catch (error: RuntimeException) {
        throw IOException("Unable to decode the backup snapshot.", error)
    }
}

/** Which device made a backup and when ([BackupSnapshot.deviceName] and the rest). */
@Serializable
data class BackupDetails(
    val exportedAtEpochMillis: Long? = null,
    val deviceName: String? = null,
    val deviceId: String? = null,
)

@Serializable
internal data class BackupVersionEnvelope(val snapshotVersion: Int = 0)
