package com.fantrative.am2dpc.fns.importer

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.core.content.edit

object XmlPickerMimeTypes {
    val OPEN_DOCUMENT_TYPES = arrayOf(
        "application/xml",
        "text/xml",
        "text/plain",
        "*/*"
    )
}

object MediaPickerMimeTypes {
    val ALL_MEDIA = arrayOf("image/*", "video/*", "audio/*")
    val IMAGE = arrayOf("image/*")
    val VIDEO = arrayOf("video/*")
    val AUDIO = arrayOf("audio/*")
}

@Composable
fun rememberXmlFilePickerLauncher(
    onBeforeLaunch: () -> Unit,
    onDocumentPicked: (Uri) -> Unit,
    onCancelled: () -> Unit
): () -> Unit {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onDocumentPicked(uri)
        } else {
            onCancelled()
        }
    }

    return {
        onBeforeLaunch()
        launcher.launch(XmlPickerMimeTypes.OPEN_DOCUMENT_TYPES)
    }
}

@Composable
fun rememberSingleMediaPickerLauncher(
    onDocumentPicked: (Uri) -> Unit,
    onCancelled: () -> Unit = {}
): (Array<String>) -> Unit {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onDocumentPicked(uri)
        } else {
            onCancelled()
        }
    }

    return { mimeTypes ->
        launcher.launch(mimeTypes.ifEmpty { MediaPickerMimeTypes.ALL_MEDIA })
    }
}

@Composable
fun rememberBatchMediaPickerLauncher(
    onDocumentsPicked: (List<Uri>) -> Unit,
    onCancelled: () -> Unit = {}
): (Array<String>) -> Unit {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onDocumentsPicked(uris)
        } else {
            onCancelled()
        }
    }

    return { mimeTypes ->
        launcher.launch(mimeTypes.ifEmpty { MediaPickerMimeTypes.ALL_MEDIA })
    }
}

/**
 * Persists only the selected SAF URI string (never XML file contents) and manages
 * ContentResolver persistable read permissions safely.
 */
class XmlUriStorageManager(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun takePersistableReadPermission(contentResolver: ContentResolver, uri: Uri): Boolean {
        return try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            true
        } catch (_: SecurityException) {
            // Some document providers only grant temporary one-shot read access.
            hasPersistedReadPermission(contentResolver, uri)
        } catch (_: UnsupportedOperationException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    fun hasPersistedReadPermission(contentResolver: ContentResolver, uri: Uri): Boolean {
        return runCatching {
            contentResolver.persistedUriPermissions.any { permission ->
                permission.uri == uri && permission.isReadPermission
            }
        }.getOrDefault(false)
    }

    fun saveLastSelectedUri(uri: Uri) {
        prefs.edit {
            putString(KEY_LAST_XML_URI, uri.toString())
        }
    }

    fun getLastSelectedUri(): Uri? {
        val raw = prefs.getString(KEY_LAST_XML_URI, null)?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { Uri.parse(raw) }.getOrNull()
    }

    fun clearLastSelectedUri() {
        prefs.edit {
            remove(KEY_LAST_XML_URI)
        }
    }

    companion object {
        private const val PREFS_NAME = "flux_motion_saf_prefs"
        private const val KEY_LAST_XML_URI = "last_selected_xml_uri"
    }
}
