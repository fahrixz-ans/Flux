package com.fahrixz.fluxmotion.importer

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class XmlFileMetadata(
    val name: String,
    val sizeBytes: Long?,
    val mimeType: String?,
    val lastModified: Long?
)

/**
 * Reads SAF document metadata safely without assuming all providers expose size, MIME type, or timestamps.
 */
class XmlFileMetadataReader {

    fun readMetadata(contentResolver: ContentResolver, uri: Uri): XmlFileMetadata {
        var displayName: String? = null
        var sizeBytes: Long? = null
        var lastModified: Long? = null

        runCatching {
            contentResolver.query(
                uri,
                arrayOf(
                    OpenableColumns.DISPLAY_NAME,
                    OpenableColumns.SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1 && !cursor.isNull(nameIndex)) {
                        displayName = cursor.getString(nameIndex)
                    }

                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                        val size = cursor.getLong(sizeIndex)
                        if (size >= 0L) {
                            sizeBytes = size
                        }
                    }

                    val modifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    if (modifiedIndex != -1 && !cursor.isNull(modifiedIndex)) {
                        val modified = cursor.getLong(modifiedIndex)
                        if (modified > 0L) {
                            lastModified = modified
                        }
                    }
                }
            }
        }.onFailure {
            // Some document providers reject extra projection columns like COLUMN_LAST_MODIFIED.
            // Fall back to querying only OpenableColumns safely.
            runCatching {
                contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex != -1 && !cursor.isNull(nameIndex)) {
                            displayName = cursor.getString(nameIndex)
                        }
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                            val size = cursor.getLong(sizeIndex)
                            if (size >= 0L) {
                                sizeBytes = size
                            }
                        }
                    }
                }
            }
        }

        val mimeType = runCatching {
            contentResolver.getType(uri)?.takeIf { it.isNotBlank() }
        }.getOrNull()

        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "file_xml_tidak_diketahui"

        return XmlFileMetadata(
            name = resolvedName,
            sizeBytes = sizeBytes,
            mimeType = mimeType,
            lastModified = lastModified
        )
    }

    companion object {
        fun formatFileSize(sizeBytes: Long?): String {
            if (sizeBytes == null || sizeBytes < 0L) return "Tidak diketahui"
            return when {
                sizeBytes < 1024L -> "$sizeBytes Bytes"
                sizeBytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", sizeBytes / 1024.0)
                else -> String.format(Locale.US, "%.2f MB", sizeBytes / (1024.0 * 1024.0))
            }
        }

        fun formatLastModified(lastModifiedMs: Long?): String? {
            if (lastModifiedMs == null || lastModifiedMs <= 0L) return null
            val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
            return sdf.format(Date(lastModifiedMs))
        }
    }
}
