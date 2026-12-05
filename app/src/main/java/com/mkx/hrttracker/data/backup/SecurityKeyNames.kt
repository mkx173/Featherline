package com.mkx.hrttracker.data.backup

/** The longest name a security key takes: it travels in every backup file's keyring. */
const val SECURITY_KEY_NAME_MAX_LENGTH = 64

/**
 * A security key's name, unique among the keyring's: [name] itself, or where one in
 * [taken] matches it ignoring case, the first free of "[name]-2", "[name]-3", …
 */
fun uniqueSecurityKeyName(name: String, taken: Collection<String>): String {
    val used = taken.mapTo(HashSet()) { it.lowercase() }
    return generateSequence(1) { it + 1 }
        .map { if (it == 1) name else "$name-$it" }
        .first { it.lowercase() !in used }
}
