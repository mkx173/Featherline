package com.mkx.hrttracker.data.backup

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

// argon2kt, which the app uses, brings a native library for Android only.
internal actual fun testArgon2KeyDeriver(): BackupArgon2KeyDeriver =
    BackupArgon2KeyDeriver { password, salt, parameters ->
        val generator = Argon2BytesGenerator()
        generator.init(
            Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withSalt(salt)
                .withIterations(parameters.timeCostInIterations)
                .withMemoryAsKB(parameters.memoryCostInKibibyte)
                .withParallelism(parameters.parallelism)
                .build(),
        )
        ByteArray(parameters.hashLengthBytes).also { generator.generateBytes(password, it) }
    }
