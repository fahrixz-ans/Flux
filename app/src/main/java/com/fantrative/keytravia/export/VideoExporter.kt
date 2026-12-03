package com.fantrative.keytravia.export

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
import android.os.Build
import android.os.StatFs
import android.os.SystemClock
import android.view.Surface
import androidx.core.content.FileProvider
import com.fantrative.keytravia.audio.AudioTrackItem
import com.fantrative.keytravia.media.MediaItemState
import com.fantrative.keytravia.media.MediaThumbnailLoader
import com.fantrative.keytravia.model.ProjectTimeline
import com.fantrative.keytravia.playback.PcmTrackReader
import com.fantrative.keytravia.preview.KeyframeInterpolator
import com.fantrative.keytravia.preview.MediaRenderCache
import com.fantrative.keytravia.preview.TimelineFrameRenderer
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
 * [KeyframeInterpolator] + [TimelineFrameRenderer] rendering engine as Preview,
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
                val isHardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    matched.isHardwareAccelerated
                } else {
                    !matched.name.startsWith("OMX.google.", ignoreCase = true) &&
                        !matched.name.startsWith("c2.android.", ignoreCase = true)
                }
                VideoEncoderCheck(
                    isSupported = true,
                    encoderName = matched.name,
                    warningMessage = if (isHardware) {
                        null
                    } else {
                        "Encoder H.264 perangkat lunak (${matched.name}) digunakan; proses export dapat lebih lambat."
                    }
                )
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

    /**
     * Exports the project to private app storage (`filesDir/exported_videos`) with atomic temp->verify->rename,
     * emitting throttled live preview bitmaps and real measured ETA, and returning a FileProvider content URI.
     */
    suspend fun exportToAppStorage(
        timeline: ProjectTimeline,
        mediaItems: List<MediaItemState>,
        audioTracks: List<AudioTrackItem>,
        plan: VideoExportPlan,
        outputFileName: String,
        onPreviewFrame: (Bitmap) -> Unit = {},
        onProgress: (VideoExportProgress) -> Unit
    ): VideoExportResult = withContext(Dispatchers.IO) {
        MediaThumbnailLoader.clearCache()

        val exportDir = File(context.filesDir, EXPORTED_VIDEOS_DIR).apply { mkdirs() }
        val requiredBytes = estimateRequiredStorageBytes(plan)
        val availableBytes = runCatching { StatFs(exportDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (availableBytes < requiredBytes) {
            return@withContext VideoExportResult.Failed(
                reason = "Ruang penyimpanan internal tidak mencukupi untuk export video.",
                detail = "Butuh sekitar ${(requiredBytes / (1024 * 1024)).coerceAtLeast(1)} MB, tersisa ${availableBytes / (1024 * 1024)} MB."
            )
        }

        val tempAudioFile = File(context.cacheDir, "keytravia_export_audio_${System.currentTimeMillis()}.m4a")
        val tempMp4File = File(exportDir, ".tmp_${System.currentTimeMillis()}_$outputFileName")
        val finalMp4File = allocateUniqueFile(exportDir, outputFileName)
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
                        phase = "Menyiapkan Audio",
                        detail = "Mencampur ${activeAudioTracks.size} track audio tersinkronisasi..."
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
                onPreviewFrame = onPreviewFrame,
                onProgress = onProgress
            )

            coroutineContext.ensureActive()

            if (!tempMp4File.exists() || tempMp4File.length() <= 0L) {
                tempMp4File.delete()
                return@withContext VideoExportResult.Failed(
                    reason = "File video hasil export kosong.",
                    detail = "Encoder/Muxer tidak menghasilkan data video."
                )
            }

            onProgress(
                VideoExportProgress(
                    fraction = 0.96f,
                    phase = "Memverifikasi Video",
                    detail = "Memastikan integritas container MP4 & track audio/video...",
                    currentFrame = plan.totalFrames,
                    totalFrames = plan.totalFrames
                )
            )

            val verified = verifyExportedMp4(tempMp4File)
            if (!verified.valid) {
                tempMp4File.delete()
                return@withContext VideoExportResult.Failed(
                    reason = "Hasil export MP4 gagal diverifikasi.",
                    detail = verified.detail
                )
            }

            if (finalMp4File.exists()) finalMp4File.delete()
            if (!tempMp4File.renameTo(finalMp4File)) {
                tempMp4File.copyTo(finalMp4File, overwrite = true)
                tempMp4File.delete()
            }

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                finalMp4File
            )

            onProgress(
                VideoExportProgress(
                    fraction = 1f,
                    phase = "Export Selesai",
                    detail = "Video siap diputar atau disimpan (${finalMp4File.name})",
                    currentFrame = plan.totalFrames,
                    totalFrames = plan.totalFrames,
                    estimatedRemainingMs = 0L
                )
            )

            VideoExportResult.Success(
                outputUriString = contentUri.toString(),
                internalFilePath = finalMp4File.absolutePath,
                fileName = finalMp4File.name,
                width = plan.outputWidth,
                height = plan.outputHeight,
                fps = plan.fps,
                durationMs = verified.durationMs.takeIf { it > 0L } ?: plan.durationMs,
                frameCount = plan.totalFrames,
                hasAudio = hasEncodedAudio,
                sizeBytes = finalMp4File.length()
            )
        } catch (cancel: CancellationException) {
            tempMp4File.delete()
            throw cancel
        } catch (t: Throwable) {
            tempMp4File.delete()
            VideoExportResult.Failed(
                reason = "Export video gagal: ${t.message ?: t.javaClass.simpleName}",
                detail = t.stackTraceToString().take(400)
            )
        } finally {
            exportMediaCache.releaseAll()
            frameRenderer.release()
            tempAudioFile.delete()
        }
    }

    private fun estimateRequiredStorageBytes(plan: VideoExportPlan): Long {
        val durSec = (plan.durationMs / 1000.0).coerceAtLeast(1.0)
        val estMediaBytes = ((plan.videoBitrateBps + plan.audioBitrateBps) / 8.0 * durSec).toLong()
        return estMediaBytes + MIN_EXPORT_SAFETY_MARGIN_BYTES
    }

    suspend fun copyExportedFileToSaf(internalFilePath: String, destinationSafUri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            val file = File(internalFilePath)
            if (!file.exists() || file.length() <= 0L) return@withContext false
            runCatching {
                val resolver = context.contentResolver
                file.inputStream().use { input ->
                    resolver.openOutputStream(destinationSafUri, "w")?.use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                        output.flush()
                    } ?: return@withContext false
                }
                true
            }.getOrDefault(false)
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
            var eosRetryCount = 0

            while (!outputDone && eosRetryCount < 250) {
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
                } else {
                    eosRetryCount++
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
        onPreviewFrame: (Bitmap) -> Unit,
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

        val preparedTimeline = KeyframeInterpolator.prepare(timeline, mediaItems)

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

            suspend fun drainEncoder(endOfStream: Boolean, targetAudioSyncUs: Long) {
                if (endOfStream) {
                    encoder.signalEndOfInputStream()
                }
                var tryAgainCount = 0
                while (true) {
                    coroutineContext.ensureActive()
                    val outIdx = encoder.dequeueOutputBuffer(videoInfo, if (endOfStream) 10_000L else 0L)
                    if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!endOfStream) break
                        tryAgainCount++
                        if (tryAgainCount >= MAX_EOS_DRAIN_RETRIES) break
                    } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        tryAgainCount = 0
                        if (!muxerStarted) {
                            muxVideoTrackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    } else if (outIdx >= 0) {
                        tryAgainCount = 0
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
                                val mappedAudioFlags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                                } else {
                                    0
                                }
                                audioInfo.set(0, sz, sampleTime.coerceAtLeast(0L), mappedAudioFlags)
                                muxer.writeSampleData(muxAudioTrackIndex, audioReadBuf, audioInfo)
                                audioExtractor.advance()
                            }
                        }

                        if (isEos) break
                    }
                }
            }

            val renderStartTimeMs = SystemClock.elapsedRealtime()
            var lastPreviewPublishMs = 0L

            for (frameIdx in 0 until totalFrames) {
                coroutineContext.ensureActive()

                val timeMs = ((frameIdx * 1000L) / plan.fps).coerceIn(0L, plan.durationMs)
                val evaluated = KeyframeInterpolator.evaluatePreparedFrame(preparedTimeline, timeMs)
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

                val nowMs = SystemClock.elapsedRealtime()
                if (frameIdx == 0L || nowMs - lastPreviewPublishMs >= PREVIEW_SNAPSHOT_INTERVAL_MS || frameIdx == totalFrames - 1) {
                    lastPreviewPublishMs = nowMs
                    createSafePreviewThumbnail(renderBitmap)?.let(onPreviewFrame)
                }

                if (frameIdx == 0L || frameIdx % 4L == 0L || frameIdx == totalFrames - 1) {
                    val elapsedMs = (nowMs - renderStartTimeMs).coerceAtLeast(0L)
                    val completed = frameIdx + 1L
                    val etaMs = VideoExportPlanner.estimateRemainingMs(
                        completedFrames = completed,
                        totalFrames = totalFrames,
                        elapsedMs = elapsedMs
                    )
                    val frac = baseProgress + renderProgressSpan * (completed.toFloat() / totalFrames.toFloat())
                    onProgress(
                        VideoExportProgress(
                            fraction = frac.coerceIn(baseProgress, 0.95f),
                            phase = "Merender & Mengodekan Video",
                            detail = "Frame $completed / $totalFrames (${plan.outputWidth}×${plan.outputHeight} @ ${plan.fps}fps)",
                            currentFrame = completed,
                            totalFrames = totalFrames,
                            elapsedMs = elapsedMs,
                            estimatedRemainingMs = etaMs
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

    private fun createSafePreviewThumbnail(source: Bitmap): Bitmap? {
        if (source.isRecycled) return null
        return runCatching {
            val maxSide = 420
            val curMax = maxOf(source.width, source.height).coerceAtLeast(1)
            if (curMax <= maxSide) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                val scale = maxSide.toFloat() / curMax.toFloat()
                val w = (source.width * scale).toInt().coerceAtLeast(16)
                val h = (source.height * scale).toInt().coerceAtLeast(16)
                Bitmap.createScaledBitmap(source, w, h, true)
            }
        }.getOrNull()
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

    private fun allocateUniqueFile(dir: File, fileName: String): File {
        val base = File(dir, fileName)
        if (!base.exists()) return base
        val stem = fileName.substringBeforeLast('.')
        val ext = fileName.substringAfterLast('.', "mp4")
        var idx = 1
        while (true) {
            val next = File(dir, "${stem}_$idx.$ext")
            if (!next.exists()) return next
            idx++
        }
    }

    companion object {
        private const val EXPORTED_VIDEOS_DIR = "exported_videos"
        private const val MAX_EOS_DRAIN_RETRIES = 200
        private const val PREVIEW_SNAPSHOT_INTERVAL_MS = 180L
        private const val MIN_EXPORT_SAFETY_MARGIN_BYTES = 12L * 1024L * 1024L
    }
}
