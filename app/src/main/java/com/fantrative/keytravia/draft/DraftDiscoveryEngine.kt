package com.fantrative.keytravia.draft

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import com.fantrative.keytravia.shizuku.ShizukuManager
import java.io.File

/**
 * Dynamically discovers CapCut Mobile / PC drafts via user-granted SAF directory trees,
 * accessible filesystem directories, and Shizuku / package-manager capability checks.
 * Never hardcodes fake draft paths, never claims ADB UID 2000 can read /data/user/0,
 * and never auto-selects or auto-injects any draft.
 */
class DraftDiscoveryEngine(
    private val context: Context,
    private val shizukuManager: ShizukuManager = ShizukuManager(context)
) {

    fun detectInstalledCapCutPackages(): List<CapCutPackageInstallInfo> {
        val pm = context.packageManager
        return CAPCUT_PACKAGES.map { (pkg, label) ->
            val info = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
            CapCutPackageInstallInfo(
                packageName = pkg,
                displayName = label,
                isInstalled = info != null,
                versionName = info?.versionName
            )
        }
    }

    fun persistSafFolderPermission(treeUri: Uri): Boolean {
        return runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            true
        }.getOrDefault(false)
    }

    fun discoverDrafts(extraLocalDirectories: List<File> = emptyList()): DraftDiscoveryResult {
        val packages = detectInstalledCapCutPackages()
        val shizukuStatus = shizukuManager.checkStatus()
        val persistedSafUris = runCatching {
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri }
        }.getOrDefault(emptyList())

        val discovered = mutableListOf<DiscoveredDraft>()
        val hints = mutableListOf<String>()

        // 1. Scan all persisted SAF directory trees granted by user
        persistedSafUris.forEach { treeUri ->
            discovered += scanSafTree(treeUri)
        }

        // 2. Scan standard external storage draft candidates (never bypassing scoped storage)
        val extRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val candidateDirs = buildList {
            if (extRoot != null) {
                CAPCUT_PACKAGES.forEach { (pkg, _) ->
                    add(File(extRoot, "Android/data/$pkg/files/new_drafts"))
                    add(File(extRoot, "Android/data/$pkg/files/drafts"))
                }
                add(File(extRoot, "Documents/KeyTravia_Drafts"))
                add(File(extRoot, "Download/CapCut_Drafts"))
            }
            addAll(extraLocalDirectories)
        }.distinctBy { it.absolutePath }

        candidateDirs.forEach { dir ->
            if (dir.exists() && dir.isDirectory) {
                val canList = runCatching { dir.listFiles() }.getOrNull()
                if (canList == null) {
                    discovered += DiscoveredDraft(
                        draftId = "restricted_${dir.absolutePath.hashCode()}",
                        title = dir.name,
                        locationLabel = dir.absolutePath,
                        rootPathOrUri = dir.absolutePath,
                        isSafTree = false,
                        packageOrigin = detectOriginPackage(dir.absolutePath),
                        status = DraftDiscoveryStatus.NEEDS_PERMISSION,
                        platformFormat = CapCutDraftPlatformFormat.UNKNOWN,
                        canWrite = false,
                        statusDetail = "Direktori terdeteksi (${dir.absolutePath}), namun dibatasi oleh Scoped Storage Android API ${Build.VERSION.SDK_INT}. Pilih folder melalui SAF."
                    )
                } else {
                    discovered += scanLocalDirectory(dir)
                }
            }
        }

        val installedCapCut = packages.filter { it.isInstalled }
        if (installedCapCut.isEmpty()) {
            hints += "Aplikasi CapCut Mobile belum terdeteksi di perangkat (tetap dapat memindai folder draft PC/Mobile via SAF)."
        } else {
            val names = installedCapCut.joinToString { "${it.displayName} (${it.versionName ?: "?"})" }
            hints += "CapCut terpasang: $names."
        }
        if (persistedSafUris.isEmpty()) {
            hints += "Belum ada folder draft SAF dipilih. Tekan \"Pilih Folder Draft (SAF)\" untuk menelusuri draft CapCut Mobile atau draft PC yang disalin."
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !shizukuStatus.isReady) {
            hints += "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) membatasi akses langsung /Android/data. Gunakan pemilih folder SAF atau folder draft lokal."
        }

        return DraftDiscoveryResult(
            androidApiLevel = Build.VERSION.SDK_INT,
            capCutPackages = packages,
            shizukuStatus = shizukuStatus,
            drafts = discovered.distinctBy { it.rootPathOrUri },
            persistedSafFolderCount = persistedSafUris.size,
            permissionHints = hints
        )
    }

    fun scanLocalDirectory(directory: File): List<DiscoveredDraft> {
        if (!directory.exists() || !directory.isDirectory) return emptyList()
        val found = mutableListOf<DiscoveredDraft>()

        fun inspectDir(dir: File): DiscoveredDraft? {
            val children = runCatching { dir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
            val contentFile = children.firstOrNull { it.name.equals("draft_content.json", ignoreCase = true) }
            val metaFile = children.firstOrNull { it.name.equals("draft_meta_info.json", ignoreCase = true) }
            val templateFile = children.firstOrNull { it.name.equals("template.json", ignoreCase = true) }
            val tmpFile = children.firstOrNull { it.name.endsWith(".tmp", ignoreCase = true) && it.name.contains("draft", true) }

            if (contentFile == null && metaFile == null && templateFile == null && tmpFile == null) {
                return null
            }

            val primaryJson = contentFile ?: metaFile ?: templateFile ?: tmpFile
            val readable = primaryJson?.canRead() == true
            val writable = dir.canWrite() && (contentFile?.canWrite() != false)
            val snippet = if (readable && primaryJson != null) readHeadSafely(primaryJson) else null
            val format = detectPlatformFormatFromSnippet(snippet)
            val parsedTitle = extractDraftNameFromMeta(metaFile) ?: extractDraftTitleFromContent(snippet) ?: dir.name

            val status = when {
                !readable -> DraftDiscoveryStatus.INACCESSIBLE
                contentFile == null && templateFile == null -> DraftDiscoveryStatus.UNSUPPORTED_FORMAT
                readable && writable -> DraftDiscoveryStatus.PROCESSABLE
                else -> DraftDiscoveryStatus.ANALYZABLE
            }

            val detail = buildString {
                if (contentFile != null) append("draft_content.json (${contentFile.length()} B)")
                if (metaFile != null) {
                    if (isNotEmpty()) append(" · ")
                    append("draft_meta_info.json")
                }
                if (templateFile != null) {
                    if (isNotEmpty()) append(" · ")
                    append("template.json")
                }
                if (!writable) append(" · Baca-saja")
            }

            return DiscoveredDraft(
                draftId = dir.name,
                title = parsedTitle,
                locationLabel = dir.absolutePath,
                rootPathOrUri = dir.absolutePath,
                isSafTree = false,
                packageOrigin = detectOriginPackage(dir.absolutePath),
                status = status,
                platformFormat = format,
                draftContentPathOrUri = contentFile?.absolutePath,
                draftMetaPathOrUri = metaFile?.absolutePath,
                templatePathOrUri = templateFile?.absolutePath,
                lastModifiedMs = primaryJson?.lastModified(),
                sizeBytes = primaryJson?.length() ?: 0L,
                canWrite = writable,
                statusDetail = detail.ifBlank { "Folder draft terdeteksi" }
            )
        }

        inspectDir(directory)?.let { found += it }
        directory.listFiles()?.filter { it.isDirectory }?.take(MAX_SUBDIRS_TO_SCAN)?.forEach { sub ->
            inspectDir(sub)?.let { found += it }
        }
        return found
    }

    fun scanSafTree(treeUri: Uri): List<DiscoveredDraft> {
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val found = mutableListOf<DiscoveredDraft>()

        fun listChildren(parentDocId: String): List<SafChildDoc> {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val result = mutableListOf<SafChildDoc>()
            runCatching {
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                        DocumentsContract.Document.COLUMN_FLAGS
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    val flagsIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                    while (cursor.moveToNext()) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                        val mod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                        val flags = if (flagsIdx >= 0) cursor.getInt(flagsIdx) else 0
                        result += SafChildDoc(
                            docId = docId,
                            name = name,
                            isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                            sizeBytes = size,
                            lastModifiedMs = mod,
                            flags = flags
                        )
                    }
                }
            }
            return result
        }

        fun inspectSafDir(dirDocId: String, dirName: String): DiscoveredDraft? {
            val children = listChildren(dirDocId)
            val contentDoc = children.firstOrNull { !it.isDirectory && it.name.equals("draft_content.json", true) }
            val metaDoc = children.firstOrNull { !it.isDirectory && it.name.equals("draft_meta_info.json", true) }
            val templateDoc = children.firstOrNull { !it.isDirectory && it.name.equals("template.json", true) }
            val tmpDoc = children.firstOrNull { !it.isDirectory && it.name.endsWith(".tmp", true) && it.name.contains("draft", true) }

            if (contentDoc == null && metaDoc == null && templateDoc == null && tmpDoc == null) {
                return null
            }

            val contentUri = contentDoc?.let { DocumentsContract.buildDocumentUriUsingTree(treeUri, it.docId) }
            val metaUri = metaDoc?.let { DocumentsContract.buildDocumentUriUsingTree(treeUri, it.docId) }
            val templateUri = templateDoc?.let { DocumentsContract.buildDocumentUriUsingTree(treeUri, it.docId) }
            val dirUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, dirDocId)

            val snippet = (contentUri ?: metaUri ?: templateUri)?.let { readSafHeadSafely(it) }
            val format = detectPlatformFormatFromSnippet(snippet)
            val canWrite = (contentDoc != null && (contentDoc.flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0)
            val title = extractDraftTitleFromContent(snippet) ?: dirName.ifBlank { dirDocId.substringAfterLast('/') }

            val status = when {
                contentDoc == null && templateDoc == null -> DraftDiscoveryStatus.UNSUPPORTED_FORMAT
                canWrite -> DraftDiscoveryStatus.PROCESSABLE
                else -> DraftDiscoveryStatus.ANALYZABLE
            }

            return DiscoveredDraft(
                draftId = dirDocId.substringAfterLast('/').ifBlank { dirName },
                title = title,
                locationLabel = "SAF: $dirName",
                rootPathOrUri = dirUri.toString(),
                isSafTree = true,
                packageOrigin = detectOriginPackage(dirDocId),
                status = status,
                platformFormat = format,
                draftContentPathOrUri = contentUri?.toString(),
                draftMetaPathOrUri = metaUri?.toString(),
                templatePathOrUri = templateUri?.toString(),
                lastModifiedMs = contentDoc?.lastModifiedMs ?: metaDoc?.lastModifiedMs,
                sizeBytes = contentDoc?.sizeBytes ?: metaDoc?.sizeBytes ?: 0L,
                canWrite = canWrite,
                statusDetail = buildString {
                    append("SAF")
                    if (contentDoc != null) append(" · draft_content.json (${contentDoc.sizeBytes} B)")
                    if (metaDoc != null) append(" · draft_meta_info.json")
                    if (!canWrite) append(" · Baca-saja")
                }
            )
        }

        inspectSafDir(rootDocId, rootDocId.substringAfterLast('/'))?.let { found += it }
        listChildren(rootDocId).filter { it.isDirectory }.take(MAX_SUBDIRS_TO_SCAN).forEach { sub ->
            inspectSafDir(sub.docId, sub.name)?.let { found += it }
        }
        return found
    }

    private fun readHeadSafely(file: File): String? = runCatching {
        file.inputStream().bufferedReader().use { reader ->
            val buf = CharArray(8192)
            val n = reader.read(buf)
            if (n > 0) String(buf, 0, n) else null
        }
    }.getOrNull()

    private fun readSafHeadSafely(uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
            val buf = CharArray(8192)
            val n = reader.read(buf)
            if (n > 0) String(buf, 0, n) else null
        }
    }.getOrNull()

    private fun extractDraftNameFromMeta(metaFile: File?): String? {
        if (metaFile == null || !metaFile.canRead()) return null
        val head = readHeadSafely(metaFile) ?: return null
        return Regex(""""draft_name"\s*:\s*"([^"]+)"""")
            .find(head)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    private fun extractDraftTitleFromContent(snippet: String?): String? {
        if (snippet.isNullOrBlank()) return null
        return Regex(""""(?:name|draft_name)"\s*:\s*"([^"]+)"""")
            .find(snippet)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    private fun detectOriginPackage(path: String): String? =
        CAPCUT_PACKAGES.keys.firstOrNull { path.contains(it, ignoreCase = true) }

    private data class SafChildDoc(
        val docId: String,
        val name: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val lastModifiedMs: Long,
        val flags: Int
    )

    companion object {
        private const val MAX_SUBDIRS_TO_SCAN = 48

        val CAPCUT_PACKAGES = linkedMapOf(
            "com.lemon.lv" to "CapCut (Global / Main)",
            "com.lemon.lvoverseas" to "CapCut Overseas",
            "com.vega.edit" to "Vega / CapCut Edit Variant"
        )

        fun detectPlatformFormatFromSnippet(snippet: String?): CapCutDraftPlatformFormat {
            if (snippet.isNullOrBlank()) return CapCutDraftPlatformFormat.UNKNOWN
            val lower = snippet.lowercase()
            return when {
                lower.contains("\"platform\":\"pc\"") ||
                    lower.contains("\"platform\": \"pc\"") ||
                    lower.contains("\"os\":\"windows\"") ||
                    lower.contains("\"os\":\"macos\"") ||
                    lower.contains("draft_fold_path") ||
                    lower.contains("c:\\\\") ||
                    lower.contains("c:/users/") -> CapCutDraftPlatformFormat.PC_DRAFT
                lower.contains("\"tracks\"") && (lower.contains("\"materials\"") || lower.contains("\"canvas_config\"")) ->
                    CapCutDraftPlatformFormat.MOBILE_DRAFT
                else -> CapCutDraftPlatformFormat.UNKNOWN
            }
        }
    }
}
