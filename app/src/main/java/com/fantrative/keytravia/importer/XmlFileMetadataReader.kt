package com.fantrative.keytravia.importer

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class XmlFileMetadata(
    val name: String,
    val sizeBytes: Long?,
    val mimeType: String?,
    val lastModified: Long?
)

sealed interface UriReadabilityResult {
    data class Readable(val sizeBytes: Long?) : UriReadabilityResult
    data class AccessDenied(val detail: String) : UriReadabilityResult
    data class NotFound(val detail: String) : UriReadabilityResult
    data class Empty(val detail: String) : UriReadabilityResult
    data class IoError(val detail: String) : UriReadabilityResult
}

/**
 * Reads SAF document metadata safely without assuming all providers expose size, MIME type, or timestamps.
 */
class XmlFileMetadataReader {

    fun readMetadata(contentResolver: ContentResolver, uri: Uri): XmlFileMetadata {
        if (uri.scheme == ContentResolver.SCHEME_FILE && !uri.path.isNullOrBlank()) {
            val file = java.io.File(uri.path!!)
            if (file.exists()) {
                val ext = file.extension.lowercase()
                val guessedMime = when (ext) {
                    "m4a", "aac" -> "audio/mp4"
                    "mp3" -> "audio/mpeg"
                    "wav" -> "audio/wav"
                    "ogg" -> "audio/ogg"
                    "mp4" -> "video/mp4"
                    "png" -> "image/png"
                    "jpg", "jpeg" -> "image/jpeg"
                    "xml" -> "text/xml"
                    else -> null
                }
                return XmlFileMetadata(
                    name = file.name,
                    sizeBytes = file.length(),
                    mimeType = guessedMime,
                    lastModified = file.lastModified().takeIf { it > 0L }
                )
            }
        }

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
            ?: "file_tidak_diketahui"

        return XmlFileMetadata(
            name = resolvedName,
            sizeBytes = sizeBytes,
            mimeType = mimeType,
            lastModified = lastModified
        )
    }

    /**
     * Verifies actual read access and non-empty stream via ContentResolver without loading the entire file into RAM.
     */
    fun checkUriReadable(contentResolver: ContentResolver, uri: Uri, knownSizeBytes: Long? = null): UriReadabilityResult {
        if (uri.scheme == ContentResolver.SCHEME_FILE && !uri.path.isNullOrBlank()) {
            val file = java.io.File(uri.path!!)
            if (!file.exists()) {
                return UriReadabilityResult.NotFound("Berkas lokal tidak ditemukan: ${file.name}")
            }
            if (!file.canRead()) {
                return UriReadabilityResult.AccessDenied("Izin baca ke berkas lokal ditolak.")
            }
            val length = file.length()
            if (length <= 0L) {
                return UriReadabilityResult.Empty("Ukuran berkas lokal adalah 0 byte.")
            }
            return UriReadabilityResult.Readable(length)
        }

        if (knownSizeBytes != null && knownSizeBytes == 0L) {
            return UriReadabilityResult.Empty("Ukuran berkas adalah 0 byte.")
        }

        return try {
            val stream = contentResolver.openInputStream(uri)
                ?: return UriReadabilityResult.NotFound("ContentResolver mengembalikan stream null untuk $uri.")

            stream.use { input ->
                val firstByte = input.read()
                if (firstByte == -1) {
                    return UriReadabilityResult.Empty("Aliran berkas kosong (0 byte).")
                }
            }
            UriReadabilityResult.Readable(knownSizeBytes)
        } catch (e: SecurityException) {
            UriReadabilityResult.AccessDenied(e.message ?: "Izin akses ke URI ditolak atau dicabut.")
        } catch (e: FileNotFoundException) {
            UriReadabilityResult.NotFound(e.message ?: "Berkas tidak ditemukan pada provider dokumen.")
        } catch (e: IOException) {
            UriReadabilityResult.IoError(e.message ?: "Gagal membaca aliran berkas.")
        } catch (e: IllegalArgumentException) {
            UriReadabilityResult.NotFound(e.message ?: "Format URI tidak didukung oleh ContentResolver.")
        } catch (e: Exception) {
            UriReadabilityResult.IoError("${e.javaClass.simpleName}: ${e.message}")
        }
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
