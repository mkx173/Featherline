package com.mkx.hrttracker.data.backup

import java.security.SecureRandom
import java.text.Normalizer

// 80-bit recovery key as 16 Crockford Base32 symbols. The canonical form (what
// the keyring's recovery slot wraps under) is the bare 16 upper-case symbols;
// the dashed form is display only.
object RecoveryKey {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private const val KEY_LENGTH_BYTES = 10
    const val SYMBOL_COUNT = 16
    private const val GROUP_LENGTH = 4
    private const val MAX_FIELD_INPUT_LENGTH = 64
    private const val ID_LENGTH = 6

    // The key's public name: the first 6 letters and digits of its keyring slot's id,
    // lower-case. It is not derived from the key, and every backup file's header carries
    // the slot id, so Unlock can show it before the file opens. Null for a slot id too
    // short to give one.
    fun id(recoverySlotId: String): String? = recoverySlotId
        .filter { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' }
        .take(ID_LENGTH)
        .lowercase()
        .takeIf { it.length == ID_LENGTH }

    // The password manager entry a key is saved under: one per key, so a second device's
    // key or a replaced one never overwrites the entry of a key that still opens backups.
    fun entryName(appName: String, id: String?): String = if (id == null) appName else "$appName ($id)"

    fun generate(secureRandom: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(KEY_LENGTH_BYTES)
        secureRandom.nextBytes(bytes)
        return try {
            buildString(SYMBOL_COUNT) {
                var buffer = 0
                var bufferedBits = 0
                for (byte in bytes) {
                    buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
                    bufferedBits += 8
                    while (bufferedBits >= 5) {
                        bufferedBits -= 5
                        append(ALPHABET[(buffer shr bufferedBits) and 0x1F])
                    }
                }
            }
        } finally {
            bytes.fill(0)
        }
    }

    fun format(key: String): String = key.chunked(GROUP_LENGTH).joinToString("-")

    // Ignores whitespace, dashes and case, and reads O as 0 and I or L as 1.
    // Only ASCII letters are upper-cased so look-alikes such as the dotless ı
    // stay invalid instead of folding into I.
    fun parse(input: String): String? {
        val symbols = symbols(input)
        return symbols.takeIf { it.length == SYMBOL_COUNT && it.all { symbol -> symbol in ALPHABET } }
    }

    // What the recovery key field holds for [input]: the first [SYMBOL_COUNT]
    // [symbols] of its start. A key with its dashes is 19 characters, so the
    // rest of a long paste is never normalized or laid out.
    fun fieldSymbols(input: CharSequence): String =
        symbols(input.take(MAX_FIELD_INPUT_LENGTH).toString()).take(SYMBOL_COUNT)

    // The symbols a field of [length] symbols drops to hold [SYMBOL_COUNT], with the
    // cursor at [cursor], after what was just typed or pasted: what went in replaces
    // the symbols after it, and if too few follow, its own end is cut. Empty when the
    // field fits; otherwise the cursor belongs at its start.
    fun fieldOverflow(length: Int, cursor: Int): IntRange {
        val excess = (length - SYMBOL_COUNT).coerceAtLeast(0)
        val after = minOf(excess, length - cursor)
        return cursor - (excess - after) until cursor + after
    }

    // What a field holds after an edit left [input] with the cursor at [cursor]:
    // folded as [fieldSymbols] folds, cut by [fieldOverflow], and the cursor's place in it.
    fun fieldInput(input: CharSequence, cursor: Int): Pair<String, Int> {
        val symbols = symbols(input.take(MAX_FIELD_INPUT_LENGTH).toString())
        val folded = symbols(input.take(minOf(cursor, MAX_FIELD_INPUT_LENGTH)).toString()).length
        val cut = fieldOverflow(symbols.length, folded)
        return if (cut.isEmpty()) symbols to folded else symbols.removeRange(cut) to cut.first
    }

    // [input] reduced to what [parse] validates, and what the recovery key
    // field holds while typing. NFKC folds full-width letters and digits from
    // CJK keyboards; separators skipped are whitespace, any Unicode dash (plus
    // the minus sign, which isn't dash punctuation) and format characters
    // such as the zero-width space a paste can carry.
    fun symbols(input: String): String = buildString {
        for (char in Normalizer.normalize(input, Normalizer.Form.NFKC)) {
            if (
                char.isWhitespace() ||
                char == '\u2212' ||
                Character.getType(char) == Character.DASH_PUNCTUATION.toInt() ||
                Character.getType(char) == Character.FORMAT.toInt()
            ) {
                continue
            }
            append(
                when (val upper = if (char in 'a'..'z') char.uppercaseChar() else char) {
                    'O' -> '0'
                    'I', 'L' -> '1'
                    else -> upper
                }
            )
        }
    }
}
