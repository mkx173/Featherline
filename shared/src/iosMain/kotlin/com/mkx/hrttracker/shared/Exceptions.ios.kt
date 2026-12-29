package com.mkx.hrttracker.shared

actual open class IOException actual constructor(message: String?, cause: Throwable?) : Exception(message, cause) {
    actual constructor(message: String?) : this(message, null)
}

actual open class GeneralSecurityException actual constructor(message: String?, cause: Throwable?) :
    Exception(message, cause)
