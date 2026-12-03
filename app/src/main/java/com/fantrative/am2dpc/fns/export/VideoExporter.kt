package com.fantrative.am2dpc.fns.export

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.view.Surface
import com.fantrative.am2dpc.fns.audio.AudioTrackItem
import com.fantrative.am2dpc.fns.media.MediaItemState
import com.fantrative.am2dpc.fns.model.ProjectTimeline
import com.fantrative.am2dpc.fns.playback.PcmTrackReader
import com.fantrative.am2dpc.fns.preview.KeyframeInterpolator
import com.fantrative.am2dpc.fns.preview.MediaRenderCache
import com.fantrative.am2dpc.fns.preview.TimelineFrameRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

/**
 * Real Android hardware/software video export pipeline using the EXACT same
 * [KeyframeInterpolator] + [TimelineFrameRenderer] rendering engine as Basic Preview,
 * encoded via [MediaCodec] (H.264 + AAC) and interleaved via [MediaMuxer].
 */
class AndroidVideoExporter(
    private val context: Context,
    private val frameRenderer: TimelineFrameRenderer = TimelineFrameRenderer()
) {

    fun checkEncoderSupport(plan: VideoExportPlan): VideoEncoderCheck {
        return runCatching {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val format = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC,
                plan.outputWidth,
                plan.outputHeight
            ).apply {
                setInteger(MediaFormat.KEY_FRAME_RATE, plan.fps)
                setInteger(MediaFormat.KEY_BIT_RATE, plan.videoBitrateBps)
            }

            val avcEncoders = list.codecInfos.filter { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }
            }
            if (avcEncoders.isEmpty()) {
                return VideoEncoderCheck(
                    isSupported = false,
                    encoderName = null,
                    warningMessage = "Encoder H.264 (video/avc) tidak ditemukan pada perangkat ini."
                )
            }

            val matched = avcEncoders.firstOrNull { info ->
                runCatching {
                    val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                    val vCaps = caps.videoCapabilities
                    vCaps != null &&
                        vCaps.isSizeSupported(plan.outputWidth, plan.outputHeight) &&
                        vCaps.areSizeAndRateSupported(plan.outputWidth, plan.outputHeight, plan.fps.toDouble())
                }.getOrDefault(false)
            }

            val fallbackName = list.findEncoderForFormat(format) ?: avcEncoders.first().name
            if (matched != null) {
                VideoEncoderCheck(isSupported = true, encoderName = matched.name)
            } else {
                VideoEncoderCheck(
                    isSupported = false,
                    encoderName = fallbackName,
                    warningMessage = "Perangkat mungkin tidak mendukung ${plan.outputWidth}x${plan.outputHeight} @ ${plan.fps}fps. Disarankan menurunkan resolusi/FPS jika export gagal."
                )
            }
        }.getOrElse {
            VideoEncoderCheck(
                isSupported = true,
                encoderName = null,
                warningMessage = "Kemampuan encoder tidak dapat diperiksa sebelum export."
            )
        }
    }

    suspend fun exportToSafUri(
        timeline: ProjectTimeline,
        mediaItems: List<MediaItemState>,
        audioTracks: List<AudioTrackItem>,
        plan: VideoExportPlan,
        destinationSafUri: Uri,
        outputFileName: String,
        onProgress: (VideoExportProgress) -> Unit
    ): VideoExportResult = withContext(Dispatchers.IO) {
        val tempAudioFile = File(context.cacheDir, "am2dpc_export_audio_${System.currentTimeMillis()}.m4a")
        val tempMp4File = File(context.cacheDir, "am2dpc_export_video_${System.currentTimeMillis()}.mp4")
        val exportMediaCache = MediaRenderCache(context)

        val activeAudioTracks = audioTracks.filter {
            it.isAccessible &&
                !it.sourceUri.isNullOrBlank() &&
                it.effectiveGain() > 0f &&
                it.effectiveDurationMs(plan.durationMs) > 0L
        }

        try {
            coroutineContext.ensureActive()

            val hasEncodedAudio = if (activeAudioTracks.isNotEmpty()) {
                onProgress(
                    VideoExportProgress(
                        fraction = 0.02f,
                        phase = "Mencampur Audio",
                        detail = "Menyiapkan ${activeAudioTracks.size} track audio tersinkronisasi..."
                    )
                )
                encodeMixedAudioM4a(
                    audioTracks = activeAudioTracks,
                    projectDurationMs = plan.durationMs,
                    audioBitrateBps = plan.audioBitrateBps,
                    outputFile = tempAudioFile,
                    onProgress = { audioFrac ->
                        onProgress(
                            VideoExportProgress(
                                fraction = (0.02f + audioFrac * 0.13f).coerceIn(0.02f, 0.15f),
                                phase = "Mencampur Audio",
                                detail = "Mengodekan track audio AAC..."
                            )
                        )
                    }
                )
            } else {
                false
            }

            coroutineContext.ensureActive()

            encodeAndMuxVideo(
                timeline = timeline,
                mediaItems = mediaItems,
                plan = plan,
                mediaCache = exportMediaCache,
                encodedAudioFile = tempAudioFile.takeIf { hasEncodedAudio && it.exists() && it.length() > 0L },
                outputMp4File = tempMp4File,
                onProgress = onProgress
            )

            coroutineContext.ensureActive()

            if (!tempMp4File.exists() || tempMp4File.length() <= 0L) {
                return@withContext VideoExportResult.Failed(
                    reason = "File video hasil export kosong.",
                    detail = "Encoder/Muxer tidak menghasilkan data video."
                )
            }

            val verified = verifyExportedMp4(tempMp4File)
            if (!verified.valid) {
                return@withContext VideoExportResult.Failed(
                    reason = "Hasil export MP4 gagal diverifikasi.",
                    detail = verified.detail
                )
            }

            onProgress(
                VideoExportProgress(
                    fraction = 0.96f,
                    phase = "Menyimpan Video",
                    detail = "Menulis MP4 ke lokasi SAF pilihan Anda...",
                    currentFrame = plan.totalFrames,
                    totalFrames = plan.totalFrames
                )
            )

            val copied = copyFileToSaf(tempMp4File, destinationSafUri)
            if (!copied) {
                return@withContext VideoExportResult.Failed(
                    reason = "Gagal menyimpan video ke lokasi SAF tujuan.",
                    detail = "Izin tulis atau ruang penyimpanan tujuan tidak mencukupi."
                )
            }

            onProgress(
                VideoExportProgress(
                    fraction = 1f,
                    phase = "Selesai",
                    detail = "Export selesai ($outputFileName)",
                    currentFrame = plan.totalFrames,
                    totalFrames = plan.totalFrames
                )
            )

            VideoExportResult.Success(
                outputUriString = destinationSafUri.toString(),
                fileName = outputFileName,
                width = plan.outputWidth,
                height = plan.outputHeight,
                fps = plan.fps,
                durationMs = verified.durationMs.takeIf { it > 0L } ?: plan.durationMs,
                frameCount = plan.totalFrames,
                hasAudio = hasEncodedAudio,
                sizeBytes = tempMp4File.length()
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            VideoExportResult.Failed(
                reason = "Export video gagal: ${t.message ?: t.javaClass.simpleName}",
                detail = t.stackTraceToString().take(400)
            )
        } finally {
            exportMediaCache.releaseAll()
            tempAudioFile.delete()
            tempMp4File.delete()
        }
    }

    private suspend fun encodeMixedAudioM4a(
        audioTracks: List<AudioTrackItem>,
        projectDurationMs: Long,
        audioBitrateBps: Int,
        outputFile: File,
        onProgress: (Float) -> Unit
    ): Boolean {
        val readers = HashMap<String, PcmTrackReader>()
        val startedReaders = HashSet<String>()
        val sampleRate = PcmTrackReader.TARGET_SAMPLE_RATE
        val channels = PcmTrackReader.TARGET_CHANNELS

        val encoderFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, audioBitrateBps)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        var encoderStarted = false
        var muxerStarted = false
        var muxTrack = -1

        try {
            encoder.configure(encoderFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            encoderStarted = true

            val totalSamplesPerChannel = ((projectDurationMs * sampleRate) / 1000L).coerceAtLeast(1024L)
            val chunkSamplesPerChannel = 1024
            val chunkShorts = chunkSamplesPerChannel * channels
            val accum = IntArray(chunkShorts)
            val trackBuf = ShortArray(chunkShorts)
            val pcmOutBytes = ByteArray(chunkShorts * 2)
            val pcmOutByteBuffer = ByteBuffer.wrap(pcmOutBytes).order(ByteOrder.LITTLE_ENDIAN)

            val encInfo = MediaCodec.BufferInfo()
            var writtenFrames = 0L
            var inputDone = false
            var outputDone = false
            var lastPts = -1L

            while (!outputDone) {
                coroutineContext.ensureActive()

                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)
                        val ptsUs = (writtenFrames * 1_000_000L) / sampleRate
                        if (writtenFrames >= totalSamplesPerChannel) {
                            encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else if (inBuf != null) {
                            val currentPosMs = (writtenFrames * 1000L) / sampleRate
                            val chunkMs = (chunkSamplesPerChannel * 1000L) / sampleRate
                            java.util.Arrays.fill(accum, 0)

                            audioTracks.forEach { item ->
                                val gain = item.effectiveGain()
                                if (gain <= 0f) return@forEach
                                val endMs = item.effectiveEndMs(projectDurationMs)
                                val active = currentPosMs + chunkMs > item.startTimeMs && currentPosMs < endMs
                                if (!active) return@forEach

                                val reader = readers.getOrPut(item.id) {
                                    PcmTrackReader.open(context, item.sourceUri!!) ?: return@forEach
                                }
                                if (item.id !in startedReaders) {
                                    val srcPos = (currentPosMs - item.startTimeMs).coerceAtLeast(0L) + item.trimOffsetMs
                                    reader.seekToSourceMs(srcPos)
                                    startedReaders.add(item.id)
                                }
                                val read = reader.readStereoShorts(trackBuf)
                                for (i in 0 until read) {
                                    accum[i] += (trackBuf[i] * gain).toInt()
                                }
                            }

                            pcmOutByteBuffer.clear()
                            val shortView = pcmOutByteBuffer.asShortBuffer()
                            for (i in 0 until chunkShorts) {
                                shortView.put(
                                    accum[i].coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                )
                            }

                            inBuf.clear()
                            val byteLen = minOf(pcmOutBytes.size, inBuf.remaining())
                            inBuf.put(pcmOutBytes, 0, byteLen)
                            encoder.queueInputBuffer(inIdx, 0, byteLen, ptsUs, 0)

                            writtenFrames += chunkSamplesPerChannel
                            onProgress((writtenFrames.toFloat() / totalSamplesPerChannel.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }

                while (true) {
                    val outIdx = encoder.dequeueOutputBuffer(encInfo, 2_000L)
                    if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!muxerStarted) {
                            muxTrack = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        continue
                    }
                    if (outIdx >= 0) {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        val isConfig = (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isEos = (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (!isConfig && outBuf != null && encInfo.size > 0 && muxerStarted) {
                            val pts = encInfo.presentationTimeUs.coerceAtLeast(if (lastPts < 0L) 0L else lastPts + 1L)
                            encInfo.presentationTimeUs = pts
                            lastPts = pts
                            outBuf.position(encInfo.offset)
                            outBuf.limit(encInfo.offset + encInfo.size)
                            muxer.writeSampleData(muxTrack, outBuf, encInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if (isEos) {
                            outputDone = true
                            break
                        }
                    }
                }
            }
            return muxerStarted && outputFile.exists() && outputFile.length() > 0L
        } finally {
            readers.values.forEach { it.release() }
            readers.clear()
            if (encoderStarted) runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private suspend fun encodeAndMuxVideo(
        timeline: ProjectTimeline,
        mediaItems: List<MediaItemState>,
        plan: VideoExportPlan,
        mediaCache: MediaRenderCache,
        encodedAudioFile: File?,
        outputMp4File: File,
        onProgress: (VideoExportProgress) -> Unit
    ) {
        val videoFormat = MediaFormat.createVideoFormat(
            MediaFormat.MIMETYPE_VIDEO_AVC,
            plan.outputWidth,
            plan.outputHeight
        ).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, plan.videoBitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, plan.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(outputMp4File.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        var inputSurface: Surface? = null
        var blitter: GlSurfaceFrameBlitter? = null
        var audioExtractor: MediaExtractor? = null
        var audioSrcTrackIndex = -1
        var muxAudioTrackIndex = -1
        var muxVideoTrackIndex = -1
        var encoderStarted = false
        var muxerStarted = false

        val renderBitmap = Bitmap.createBitmap(plan.outputWidth, plan.outputHeight, Bitmap.Config.ARGB_8888)
        val videoInfo = MediaCodec.BufferInfo()
        val audioInfo = MediaCodec.BufferInfo()
        val audioReadBuf = ByteBuffer.allocate(64 * 1024)
        var audioEos = encodedAudioFile == null

        try {
            if (encodedAudioFile != null) {
                audioExtractor = MediaExtractor().apply {
                    setDataSource(encodedAudioFile.absolutePath)
                    for (i in 0 until trackCount) {
                        val fmt = getTrackFormat(i)
                        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (mime.startsWith("audio/")) {
                            audioSrcTrackIndex = i
                            selectTrack(i)
                            muxAudioTrackIndex = muxer.addTrack(fmt)
                            break
                        }
                    }
                }
                if (audioSrcTrackIndex < 0) {
                    audioEos = true
                }
            }

            encoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = encoder.createInputSurface()
            encoder.start()
            encoderStarted = true

            blitter = GlSurfaceFrameBlitter(inputSurface, plan.outputWidth, plan.outputHeight)
            val baseProgress = if (encodedAudioFile != null) 0.15f else 0.02f
            val renderProgressSpan = 0.94f - baseProgress

            val totalFrames = plan.totalFrames
            var lastVideoPtsUs = -1L

            fun drainEncoder(endOfStream: Boolean, targetAudioSyncUs: Long) {
                if (endOfStream) {
                    encoder.signalEndOfInputStream()
                }
                while (true) {
                    val outIdx = encoder.dequeueOutputBuffer(videoInfo, if (endOfStream) 10_000L else 0L)
                    if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!endOfStream) break else continue
                    } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        check(!muxerStarted) { "Format video berubah dua kali" }
                        muxVideoTrackIndex = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    } else if (outIdx >= 0) {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        val isConfig = (videoInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isEos = (videoInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0

                        if (!isConfig && outBuf != null && videoInfo.size > 0 && muxerStarted) {
                            val pts = videoInfo.presentationTimeUs.coerceAtLeast(if (lastVideoPtsUs < 0L) 0L else lastVideoPtsUs + 1L)
                            videoInfo.presentationTimeUs = pts
                            lastVideoPtsUs = pts
                            outBuf.position(videoInfo.offset)
                            outBuf.limit(videoInfo.offset + videoInfo.size)
                            muxer.writeSampleData(muxVideoTrackIndex, outBuf, videoInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)

                        if (muxerStarted && !audioEos && audioExtractor != null && muxAudioTrackIndex >= 0) {
                            while (!audioEos) {
                                val sampleTime = audioExtractor.sampleTime
                                if (sampleTime < 0L) {
                                    audioEos = true
                                    break
                                }
                                if (!endOfStream && sampleTime > targetAudioSyncUs) break
                                val sz = audioExtractor.readSampleData(audioReadBuf, 0)
                                if (sz < 0) {
                                    audioEos = true
                                    break
                                }
                                audioInfo.set(0, sz, sampleTime.coerceAtLeast(0L), audioExtractor.sampleFlags)
                                muxer.writeSampleData(muxAudioTrackIndex, audioReadBuf, audioInfo)
                                audioExtractor.advance()
                            }
                        }

                        if (isEos) break
                    }
                }
            }

            for (frameIdx in 0 until totalFrames) {
                coroutineContext.ensureActive()

                val timeMs = ((frameIdx * 1000L) / plan.fps).coerceIn(0L, plan.durationMs)
                val evaluated = KeyframeInterpolator.evaluateFrame(timeline, mediaItems, timeMs)
                frameRenderer.renderFrame(
                    frame = evaluated,
                    targetBitmap = renderBitmap,
                    mediaCache = mediaCache,
                    isExport = true,
                    selectedLayerKey = null
                )

                val ptsNs = (frameIdx * 1_000_000_000L) / plan.fps
                blitter.drawBitmapFrame(renderBitmap, ptsNs)
                drainEncoder(endOfStream = false, targetAudioSyncUs = ptsNs / 1000L)

                if (frameIdx == 0L || frameIdx % 5L == 0L || frameIdx == totalFrames - 1) {
                    val frac = baseProgress + renderProgressSpan * ((frameIdx + 1).toFloat() / totalFrames.toFloat())
                    onProgress(
                        VideoExportProgress(
                            fraction = frac.coerceIn(baseProgress, 0.95f),
                            phase = "Merender & Encoding Video",
                            detail = "Frame ${frameIdx + 1}/$totalFrames (${plan.outputWidth}x${plan.outputHeight} @ ${plan.fps}fps)",
                            currentFrame = frameIdx + 1,
                            totalFrames = totalFrames
                        )
                    )
                }
            }

            drainEncoder(endOfStream = true, targetAudioSyncUs = plan.durationMs * 1000L)
        } finally {
            if (!renderBitmap.isRecycled) renderBitmap.recycle()
            runCatching { blitter?.release() }
            runCatching { inputSurface?.release() }
            if (encoderStarted) runCatching { encoder.stop() }
            runCatching { encoder.release() }
            runCatching { audioExtractor?.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private data class VerifiedVideoCheck(
        val valid: Boolean,
        val durationMs: Long,
        val detail: String
    )

    private fun verifyExportedMp4(file: File): VerifiedVideoCheck {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (hasVideo.equals("yes", ignoreCase = true) || durationMs > 0L) {
                VerifiedVideoCheck(valid = true, durationMs = durationMs, detail = "OK")
            } else {
                VerifiedVideoCheck(valid = false, durationMs = 0L, detail = "Track video tidak terdeteksi di MP4.")
            }
        } catch (t: Throwable) {
            VerifiedVideoCheck(valid = false, durationMs = 0L, detail = t.message ?: "Retriever error")
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun copyFileToSaf(sourceFile: File, destUri: Uri): Boolean {
        return runCatching {
            val resolver = context.contentResolver
            sourceFile.inputStream().use { input ->
                resolver.openOutputStream(destUri, "w")?.use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                    output.flush()
                } ?: return false
            }
            true
        }.getOrDefault(false)
    }
}
