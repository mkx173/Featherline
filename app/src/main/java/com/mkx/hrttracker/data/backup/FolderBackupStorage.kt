package com.mkx.hrttracker.data.backup

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.activity.result.contract.ActivityResultContracts
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.net.URLDecoder
import javax.inject.Inject
import javax.inject.Singleton

private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
private const val TREE_PREFIX = "content://$EXTERNAL_STORAGE_AUTHORITY/tree/"

/**
 * A folder on the phone's internal storage: the external storage provider's tree
 * whose id is on the `primary` volume (or `home`, its Documents). An SD card or USB drive (`1A2B-3C4D:…`) and
 * any other app's provider (a cloud drive, a file manager's own) are not: phase 1
 * backs up locally only. The picker can't be limited to it, so the pick is checked.
 */
internal fun isInternalStorageTree(treeUri: String): Boolean {
    if (!treeUri.startsWith(TREE_PREFIX)) return false
    val treeId = URLDecoder.decode(treeUri.removePrefix(TREE_PREFIX).substringBefore('/'), "UTF-8")
    // "home:" is Documents on primary, as Android 8 to 10 name it.
    return treeId.startsWith("primary:") || treeId.startsWith("home:")
}

/**
 * Where the folder picker opens: the root of internal storage (/sdcard). Android 11
 * and later won't take the root itself, only a folder inside it.
 */
fun internalStorageRootUri(): Uri = DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "primary:")

/**
 * Where Manage backups' Folder row opens the picker: at automatic backup's folder ([folderUri], a
 * tree URI), as the document the picker takes. No folder, one out of reach or one that
 * won't parse opens at the root of internal storage.
 */
fun backupFolderPickerStartUri(folderUri: String?, isUnreachable: Boolean): Uri =
    folderUri?.takeIf { !isUnreachable }?.let {
        runCatching {
            val tree = Uri.parse(it)
            DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        }.getOrNull()
    } ?: internalStorageRootUri()

/**
 * The folder picker, showing internal storage. Android 8 and 9 hide it until
 * "Show internal storage" is turned on in the picker's menu, and open on Recent
 * whatever the initial folder; SHOW_ADVANCED, which the system's own apps pass,
 * lists it.
 */
class OpenBackupFolder : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent =
        super.createIntent(context, input).putExtra(EXTRA_SHOW_ADVANCED, true)

    private companion object {
        const val EXTRA_SHOW_ADVANCED = "android.content.extra.SHOW_ADVANCED"
    }
}

/**
 * The folder scheduled backups go to, as Android holds it: a tree URI with a
 * persisted grant. Settings uses this, the worker [FolderBackupStorage] directly.
 */
@Singleton
class BackupFolders @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    fun storage(folderUri: String): BackupStorage = FolderBackupStorage(context, Uri.parse(folderUri))

    fun documentUri(folderUri: String, file: StoredBackup): Uri =
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(folderUri), file.id)

    /** Kept across restarts; read and write, as the worker lists, reads, writes and deletes. */
    fun takeGrant(folderUri: String) {
        context.contentResolver.takePersistableUriPermission(Uri.parse(folderUri), GRANT_FLAGS)
    }

    fun releaseGrant(folderUri: String) {
        runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(folderUri), GRANT_FLAGS) }
    }

    /** The folder's name, as Files shows it; null when it can't be read. */
    suspend fun displayName(folderUri: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val treeUri = Uri.parse(folderUri)
            val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
            context.contentResolver.query(rootUri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null
            }
        }.getOrNull()
    }

    private companion object {
        const val GRANT_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}

/**
 * [BackupStorage] over a folder the user picked with OpenDocumentTree, on the
 * phone's internal storage ([isInternalStorageTree]). The app holds a persisted grant on [treeUri]. A
 * revoked grant, a deleted folder or a removed card throws
 * SecurityException, FileNotFoundException or IllegalArgumentException, which
 * the caller reads as "can't reach the folder". On iOS the same role falls to a
 * security-scoped bookmark of a folder from UIDocumentPickerViewController.
 */
class FolderBackupStorage(
    private val context: Context,
    private val treeUri: Uri,
) : BackupStorage {
    private val resolver get() = context.contentResolver

    private fun documentUri(documentId: String): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)

    private val rootDocumentId: String get() = DocumentsContract.getTreeDocumentId(treeUri)

    override suspend fun put(name: String, bytes: ByteArray): StoredBackup = withContext(Dispatchers.IO) {
        val uri = DocumentsContract.createDocument(resolver, documentUri(rootDocumentId), MIME_TYPE, name)
            ?: throw IOException("The backup folder refused a new file.")
        try {
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IOException("Unable to open the new backup file for writing.")
            // Read back what the provider made of it: the name may have gained " (1)".
            query(uri).singleOrNull() ?: throw IOException("The new backup file isn't in the folder.")
        } catch (error: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw error
        }
    }

    override suspend fun list(): List<StoredBackup> = withContext(Dispatchers.IO) {
        query(DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocumentId))
    }

    override suspend fun get(file: StoredBackup): ByteArray = withContext(Dispatchers.IO) {
        val stream = try {
            resolver.openInputStream(documentUri(file.id))
        } catch (error: IllegalArgumentException) {
            // The external storage provider's answer for a file that is gone: its check that
            // the file is in the folder fails first. A restore reads this exception as an
            // incompatible file, so it leaves here as what it is.
            throw FileNotFoundException(error.message)
        }
        // As a picked file is read: one that isn't a backup is refused at its first bytes, and
        // one the heap can't hold is a failed read, not the end of the app.
        try {
            stream?.use {
                readBoundedBytes(it, MAX_ENCRYPTED_BACKUP_BYTES, BackupEnvelope::hasMagic, BackupEnvelope.MAGIC_BYTES.size)
            } ?: throw IOException("Unable to open the backup file.")
        } catch (error: OutOfMemoryError) {
            throw IOException("The backup file is too large for this device's memory.", error)
        }
    }

    override suspend fun delete(file: StoredBackup): Unit = withContext(Dispatchers.IO) {
        try {
            if (!DocumentsContract.deleteDocument(resolver, documentUri(file.id))) {
                throw IOException("The backup folder didn't delete ${file.name}.")
            }
        } catch (_: FileNotFoundException) {
            // Already gone.
        } catch (error: IllegalArgumentException) {
            // The same answer as in get: already gone, unless the folder still lists it.
            if (list().any { it.id == file.id }) throw error
        }
    }

    // Files only, named *.flbackup, or *.hrtbackup as v1.4.2 and earlier builds wrote them.
    private fun query(uri: Uri): List<StoredBackup> =
        resolver.query(uri, COLUMNS, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getStringOrNull(1) ?: continue
                    if (cursor.getStringOrNull(4) == Document.MIME_TYPE_DIR || !name.isBackupFileName()) continue
                    add(
                        StoredBackup(
                            id = cursor.getStringOrNull(0) ?: continue,
                            name = name,
                            sizeBytes = if (cursor.isNull(2)) 0L else cursor.getLong(2),
                            modifiedAtEpochMillis = if (cursor.isNull(3)) 0L else cursor.getLong(3),
                        ),
                    )
                }
            }
        // A provider answers a deleted folder (or one it can no longer reach) with no
        // cursor, having logged its FileNotFoundException itself: that is unreachable too.
        } ?: throw FileNotFoundException("The backup folder can't be listed.")

    private fun String.isBackupFileName(): Boolean =
        endsWith(SCHEDULED_BACKUP_EXTENSION) || endsWith(LEGACY_SCHEDULED_BACKUP_EXTENSION)

    private fun Cursor.getStringOrNull(index: Int): String? = if (isNull(index)) null else getString(index)

    private companion object {
        const val MIME_TYPE = "application/octet-stream"
        val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_MIME_TYPE,
        )
    }
}
