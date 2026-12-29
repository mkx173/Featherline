package com.mkx.hrttracker.shared

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned

/** [bytes] as C reads them. An empty array has no first element to point at, so it lends another's. */
@OptIn(ExperimentalForeignApi::class)
internal inline fun <T> pinned(bytes: ByteArray, block: (CPointer<UByteVar>) -> T): T =
    bytes.ifEmpty { ByteArray(1) }.usePinned { block(it.addressOf(0).reinterpret()) }

private inline fun ByteArray.ifEmpty(other: () -> ByteArray): ByteArray = if (isEmpty()) other() else this
