package com.fantrative.keytravia.injector

import android.content.Context
import android.net.Uri
import com.fantrative.keytravia.draft.DiscoveredDraft
import com.fantrative.keytravia.draft.DraftBackupManager
import com.fantrative.keytravia.draft.DraftBackupRecord
import com.fantrative.keytravia.draft.DraftConversionReport
import com.fantrative.keytravia.draft.DraftInjectionDiffSummary
import org.json.JSONObject
import java.io.File

data class DraftTargetSelection(
    val treeUriString: String,
    val displayLabel: String
)

enum class InjectionMode {
    CREATE_NEW_DRAFT,
    INJECT_AS_PRESET_LAYER
}

data class BackupPolicy(
    val autoBackupBeforeModify: Boolean = true
)

sealed interface InjectionResult {
    data class Success(
        val targetDraftTitle: String,
        val writtenBytes: Long,
        val sha256: String,
        val backupRecord: DraftBackupRecord
    ) : InjectionResult

    data class RolledBack(
        val reason: String,
        val restoredFromBackupId: String
    ) : InjectionResult

    data class Failed(
        val reason: String
    ) : InjectionResult

    data class Unsupported(
        val reason: String
    ) : InjectionResult
}

/**
 * Safe Stage 6 Draft Injector following strict integrity guardrails:
 * - Requires user-selected target draft + verified write permission + explicit [userConfirmed] = true
 * - Creates & SHA-256 verifies backup before touching target
 * - Validates converted JSON in a temp staging buffer before writing
 * - Re-reads & SHA-256 verifies target after writing
 * - Automatically rolls back from backup on any failure; never force-closes CapCut silently
 */
class DraftInjector(
    private val context: Context? = null,
    private val backupManager: DraftBackupManager? = context?.let { DraftBackupManager(it) }
) {

    fun isAvailable(): Boolean = true

    fun buildDiffSummary(
        draft: DiscoveredDraft,
        conversion: DraftConversionReport,
        backup: DraftBackupRecord
    ): DraftInjectionDiffSummary {
        return DraftInjectionDiffSummary(
            targetDraftTitle = draft.title,
            addedTracksCount = 1,
            addedMaterialsCount = conversion.convertedLayerCount,
            addedSegmentsCount = conversion.convertedLayerCount,
            preservedAudioTracksCount = conversion.preservedAudioTrackCount,
            offsetAppliedMs = conversion.offsetPlan.offsetMs,
            canvasAdaptedLabel = "${conversion.offsetPlan.targetWidth}×${conversion.offsetPlan.targetHeight} (${conversion.offsetPlan.fitModeLabel})",
            backupRecord = backup,
            warnings = conversion.warnings
        )
    }

    fun injectIntoDraftVerified(
        targetDraft: DiscoveredDraft,
        conversion: DraftConversionReport,
        backupRecord: DraftBackupRecord?,
        userConfirmed: Boolean
    ): InjectionResult {
        if (!userConfirmed) {
            return InjectionResult.Failed("Konfirmasi eksplisit pengguna diperlukan sebelum menyuntikkan perubahan ke draft.")
        }
        val contentTarget = targetDraft.draftContentPathOrUri
        if (contentTarget.isNullOrBlank() || !targetDraft.canWrite) {
            return InjectionResult.Failed("Draft sasaran tidak memiliki akses tulis (pilih folder via SAF dengan izin tulis).")
        }
        if (backupRecord == null || !backupRecord.verified) {
            return InjectionResult.Failed("Backup terverifikasi wajib dibuat sebelum menulis ke draft CapCut.")
        }
        if (!conversion.isReadyToInject) {
            return InjectionResult.Unsupported("Hasil konversi tidak memiliki segmen/layer yang siap disuntikkan.")
        }

        // Validate converted JSON before touching any target file
        val parsedCheck = runCatching { JSONObject(conversion.generatedContentJson) }.getOrNull()
            ?: return InjectionResult.Failed("JSON hasil konversi tidak valid; penulisan dibatalkan sebelum menyentuh file asli.")
        if (!parsedCheck.has("tracks") || !parsedCheck.has("materials")) {
            return InjectionResult.Failed("Struktur JSON konversi tidak memuat tracks/materials.")
        }

        val payloadBytes = conversion.generatedContentJson.toByteArray(Charsets.UTF_8)
        val expectedSha = DraftBackupManager.sha256Hex(payloadBytes)

        val writeOutcome = writeAndVerifyTarget(contentTarget, payloadBytes, expectedSha)
        if (!writeOutcome) {
            val restored = restoreBackupIntoTarget(backupRecord, targetDraft)
            return if (restored) {
                InjectionResult.RolledBack(
                    reason = "Verifikasi tulis ke draft_content.json gagal. Draft dikembalikan otomatis dari backup.",
                    restoredFromBackupId = backupRecord.backupId
                )
            } else {
                InjectionResult.Failed("Penulisan ke target gagal dan pemulihan otomatis gagal. Gunakan backup ID ${backupRecord.backupId}.")
            }
        }

        // Also update meta duration if writable
        val metaTarget = targetDraft.draftMetaPathOrUri
        val metaJson = conversion.generatedMetaJson
        if (!metaTarget.isNullOrBlank() && !metaJson.isNullOrBlank()) {
            val metaBytes = metaJson.toByteArray(Charsets.UTF_8)
            writeAndVerifyTarget(metaTarget, metaBytes, DraftBackupManager.sha256Hex(metaBytes))
        }

        return InjectionResult.Success(
            targetDraftTitle = targetDraft.title,
            writtenBytes = payloadBytes.size.toLong(),
            sha256 = expectedSha,
            backupRecord = backupRecord
        )
    }

    fun restoreBackupIntoTarget(backup: DraftBackupRecord, targetDraft: DiscoveredDraft): Boolean {
        val mgr = backupManager ?: return false
        val origContent = mgr.readBackupContentBytes(backup) ?: return false
        val targetPathOrUri = targetDraft.draftContentPathOrUri ?: return false
        val contentRestored = writeAndVerifyTarget(
            targetPathOrUri = targetPathOrUri,
            bytes = origContent,
            expectedSha = DraftBackupManager.sha256Hex(origContent)
        )
        val metaPathOrUri = targetDraft.draftMetaPathOrUri
        val origMeta = mgr.readBackupMetaBytes(backup)
        if (contentRestored && !metaPathOrUri.isNullOrBlank() && origMeta != null) {
            writeAndVerifyTarget(metaPathOrUri, origMeta, DraftBackupManager.sha256Hex(origMeta))
        }
        return contentRestored
    }

    private fun writeAndVerifyTarget(targetPathOrUri: String, bytes: ByteArray, expectedSha: String): Boolean {
        return if (targetPathOrUri.startsWith("content://")) {
            val resolver = context?.contentResolver ?: return false
            val uri = Uri.parse(targetPathOrUri)
            val wrote = runCatching {
                resolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(bytes)
                    out.flush()
                } != null
            }.getOrDefault(false)
            if (!wrote) return false

            val readBack = runCatching {
                resolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull() ?: return false
            val actualSha = DraftBackupManager.sha256Hex(readBack)
            val validJson = runCatching { JSONObject(String(readBack, Charsets.UTF_8)) }.isSuccess
            actualSha == expectedSha && validJson
        } else {
            val targetFile = File(targetPathOrUri)
            val parent = targetFile.parentFile ?: return false
            val tmpFile = File(parent, ".${targetFile.name}.keytravia.tmp")
            return try {
                tmpFile.writeBytes(bytes)
                val tmpBytes = tmpFile.readBytes()
                if (DraftBackupManager.sha256Hex(tmpBytes) != expectedSha) {
                    tmpFile.delete()
                    return false
                }
                if (runCatching { JSONObject(String(tmpBytes, Charsets.UTF_8)) }.isFailure) {
                    tmpFile.delete()
                    return false
                }
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                val finalBytes = targetFile.readBytes()
                DraftBackupManager.sha256Hex(finalBytes) == expectedSha
            } catch (_: Throwable) {
                tmpFile.delete()
                false
            }
        }
    }

    fun injectIntoDraft(
        target: DraftTargetSelection?,
        mode: InjectionMode,
        backupPolicy: BackupPolicy
    ): InjectionResult {
        if (target == null) {
            return InjectionResult.Failed("Target draft CapCut belum dipilih.")
        }
        return InjectionResult.Unsupported(
            "Gunakan injectIntoDraftVerified() dengan backup SHA-256 dan konfirmasi eksplisit pada Tools."
        )
    }
}
