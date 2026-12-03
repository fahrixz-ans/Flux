package com.fantrative.keytravia.audio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class PersistedAudioTrackRecord(
    val id: String,
    val sourceLayerKey: String? = null,
    val name: String,
    val sourceUri: String,
    val mimeType: String? = null,
    val sourceDurationMs: Long? = null,
    val startTimeMs: Long = 0L,
    val durationMs: Long = 0L,
    val trimOffsetMs: Long = 0L,
    val volume: Float = 1f,
    val isMuted: Boolean = false,
    val isUserAdded: Boolean = true
)

data class PersistedProjectAudioConfig(
    val projectFingerprint: String,
    val masterVolume: Float = 1f,
    val tracks: List<PersistedAudioTrackRecord> = emptyList()
)

interface ProjectAudioStore {
    fun loadConfig(projectFingerprint: String): PersistedProjectAudioConfig?
    fun saveConfig(config: PersistedProjectAudioConfig)
    fun clearConfig(projectFingerprint: String)
}

/**
 * Dependency-free escaping codec for per-project persisted audio tracks & volume state,
 * matching MediaMappingCodec so pure JVM tests and Android SharedPreferences behave identically.
 */
object ProjectAudioCodec {
    private const val HEADER_SEPARATOR = "\u001D"
    private const val RECORD_SEPARATOR = "\u001E"
    private const val FIELD_SEPARATOR = "\u001F"

    fun encode(config: PersistedProjectAudioConfig): String {
        val header = listOf(
            escape(config.projectFingerprint),
            config.masterVolume.coerceIn(0f, 1f).toString()
        ).joinToString(FIELD_SEPARATOR)

        val tracksEncoded = config.tracks.joinToString(RECORD_SEPARATOR) { rec ->
            listOf(
                escape(rec.id),
                escape(rec.sourceLayerKey.orEmpty()),
                escape(rec.name),
                escape(rec.sourceUri),
                escape(rec.mimeType.orEmpty()),
                rec.sourceDurationMs?.toString().orEmpty(),
                rec.startTimeMs.coerceAtLeast(0L).toString(),
                rec.durationMs.coerceAtLeast(0L).toString(),
                rec.trimOffsetMs.coerceAtLeast(0L).toString(),
                rec.volume.coerceIn(0f, 1f).toString(),
                rec.isMuted.toString(),
                rec.isUserAdded.toString()
            ).joinToString(FIELD_SEPARATOR)
        }
        return "$header$HEADER_SEPARATOR$tracksEncoded"
    }

    fun decode(rawJson: String?): PersistedProjectAudioConfig? {
        if (rawJson.isNullOrBlank()) return null
        val headerSplit = rawJson.split(HEADER_SEPARATOR, limit = 2)
        if (headerSplit.isEmpty()) return null
        val headerFields = headerSplit[0].split(FIELD_SEPARATOR)
        if (headerFields.size < 2) return null

        val fingerprint = unescape(headerFields[0])
        if (fingerprint.isBlank()) return null
        val masterVolume = headerFields[1].toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f

        val tracksRaw = headerSplit.getOrNull(1).orEmpty()
        val list = if (tracksRaw.isBlank()) {
            emptyList()
        } else {
            tracksRaw.split(RECORD_SEPARATOR).mapNotNull { record ->
                if (record.isBlank()) return@mapNotNull null
                val f = record.split(FIELD_SEPARATOR)
                if (f.size < 12) return@mapNotNull null
                val id = unescape(f[0]).takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val sourceUri = unescape(f[3]).takeIf { it.isNotBlank() } ?: return@mapNotNull null
                PersistedAudioTrackRecord(
                    id = id,
                    sourceLayerKey = unescape(f[1]).takeIf { it.isNotBlank() },
                    name = unescape(f[2]).ifBlank { "Audio Track" },
                    sourceUri = sourceUri,
                    mimeType = unescape(f[4]).takeIf { it.isNotBlank() },
                    sourceDurationMs = f[5].toLongOrNull()?.takeIf { it > 0L },
                    startTimeMs = f[6].toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                    durationMs = f[7].toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                    trimOffsetMs = f[8].toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                    volume = f[9].toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f,
                    isMuted = f[10].toBooleanStrictOrNull() ?: false,
                    isUserAdded = f[11].toBooleanStrictOrNull() ?: true
                )
            }
        }

        return PersistedProjectAudioConfig(
            projectFingerprint = fingerprint,
            masterVolume = masterVolume,
            tracks = list
        )
    }

    private fun escape(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\u001D", "\\g")
            .replace("\u001E", "\\r")
            .replace("\u001F", "\\f")
    }

    private fun unescape(value: String): String {
        if (!value.contains('\\')) return value
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (val next = value[i + 1]) {
                    '\\' -> out.append('\\')
                    'g' -> out.append('\u001D')
                    'r' -> out.append('\u001E')
                    'f' -> out.append('\u001F')
                    else -> out.append(next)
                }
                i += 2
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }
}

class SharedPreferencesProjectAudioRepository(
    context: Context
) : ProjectAudioStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadConfig(projectFingerprint: String): PersistedProjectAudioConfig? {
        if (projectFingerprint.isBlank()) return null
        val raw = prefs.getString(keyFor(projectFingerprint), null)
        return ProjectAudioCodec.decode(raw)
    }

    override fun saveConfig(config: PersistedProjectAudioConfig) {
        if (config.projectFingerprint.isBlank()) return
        prefs.edit().putString(keyFor(config.projectFingerprint), ProjectAudioCodec.encode(config)).apply()
    }

    override fun clearConfig(projectFingerprint: String) {
        if (projectFingerprint.isBlank()) return
        prefs.edit().remove(keyFor(projectFingerprint)).apply()
    }

    private fun keyFor(fingerprint: String): String = "project_audio_${fingerprint.hashCode()}"

    companion object {
        private const val PREFS_NAME = "keytravia_project_audio_prefs"
    }
}

data class StagedAudioFile(
    val uriString: String,
    val fileName: String,
    val mimeType: String?,
    val durationMs: Long?
)

/**
 * Copies user-picked SAF audio files into private app storage (`filesDir/project_audio`)
 * so temporary SAF URI permissions never break Preview, Video Export, or CapCut injection metadata.
 */
object AudioFileStaging {

    private const val PROJECT_AUDIO_DIR = "project_audio"

    suspend fun copyAudioUriToAppStorage(
        context: Context,
        sourceUri: Uri,
        displayNameHint: String?,
        mimeTypeHint: String?,
        durationHintMs: Long?
    ): StagedAudioFile? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val dir = File(context.filesDir, PROJECT_AUDIO_DIR).apply { mkdirs() }
        val cleanName = sanitizeStagedName(displayNameHint)
        val outFile = allocateUnique(dir, cleanName)

        val copied = runCatching {
            val input = if (sourceUri.scheme == "file" && !sourceUri.path.isNullOrBlank()) {
                File(sourceUri.path!!).inputStream()
            } else {
                resolver.openInputStream(sourceUri)
            } ?: return@runCatching false

            input.use { stream ->
                outFile.outputStream().use { out ->
                    stream.copyTo(out, bufferSize = 32 * 1024)
                    out.flush()
                }
            }
            outFile.exists() && outFile.length() > 0L
        }.getOrDefault(false)

        if (!copied) {
            outFile.delete()
            return@withContext null
        }

        val probedDurationMs = durationHintMs ?: probeAudioDurationMs(outFile)
        StagedAudioFile(
            uriString = Uri.fromFile(outFile).toString(),
            fileName = displayNameHint?.takeIf { it.isNotBlank() } ?: outFile.name,
            mimeType = mimeTypeHint ?: "audio/*",
            durationMs = probedDurationMs
        )
    }

    fun isUriAccessible(context: Context, uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        return if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val f = File(uri.path!!)
            f.exists() && f.length() > 0L
        } else {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            }.getOrDefault(false)
        }
    }

    private fun probeAudioDurationMs(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?.takeIf { it > 0L }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun sanitizeStagedName(rawName: String?): String {
        val trimmed = rawName?.trim().orEmpty()
        val ext = trimmed.substringAfterLast('.', "m4a")
            .lowercase()
            .replace(Regex("[^a-z0-9]"), "")
            .ifBlank { "m4a" }
        val stem = trimmed.substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '.', '-')
            .take(40)
            .ifBlank { "keytravia_audio" }
        return "$stem.$ext"
    }

    private fun allocateUnique(dir: File, fileName: String): File {
        val base = File(dir, fileName)
        if (!base.exists()) return base
        val stem = fileName.substringBeforeLast('.')
        val ext = fileName.substringAfterLast('.', "m4a")
        var idx = 1
        while (true) {
            val next = File(dir, "${stem}_$idx.$ext")
            if (!next.exists()) return next
            idx++
        }
    }
}
