package com.alpha10.webserver.infrastructure.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

object SafProjectSyncManager {

    fun persistTreePermission(context: Context, treeUri: Uri): Result<Unit> = runCatching {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }.onFailure {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    fun formatTreeDisplayPath(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
            .getOrElse { treeUri.lastPathSegment ?: treeUri.toString() }
        return if (docId.startsWith("primary:")) {
            "Internal Storage/${docId.removePrefix("primary:")}"
        } else {
            docId.replace(':', '/')
        }
    }

    fun syncTreeToLocalDirectory(
        contentResolver: ContentResolver,
        treeUri: Uri,
        targetDir: File
    ): Result<Int> = runCatching {
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            error("Unable to create local sync directory: ${targetDir.absolutePath}")
        }
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val syncedNames = mutableSetOf<String>()
        val copiedCount = syncDocumentNode(
            contentResolver = contentResolver,
            treeUri = treeUri,
            parentDocId = rootDocId,
            targetDir = targetDir,
            topLevelNames = syncedNames
        )
        // Remove stale synced entries that were deleted from the SAF root folder
        targetDir.listFiles()?.forEach { existing ->
            if (existing.name !in syncedNames) {
                existing.deleteRecursively()
            }
        }
        copiedCount
    }

    private fun syncDocumentNode(
        contentResolver: ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        targetDir: File,
        topLevelNames: MutableSet<String>? = null
    ): Int {
        var count = 0
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)

            while (cursor.moveToNext()) {
                val docId = cursor.getString(idCol) ?: continue
                val rawName = cursor.getString(nameCol) ?: continue
                val mime = cursor.getString(mimeCol) ?: ""

                // Prevent path traversal and skip hidden VCS metadata folders
                if (rawName == "." || rawName == ".." || rawName.contains('/') || rawName.contains('\\')) {
                    continue
                }
                if (rawName == ".git") continue

                topLevelNames?.add(rawName)
                val dest = File(targetDir, rawName)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (!dest.exists()) dest.mkdirs()
                    count += syncDocumentNode(contentResolver, treeUri, docId, dest, null)
                } else {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    contentResolver.openInputStream(docUri)?.use { input ->
                        dest.outputStream().use { output ->
                            input.copyTo(output)
                        }
                        count++
                    }
                }
            }
        } ?: error("Cannot read SAF directory (permission may have expired)")

        return count
    }
}
