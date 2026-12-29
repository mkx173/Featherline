package com.mkx.hrttracker.shared

expect fun gzip(bytes: ByteArray): ByteArray

/**
 * Unpacks [bytes], which must come to exactly [size] bytes: it stops at the first one over, so
 * a small file can't fill the memory. Throws [IOException] for another size or a damaged stream.
 */
expect fun gunzip(bytes: ByteArray, size: Int): ByteArray
