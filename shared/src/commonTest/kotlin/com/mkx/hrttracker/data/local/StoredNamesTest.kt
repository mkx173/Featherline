package com.mkx.hrttracker.data.local

import com.mkx.hrttracker.model.medication.identityKeyWithDisplayName
import com.mkx.hrttracker.model.medication.normalizeCustomMedicationName
import com.mkx.hrttracker.shared.toNfc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

private const val NFC = "Estradi\u00f3l"
private const val NFD = "Estradio\u0301l"
private const val PILL = "PILL|strengthMgPerTablet=2"

class StoredNamesTest {
    @Test
    fun nfcComposesAndKeepsCompatibilityForms() {
        assertNotEquals(NFC, NFD)
        assertEquals(NFC, NFD.toNfc())
        assertEquals(NFC, NFC.toNfc())
        // Kana with dakuten, Hangul, stacked Vietnamese marks, the angstrom sign.
        assertEquals("\u30d7\u30ed\u30ae", "\u30d5\u309a\u30ed\u30ad\u3099".toNfc())
        assertEquals("\uac94", "\u1100\u1166\u11af".toNfc())
        assertEquals("\u1ed1", "o\u0302\u0301".toNfc())
        assertEquals("\u00c5", "\u212b".toNfc())
        // Micro sign, full-width letter, emoji with a joiner: NFKC would change the first two.
        "\u00b5\uff21\ud83d\udc69\u200d\u2695\ufe0f".let { assertEquals(it, it.toNfc()) }
    }

    @Test
    fun namesInNfcAreLeftAlone() {
        assertEquals(emptyList(), namesInNfc(listOf(custom("1", NFC), custom("2", "$NFC (1)"), catalog("3", null))))
    }

    @Test
    fun aLoneNameIsOnlyConverted() {
        assertEquals(listOf(custom("1", NFC)), namesInNfc(listOf(custom("1", NFD))))
        assertEquals(listOf(catalog("1", NFC)), namesInNfc(listOf(catalog("1", NFD))))
        assertEquals(listOf(custom("1", NFC, NFC)), namesInNfc(listOf(custom("1", NFD, NFD))))
    }

    @Test
    fun theOneAlreadyInNfcKeepsTheName() {
        // Also when it is the newer one.
        val rows = listOf(custom("1", NFD, createdAt = 1), custom("2", NFC, createdAt = 2))
        assertEquals(listOf(custom("1", "$NFC (1)", createdAt = 1)), namesInNfc(rows))
    }

    @Test
    fun theOldestOfSeveralKeepsTheName() {
        val rows = listOf(
            custom("1", "\u1ed1", createdAt = 9).copy(customName = "o\u0302\u0301").rekeyed(),
            custom("2", "\u00f4\u0301", createdAt = 1),
        )
        assertEquals(
            listOf(custom("2", "\u1ed1", createdAt = 1), custom("1", "\u1ed1 (1)", createdAt = 9)),
            namesInNfc(rows),
        )
    }

    @Test
    fun aNumberInUseIsSkipped() {
        val rows = listOf(custom("1", NFC), custom("2", "$NFC (1)"), custom("3", "$NFD (2)"), custom("4", NFD))
        assertEquals(listOf(custom("3", "$NFC (2)"), custom("4", "$NFC (3)")), namesInNfc(rows))
    }

    @Test
    fun aNumberedNameAnotherRowComesToIsSkipped() {
        // Whichever is older, "X (1)" keeps its own name.
        listOf(1L, 9L).forEach { createdAt ->
            val rows = listOf(custom("1", NFC), custom("2", NFD, createdAt = 5), custom("3", "$NFD (1)", createdAt = createdAt))
            assertEquals(
                setOf(custom("2", "$NFC (2)", createdAt = 5), custom("3", "$NFC (1)", createdAt = createdAt)),
                namesInNfc(rows).toSet(),
            )
        }
        val analytes = listOf(analyte("1", NFC, "mg"), analyte("2", NFD, "mg"), analyte("3", "$NFD (1)", "mg"))
        assertEquals(listOf(analyte("2", "$NFC (2)", "mg"), analyte("3", "$NFC (1)", "mg")), namesInNfc(analytes))
    }

    @Test
    fun theNumberGoesOnTheDisplayNameIfThereIsOne() {
        assertEquals(
            listOf(catalog("2", "$NFC (1)")),
            namesInNfc(listOf(catalog("1", NFC), catalog("2", NFD))),
        )
        assertEquals(
            listOf(custom("2", NFC, "Brand (1)")),
            namesInNfc(listOf(custom("1", NFC, "Brand"), custom("2", NFD, "Brand "))),
        )
        assertEquals(
            listOf(custom("2", "$NFC (1)", " ")),
            namesInNfc(listOf(custom("1", NFC), custom("2", NFD, " "))),
        )
    }

    @Test
    fun aKeyThatStaysTheSameNeedsNoNumber() {
        // Lower case already turns the angstrom sign into U+00E5.
        val rows = listOf(custom("1", "A\u030a", createdAt = 1), custom("2", "\u212b", createdAt = 2))
        assertEquals(
            listOf(custom("1", "\u00c5 (1)", createdAt = 1), custom("2", "\u00c5", createdAt = 2)),
            namesInNfc(rows),
        )
    }

    @Test
    fun keysWithoutANameStay() {
        val imported = StoredMedicineName("1", 1, null, NFD, "E|oyama|ORAL|ESTRADIOL|mg:2")
        val patchOff = StoredMedicineName("2", 1, null, NFD, "P|PATCH_OFF")
        assertEquals(
            listOf(imported.copy(displayName = NFC), patchOff.copy(displayName = NFC)),
            namesInNfc(listOf(imported, patchOff)),
        )
    }

    @Test
    fun aRowWhoseKeyIsNotFromItsNamesIsLeftAlone() {
        val wrong = listOf(
            custom("1", NFD).copy(identityKey = "X|other|$PILL"),
            catalog("2", NFD).copy(identityKey = "C|ESTRADIOL|$PILL"),
        )
        assertEquals(emptyList(), namesInNfc(wrong))
        // Its key is still in use.
        val holder = custom("3", NFD).copy(identityKey = custom("", NFC).identityKey)
        assertEquals(listOf(custom("4", "$NFC (1)")), namesInNfc(listOf(holder, custom("4", NFD))))
    }

    @Test
    fun aNameMayHoldTheKeysOwnMarks() {
        val name = "a|name=b|$NFD"
        assertEquals(listOf(custom("1", name.toNfc(), name.toNfc())), namesInNfc(listOf(custom("1", name, name))))
    }

    @Test
    fun analytesAreToldApartByNameAndUnit() {
        val rows = listOf(
            analyte("1", NFC, "\u03a9"),
            analyte("2", NFD, "\u2126"),
            analyte("3", NFD, "mg"),
        )
        assertEquals(listOf(analyte("2", "$NFC (1)", "\u03a9"), analyte("3", NFC, "mg")), namesInNfc(rows))
    }

    @Test
    fun aSecondRunChangesNothing() {
        val rows = listOf(custom("1", NFC), custom("2", NFD), custom("3", "$NFD (1)"), catalog("4", NFD))
        val changed = namesInNfc(rows).associateBy { it.uuid }
        val after = rows.map { changed[it.uuid] ?: it }
        assertEquals(after.size, after.map { it.key }.toSet().size)
        assertEquals(emptyList(), namesInNfc(after))
    }

    private fun custom(uuid: String, name: String, displayName: String? = null, createdAt: Long = 1) =
        StoredMedicineName(uuid, createdAt, name, displayName, "").rekeyed()

    private fun StoredMedicineName.rekeyed() = copy(
        identityKey = identityKeyWithDisplayName("X|${normalizeCustomMedicationName(customName!!)}|$PILL", displayName),
    )

    private fun catalog(uuid: String, displayName: String?) =
        StoredMedicineName(uuid, 1, null, displayName, identityKeyWithDisplayName("C|ESTRADIOL|$PILL", displayName))

    private fun analyte(uuid: String, name: String, unit: String) =
        StoredAnalyteName(uuid, 1, name, unit, normalizeAnalyteField(name), normalizeAnalyteField(unit))
}
