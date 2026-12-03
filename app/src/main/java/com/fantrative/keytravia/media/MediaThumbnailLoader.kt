package com.fantrative.keytravia.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.fantrative.keytravia.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Memory-bounded async thumbnail loader using [LruCache], 2-pass downsampled [BitmapFactory]
 * for images, and single-frame extraction via [MediaMetadataRetriever] for video.
 * Never loads full media files into RAM.
 */
object MediaThumbnailLoader {

    private const val MAX_CACHE_BYTES = 8 * 1024 * 1024 // 8 MB cache
    private const val TARGET_SIZE_PX = 160

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            if (value.isRecycled) 0 else value.allocationByteCount
    }

    suspend fun loadThumbnail(
        context: Context,
        uriString: String?,
        mediaType: MediaType,
        mimeType: String?
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (uriString.isNullOrBlank()) return@withContext null
        val lowerMime = mimeType?.lowercase().orEmpty()
        val isAudio = mediaType == MediaType.AUDIO || lowerMime.startsWith("audio/")
        if (isAudio) return@withContext null

        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext null
        val scheme = uri.scheme?.lowercase()
        if (scheme != "content" && scheme != "file") return@withContext null

        val cacheKey = "${mediaType.name}|$uriString"
        cache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val decoded = runCatching {
            val isVideo = mediaType == MediaType.VIDEO || lowerMime.startsWith("video/")
            if (isVideo) {
                decodeVideoFrame(context, uri)
            } else {
                decodeSampledImage(context, uri)
            }
        }.getOrNull()

        if (decoded != null && !decoded.isRecycled) {
            cache.put(cacheKey, decoded)
        }
        decoded
    }

    fun clearCache() {
        cache.evictAll()
    }

    private fun decodeSampledImage(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        } ?: return null

        val sampleSize = calculateInSampleSize(
            rawWidth = boundsOptions.outWidth,
            rawHeight = boundsOptions.outHeight,
            reqWidth = TARGET_SIZE_PX,
            reqHeight = TARGET_SIZE_PX
        )
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        }
    }

    private fun decodeVideoFrame(context: Context, uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    TARGET_SIZE_PX,
                    TARGET_SIZE_PX
                )
            } else {
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: return null
                val scaled = Bitmap.createScaledBitmap(frame, TARGET_SIZE_PX, TARGET_SIZE_PX, true)
                if (scaled !== frame) {
                    frame.recycle()
                }
                scaled
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun calculateInSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        if (rawWidth <= 0 || rawHeight <= 0) return 1
        var inSampleSize = 1
        while ((rawHeight / inSampleSize) > reqHeight * 2 &&
            (rawWidth / inSampleSize) > reqWidth * 2
        ) {
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }
}

@Composable
fun rememberMediaThumbnail(
    uriString: String?,
    mediaType: MediaType,
    mimeType: String?,
    isReadable: Boolean
): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = uriString,
        key2 = mediaType,
        key3 = isReadable
    ) {
        value = if (!isReadable || uriString.isNullOrBlank()) {
            null
        } else {
            MediaThumbnailLoader.loadThumbnail(context, uriString, mediaType, mimeType)
                ?.takeIf { !it.isRecycled }
                ?.asImageBitmap()
        }
    }
    return bitmap
}
