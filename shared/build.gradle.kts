import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.AbstractTestTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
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

    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonTest {
            kotlin.srcDir(generateTestFixturesConfig.flatMap { it.outputDir })
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}
