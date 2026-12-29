import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.AbstractTestTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

abstract class GenerateTestFixturesConfigTask : DefaultTask() {
    @get:Input
    abstract val fixturesDirPath: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val packageDir = outputDir.get().asFile.resolve("com/mkx/hrttracker/shared")
        packageDir.mkdirs()
        val escaped = fixturesDirPath.get()
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        packageDir.resolve("TestFixturesConfig.kt").writeText(
            """
            package com.mkx.hrttracker.shared

            internal const val SHARED_TEST_FIXTURES_DIR: String = "$escaped"
            """.trimIndent() + "\n",
        )
    }
}

val fixturesDir = layout.projectDirectory.dir("src/commonTest/fixtures")

val generateTestFixturesConfig = tasks.register<GenerateTestFixturesConfigTask>("generateTestFixturesConfig") {
    fixturesDirPath.set(fixturesDir.asFile.absolutePath)
    outputDir.set(layout.buildDirectory.dir("generated/testFixtures/commonTest"))
}

tasks.withType<AbstractTestTask>().configureEach {
    inputs.dir(fixturesDir).withPathSensitivity(PathSensitivity.RELATIVE)
}

kotlin {
    android {
        namespace = "com.mkx.hrttracker.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }

        withHostTest {}
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.compilations.getByName("main").cinterops.create("argon2") {
            val sources = layout.projectDirectory.dir("src/nativeInterop/argon2")
            includeDirs(sources.dir("include"), sources.dir("src"))
            // One thread computes every lane; the result is the same.
            compilerOpts("-DARGON2_NO_THREADS", "-O3")
        }
    }

    compilerOptions {
        // The exception classes that are java.* ones on Android (Exceptions.kt).
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
        iosMain.dependencies {
            // AES-GCM: CommonCrypto has none, and CryptoKit is Swift only.
            implementation(libs.cryptography.provider.cryptokit)
        }
        getByName("androidHostTest").dependencies {
            // argon2kt's native library is for Android only.
            implementation(libs.bouncycastle.provider)
        }
        commonTest {
            kotlin.srcDir(generateTestFixturesConfig.flatMap { it.outputDir })
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}
