package com.mkx.hrttracker.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test

class Migration15To16Test {
    @Test
    fun migration15To16AddsAdditiveNullableColumnsForTestosterone() {
        val db = mockk<SupportSQLiteDatabase>(relaxed = true)
        assertEquals(15, MIGRATION_15_16.startVersion)
        assertEquals(16, MIGRATION_15_16.endVersion)

        MIGRATION_15_16.migrate(db)

        verify(exactly = 1) { db.execSQL("ALTER TABLE medicines ADD COLUMN gelMgPerActuation REAL") }
        verify(exactly = 1) { db.execSQL("ALTER TABLE medication_log_entries ADD COLUMN isSubcutaneous INTEGER") }
        verify(exactly = 1) { db.execSQL("ALTER TABLE medication_log_entries ADD COLUMN isOralFasted INTEGER") }
        verify(exactly = 1) { db.execSQL("ALTER TABLE medication_group_items ADD COLUMN isSubcutaneous INTEGER") }
        verify(exactly = 1) { db.execSQL("ALTER TABLE medication_group_items ADD COLUMN isOralFasted INTEGER") }
    }
}
