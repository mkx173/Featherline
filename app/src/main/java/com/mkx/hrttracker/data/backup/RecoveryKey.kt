package com.mkx.hrttracker.data.backup

import java.security.MessageDigest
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

    // BIP39's English list (2,048 words, MIT), read once. The same file serves iOS;
    // recovery-key-id-vectors.json freezes its SHA-256.
    private val words: List<String> by lazy {
        checkNotNull(RecoveryKey::class.java.getResourceAsStream("/com/mkx/hrttracker/data/backup/bip39-english.txt")).use {
            it.readBytes().toString(Charsets.UTF_8).lines().filter(String::isNotEmpty)
        }.also { check(it.size == 2048) { "The word list has ${it.size} words." } }
    }

    // A recovery key's public name, such as `Maple-7ad`: of h = SHA-256(the slot id's UTF-8),
    // the word at h's first 11 bits, capitalised, and the next 12 as three hex digits. From its keyring
    // slot's id, not the key: every backup file's header carries the slot id, so Unlock
    // can show it before the file opens. English in every language: it names the
    // password manager entry, which reads the same on another phone.
    fun id(slotId: String): String {
        val h = MessageDigest.getInstance("SHA-256").digest(slotId.toByteArray(Charsets.UTF_8))
        val bits = (h[0].toInt() and 0xFF shl 16) or (h[1].toInt() and 0xFF shl 8) or (h[2].toInt() and 0xFF)
        return words[bits ushr 13].replaceFirstChar(Char::uppercaseChar) + "-" + (bits ushr 1 and 0xFFF).toString(16).padStart(3, '0')
    }

    // A passkey's ID, such as `7ad3f1`: h's first 24 bits as six lower-case hex digits, of h as in [id].
    // No word, so it never reads as a recovery key's ID. It names the passkey's password manager entry,
    // and its row shows it so the two can be matched.
    fun passkeyId(slotId: String): String = MessageDigest.getInstance("SHA-256").digest(slotId.toByteArray(Charsets.UTF_8))
        .take(3).joinToString("") { "%02x".format(it) }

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

    // Whether [input] has a whole key's worth of symbols, valid or not: Unlock and Confirm
    // wait for this only, and a symbol outside the alphabet reads as a wrong key.
    fun isFull(input: String): Boolean = symbols(input).length == SYMBOL_COUNT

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
