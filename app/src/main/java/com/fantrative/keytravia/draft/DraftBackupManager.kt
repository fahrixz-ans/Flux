package com.fantrative.keytravia.draft

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest

/**
 * Manages verified pre-injection backups of CapCut draft JSON files under
 * `filesDir/draft_backups/<backupId>/`, checking exact byte lengths and SHA-256 checksums.
 */
class DraftBackupManager(
    private val context: Context
) {
    private val backupsRootDir: File
        get() = File(context.filesDir, BACKUP_DIR_NAME).apply { mkdirs() }

    fun createVerifiedBackup(draft: DiscoveredDraft): DraftBackupRecord? {
        val contentUriOrPath = draft.draftContentPathOrUri ?: return null
        val contentBytes = readBytes(contentUriOrPath) ?: return null
        val contentHash = sha256Hex(contentBytes)

        val metaBytes = draft.draftMetaPathOrUri?.let { readBytes(it) }
        val metaHash = metaBytes?.let { sha256Hex(it) }

        val timestamp = System.currentTimeMillis()
        val safeId = draft.draftId.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(32)
        val backupId = "bak_${safeId}_$timestamp"
        val backupDir = File(backupsRootDir, backupId).apply { mkdirs() }

        val backedFiles = mutableListOf<String>()
        var totalBytes = 0L

        val contentBackupFile = File(backupDir, "draft_content.json")
        contentBackupFile.writeBytes(contentBytes)
        val verifyContentHash = sha256Hex(contentBackupFile.readBytes())
        if (verifyContentHash != contentHash || contentBackupFile.length() != contentBytes.size.toLong()) {
            backupDir.deleteRecursively()
            return null
        }
        backedFiles += "draft_content.json"
        totalBytes += contentBackupFile.length()

        if (metaBytes != null && metaHash != null) {
            val metaBackupFile = File(backupDir, "draft_meta_info.json")
            metaBackupFile.writeBytes(metaBytes)
            val verifyMetaHash = sha256Hex(metaBackupFile.readBytes())
            if (verifyMetaHash != metaHash || metaBackupFile.length() != metaBytes.size.toLong()) {
                backupDir.deleteRecursively()
                return null
            }
            backedFiles += "draft_meta_info.json"
            totalBytes += metaBackupFile.length()
        }

        return DraftBackupRecord(
            backupId = backupId,
            targetDraftTitle = draft.title,
            targetRootPathOrUri = draft.rootPathOrUri,
            backupDirPath = backupDir.absolutePath,
            backedUpFiles = backedFiles,
            totalBytes = totalBytes,
            contentSha256 = contentHash,
            metaSha256 = metaHash,
            createdAtMs = timestamp,
            verified = true
        )
    }

    fun listBackups(): List<DraftBackupRecord> {
        val dirs = backupsRootDir.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return dirs.sortedByDescending { it.lastModified() }.mapNotNull { dir ->
            val contentFile = File(dir, "draft_content.json")
            if (!contentFile.exists()) return@mapNotNull null
            val metaFile = File(dir, "draft_meta_info.json").takeIf { it.exists() }
            val contentBytes = runCatching { contentFile.readBytes() }.getOrNull() ?: return@mapNotNull null
            DraftBackupRecord(
                backupId = dir.name,
                targetDraftTitle = dir.name.removePrefix("bak_").substringBeforeLast('_'),
                targetRootPathOrUri = dir.absolutePath,
                backupDirPath = dir.absolutePath,
                backedUpFiles = listOfNotNull("draft_content.json", metaFile?.name),
                totalBytes = contentFile.length() + (metaFile?.length() ?: 0L),
                contentSha256 = sha256Hex(contentBytes),
                metaSha256 = metaFile?.let { runCatching { sha256Hex(it.readBytes()) }.getOrNull() },
                createdAtMs = dir.lastModified(),
                verified = true
            )
        }
    }

    fun readBackupContentBytes(backup: DraftBackupRecord): ByteArray? {
        val f = File(backup.backupDirPath, "draft_content.json")
        return if (f.exists() && f.canRead()) f.readBytes() else null
    }

    fun readBackupMetaBytes(backup: DraftBackupRecord): ByteArray? {
        val f = File(backup.backupDirPath, "draft_meta_info.json")
        return if (f.exists() && f.canRead()) f.readBytes() else null
    }

    private fun readBytes(pathOrUri: String): ByteArray? {
        return if (pathOrUri.startsWith("content://")) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(pathOrUri))?.use { it.readBytes() }
            }.getOrNull()
        } else {
            runCatching {
                val f = File(pathOrUri)
                if (f.exists() && f.canRead()) f.readBytes() else null
            }.getOrNull()
        }
    }

    companion object {
        private const val BACKUP_DIR_NAME = "draft_backups"

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
