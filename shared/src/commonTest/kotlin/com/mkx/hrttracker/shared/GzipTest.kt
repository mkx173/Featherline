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
    fun refusesADamagedStream() {
        val packed = gzip(ByteArray(100) { it.toByte() })

        for (length in packed.indices) assertFailsWith<IOException> { gunzip(packed.copyOf(length), 100) }
        // The checksum, eight bytes from the end.
        val changed = packed.copyOf().also { it[it.size - 8] = (it[it.size - 8].toInt() xor 1).toByte() }
        assertFailsWith<IOException> { gunzip(changed, 100) }
    }
}
