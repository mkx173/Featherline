package com.mkx.hrttracker.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupV9GoldenTest {
    @Test
    fun v9GoldenFixtureValidatesGelActuationAndTestosteroneModifiers() {
        val json = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("backup/snapshot-v9-golden.json"),
        ).bufferedReader().use { it.readText() }

        val decoded = requireNotNull(BackupSnapshotJsonCodec.decode(json))
        assertEquals(9, decoded.snapshotVersion)

        val validated = decoded.toValidatedSnapshot(expectedPackageName = BACKUP_APP_PACKAGE_NAME)
        val gel = validated.medicines.single { it.preparationType == "GEL_ACTUATION" }
        assertEquals(20.25, requireNotNull(gel.gelMgPerActuation), 0.0)

        val groupItem = validated.medicationGroupItems.single()
        assertEquals(true, groupItem.isSubcutaneous)
        assertNull(groupItem.isOralFasted)

        val logsByType = validated.medicationLogs.associateBy { it.applicationType }
        assertEquals(true, logsByType.getValue("INJECTION").isSubcutaneous)
        assertEquals(true, logsByType.getValue("ORAL").isOralFasted)
        assertNull(logsByType.getValue("GEL").isSubcutaneous)
    }

    @Test
    fun v8BackupWithoutV9FieldsDecodesWithNullDefaults() {
        val v9Json = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("backup/snapshot-v9-golden.json"),
        ).bufferedReader().use { it.readText() }
        val v8Json = v9Json
            .replace(""""snapshotVersion": 9""", """"snapshotVersion": 8""")
            .replace(Regex(""",\s*"gelMgPerActuation":\s*20\.25"""), "")
            .replace(Regex(""",\s*"isSubcutaneous":\s*(true|false|null)"""), "")
            .replace(Regex(""",\s*"isOralFasted":\s*(true|false|null)"""), "")
            .replace(""""preparationType": "GEL_ACTUATION"""", """"preparationType": "GEL_SACHET"""")
            .replace(
                """"identityKey": "C|TESTOSTERONE_GEL|GEL_ACTUATION|mgPerActuation=20.25"""",
                """"identityKey": "C|TESTOSTERONE_GEL|GEL_SACHET|concentrationPercent=1|sachetWeightGrams=2.5"""",
            )
            .replaceFirst(
                """"concentrationPercent": null,
      "sachetWeightGrams": null,""",
                """"concentrationPercent": 1.0,
      "sachetWeightGrams": 2.5,""",
            )
        val decoded = requireNotNull(BackupSnapshotJsonCodec.decode(v8Json))
        assertEquals(8, decoded.snapshotVersion)
        assertTrue(decoded.medicines.all { it.gelMgPerActuation == null })
        assertTrue(decoded.medicationGroups.flatMap { it.medications }.all { it.isSubcutaneous == null && it.isOralFasted == null })
        assertTrue(decoded.medicationLogs.all { it.isSubcutaneous == null && it.isOralFasted == null })

        val validated = decoded.toValidatedSnapshot(expectedPackageName = BACKUP_APP_PACKAGE_NAME)
        assertEquals(3, validated.medicines.size)
        assertEquals(3, validated.medicationLogs.size)
    }
}
