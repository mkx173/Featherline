package com.mkx.hrttracker.data.backup

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PlainExportTest {
    @Test
    fun forPlainExport_leavesOutTheDeviceAndTheLockSettings_andKeepsTheRest() {
        val snapshot = checkNotNull(
            BackupSnapshotJsonCodec.decode(
                requireNotNull(javaClass.getResource("/import/featherline-export-v8.json")).readText(),
            ),
        )
        val full = snapshot.copy(
            deviceName = "Pixel 10",
            deviceId = "a1b2c3d4",
            settings = snapshot.settings.copy(appLockGracePeriodOption = "ONE_MINUTE", hideScreenContentEnabled = true),
        )

        val plain = full.forPlainExport()

        assertNull(plain.deviceName)
        assertNull(plain.deviceId)
        assertNull(plain.settings.appLockGracePeriodOption)
        assertNull(plain.settings.hideScreenContentEnabled)
        assertEquals(snapshot, plain)
        val json = BackupSnapshotJsonCodec.encode(plain)
        // Nothing of this device or its key: no keyring is in a snapshot to begin with.
        listOf("a1b2c3d4", "Pixel 10", "ONE_MINUTE", "keyring", "slots", "mkCheck").forEach {
            assertFalse(it, it in json)
        }
    }

    @Test
    fun plainExportFileName_usesTheBackupTimestampInLocalTime() {
        assertEquals(
            "featherline-export-2026-12-03_19-42-07.json",
            plainExportFileName(Instant.parse("2026-12-03T10:42:07Z"), ZoneId.of("Asia/Tokyo")),
        )
    }
}
