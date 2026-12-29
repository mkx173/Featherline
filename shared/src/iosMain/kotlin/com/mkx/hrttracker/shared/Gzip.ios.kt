package com.mkx.hrttracker.shared

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.zlib.ZLIB_VERSION
import platform.zlib.Z_BUF_ERROR
import platform.zlib.Z_DEFAULT_COMPRESSION
import platform.zlib.Z_DEFAULT_STRATEGY
import platform.zlib.Z_DEFLATED
import platform.zlib.Z_FINISH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.deflate
import platform.zlib.deflateBound
import platform.zlib.deflateEnd
import platform.zlib.deflateInit2_
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream

// 15 bits of window; 16 more says the gzip wrapper, not zlib's.
private const val GZIP_WINDOW_BITS = 15 + 16

@OptIn(ExperimentalForeignApi::class)
actual fun gzip(bytes: ByteArray): ByteArray = memScoped {
    val stream = alloc<z_stream>()
    val started = deflateInit2_(
        stream.ptr, Z_DEFAULT_COMPRESSION, Z_DEFLATED, GZIP_WINDOW_BITS, 8, Z_DEFAULT_STRATEGY,
        ZLIB_VERSION, sizeOf<z_stream>().convert(),
    )
    check(started == Z_OK) { "zlib did not start: $started." }
    try {
        val output = ByteArray(deflateBound(stream.ptr, bytes.size.convert()).toInt())
        pinned(bytes) { input ->
            output.usePinned { pinnedOutput ->
                stream.next_in = input
                stream.avail_in = bytes.size.convert()
                stream.next_out = pinnedOutput.addressOf(0).reinterpret()
                stream.avail_out = output.size.convert()
                val result = deflate(stream.ptr, Z_FINISH)
                check(result == Z_STREAM_END) { "zlib did not finish: $result." }
            }
        }
        output.copyOf(stream.total_out.toInt()).also { output.fill(0) }
    } finally {
        deflateEnd(stream.ptr)
    }
}

@OptIn(ExperimentalForeignApi::class)
actual fun gunzip(bytes: ByteArray, size: Int): ByteArray = memScoped {
    val stream = alloc<z_stream>()
    val started = inflateInit2_(stream.ptr, GZIP_WINDOW_BITS, ZLIB_VERSION, sizeOf<z_stream>().convert())
    check(started == Z_OK) { "zlib did not start: $started." }
    try {
        // One byte more than there may be: a longer stream fills it and is refused.
        val output = ByteArray(size + 1)
        val result = pinned(bytes) { input ->
            output.usePinned { pinnedOutput ->
                stream.next_in = input
                stream.avail_in = bytes.size.convert()
                stream.next_out = pinnedOutput.addressOf(0).reinterpret()
                stream.avail_out = output.size.convert()
                inflate(stream.ptr, Z_FINISH)
            }
        }
        val written = stream.total_out.toInt()
        if (written > size) throw IOException("The gzip stream is longer than $size bytes.")
        if (result != Z_STREAM_END) {
            throw IOException(if (result == Z_BUF_ERROR) "The gzip stream is cut short." else "The gzip stream is damaged.")
        }
        if (written < size) throw IOException("The gzip stream is shorter than $size bytes.")
        output.copyOf(size).also { output.fill(0) }
    } finally {
        inflateEnd(stream.ptr)
    }
}
