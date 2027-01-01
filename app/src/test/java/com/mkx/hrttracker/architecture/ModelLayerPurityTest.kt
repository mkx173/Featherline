package com.mkx.hrttracker.architecture

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Enforces the layering documented in docs/architecture.md: `model` is pure
 * Kotlin domain logic and must not depend on `data` (repositories, Room,
 * DataStore, backup codecs). This guards the boundary restored when
 * DoseInstructionCalculator and RunwayProjection were moved out of
 * data.repository; see notes/featherline_fix_list.md issue 5. Without this
 * test the violation silently re-appears the next time domain logic reaches
 * for a repository-side helper.
 */
class ModelLayerPurityTest {
    @Test
    fun model_layer_does_not_import_data_layer() {
        val modelDir = File("src/main/java/com/mkx/hrttracker/model")
        require(modelDir.isDirectory) {
            "Expected model source directory at ${modelDir.absolutePath}; unit tests " +
                    "must run with the app module as the working directory."
        }

        val offenders = modelDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().withIndex().mapNotNull { (index, line) ->
                    if (FORBIDDEN_IMPORT.containsMatchIn(line)) {
                        "${file.relativeTo(modelDir)}:${index + 1}  ${line.trim()}"
                    } else {
                        null
                    }
                }
            }
            .toList()

        assertTrue(
            "model must not import com.mkx.hrttracker.data.*; offending imports:\n" +
                    offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    /**
     * Only [PLAN_TIMELINE] works out when a plan has a dose. A reader that steps through a schedule's
     * days itself misses whatever the timeline knows about the plan. The editor and its save hold a
     * schedule as data, so this looks for the rhythm's arithmetic: counting days from `since`.
     */
    @Test
    fun only_the_plan_timeline_steps_through_a_schedule() {
        val sources = File("src/main/java/com/mkx/hrttracker")
        require(sources.isDirectory) { "Expected main sources at ${sources.absolutePath}." }

        val offenders = sources.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != PLAN_TIMELINE }
            .filter { file -> SCHEDULE_STEPPING.containsMatchIn(file.readText()) }
            .map { file -> file.relativeTo(sources).path }
            .toList()

        assertTrue("ask $PLAN_TIMELINE for doses instead: $offenders", offenders.isEmpty())
        assertTrue(
            "the pattern no longer finds $PLAN_TIMELINE's own arithmetic",
            SCHEDULE_STEPPING.containsMatchIn(File(sources, "model/medication/$PLAN_TIMELINE").readText()),
        )
    }

    private companion object {
        private const val PLAN_TIMELINE = "PlanTimeline.kt"
        private val SCHEDULE_STEPPING = Regex("""DAYS\.between\(\s*(\w+\.)*since\b""")
        private val FORBIDDEN_IMPORT = Regex("""^\s*import\s+com\.mkx\.hrttracker\.data\.""")
    }
}
