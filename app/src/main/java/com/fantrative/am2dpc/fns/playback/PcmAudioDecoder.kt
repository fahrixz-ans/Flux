package com.fantrative.am2dpc.fns.playback

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Streaming PCM audio reader using [MediaExtractor] + [MediaCodec], normalized to
 * 44100 Hz stereo 16-bit signed PCM so multiple tracks can be mixed accurately in
 * both live preview playback and video export.
 */
class PcmTrackReader private constructor(
    private val extractor: MediaExtractor,
    private val codec: MediaCodec,
    private val sourceSampleRate: Int,
    private val sourceChannels: Int
) {
    private val bufferInfo = MediaCodec.BufferInfo()
    private var extractorEos = false
    private var codecEos = false
    private var pendingStereoSamples = ShortArray(0)
    private var pendingOffset = 0

    fun seekToSourceMs(sourceMs: Long) {
        val targetUs = sourceMs.coerceAtLeast(0L) * 1000L
        extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        runCatching { codec.flush() }
        extractorEos = false
        codecEos = false
        pendingStereoSamples = ShortArray(0)
        pendingOffset = 0

        // Fast-forward decoded packets until we pass targetUs (trimmed smoothly)
        var guard = 0
        while (guard < 250 && !codecEos) {
            guard++
            feedInputIfReady()
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, 2_000L)
            if (outIdx >= 0) {
                val ptsUs = bufferInfo.presentationTimeUs
                val outBuf = codec.getOutputBuffer(outIdx)
                val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                if (outBuf != null && bufferInfo.size > 0 && ptsUs >= targetUs - 25_000L) {
                    val converted = convertBufferToTargetStereo(outBuf, bufferInfo.offset, bufferInfo.size)
                    pendingStereoSamples = converted
                    pendingOffset = 0
                    codec.releaseOutputBuffer(outIdx, false)
                    if (isEos) codecEos = true
                    break
                }
                codec.releaseOutputBuffer(outIdx, false)
                if (isEos) {
                    codecEos = true
                    break
                }
            } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && extractorEos) {
                break
            }
        }
    }

    /**
     * Reads up to [destStereoShorts.size] interleaved stereo shorts (44100 Hz) into [destStereoShorts],
     * returning the actual number of shorts written. Returns 0 when EOF is reached.
     */
    fun readStereoShorts(destStereoShorts: ShortArray): Int {
        var written = 0
        while (written < destStereoShorts.size) {
            if (pendingOffset < pendingStereoSamples.size) {
                val available = pendingStereoSamples.size - pendingOffset
                val toCopy = minOf(available, destStereoShorts.size - written)
                System.arraycopy(pendingStereoSamples, pendingOffset, destStereoShorts, written, toCopy)
                pendingOffset += toCopy
                written += toCopy
                continue
            }

            if (codecEos) break
            if (!decodeNextOutputChunk()) {
                if (codecEos) break
            }
        }
        return written
    }

    fun release() {
        runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching { extractor.release() }
    }

    private fun decodeNextOutputChunk(): Boolean {
        var attempts = 0
        while (attempts < 12 && !codecEos) {
            attempts++
            feedInputIfReady()
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, 4_000L)
            if (outIdx >= 0) {
                val outBuf = codec.getOutputBuffer(outIdx)
                val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                if (outBuf != null && bufferInfo.size > 0) {
                    pendingStereoSamples = convertBufferToTargetStereo(outBuf, bufferInfo.offset, bufferInfo.size)
                    pendingOffset = 0
                }
                codec.releaseOutputBuffer(outIdx, false)
                if (isEos) codecEos = true
                if (pendingOffset < pendingStereoSamples.size) return true
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                continue
            }
        }
        return pendingOffset < pendingStereoSamples.size
    }

    private fun feedInputIfReady() {
        if (extractorEos) return
        val inIdx = codec.dequeueInputBuffer(2_000L)
        if (inIdx < 0) return
        val inBuf = codec.getInputBuffer(inIdx) ?: return
        val size = extractor.readSampleData(inBuf, 0)
        if (size < 0) {
            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            extractorEos = true
        } else {
            codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime.coerceAtLeast(0L), 0)
            extractor.advance()
        }
    }

    private fun convertBufferToTargetStereo(
        buf: java.nio.ByteBuffer,
        offset: Int,
        byteSize: Int
    ): ShortArray {
        val dup = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        dup.position(offset)
        dup.limit(offset + byteSize)
        val totalShorts = byteSize / 2
        if (totalShorts <= 0) return ShortArray(0)

        val src = ShortArray(totalShorts)
        dup.asShortBuffer().get(src)

        val ch = sourceChannels.coerceAtLeast(1)
        val srcFrames = totalShorts / ch
        if (srcFrames <= 0) return ShortArray(0)

        // Normalize to stereo frames at source sample rate
        val stereoSrc = if (ch == 2 && sourceSampleRate == TARGET_SAMPLE_RATE) {
            return src
        } else if (ch == 2) {
            src
        } else {
            ShortArray(srcFrames * 2).also { out ->
                for (i in 0 until srcFrames) {
                    val left = src[i * ch]
                    val right = if (ch > 1) src[i * ch + 1] else left
                    out[i * 2] = left
                    out[i * 2 + 1] = right
                }
            }
        }

        if (sourceSampleRate == TARGET_SAMPLE_RATE || sourceSampleRate <= 0) {
            return stereoSrc
        }

        val ratio = TARGET_SAMPLE_RATE.toDouble() / sourceSampleRate.toDouble()
        val targetFrames = (srcFrames * ratio).roundToInt().coerceAtLeast(1)
        val resampled = ShortArray(targetFrames * 2)
        for (i in 0 until targetFrames) {
            val srcPos = (i / ratio).coerceIn(0.0, (srcFrames - 1).toDouble())
            val idx0 = srcPos.toInt()
            val idx1 = (idx0 + 1).coerceAtMost(srcFrames - 1)
            val frac = srcPos - idx0
            val l = stereoSrc[idx0 * 2] * (1.0 - frac) + stereoSrc[idx1 * 2] * frac
            val r = stereoSrc[idx0 * 2 + 1] * (1.0 - frac) + stereoSrc[idx1 * 2 + 1] * frac
            resampled[i * 2] = l.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            resampled[i * 2 + 1] = r.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return resampled
    }

    companion object {
        const val TARGET_SAMPLE_RATE = 44100
        const val TARGET_CHANNELS = 2

        fun open(context: Context, uriString: String): PcmTrackReader? {
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            return try {
                extractor.setDataSource(context, uri, null)
                var audioIdx = -1
                var format: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/", ignoreCase = true)) {
                        audioIdx = i
                        format = fmt
                        break
                    }
                }
                if (audioIdx < 0 || format == null) {
                    extractor.release()
                    return null
                }
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else {
                    TARGET_SAMPLE_RATE
                }
                val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else {
                    TARGET_CHANNELS
                }
                extractor.selectTrack(audioIdx)
                codec = MediaCodec.createDecoderByType(mime).apply {
                    configure(format, null, null, 0)
                    start()
                }
                PcmTrackReader(extractor, codec, sampleRate, channels)
            } catch (_: Throwable) {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { extractor.release() }
                null
            }
        }
    }
}
