package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.argon2.ARGON2_OK
import com.mkx.hrttracker.argon2.argon2id_hash_raw
import com.mkx.hrttracker.shared.IOException
import com.mkx.hrttracker.shared.pinned
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.convert

/** iOS: the reference C implementation, built from `src/nativeInterop/argon2`. */
class Argon2ReferenceKeyDeriver : BackupArgon2KeyDeriver {
    @OptIn(ExperimentalForeignApi::class)
    override fun deriveKey(password: ByteArray, salt: ByteArray, parameters: BackupArgon2Parameters): ByteArray {
        val key = ByteArray(parameters.hashLengthBytes)
        val result = pinned(password) { passwordPointer ->
            pinned(salt) { saltPointer ->
                pinned(key) { keyPointer ->
                    argon2id_hash_raw(
                        parameters.timeCostInIterations.convert(),
                        parameters.memoryCostInKibibyte.convert(),
                        parameters.parallelism.convert(),
                        passwordPointer, password.size.convert(),
                        saltPointer, salt.size.convert(),
                        keyPointer, key.size.convert(),
                    )
                }
            }
        }
        if (result != ARGON2_OK) throw IOException("Unable to derive the backup encryption key: Argon2 error $result.")
        return key
    }
}
