package com.mkx.hrttracker.shared

/**
 * The composed form (Unicode NFC). One visible name can be written in two ways, such as `é` or
 * `e` + U+0301. SQLite and Kotlin tell the two apart, Swift's `String` does not.
 */
expect fun String.toNfc(): String
