package com.mkx.hrttracker.shared

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

actual fun gzip(bytes: ByteArray): ByteArray {
    val output = ByteArrayOutputStream()
    GZIPOutputStream(output).use { it.write(bytes) }
    return output.toByteArray()
}

actual fun gunzip(bytes: ByteArray, size: Int): ByteArray =
    GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
        val output = ByteArray(size)
        var filled = 0
        while (filled < size) {
            val count = input.read(output, filled, size - filled)
            if (count == -1) throw IOException("The gzip stream is shorter than $size bytes.")
            filled += count
        }
        // Reading to the end is also what checks the checksum.
        if (input.read() != -1) throw IOException("The gzip stream is longer than $size bytes.")
        output
    }
