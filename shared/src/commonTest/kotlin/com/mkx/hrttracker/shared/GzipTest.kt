package com.mkx.hrttracker.shared

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class GzipTest {
    private val sizes = listOf(0, 1, 100, 1_000_000)

    @Test
    fun packsAndUnpacks() = sizes.forEach { size ->
        val bytes = ByteArray(size) { (it / 3).toByte() }
        val packed = gzip(bytes)

        // The start by which a restore tells a damaged file from a wrong password.
        assertContentEquals(byteArrayOf(0x1f, 0x8b.toByte(), 8, 0), packed.copyOf(4))
        assertContentEquals(bytes, gunzip(packed, size))
    }

    @Test
    fun refusesAnySizeButTheOneGiven() = sizes.forEach { size ->
        val packed = gzip(ByteArray(size))

        assertFailsWith<IOException> { gunzip(packed, size + 1) }
        if (size > 0) assertFailsWith<IOException> { gunzip(packed, size - 1) }
    }

    @Test
    fun readsEveryMember() {
        val first = ByteArray(100_000) { (it / 3).toByte() }
        val second = ByteArray(100) { it.toByte() }
        val packed = gzip(first) + gzip(ByteArray(0)) + gzip(second)
        val size = first.size + second.size

        assertContentEquals(first + second, gunzip(packed, size))
        assertContentEquals(first + second, gunzip(packed + gzip(ByteArray(0)), size))
        // The first member alone, or any other size, isn't the whole stream.
        listOf(first.size, size - 1, size + 1).forEach { assertFailsWith<IOException> { gunzip(packed, it) } }
        assertFailsWith<IOException> { gunzip(packed.copyOf(packed.size - 1), size) }
        val changed = packed.copyOf().also { it[it.size - 8] = (it[it.size - 8].toInt() xor 1).toByte() }
        assertFailsWith<IOException> { gunzip(changed, size) }
    }

    @Test
    fun ignoresWhatFollowsTheLastMember() {
        val bytes = ByteArray(100) { it.toByte() }

        listOf(1, 18, 19, 1_000).forEach { assertContentEquals(bytes, gunzip(gzip(bytes) + ByteArray(it), 100)) }
        // Not a whole header. A member cut short after its header is the platform's to refuse or
        // ignore: iOS and newer JDKs refuse it, Android 15 ignores up to 18 bytes of one.
        assertContentEquals(bytes, gunzip(gzip(bytes) + gzip(bytes).copyOf(9), 100))
    }

    @Test
    fun refusesADamagedStream() {
        val packed = gzip(ByteArray(100) { it.toByte() })

        for (length in packed.indices) assertFailsWith<IOException> { gunzip(packed.copyOf(length), 100) }
        // The checksum, eight bytes from the end.
        val changed = packed.copyOf().also { it[it.size - 8] = (it[it.size - 8].toInt() xor 1).toByte() }
        assertFailsWith<IOException> { gunzip(changed, 100) }
    }
}
