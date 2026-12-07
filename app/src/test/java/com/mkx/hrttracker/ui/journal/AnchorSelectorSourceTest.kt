package com.mkx.hrttracker.ui.journal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AnchorSelectorSourceTest {
    @Test
    fun anchorSelectorSheet_usesTheSheetScaffold() {
        val source = source("app/src/main/java/com/mkx/hrttracker/ui/journal/AnchorSelectorList.kt")
        val sheet = source.substringAfter("fun AnchorSelectorSheet(")
            .substringBefore("\nfun AnchorSelectorList(")
        val list = source.substringAfter("fun AnchorSelectorList(")

        assertTrue(
            "The sheet's title, Cancel and padding should come from HrtSheetScaffold.",
            sheet.contains("HrtSheetScaffold("),
        )
        assertFalse(
            "The list sits in the scaffold's scrolling column: no LazyColumn, no sheet padding of its own.",
            list.contains("LazyColumn(") || list.contains("navigationBarsPadding()"),
        )
    }

    @Test
    fun anchorSelector_reusesMilestoneCardWithoutTimelineRail() {
        val anchorSelectorSource = source(
            "app/src/main/java/com/mkx/hrttracker/ui/journal/AnchorSelectorList.kt"
        )
        val journalComponentsSource = source(
            "app/src/main/java/com/mkx/hrttracker/ui/journal/JournalComponents.kt"
        )
        val anchorSelectorList = anchorSelectorSource.substringAfter("fun AnchorSelectorList(")
        val timelineMilestoneRow = journalComponentsSource.substringAfter("fun TimelineMilestoneRow(")
            .substringBefore("\n@Composable\nprivate fun TimelineRailCell")

        assertFalse(
            "Anchor selector should not reuse the full timeline row because that brings the rail " +
                "and milestone node into a bottom sheet. It should reuse only the segmented card.",
            anchorSelectorList.contains("TimelineMilestoneRow("),
        )
        assertTrue(
            "Anchor selector and timeline should share the extracted segmented milestone card.",
            anchorSelectorList.contains("AnchorMilestoneCard(") &&
                timelineMilestoneRow.contains("AnchorMilestoneCard("),
        )
    }

    private fun source(relativePath: String): String {
        return File(projectRoot(), relativePath).readText()
    }

    private fun projectRoot(): File {
        var dir = File(requireNotNull(System.getProperty("user.dir"))).canonicalFile
        while (dir.parentFile != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = requireNotNull(dir.parentFile).canonicalFile
        }
        return dir
    }
}
