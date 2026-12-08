package com.mkx.hrttracker.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

/** A patch removal reminder's tap names its record; nothing else does. */
class PatchRemovalReminderLinkTest {
    private val record = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e")
    private val contentPrefix = "hrttracker://medication-reminder-notification/"

    @Test
    fun `a removal reminder's content data names its record`() {
        assertEquals(record, patchRemovalReminderRecordUuid(contentPrefix + patchRemovalNotificationTag(record)))
    }

    @Test
    fun `any other data names none`() {
        assertNull(patchRemovalReminderRecordUuid(null))
        assertNull(patchRemovalReminderRecordUuid(contentPrefix + "dose-reminder/2026-12-09T08:00"))
        assertNull(patchRemovalReminderRecordUuid(contentPrefix + "patch-removal/not-a-uuid"))
        assertNull(patchRemovalReminderRecordUuid("hrttracker://patch-removal-reminder/$record"))
        assertNull(patchRemovalReminderRecordUuid("hrttracker://widget-row-highlight/manual/$record"))
    }
}
