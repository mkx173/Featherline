package com.mkx.hrttracker.data.repository

import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.E2CalibrationMetadataEntity
import com.mkx.hrttracker.model.bloodtest.BloodAnalyteKey
import com.mkx.hrttracker.model.pk.E2CalibrationDisposition
import com.mkx.hrttracker.model.pk.E2CalibrationMetadata
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PkCalibrationStorageRepository @Inject constructor(
    private val databaseHolder: DatabaseHolder,
    private val homeSnapshotRepository: HomeSnapshotRepository,
) {
    suspend fun getAllMetadata(): List<E2CalibrationMetadata> {
        return databaseHolder.get().pkCalibrationDao().getAllMetadata()
            .map(E2CalibrationMetadataEntity::toModel)
    }

    /**
     * Writes review metadata through Home's mutation sequence so the Home
     * generation bumps and the fit is solved again. The target is checked
     * inside the write transaction: only a built-in E2 or T result, the two
     * an estimate is calibrated from, may carry calibration metadata. AUTO is "no choice", so it deletes the row; the
     * table holds explicit choices only.
     */
    suspend fun saveMetadata(metadata: E2CalibrationMetadata) {
        homeSnapshotRepository.runHomeDataMutation {
            databaseHolder.withTransaction { database ->
                val dao = database.pkCalibrationDao()
                val analyteKey = dao.getBuiltinAnalyteKey(metadata.resultId.toString())
                require(BloodAnalyteKey.fromStorageValue(analyteKey) in CalibratedAnalyteKeys) {
                    "Calibration metadata can only be stored for a built-in E2 or T result: " +
                            metadata.resultId
                }
                if (metadata.disposition == E2CalibrationDisposition.AUTO) {
                    dao.deleteMetadata(metadata.resultId.toString())
                } else {
                    dao.upsertMetadata(metadata.toEntity())
                }
            }
        }
    }
}

/** The built-in analytes an estimate is calibrated from: the only results that carry review metadata. */
internal val CalibratedAnalyteKeys = setOf(BloodAnalyteKey.E2, BloodAnalyteKey.T)

internal fun E2CalibrationMetadata.toEntity(): E2CalibrationMetadataEntity {
    return E2CalibrationMetadataEntity(
        resultUuid = resultId.toString(),
        disposition = disposition.name,
        updatedAtEpochMillis = updatedAt.toEpochMilli(),
    )
}

internal fun E2CalibrationMetadataEntity.toModel(): E2CalibrationMetadata {
    return E2CalibrationMetadata(
        resultId = UUID.fromString(resultUuid),
        disposition = E2CalibrationDisposition.valueOf(disposition),
        updatedAt = Instant.ofEpochMilli(updatedAtEpochMillis),
    )
}
