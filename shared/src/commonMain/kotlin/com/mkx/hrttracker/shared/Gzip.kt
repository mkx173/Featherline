package com.mkx.hrttracker.shared

expect fun gzip(bytes: ByteArray): ByteArray

/**
 * Unpacks [bytes], which must come to exactly [size] bytes: it stops at the first one over, so
 * a small file can't fill the memory. Throws [IOException] for another size or a damaged stream.
 * Several gzip members in a row are one stream; bytes after the last that start no other are ignored.
 */
expect fun gunzip(bytes: ByteArray, size: Int): ByteArray
