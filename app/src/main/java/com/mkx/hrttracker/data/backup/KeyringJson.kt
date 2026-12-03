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
    /** Each slot's raw JSON object, in order. */
    val slots: List<String>,
) {
    /** A member's raw JSON value; null when absent. */
    fun member(name: String): String? = members.firstOrNull { it.first == name }?.second

    /** This keyring with [slots] in place of its slots, everything else unchanged. */
    fun withSlots(slots: List<String>): String {
        val buffer = Buffer()
        JsonWriter.of(buffer).use { writer ->
            writer.beginObject()
            for ((name, raw) in members) {
                writer.name(name)
                if (name == SLOTS) {
                    writer.beginArray()
                    slots.forEach { slot -> writer.raw(slot) }
                    writer.endArray()
                } else {
                    writer.raw(raw)
                }
            }
            writer.endObject()
        }
        return buffer.readUtf8()
    }

    companion object {
        private const val SLOTS = "slots"

        /**
         * Throws [IllegalArgumentException] unless [json] is one object with a
         * `slots` array whose every entry is an object with a string `type`:
         * the one slot field every build must write (docs/backup-format.md).
         */
        fun parse(json: String): KeyringJson = try {
            val reader = JsonReader.of(Buffer().writeUtf8(json))
            val members = mutableListOf<Pair<String, String>>()
            reader.beginObject()
            while (reader.hasNext()) {
                members += reader.nextName() to reader.nextSource().use { it.readUtf8() }
            }
            reader.endObject()
            require(reader.peek() == JsonReader.Token.END_DOCUMENT) { "Keyring has trailing content." }
            val slots = requireNotNull(members.firstOrNull { it.first == SLOTS }) { "Keyring has no slots." }
                .second.let(::rawElements)
            slots.forEach { require(stringField(it, "type") != null) { "Keyring slot has no type." } }
            KeyringJson(members, slots)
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
