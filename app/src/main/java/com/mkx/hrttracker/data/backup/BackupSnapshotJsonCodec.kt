package com.mkx.hrttracker.data.backup

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi

object BackupSnapshotJsonCodec {
    private val moshi: Moshi = Moshi.Builder().build()
    private val adapter: JsonAdapter<BackupSnapshot> = moshi
        .adapter(BackupSnapshot::class.java)
        .serializeNulls()
    private val versionEnvelopeAdapter: JsonAdapter<BackupVersionEnvelope> =
        moshi.adapter(BackupVersionEnvelope::class.java)
    private val detailsAdapter: JsonAdapter<BackupDetails> = moshi.adapter(BackupDetails::class.java)

    fun encode(snapshot: BackupSnapshot): String {
        return adapter.toJson(snapshot)
    }

    fun decode(json: String): BackupSnapshot? {
        return adapter.fromJson(json)
    }

    // Read just `snapshotVersion` without touching the rest of the payload, so
    // older backups whose shape no longer matches the current `BackupSnapshot`
    // schema still surface a clean unsupported-version error instead of a
    // missing-field Moshi failure.
    fun peekSnapshotVersion(json: String): Int? {
        return versionEnvelopeAdapter.fromJson(json)?.snapshotVersion
    }

    // As above, only the fields that say which device made the backup and when.
    fun peekDetails(json: String): BackupDetails? = detailsAdapter.fromJson(json)
}

/** Which device made a backup and when ([BackupSnapshot.deviceName] and the rest). */
@JsonClass(generateAdapter = true)
data class BackupDetails(
    val exportedAtEpochMillis: Long? = null,
    val deviceName: String? = null,
    val deviceId: String? = null,
)

@JsonClass(generateAdapter = true)
internal data class BackupVersionEnvelope(val snapshotVersion: Int = 0)
