package com.fantrative.keytravia.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import com.fantrative.keytravia.importer.XmlFileMetadataReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class ExtractedTrackMeta(
    val trackIndex: Int,
    val mimeType: String,
    val sampleRateHz: Int,
    val channelCount: Int,
    val durationUs: Long
)

data class AudioExtractionProgress(
    val fraction: Float,
    val phase: String,
    val detail: String
)

sealed interface AudioExtractionResult {
    data class Success(
        val outputUri: Uri,
        val fileName: String,
        val mimeType: String,
        val durationMs: Long,
        val sampleRateHz: Int,
        val channelCount: Int,
        val sizeBytes: Long,
        val transcodedToAac: Boolean
    ) : AudioExtractionResult

    data class NoAudioTrack(val message: String) : AudioExtractionResult
    data class AccessDenied(val message: String) : AudioExtractionResult
    data class InvalidSource(val message: String) : AudioExtractionResult
    data class UnsupportedFormat(val message: String) : AudioExtractionResult
    data object Cancelled : AudioExtractionResult
    data class Error(val message: String, val detail: String? = null) : AudioExtractionResult
}

/**
 * Pure Kotlin helper rules for safe output filenames, track selection, and container compatibility.
 */
object AudioExtractionHelper {
    private val DIRECT_MP4_AUDIO_MIMES = setOf(
        MediaFormat.MIMETYPE_AUDIO_AAC,
        "audio/mp4",
        "audio/3gpp",
        "audio/amr-wb"
    )

    fun sanitizeOutputFileName(
        rawBaseName: String?,
        suffix: String = "_audio",
        extension: String = "m4a"
    ): String {
        val rawStem = rawBaseName
            ?.substringBeforeLast('.')
            ?.trim()
            .orEmpty()
        val cleaned = rawStem
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '.', '-')
            .take(48)
        val stem = cleaned.ifBlank { "keytravia_extracted" }
        val finalStem = if (stem.endsWith(suffix, ignoreCase = true)) stem else "$stem$suffix"
        val cleanExt = extension.lowercase(Locale.ROOT).trimStart('.').ifBlank { "m4a" }
        return "$finalStem.$cleanExt"
    }

    fun selectBestAudioTrack(tracks: List<ExtractedTrackMeta>): ExtractedTrackMeta? {
        val audioTracks = tracks.filter { it.mimeType.startsWith("audio/", ignoreCase = true) }
        if (audioTracks.isEmpty()) return null
        return audioTracks.firstOrNull { it.mimeType.equals(MediaFormat.MIMETYPE_AUDIO_AAC, ignoreCase = true) }
            ?: audioTracks.firstOrNull { isDirectlyMuxableToMp4(it.mimeType) }
            ?: audioTracks.first()
    }

    fun isDirectlyMuxableToMp4(mimeType: String?): Boolean {
        val lower = mimeType?.lowercase(Locale.ROOT) ?: return false
        return lower in DIRECT_MP4_AUDIO_MIMES
    }
}

interface AudioExtractor {
    suspend fun extractToAppStorage(
        sourceUri: Uri,
        desiredFileName: String? = null,
        onProgress: (AudioExtractionProgress) -> Unit = {}
    ): AudioExtractionResult

    suspend fun copyToSafUri(
        sourceFileUri: Uri,
        destinationSafUri: Uri
    ): Boolean
}

/**
 * Native Android [MediaExtractor] + [MediaMuxer] (+ [MediaCodec] AAC transcode fallback)
 * audio extractor reading source media safely via [ContentResolver] or local app files.
 */
class AndroidAudioExtractor(
    private val context: Context,
    private val metadataReader: XmlFileMetadataReader = XmlFileMetadataReader()
) : AudioExtractor {

    override suspend fun extractToAppStorage(
        sourceUri: Uri,
        desiredFileName: String?,
        onProgress: (AudioExtractionProgress) -> Unit
    ): AudioExtractionResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val meta = runCatching { metadataReader.readMetadata(resolver, sourceUri) }.getOrNull()
        val safeName = AudioExtractionHelper.sanitizeOutputFileName(desiredFileName ?: meta?.name)

        val outDir = File(context.filesDir, EXTRACTED_DIR).apply { mkdirs() }
        val tempFile = File(outDir, ".tmp_${System.currentTimeMillis()}_$safeName")
        val finalFile = allocateUniqueFile(outDir, safeName)

        val extractor = MediaExtractor()
        var sourceOpened = false

        try {
            onProgress(AudioExtractionProgress(0.03f, "Memeriksa berkas", "Membuka video sumber..."))

            if (sourceUri.scheme == "file" && !sourceUri.path.isNullOrBlank()) {
                val srcFile = File(sourceUri.path!!)
                if (!srcFile.exists() || srcFile.length() == 0L) {
                    return@withContext AudioExtractionResult.InvalidSource(
                        "Berkas video sumber tidak ditemukan atau kosong."
                    )
                }
                extractor.setDataSource(srcFile.absolutePath)
                sourceOpened = true
            } else {
                val afd = try {
                    resolver.openAssetFileDescriptor(sourceUri, "r")
                } catch (sec: SecurityException) {
                    return@withContext AudioExtractionResult.AccessDenied(
                        "Izin baca ke video sumber ditolak oleh sistem Android: ${sec.message ?: "SecurityException"}."
                    )
                } catch (_: FileNotFoundException) {
                    return@withContext AudioExtractionResult.InvalidSource(
                        "Berkas video sumber tidak ditemukan atau sudah dipindahkan."
                    )
                } ?: return@withContext AudioExtractionResult.InvalidSource(
                    "Tidak dapat membuka aliran berkas video."
                )

                sourceOpened = true
                afd.use { descriptor ->
                    val declaredLen = descriptor.length
                    if (declaredLen == 0L || meta?.sizeBytes == 0L) {
                        return@withContext AudioExtractionResult.InvalidSource(
                            "Berkas video kosong (0 byte) dan tidak dapat diekstrak."
                        )
                    }
                    extractor.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
                }
            }

            coroutineContext.ensureActive()

            val trackCount = extractor.trackCount
            if (trackCount <= 0) {
                return@withContext AudioExtractionResult.InvalidSource(
                    "Container media tidak memuat track audio maupun video yang valid."
                )
            }

            val discoveredTracks = mutableListOf<ExtractedTrackMeta>()
            val formatsByIndex = HashMap<Int, MediaFormat>()
            for (i in 0 until trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                val sampleRate = format.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44100)
                val channels = format.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 2)
                val durationUs = format.getLongOrDefault(MediaFormat.KEY_DURATION, 0L)
                formatsByIndex[i] = format
                discoveredTracks += ExtractedTrackMeta(i, mime, sampleRate, channels, durationUs)
            }

            val selectedTrack = AudioExtractionHelper.selectBestAudioTrack(discoveredTracks)
                ?: return@withContext AudioExtractionResult.NoAudioTrack(
                    "Video terpilih tidak memiliki track audio untuk diekstrak."
                )

            val trackFormat = formatsByIndex.getValue(selectedTrack.trackIndex)
            extractor.selectTrack(selectedTrack.trackIndex)

            val transcoded: Boolean
            if (AudioExtractionHelper.isDirectlyMuxableToMp4(selectedTrack.mimeType)) {
                transcoded = false
                remuxAudioTrackDirect(
                    extractor = extractor,
                    trackIndex = selectedTrack.trackIndex,
                    trackFormat = trackFormat,
                    totalDurationUs = selectedTrack.durationUs,
                    outputFile = tempFile,
                    onProgress = onProgress
                )
            } else {
                transcoded = true
                transcodeAudioToAacM4a(
                    extractor = extractor,
                    trackIndex = selectedTrack.trackIndex,
                    inputFormat = trackFormat,
                    totalDurationUs = selectedTrack.durationUs,
                    outputFile = tempFile,
                    onProgress = onProgress
                )
            }

            coroutineContext.ensureActive()

            if (!tempFile.exists() || tempFile.length() <= 0L) {
                tempFile.delete()
                return@withContext AudioExtractionResult.Error(
                    message = "File audio hasil ekstraksi kosong.",
                    detail = "Muxer tidak menulis paket audio yang valid."
                )
            }

            val verified = verifyPlayableAudioFile(tempFile)
            if (!verified.valid) {
                tempFile.delete()
                return@withContext AudioExtractionResult.Error(
                    message = "File audio hasil ekstraksi gagal diverifikasi.",
                    detail = verified.detail
                )
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            onProgress(AudioExtractionProgress(1f, "Selesai", "Audio berhasil diekstrak (${finalFile.name})."))

            AudioExtractionResult.Success(
                outputUri = Uri.fromFile(finalFile),
                fileName = finalFile.name,
                mimeType = "audio/mp4",
                durationMs = verified.durationMs,
                sampleRateHz = selectedTrack.sampleRateHz,
                channelCount = selectedTrack.channelCount,
                sizeBytes = finalFile.length(),
                transcodedToAac = transcoded
            )
        } catch (cancel: CancellationException) {
            tempFile.delete()
            throw cancel
        } catch (sec: SecurityException) {
            tempFile.delete()
            AudioExtractionResult.AccessDenied("Akses ke berkas ditolak: ${sec.message ?: "SecurityException"}")
        } catch (io: IOException) {
            tempFile.delete()
            if (!sourceOpened) {
                AudioExtractionResult.InvalidSource("Gagal membuka video: ${io.message ?: "IOException"}")
            } else {
                AudioExtractionResult.UnsupportedFormat(
                    "Format video/audio tidak didukung atau berkas rusak (${io.message ?: "IO error"})."
                )
            }
        } catch (iae: IllegalArgumentException) {
            tempFile.delete()
            AudioExtractionResult.UnsupportedFormat(
                "Codec atau konfigurasi track audio tidak didukung pada perangkat ini (${iae.message ?: "IllegalArgument"})."
            )
        } catch (t: Throwable) {
            tempFile.delete()
            AudioExtractionResult.Error(
                message = "Ekstraksi audio gagal: ${t.message ?: "Kesalahan tidak diketahui"}",
                detail = t.javaClass.simpleName
            )
        } finally {
            runCatching { extractor.release() }
        }
    }

    override suspend fun copyToSafUri(sourceFileUri: Uri, destinationSafUri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            runCatching {
                val inputStream = if (sourceFileUri.scheme == "file") {
                    File(requireNotNull(sourceFileUri.path)).inputStream()
                } else {
                    resolver.openInputStream(sourceFileUri)
                } ?: return@withContext false

                inputStream.use { input ->
                    resolver.openOutputStream(destinationSafUri, "w")?.use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                        output.flush()
                    } ?: return@withContext false
                }
                true
            }.getOrDefault(false)
        }

    private suspend fun remuxAudioTrackDirect(
        extractor: MediaExtractor,
        trackIndex: Int,
        trackFormat: MediaFormat,
        totalDurationUs: Long,
        outputFile: File,
        onProgress: (AudioExtractionProgress) -> Unit
    ) {
        onProgress(AudioExtractionProgress(0.1f, "Menyalin stream AAC", "Menulis track audio ke container M4A..."))
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        try {
            val muxTrack = muxer.addTrack(trackFormat)
            muxer.start()
            muxerStarted = true

            val maxInputSize = trackFormat.getIntegerOrDefault(MediaFormat.KEY_MAX_INPUT_SIZE, 256 * 1024)
                .coerceIn(64 * 1024, 1024 * 1024)
            val buffer = ByteBuffer.allocate(maxInputSize)
            val bufferInfo = MediaCodec.BufferInfo()
            var packets = 0
            var lastPts = -1L

            while (true) {
                coroutineContext.ensureActive()
                bufferInfo.offset = 0
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                if (extractor.sampleTrackIndex == trackIndex) {
                    val sampleTime = extractor.sampleTime.coerceAtLeast(0L)
                    if (sampleTime >= lastPts) {
                        bufferInfo.size = sampleSize
                        bufferInfo.presentationTimeUs = sampleTime
                        bufferInfo.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        muxer.writeSampleData(muxTrack, buffer, bufferInfo)
                        lastPts = sampleTime
                    }
                    packets++
                    if (packets % 24 == 0 && totalDurationUs > 0L) {
                        val frac = (0.1f + 0.85f * (sampleTime.toFloat() / totalDurationUs.toFloat())).coerceIn(0.1f, 0.95f)
                        onProgress(AudioExtractionProgress(frac, "Menyalin stream AAC", "Memproses paket audio..."))
                    }
                }
                extractor.advance()
            }
        } finally {
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }

    private suspend fun transcodeAudioToAacM4a(
        extractor: MediaExtractor,
        trackIndex: Int,
        inputFormat: MediaFormat,
        totalDurationUs: Long,
        outputFile: File,
        onProgress: (AudioExtractionProgress) -> Unit
    ) {
        val inputMime = inputFormat.getString(MediaFormat.KEY_MIME)
            ?: throw IOException("MIME type audio tidak tersedia.")
        val sampleRate = inputFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44100).coerceIn(8000, 96000)
        val channels = inputFormat.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 2).coerceIn(1, 2)

        onProgress(AudioExtractionProgress(0.1f, "Mengonversi ke AAC", "Menyiapkan decoder ($inputMime)..."))

        val decoder = MediaCodec.createDecoderByType(inputMime)
        val encoderFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        var decoderStarted = false
        var encoderStarted = false
        var muxerStarted = false
        var muxAudioTrack = -1

        try {
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()
            decoderStarted = true

            encoder.configure(encoderFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            encoderStarted = true

            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()

            var extractorDone = false
            var decoderDone = false
            var encoderDone = false
            var lastEncPts = -1L
            var eosDrainGuards = 0

            while (!encoderDone && eosDrainGuards < 300) {
                coroutineContext.ensureActive()

                if (!extractorDone) {
                    val inIdx = decoder.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                extractorDone = true
                            } else if (extractor.sampleTrackIndex == trackIndex) {
                                val pts = extractor.sampleTime.coerceAtLeast(0L)
                                decoder.queueInputBuffer(inIdx, 0, size, pts, extractor.sampleFlags)
                                extractor.advance()
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                if (!decoderDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, 5_000L)
                    if (outIdx >= 0) {
                        val pcmBuf = decoder.getOutputBuffer(outIdx)
                        val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (pcmBuf != null && decInfo.size > 0) {
                            feedPcmToEncoder(encoder, pcmBuf, decInfo.size, decInfo.presentationTimeUs)
                            if (totalDurationUs > 0L) {
                                val frac = (0.1f + 0.85f * (decInfo.presentationTimeUs.toFloat() / totalDurationUs.toFloat()))
                                    .coerceIn(0.1f, 0.95f)
                                onProgress(AudioExtractionProgress(frac, "Mengonversi ke AAC", "Mengodekan audio M4A..."))
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (isEos) {
                            val eosIdx = encoder.dequeueInputBuffer(10_000L)
                            if (eosIdx >= 0) {
                                encoder.queueInputBuffer(eosIdx, 0, 0, decInfo.presentationTimeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            }
                            decoderDone = true
                        }
                    }
                } else {
                    eosDrainGuards++
                }

                while (true) {
                    val encOutIdx = encoder.dequeueOutputBuffer(encInfo, 2_000L)
                    if (encOutIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    if (encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!muxerStarted) {
                            muxAudioTrack = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        continue
                    }
                    if (encOutIdx >= 0) {
                        val encBuf = encoder.getOutputBuffer(encOutIdx)
                        val isConfig = (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isEos = (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (!isConfig && encBuf != null && encInfo.size > 0 && muxerStarted) {
                            val pts = encInfo.presentationTimeUs.coerceAtLeast(if (lastEncPts < 0L) 0L else lastEncPts + 1L)
                            encInfo.presentationTimeUs = pts
                            lastEncPts = pts
                            encBuf.position(encInfo.offset)
                            encBuf.limit(encInfo.offset + encInfo.size)
                            muxer.writeSampleData(muxAudioTrack, encBuf, encInfo)
                        }
                        encoder.releaseOutputBuffer(encOutIdx, false)
                        if (isEos) {
                            encoderDone = true
                            break
                        }
                    }
                }
            }
        } finally {
            if (decoderStarted) runCatching { decoder.stop() }
            runCatching { decoder.release() }
            if (encoderStarted) runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private suspend fun feedPcmToEncoder(
        encoder: MediaCodec,
        pcmBuffer: ByteBuffer,
        totalBytes: Int,
        basePtsUs: Long
    ) {
        pcmBuffer.order(ByteOrder.LITTLE_ENDIAN)
        var remaining = totalBytes
        var offset = pcmBuffer.position()
        while (remaining > 0) {
            coroutineContext.ensureActive()
            val encInIdx = encoder.dequeueInputBuffer(10_000L)
            if (encInIdx < 0) continue
            val encInBuf = encoder.getInputBuffer(encInIdx) ?: break
            encInBuf.clear()
            val chunk = minOf(remaining, encInBuf.remaining())
            val slice = pcmBuffer.duplicate()
            slice.position(offset)
            slice.limit(offset + chunk)
            encInBuf.put(slice)
            encoder.queueInputBuffer(encInIdx, 0, chunk, basePtsUs, 0)
            offset += chunk
            remaining -= chunk
        }
    }

    private data class VerifiedAudioCheck(
        val valid: Boolean,
        val durationMs: Long,
        val detail: String
    )

    private fun verifyPlayableAudioFile(file: File): VerifiedAudioCheck {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (hasAudio.equals("yes", ignoreCase = true) || durationMs > 0L) {
                VerifiedAudioCheck(valid = true, durationMs = durationMs, detail = "OK")
            } else {
                VerifiedAudioCheck(valid = false, durationMs = 0L, detail = "Metadata audio tidak terdeteksi pada output.")
            }
        } catch (t: Throwable) {
            VerifiedAudioCheck(valid = false, durationMs = 0L, detail = t.message ?: "Retriever error")
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun allocateUniqueFile(dir: File, fileName: String): File {
        val candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val stem = fileName.substringBeforeLast('.')
        val ext = fileName.substringAfterLast('.', "m4a")
        var idx = 1
        while (true) {
            val next = File(dir, "${stem}_$idx.$ext")
            if (!next.exists()) return next
            idx++
        }
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, default: Int): Int {
        return if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(default) else default
    }

    private fun MediaFormat.getLongOrDefault(key: String, default: Long): Long {
        return if (containsKey(key)) runCatching { getLong(key) }.getOrDefault(default) else default
    }

    companion object {
        private const val EXTRACTED_DIR = "extracted_audio"
    }
}
