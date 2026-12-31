package com.mkx.hrttracker.data.local

import com.mkx.hrttracker.model.medication.identityKeyWithDisplayName
import com.mkx.hrttracker.model.medication.normalizeCustomMedicationName
import com.mkx.hrttracker.shared.toNfc

/** The columns of a stored row that its name decides. No two rows of a table have the same [key]. */
interface StoredName<T : StoredName<T>> {
    val uuid: String
    val createdAtEpochMillis: Long
    val key: Any

    /** This row with its names in NFC and the key they give. */
    fun inNfc(): T

    /** This row with " ([number])" after its name. */
    fun numbered(number: Int): T
}

/**
 * The rows of one table whose names are not NFC, as they are stored from then on. Two rows can come
 * to the same name; the one whose key changes gets " (1)", or the next free number. Of several such
 * rows the oldest has the first pick. Rows are never merged: each has its own stock and records.
 */
fun <T : StoredName<T>> namesInNfc(rows: List<T>): List<T> {
    // Old keys stay taken too, so the rows can be written one by one under a unique index.
    val taken = rows.mapTo(mutableSetOf()) { it.key }
    // A number must not take the name another row comes to: an "X (1)" of the user's stays "X (1)".
    val nfcKeys = rows.mapTo(mutableSetOf()) { it.inNfc().key }
    return rows
        .sortedWith(compareBy({ it.createdAtEpochMillis }, { it.uuid }))
        .mapNotNull { row ->
            val converted = row.inNfc()
            when {
                converted == row -> null
                converted.key == row.key -> converted
                taken.add(converted.key) -> converted
                else -> generateSequence(1) { it + 1 }.map(converted::numbered)
                    .first { it.key !in nfcKeys && taken.add(it.key) }
            }
        }
}

data class StoredMedicineName(
    override val uuid: String,
    override val createdAtEpochMillis: Long,
    val customName: String?,
    val displayName: String?,
    val identityKey: String,
) : StoredName<StoredMedicineName> {
    override val key: Any get() = identityKey

    override fun inNfc(): StoredMedicineName = renamed(customName?.toNfc(), displayName?.toNfc())

    override fun numbered(number: Int): StoredMedicineName =
        if (displayName.isNullOrBlank()) {
            renamed(customName?.numberedName(number), displayName)
        } else {
            renamed(customName, displayName.numberedName(number))
        }

    // Only the names in the key are replaced; the rest of it comes from the preparation. A row whose
    // key was not made from its names is left as it is.
    private fun renamed(newCustomName: String?, newDisplayName: String?): StoredMedicineName {
        val renamed = copy(customName = newCustomName, displayName = newDisplayName)
        // The key of "Patch off" has no name in it, and an imported medicine's holds the name as
        // the importer made it, already NFC.
        if (identityKey.startsWith("E|") || identityKey.startsWith("P|")) return renamed
        val displayPart = identityKeyWithDisplayName("", displayName)
        if (!identityKey.endsWith(displayPart)) return this
        var unnamed = identityKey.removeSuffix(displayPart)
        if (customName != null && newCustomName != null) {
            val customPart = "X|${normalizeCustomMedicationName(customName)}|"
            if (!unnamed.startsWith(customPart)) return this
            unnamed = "X|${normalizeCustomMedicationName(newCustomName)}|${unnamed.removePrefix(customPart)}"
        }
        return renamed.copy(identityKey = identityKeyWithDisplayName(unnamed, newDisplayName))
    }
}

data class StoredAnalyteName(
    override val uuid: String,
    override val createdAtEpochMillis: Long,
    val name: String,
    val unitLabel: String,
    val normalizedName: String,
    val normalizedUnitLabel: String,
) : StoredName<StoredAnalyteName> {
    override val key: Any get() = normalizedName to normalizedUnitLabel

    override fun inNfc(): StoredAnalyteName {
        val nfcName = name.toNfc()
        val nfcUnitLabel = unitLabel.toNfc()
        if (nfcName == name && nfcUnitLabel == unitLabel) return this
        return copy(
            name = nfcName,
            unitLabel = nfcUnitLabel,
            normalizedName = normalizeAnalyteField(nfcName),
            normalizedUnitLabel = normalizeAnalyteField(nfcUnitLabel),
        )
    }

    override fun numbered(number: Int): StoredAnalyteName {
        val numbered = name.numberedName(number)
        return copy(name = numbered, normalizedName = normalizeAnalyteField(numbered))
    }
}

/** A custom analyte's name or unit as its unique index has it. */
fun normalizeAnalyteField(value: String): String = value.trim().lowercase()

private fun String.numberedName(number: Int): String = "${trimEnd()} ($number)"
