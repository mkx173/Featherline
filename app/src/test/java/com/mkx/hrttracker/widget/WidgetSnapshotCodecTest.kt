package com.mkx.hrttracker.widget

import com.mkx.hrttracker.model.pk.PkHormone
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.medicationDay
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.time.LocalDateTime

class WidgetSnapshotCodecTest {

    private val baseRecord = WidgetSnapshotRecord(
        schemaVersion = WIDGET_SNAPSHOT_SCHEMA_VERSION,
        zoneId = "UTC",
        anchorDateEpochDay = LocalDateTime.of(2026, 5, 18, 0, 0, 0).toLocalDate().toEpochDay(),
        // Built before 04:00, so the medication day at 04:00 is the day before.
        fourAmAnchorDateEpochDay = LocalDateTime.of(2026, 5, 17, 0, 0, 0).toLocalDate().toEpochDay(),
        builtAt = LocalDateTime.of(2026, 5, 18, 1, 0, 0),
        doneCount = 1,
        totalCount = 3,
        manualCount = 1,
        hasActiveGroups = true,
        hideMedicationDetails = false,
        adaptiveColorEnabled = false,
        e2DisplayUnit = "pg_ml",
        appLanguageTag = "zh-Hans",
        doseRows = listOf(
            WidgetDoseRow(
                medicationName = "Estradiol",
                groupName = "Morning group",
                colorKey = MedicationGroupColorKey.ROSE,
                routeLabel = "Patch",
                doseText = "0.1 mg",
                status = WidgetDoseStatus.DONE,
                scheduledAt = LocalDateTime.of(2026, 5, 18, 8, 0, 0),
                trailingText = null,
                isManualRecord = false,
                contextChip = null,
                groupUuid = null,
                scheduleTimeUuid = null,
            ),
            WidgetDoseRow(
                medicationName = "Progesterone",
                groupName = "Evening group",
                colorKey = MedicationGroupColorKey.VIOLET,
                routeLabel = "Oral",
                doseText = "100 mg",
                status = WidgetDoseStatus.DUE_SOON,
                scheduledAt = LocalDateTime.of(2026, 5, 18, 20, 0, 0),
                trailingText = "20:00",
                isManualRecord = false,
                contextChip = null,
                groupUuid = "123e4567-e89b-12d3-a456-426614174000",
                scheduleTimeUuid = "223e4567-e89b-12d3-a456-426614174001",
            ),
            WidgetDoseRow(
                medicationName = "Estradiol",
                groupName = "",
                colorKey = null,
                routeLabel = "Injection",
                doseText = "5 mg",
                status = WidgetDoseStatus.DONE,
                scheduledAt = LocalDateTime.of(2026, 5, 18, 9, 0, 0),
                trailingText = "Manual",
                isManualRecord = true,
                contextChip = null,
                groupUuid = null,
                scheduleTimeUuid = null,
            ),
            WidgetDoseRow(
                medicationName = "Estradiol",
                groupName = "Morning group",
                colorKey = MedicationGroupColorKey.SKY,
                routeLabel = "Patch",
                doseText = "0.1 mg",
                status = WidgetDoseStatus.UPCOMING,
                scheduledAt = LocalDateTime.of(2026, 5, 19, 8, 0, 0),
                trailingText = "08:00",
                isManualRecord = false,
                contextChip = WidgetDoseChip.COMING_UP,
                groupUuid = null,
                scheduleTimeUuid = null,
            ),
        ),
        pkProjection = WidgetPkProjectionRecord(
            generatedAtEpochMillis = 1_747_540_000_000L,
            windowStartEpochMillis = 1_746_935_200_000L,
            windowEndEpochMillis = 1_748_145_200_000L,
            pkProjectionExpiresAtEpochMillis = Long.MAX_VALUE,
            concentrationUnit = "PG_PER_ML",
            timeH = listOf(0.0, 1.0, 2.0),
            concentrations = listOf(120.0, 115.0, 110.0),
            doseMarkers = listOf(
                WidgetPkDoseMarkerRecord(
                    timeH = 0.5,
                    concentration = 118.0,
                    isPlanned = false
                )
            ),
        ),
    )

    @Test
    fun staleDateCheck_catchesAMissedFourAmReAnchor() {
        // Built at 01:00: the calendar day is Oct 2, the medication day at 04:00 still Oct 1.
        val builtAt = LocalDateTime.of(2026, 10, 2, 1, 0)
        val record = baseRecord.copy(
            anchorDateEpochDay = builtAt.toLocalDate().toEpochDay(),
            fourAmAnchorDateEpochDay = medicationDay(builtAt, MedicationDayBoundary.FourAm).toEpochDay(),
            builtAt = builtAt,
        )
        assertFalse(record.isAnchoredBefore(builtAt.withHour(3).withMinute(59)))
        assertTrue(record.isAnchoredBefore(builtAt.withHour(4)))
        // Built after 18:00, the day's last section start, it holds until midnight.
        val rebuilt = record.copy(
            fourAmAnchorDateEpochDay = builtAt.toLocalDate().toEpochDay(),
            builtAt = builtAt.withHour(18),
        )
        assertFalse(rebuilt.isAnchoredBefore(builtAt.withHour(23).withMinute(59)))
        assertTrue(rebuilt.isAnchoredBefore(builtAt.plusDays(1).withHour(0)))
    }

    @Test
    fun `codec round-trips the source stamp, and reads records of older versions`() {
        val stamped = baseRecord.copy(sourceGeneratedAtEpochMillis = 1_747_540_123_456L, settingsKey = "false, en")
        assertEquals(stamped, WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(stamped)))

        // Older records are still drawn after the update.
        for (version in 19..22) {
            val read = WidgetSnapshotCodec.decode(olderRecord(version, stamp = 1_747_540_123_456L))
            assertEquals(listOf("first", "second"), read.doseRows.map { row -> row.entryUuid })
            assertEquals(listOf<String?>(null, null), read.doseRows.map { row -> row.asked })
            assertEquals(null, read.settingsKey)
            assertEquals(1_747_540_123_456L.takeIf { version > 19 }, read.sourceGeneratedAtEpochMillis)
            assertEquals(if (version > 20) PkHormone.TESTOSTERONE.name else PkHormone.ESTRADIOL.name, read.hormone)
        }
    }

    /** A record of two rows as [version] wrote it: today's bytes without what came after. */
    private fun olderRecord(version: Int, stamp: Long): ByteArray {
        val hormone = PkHormone.TESTOSTERONE.name
        val record = baseRecord.copy(
            doseRows = listOf("first", "second").map { baseRecord.doseRows.first().copy(entryUuid = it, asked = null) },
            pkProjection = null,
            sourceGeneratedAtEpochMillis = stamp,
            hormone = hormone,
        )
        // v22's "asked" is the one byte, null, after each row's entry ID.
        var bytes = WidgetSnapshotCodec.encode(record).toList()
        for (entryUuid in listOf("first", "second").takeIf { version < 22 }.orEmpty()) {
            val end = java.util.Collections.indexOfSubList(bytes, entryUuid.toByteArray().toList()) + entryUuid.length
            bytes = bytes.take(end) + bytes.drop(end + 1)
        }
        // At the end: the stamp, a flag and a long (v20), then the hormone, a length and its text (v21),
        // then the settings, one byte when null (v23).
        bytes = bytes.dropLast(1)
        if (version < 21) bytes = bytes.dropLast(Int.SIZE_BYTES + hormone.length)
        if (version < 20) bytes = bytes.dropLast(1 + Long.SIZE_BYTES)
        return bytes.toByteArray().also { ByteBuffer.wrap(it).putInt(0, version) }
    }

    @Test
    fun `codec round-trips a full record`() {
        val asked = baseRecord.copy(doseRows = baseRecord.doseRows.map { row -> row.copy(asked = "tablet*2") })
        assertEquals(asked, WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(asked)))
        val bytes = WidgetSnapshotCodec.encode(baseRecord)
        val decoded = WidgetSnapshotCodec.decode(bytes)
        assertEquals(baseRecord, decoded)
    }

    @Test
    fun `codec round-trips a record with null projection and empty rows`() {
        val minimal = baseRecord.copy(pkProjection = null, doseRows = emptyList())
        assertEquals(minimal, WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(minimal)))
    }

    @Test
    fun `codec round-trips a LAST_NIGHT chip row`() {
        val row = baseRecord.doseRows.first().copy(
            contextChip = WidgetDoseChip.LAST_NIGHT,
            trailingText = "2h later",
        )
        val record = baseRecord.copy(doseRows = listOf(row))
        assertEquals(record, WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record)))
    }

    @Test
    fun `codec round-trips a manual row with null colorKey`() {
        val row = WidgetDoseRow(
            medicationName = "Estradiol",
            groupName = "",
            colorKey = null,
            routeLabel = "Injection",
            doseText = "",
            status = WidgetDoseStatus.DONE,
            scheduledAt = LocalDateTime.of(2026, 5, 18, 9, 0, 0),
            trailingText = "Manual",
            isManualRecord = true,
            contextChip = null,
            groupUuid = null,
            scheduleTimeUuid = null,
        )
        val record = baseRecord.copy(doseRows = listOf(row))
        assertEquals(record, WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record)))
    }

    @Test
    fun `codec round-trips hideMedicationDetails=true`() {
        val record = baseRecord.copy(hideMedicationDetails = true)
        assertEquals(record, WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record)))
    }

    @Test
    fun `codec round-trips e2DisplayUnit`() {
        val record = baseRecord.copy(e2DisplayUnit = "pmol_l")
        assertEquals(
            "pmol_l",
            WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record)).e2DisplayUnit
        )
    }

    @Test
    fun `codec round-trips appLanguageTag`() {
        // The live-rendered widget chrome resolves its strings against this tag, so it
        // must survive process death intact or the chrome would fall back to the system
        // language while the baked medication strings stay in the app language.
        val record = baseRecord.copy(appLanguageTag = "en")
        assertEquals(
            "en",
            WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record)).appLanguageTag
        )
    }

    @Test
    fun `codec round-trips anchorDateEpochDay`() {
        val record = baseRecord.copy(
            anchorDateEpochDay = LocalDateTime.of(2026, 5, 19, 0, 0).toLocalDate().toEpochDay()
        )
        val decoded = WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record))
        assertEquals(record.anchorDateEpochDay, decoded.anchorDateEpochDay)
        assertEquals(record.fourAmAnchorDateEpochDay, decoded.fourAmAnchorDateEpochDay)
        assertEquals(record.builtAt, decoded.builtAt)
    }

    @Test
    fun `a record of the codec version before builtAt reads as no record`() {
        // Like any other version: dropped, so the worker rewrites the widget it finds empty.
        val bytes = WidgetSnapshotCodec.encode(baseRecord)
        ByteBuffer.wrap(bytes).putInt(0, 18)
        val state = kotlinx.coroutines.runBlocking {
            WidgetSnapshotSerializer(PassthroughWidgetCrypto).readFrom(ByteArrayInputStream(bytes))
        }
        assertEquals(WidgetSnapshotState.Empty, state)
    }

    @Test
    fun staleDateCheck_marksOlderAnchorDateStale() {
        val now = LocalDateTime.of(2026, 5, 19, 0, 1)

        assertTrue(baseRecord.isAnchoredBefore(now))
        assertFalse(
            baseRecord.copy(
                anchorDateEpochDay = now.toLocalDate().toEpochDay(),
                fourAmAnchorDateEpochDay = medicationDay(now, MedicationDayBoundary.FourAm).toEpochDay(),
                builtAt = now,
            ).isAnchoredBefore(now)
        )
    }

    @Test
    fun `decode throws on wrong codec version`() {
        val bytes = WidgetSnapshotCodec.encode(baseRecord).copyOf()
        bytes[0] = 99.toByte()
        assertThrows(IllegalArgumentException::class.java) { WidgetSnapshotCodec.decode(bytes) }
    }

    @Test
    fun `codec round-trips a scheduled row with entryUuid null`() {
        val row = baseRecord.doseRows.first().copy(entryUuid = null)
        val record = baseRecord.copy(doseRows = listOf(row))
        assertEquals(record, WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record)))
    }

    @Test
    fun codecRoundTripsMedicineUuidOnDoseRow() {
        // medicineUuid is the deep-link target the widget hands to MainActivity
        // for "edit this entry". The round-trip must preserve it byte-for-byte
        // or row taps after a process death will fail to resolve their entry.
        val row = baseRecord.doseRows.first().copy(
            medicationUuid = "aaaaaaaa-0000-0000-0000-000000000000",
        )
        val record = baseRecord.copy(doseRows = listOf(row))

        assertEquals(record, WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record)))
    }

    @Test
    fun `codec round-trips a manual row with entryUuid set`() {
        val row = WidgetDoseRow(
            medicationName = "Estradiol",
            groupName = "",
            colorKey = null,
            routeLabel = "Injection",
            doseText = "5 mg",
            status = WidgetDoseStatus.DONE,
            scheduledAt = LocalDateTime.of(2026, 5, 18, 9, 0, 0),
            trailingText = "Manual",
            isManualRecord = true,
            contextChip = null,
            groupUuid = null,
            scheduleTimeUuid = null,
            entryUuid = "aaaaaaaa-0000-0000-0000-000000000000",
        )
        val record = baseRecord.copy(doseRows = listOf(row))
        assertEquals(record, WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record)))
    }

    @Test
    fun `codec round-trips isFromArchivedGroup flag`() {
        val archivedRow = baseRecord.doseRows[1].copy(isFromArchivedGroup = true)
        val activeRow = baseRecord.doseRows.first().copy(isFromArchivedGroup = false)
        val record = baseRecord.copy(doseRows = listOf(archivedRow, activeRow))
        val decoded = WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record))
        assertEquals(record, decoded)
        assertTrue(decoded.doseRows[0].isFromArchivedGroup)
        assertFalse(decoded.doseRows[1].isFromArchivedGroup)
    }

    @Test
    fun `codec round-trips isPastMidnight flag`() {
        val dawnRow = baseRecord.doseRows.first().copy(isPastMidnight = true)
        val record = baseRecord.copy(doseRows = listOf(dawnRow, baseRecord.doseRows[1]))
        val decoded = WidgetSnapshotCodec.decode(WidgetSnapshotCodec.encode(record))
        assertEquals(record, decoded)
        assertTrue(decoded.doseRows[0].isPastMidnight)
        assertFalse(decoded.doseRows[1].isPastMidnight)
    }

    @Test
    fun `WidgetSnapshotSerializer returns empty state on corrupt bytes`() {
        val serializer = WidgetSnapshotSerializer(PassthroughWidgetCrypto)
        var result: WidgetSnapshotState? = null
        kotlinx.coroutines.runBlocking {
            result = serializer.readFrom(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5)))
        }
        assertEquals(WidgetSnapshotState.Empty, result)
    }
}

private object PassthroughWidgetCrypto : WidgetSnapshotCrypto {
    override fun encrypt(plaintext: ByteArray) = plaintext
    override fun decrypt(ciphertext: ByteArray) = ciphertext
}
