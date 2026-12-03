package com.fantrative.keytravia.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

sealed interface WaveformExtractionResult {
    data class Available(val peaks: List<Float>) : WaveformExtractionResult
    data class Unavailable(val reason: String) : WaveformExtractionResult
}

/**
 * Extracts lightweight real amplitude bars from an audio URI by seeking and decoding short PCM windows
 * across the track. Never generates fake/synthetic waveforms when decoding fails.
 */
object WaveformExtractor {

    private const val BUCKET_COUNT = 48

    suspend fun extractPeaks(
        context: Context,
        uriString: String?,
        durationHintMs: Long? = null
    ): WaveformExtractionResult = withContext(Dispatchers.IO) {
        if (uriString.isNullOrBlank()) {
            return@withContext WaveformExtractionResult.Unavailable("URI audio kosong.")
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return@withContext WaveformExtractionResult.Unavailable("Format URI audio tidak valid.")

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var codecStarted = false

        try {
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                extractor.setDataSource(uri.path!!)
            } else {
                extractor.setDataSource(context, uri, null)
            }
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/", ignoreCase = true)) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) {
                return@withContext WaveformExtractionResult.Unavailable("Track audio tidak ditemukan.")
            }

            val mime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                (durationHintMs ?: 0L) * 1000L
            }
            if (durationUs <= 0L) {
                return@withContext WaveformExtractionResult.Unavailable("Durasi audio tidak terdeteksi untuk membuat waveform.")
            }

            extractor.selectTrack(audioTrackIndex)
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(audioFormat, null, null, 0)
                start()
            }
            codecStarted = true

            val peaks = MutableList(BUCKET_COUNT) { 0f }
            val info = MediaCodec.BufferInfo()
            var anySampleDecoded = false

            for (bucket in 0 until BUCKET_COUNT) {
                coroutineContext.ensureActive()
                val targetUs = (durationUs * bucket) / BUCKET_COUNT
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                runCatching { codec.flush() }

                var maxPeak = 0f
                var decodedFramesForBucket = 0
                var attempts = 0

                while (decodedFramesForBucket < 2 && attempts < 8) {
                    coroutineContext.ensureActive()
                    attempts++
                    val inIdx = codec.dequeueInputBuffer(4_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 4_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            val limit = info.offset + info.size
                            var pos = info.offset
                            while (pos + 1 < limit) {
                                val sample = outBuf.getShort(pos).toInt()
                                val norm = abs(sample) / 32768f
                                if (norm > maxPeak) maxPeak = norm
                                pos += 4 // stride 2 shorts for speed
                            }
                            anySampleDecoded = true
                            decodedFramesForBucket++
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
                peaks[bucket] = maxPeak.coerceIn(0.04f, 1f)
            }

            if (!anySampleDecoded) {
                WaveformExtractionResult.Unavailable("Waveform tidak tersedia untuk format audio ini.")
            } else {
                val maxObserved = peaks.maxOrNull()?.coerceAtLeast(0.1f) ?: 1f
                WaveformExtractionResult.Available(
                    peaks = peaks.map { (it / maxObserved).coerceIn(0.08f, 1f) }
                )
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            WaveformExtractionResult.Unavailable(
                "Waveform tidak tersedia (${t.message ?: t.javaClass.simpleName})."
            )
        } finally {
            if (codecStarted) runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
