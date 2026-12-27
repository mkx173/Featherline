package com.mkx.hrttracker.model.medication

import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Keys already stored in databases and backups. A difference splits a medication from its duplicate
 * check, and makes restore refuse the backup, so a rewrite of the key code has to match every case.
 */
class MedicineIdentityKeyFixtureTest {
    @Suppress("UNCHECKED_CAST")
    private val fixture = Moshi.Builder().build().adapter(Any::class.java).fromJson(
        requireNotNull(javaClass.getResource("/medicine/identity-keys.json")).readText(),
    ) as Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    private fun cases(name: String) = fixture.getValue(name) as List<Map<String, Any?>>

    @Test
    fun numbersAreWrittenAsStored() = cases("numbers").forEach { case ->
        val value = (case["value"] as String).toDouble()
        assertEquals("$case", case["stored"], MedicineIdentityKey.canonicalDouble(value))
        assertEquals("$case", case["imported"], MedicineIdentityKey.canonicalImportedDose(value))
    }

    @Test
    fun namesAreWrittenAsStored() = cases("names").forEach { case ->
        assertEquals("$case", case["stored"], normalizeCustomMedicationName(case["typed"] as String))
    }

    @Test
    fun keysAreWrittenAsStored() = cases("keys").forEach { case ->
        @Suppress("UNCHECKED_CAST")
        val preparation = preparation(case["type"] as String, case["fields"] as List<Double>)
        val displayName = case["displayName"] as String?
        val key = when (val name = case["name"] as String?) {
            null -> MedicineIdentityKey.catalog(MedicationKey.ESTRADIOL, preparation, displayName)
            else -> MedicineIdentityKey.custom(name, preparation, displayName)
        }
        assertEquals(case["key"], key)
    }

    private fun preparation(type: String, fields: List<Double>) = when (type) {
        "PILL" -> MedicinePreparation.Pill(fields[0])
        "CAPSULE" -> MedicinePreparation.Capsule(fields[0])
        "INJECTION_SINGLE_USE_VIAL" -> MedicinePreparation.InjectionSingleUseVial(fields[0])
        "INJECTION_MULTI_USE_VIAL" -> MedicinePreparation.InjectionMultiUseVial(fields[0], fields[1])
        "GEL_SACHET" -> MedicinePreparation.GelSachet(fields[0], fields[1])
        "GEL_CONTAINER" -> MedicinePreparation.GelContainer(fields[0], fields[1])
        "PATCH_TOTAL_MG" -> MedicinePreparation.Patch(MedicinePreparation.PatchSpecification.TotalMg(fields[0]))
        "PATCH_RATE" ->
            MedicinePreparation.Patch(MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(fields[0]))
        else -> error(type)
    }
}
