package com.mkx.hrttracker.data.backup

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric for android.net.Uri and DocumentsContract.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FolderBackupStorageTest {
    @Test
    fun the_folder_picker_opens_at_the_folder_else_at_internal_storage_s_root() {
        val folder = "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FFeatherline"
        val root = "content://com.android.externalstorage.documents/document/primary%3A"
        assertEquals(
            "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FFeatherline/document/primary%3ADocuments%2FFeatherline",
            backupFolderPickerStartUri(folder, isUnreachable = false).toString(),
        )
        assertEquals(root, backupFolderPickerStartUri(null, isUnreachable = false).toString())
        assertEquals(root, backupFolderPickerStartUri(folder, isUnreachable = true).toString())
        // Not a tree URI: getTreeDocumentId throws.
        assertEquals(root, backupFolderPickerStartUri("not a uri", isUnreachable = false).toString())
    }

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
