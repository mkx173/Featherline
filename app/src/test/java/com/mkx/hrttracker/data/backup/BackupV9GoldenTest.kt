package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import com.mkx.hrttracker.model.settings.HrtMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupV9GoldenTest {
    @Test
    fun v9GoldenFixtureValidatesTestosteroneModifiers() {
        val json = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("backup/snapshot-v9-golden.json"),
        ).bufferedReader().use { it.readText() }

        val decoded = requireNotNull(BackupSnapshotJsonCodec.decode(json))
        assertEquals(9, decoded.snapshotVersion)

        val validated = decoded.toValidatedSnapshot(expectedPackageName = BACKUP_APP_PACKAGE_NAME)
        val gel = validated.medicines.single { it.preparationType == "GEL_SACHET" }
        assertEquals(1.0, requireNotNull(gel.concentrationPercent), 0.0)
        assertEquals(2.5, requireNotNull(gel.sachetWeightGrams), 0.0)

        val groupItem = validated.medicationGroupItems.single()
        assertEquals(true, groupItem.isSubcutaneous)

        val logsByType = validated.medicationLogs.associateBy { it.applicationType }
        assertEquals(true, logsByType.getValue("INJECTION").isSubcutaneous)
        assertNull(logsByType.getValue("GEL").isSubcutaneous)

        assertEquals(HrtMode.MASCULINIZING, validated.settings.hrtMode)
        assertEquals(BloodUnitKey.NMOL_L, validated.settings.homeTDisplayUnit?.unit)
    }

    @Test
    fun v8BackupWithoutV9FieldsDecodesWithNullDefaults() {
        val v9Json = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("backup/snapshot-v9-golden.json"),
        ).bufferedReader().use { it.readText() }
        val v8Json = v9Json
            .replace(""""snapshotVersion": 9""", """"snapshotVersion": 8""")
            .replace(Regex(""",\s*"isSubcutaneous":\s*(true|false|null)"""), "")
            .replace(Regex("""\s*"(homeTDisplayUnit|hrtMode)":\s*"[^"]*","""), "")
        val decoded = requireNotNull(BackupSnapshotJsonCodec.decode(v8Json))
        assertEquals(8, decoded.snapshotVersion)
        assertTrue(decoded.medicationGroups.flatMap { it.medications }.all { it.isSubcutaneous == null })
        assertTrue(decoded.medicationLogs.all { it.isSubcutaneous == null })

        val validated = decoded.toValidatedSnapshot(expectedPackageName = BACKUP_APP_PACKAGE_NAME)
        assertEquals(3, validated.medicines.size)
        assertEquals(3, validated.medicationLogs.size)
        // A backup from before 1.6 has no mode: the restore keeps the device's.
        assertNull(validated.settings.hrtMode)
        assertNull(validated.settings.homeTDisplayUnit)
    }
}
