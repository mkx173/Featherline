package com.mkx.hrttracker.model.medication

// What Android's regex takes as \s. Spelled out, because the JVM's and Kotlin/Native's \s are ASCII
// only, and the names in stored keys were written on Android.
private val WHITE_SPACE =
    Regex("[\\u0009-\\u000d\\u0020\\u0085\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000]+")

/**
 * A medication's name as its identity key has it. Not made NFC here: keys already stored and in
 * backups were written without, so the name is made NFC before it gets here ([namesInNfc]).
 */
fun normalizeCustomMedicationName(value: String): String =
    value.trim().replace(WHITE_SPACE, " ").lowercase()

/** A catalog or custom identity key with the display name added. */
fun identityKeyWithDisplayName(identityKey: String, displayName: String?): String {
    val normalized = displayName?.let(::normalizeCustomMedicationName)
    return if (normalized.isNullOrEmpty()) identityKey else "$identityKey|name=$normalized"
}
