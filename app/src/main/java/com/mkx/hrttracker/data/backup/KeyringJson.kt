package com.mkx.hrttracker.data.backup

import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import okio.Buffer

/**
 * A keyring's JSON as written: each top-level member and each slot kept as its
 * raw JSON text. A slot edit swaps the slot list and writes every other byte
 * back as it came, so members, slots and fields a newer build added survive a
 * phone that doesn't know them. [KeyringSlot] stays the read model; this is
 * the write path.
 *
 * Re-encoded with no edit, compact JSON (what Moshi and this class write)
 * comes back byte for byte. Whitespace between top-level members and between
 * slots isn't kept; inside a member or a slot it is.
 */
internal class KeyringJson private constructor(
    private val members: List<Pair<String, String>>,
) {
    /**
     * Each slot's raw JSON object, in order. Throws [IllegalArgumentException]
     * unless `slots` is an array whose every entry is an object with a string
     * `type`: the one slot field every build must write (docs/backup-format.md).
     * Checked here, not in [parseMembers], so a reader can check `version` first.
     */
    val slots: List<String> by lazy {
        malformedAsIllegalArgument {
            val slots = rawElements(requireNotNull(member(SLOTS)) { "Keyring has no slots." })
            slots.forEach { require(stringField(it, "type") != null) { "Keyring slot has no type." } }
            slots
        }
    }

    /** A member's raw JSON value; null when absent. */
    fun member(name: String): String? = members.firstOrNull { it.first == name }?.second

    /** This keyring with [slots] in place of its slots, everything else unchanged. */
    fun withSlots(slots: List<String>): String = withMember(SLOTS, slots.joinToString(",", "[", "]"))

    /**
     * This object with member [name]'s raw JSON [raw] in its place, or last where it
     * had none; null leaves it out. Every other member unchanged. Also for a slot or
     * a meta, parsed with [parseMembers].
     */
    fun withMember(name: String, raw: String?): String {
        val edited = if (members.none { it.first == name }) {
            members + (name to raw)
        } else {
            members.map { if (it.first == name) name to raw else it }
        }
        val buffer = Buffer()
        JsonWriter.of(buffer).use { writer ->
            writer.beginObject()
            for ((member, value) in edited) {
                if (value == null) continue
                writer.name(member)
                writer.raw(value)
            }
            writer.endObject()
        }
        return buffer.readUtf8()
    }

    companion object {
        private const val SLOTS = "slots"

        /** [parseMembers], then [slots] checked too: what a write needs. */
        fun parse(json: String): KeyringJson = parseMembers(json).also { it.slots }

        /**
         * Throws [IllegalArgumentException] unless [json] is one object. Its
         * slots aren't checked until [slots] is read.
         */
        fun parseMembers(json: String): KeyringJson = malformedAsIllegalArgument {
            val reader = JsonReader.of(Buffer().writeUtf8(json))
            val members = mutableListOf<Pair<String, String>>()
            reader.beginObject()
            while (reader.hasNext()) {
                members += reader.nextName() to reader.nextSource().use { it.readUtf8() }
            }
            reader.endObject()
            require(reader.peek() == JsonReader.Token.END_DOCUMENT) { "Keyring has trailing content." }
            KeyringJson(members)
        }

        private inline fun <T> malformedAsIllegalArgument(block: () -> T): T = try {
            block()
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            // Moshi's JsonDataException / JsonEncodingException / IOException on bad input.
            throw IllegalArgumentException("Keyring is malformed.", error)
        }

        /** [slot]'s string member [name]; null when [slot] isn't an object or has no such string. */
        fun stringField(slot: String, name: String): String? = runCatching {
            val reader = JsonReader.of(Buffer().writeUtf8(slot))
            reader.beginObject()
            var value: String? = null
            while (reader.hasNext()) {
                if (reader.nextName() == name && reader.peek() == JsonReader.Token.STRING) {
                    value = reader.nextString()
                } else {
                    reader.skipValue()
                }
            }
            value
        }.getOrNull()

        private fun rawElements(array: String): List<String> {
            val reader = JsonReader.of(Buffer().writeUtf8(array))
            val elements = mutableListOf<String>()
            reader.beginArray()
            while (reader.hasNext()) {
                elements += reader.nextSource().use { it.readUtf8() }
            }
            reader.endArray()
            return elements
        }

        private fun JsonWriter.raw(json: String) {
            valueSink().use { it.writeUtf8(json) }
        }
    }
}
