package com.mkx.hrttracker.data.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderBackupStorageTest {
    @Test
    fun only_a_folder_on_internal_storage_is_accepted() {
        val cases = mapOf(
            "content://com.android.externalstorage.documents/tree/primary%3ADocuments" to true,
            "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FFeatherline" to true,
            "content://com.android.externalstorage.documents/tree/primary%3A" to true,
            // Documents as Android 8 to 10 name it.
            "content://com.android.externalstorage.documents/tree/home%3A" to true,
            // An SD card or USB drive.
            "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3ABackups" to false,
            // Other apps' providers.
            "content://com.android.providers.downloads.documents/tree/downloads" to false,
            "content://org.nextcloud.documents/tree/primary%3ADocuments" to false,
            "content://com.android.externalstorage.documents.evil/tree/primary%3ADocuments" to false,
            "" to false,
        )
        for ((uri, internal) in cases) assertEquals(uri, internal, isInternalStorageTree(uri))
    }
}
