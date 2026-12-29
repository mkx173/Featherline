package com.mkx.hrttracker.data.backup

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive

// The snapshot's values, written and read as Moshi did up to 1.5.1, so a file reads the same
// before and after. Where kotlinx.serialization differs on its own: a whole number may be
// written 14.0 or 1.4e1, a string as a bare number, and a quoted "true" is not a Boolean.

/** Reads [T] from a JSON string or bare literal; [read] returns null for one that isn't a [T]. */
internal abstract class SnapshotValue<T : Any>(
    private val plain: KSerializer<T>,
    private val read: (JsonPrimitive) -> T?,
) : KSerializer<T> {
    override val descriptor: SerialDescriptor = plain.descriptor

    override fun serialize(encoder: Encoder, value: T) = plain.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): T {
        val element = (decoder as JsonDecoder).decodeJsonElement()
        return (element as? JsonPrimitive)?.let(read)
            ?: throw SerializationException("Expected ${descriptor.serialName}.")
    }
}

internal object SnapshotBoolean : SnapshotValue<Boolean>(Boolean.serializer(), { value ->
    if (value.isString) null else value.content.lowercase().toBooleanStrictOrNull()
})

internal object SnapshotInt : SnapshotValue<Int>(Int.serializer(), { value ->
    value.number?.let { number ->
        number.toIntOrNull() ?: number.toDoubleOrNull()?.let { double -> double.toInt().takeIf { it.toDouble() == double } }
    }
})

internal object SnapshotLong : SnapshotValue<Long>(Long.serializer(), { value -> value.number?.let(::wholeNumber) })

internal object SnapshotFloat : SnapshotValue<Float>(Float.serializer(), { value ->
    value.number?.toDoubleOrNull()?.toFloat()?.takeIf(Float::isFinite)
})

internal object SnapshotDouble : SnapshotValue<Double>(Double.serializer(), { value ->
    value.number?.toDoubleOrNull()?.takeIf(Double::isFinite)
})

internal object SnapshotString : SnapshotValue<String>(String.serializer(), { value ->
    if (value.isString) value.content else value.number
}) {
    // Half a surrogate pair has no UTF-8 form. The JVM writes "?" for it, other platforms U+FFFD.
    override fun serialize(encoder: Encoder, value: String) =
        super.serialize(encoder, if (value.any(Char::isSurrogate)) value.withoutLoneSurrogates() else value)
}

/** A key given twice is refused: which of the two was meant can't be known. */
internal object SnapshotStringMap : KSerializer<Map<String, String>> {
    private val plain = MapSerializer(SnapshotString, SnapshotString)
    override val descriptor: SerialDescriptor = plain.descriptor

    override fun serialize(encoder: Encoder, value: Map<String, String>) = plain.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): Map<String, String> = decoder.decodeStructure(descriptor) {
        buildMap {
            while (true) {
                val index = decodeElementIndex(descriptor)
                if (index == CompositeDecoder.DECODE_DONE) break
                val key = decodeSerializableElement(descriptor, index, SnapshotString)
                val value = decodeSerializableElement(descriptor, decodeElementIndex(descriptor), SnapshotString)
                if (put(key, value) != null) throw SerializationException("Key $key is there twice.")
            }
        }
    }
}

/** A null among the names is left out: before, the restore skipped it as it does a card it doesn't know. */
internal object SnapshotCardNames : KSerializer<List<String>> {
    private val plain = ListSerializer(SnapshotString)
    override val descriptor: SerialDescriptor = plain.descriptor

    override fun serialize(encoder: Encoder, value: List<String>) = plain.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): List<String> =
        ListSerializer(SnapshotString.nullable).deserialize(decoder).filterNotNull()
}

// The library hands over any bare word as a literal, so what isn't a JSON number is refused here.
private val JsonPrimitive.number: String?
    get() = content.takeIf { isString || JSON_NUMBER.matches(it) }

private val JSON_NUMBER = Regex("""-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?""")

// The second run of digits only after a point: two runs side by side take quadratic time to refuse.
private val DECIMAL = Regex("""([+-]?)([0-9]*)(?:\.([0-9]*))?(?:[eE]([+-]?[0-9]+))?""")

// 1798500000123.0 and 1.798500000123E12 are whole numbers too. Not by way of a Double, which
// doesn't hold every Long.
private fun wholeNumber(text: String): Long? {
    text.toLongOrNull()?.let { return it }
    val (sign, whole, fraction, exponent) = (DECIMAL.matchEntire(text) ?: return null).destructured
    if (whole.isEmpty() && fraction.isEmpty()) return null
    val digits = (whole + fraction).trimStart('0').trimEnd('0')
    if (digits.isEmpty()) return 0
    val trailingZeros = (whole + fraction).length - (whole + fraction).trimEnd('0').length
    val zeros = (if (exponent.isEmpty()) 0 else exponent.toIntOrNull() ?: return null) - fraction.length + trailingZeros
    if (zeros !in 0..MAX_LONG_DIGITS) return null
    return (sign + digits + "0".repeat(zeros)).toLongOrNull()
}

private const val MAX_LONG_DIGITS = 19

private fun String.withoutLoneSurrogates(): String = buildString(length) {
    val text = this@withoutLoneSurrogates
    text.forEachIndexed { index, char ->
        val isPaired = if (char.isHighSurrogate()) {
            text.getOrNull(index + 1)?.isLowSurrogate() == true
        } else {
            text.getOrNull(index - 1)?.isHighSurrogate() == true
        }
        append(if (char.isSurrogate() && !isPaired) '?' else char)
    }
}
