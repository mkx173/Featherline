package com.mkx.hrttracker.shared

/** `java.io.IOException` on Android, so what shared code throws is what the app catches. */
expect open class IOException(message: String?, cause: Throwable?) : Exception {
    constructor(message: String?)
}

/** What a cipher throws, for a wrong tag among others; `java.security.GeneralSecurityException` on Android. */
expect open class GeneralSecurityException(message: String?, cause: Throwable?) : Exception
