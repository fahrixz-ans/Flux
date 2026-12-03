package com.fantrative.keytravia.preview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import java.util.Collections

/**
 * Memory-bounded cache for preview/export image bitmaps and quantized video frames,
 * plus a pooled [MediaMetadataRetriever] cache so playback and export do not re-open
 * file descriptors on every single frame.
 */
class MediaRenderCache(
    context: Context
) {
    private val appContext = context.applicationContext

    private val maxCacheBytes: Int =
        (Runtime.getRuntime().maxMemory() / 8L)
            .coerceIn(6L * 1024L * 1024L, 28L * 1024L * 1024L)
            .toInt()

    private val bitmapCache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            if (value.isRecycled) 0 else value.allocationByteCount
    }

    private val retrieverPool = Collections.synchronizedMap(
        object : LinkedHashMap<String, MediaMetadataRetriever>(4, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaMetadataRetriever>?): Boolean {
                if (size > MAX_OPEN_RETRIEVERS && eldest != null) {
                    runCatching { eldest.value.release() }
                    return true
                }
                return false
            }
        }
    )

    private val failedUris = Collections.synchronizedSet(HashSet<String>())

    // Small single-slot cache for monotonic export video frames so export doesn't thrash preview LruCache
    private var lastExportKey: String? = null
    private var lastExportBitmap: Bitmap? = null

    fun getImageBitmap(uriString: String?, targetMaxDimPx: Int): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        val safeDim = targetMaxDimPx.coerceIn(64, 1920)
        val key = "img|$safeDim|$uriString"
        bitmapCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        if (key in failedUris) return null

        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        if (scheme != "content" && scheme != "file") return null

        val decoded = decodeSampledBitmap(uri, safeDim)
        if (decoded != null && !decoded.isRecycled) {
            bitmapCache.put(key, decoded)
        } else {
            failedUris.add(key)
        }
        return decoded
    }

    fun getVideoFrameBitmap(
        uriString: String?,
        clipTimeMs: Long,
        targetMaxDimPx: Int,
        exactFrameForExport: Boolean
    ): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        val safeDim = targetMaxDimPx.coerceIn(64, 1920)
        val bucketMs = if (exactFrameForExport) {
            clipTimeMs.coerceAtLeast(0L)
        } else {
            (clipTimeMs.coerceAtLeast(0L) / PREVIEW_FRAME_BUCKET_MS) * PREVIEW_FRAME_BUCKET_MS
        }
        val key = "vid|$safeDim|$bucketMs|$uriString"

        if (exactFrameForExport) {
            synchronized(this) {
                if (key == lastExportKey && lastExportBitmap?.isRecycled == false) {
                    return lastExportBitmap
                }
            }
        } else {
            bitmapCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        }

        val retriever = getOrOpenRetriever(uriString) ?: return null
        val timeUs = bucketMs * 1000L
        val option = if (exactFrameForExport) {
            MediaMetadataRetriever.OPTION_CLOSEST
        } else {
            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        }

        val frame = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(timeUs, option, safeDim, safeDim)
            } else {
                retriever.getFrameAtTime(timeUs, option)?.let { raw ->
                    scaleDownIfNeeded(raw, safeDim)
                }
            }
        }.getOrNull()

        if (frame != null && !frame.isRecycled) {
            if (exactFrameForExport) {
                synchronized(this) {
                    if (lastExportBitmap !== frame) {
                        lastExportBitmap?.let { old -> if (!old.isRecycled) old.recycle() }
                    }
                    lastExportKey = key
                    lastExportBitmap = frame
                }
            } else {
                bitmapCache.put(key, frame)
            }
        }
        return frame
    }

    fun trimCache() {
        bitmapCache.trimToSize(maxCacheBytes / 3)
        synchronized(this) {
            lastExportBitmap?.let { if (!it.isRecycled) it.recycle() }
            lastExportBitmap = null
            lastExportKey = null
        }
    }

    fun releaseAll() {
        bitmapCache.evictAll()
        synchronized(this) {
            lastExportBitmap?.let { if (!it.isRecycled) it.recycle() }
            lastExportBitmap = null
            lastExportKey = null
        }
        synchronized(retrieverPool) {
            retrieverPool.values.forEach { retriever ->
                runCatching { retriever.release() }
            }
            retrieverPool.clear()
        }
        failedUris.clear()
    }

    private fun getOrOpenRetriever(uriString: String): MediaMetadataRetriever? {
        if (uriString in failedUris) return null
        synchronized(retrieverPool) {
            retrieverPool[uriString]?.let { return it }
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        if (scheme != "content" && scheme != "file") return null

        val retriever = MediaMetadataRetriever()
        return try {
            if (scheme == "file" && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(appContext, uri)
            }
            synchronized(retrieverPool) {
                retrieverPool[uriString] = retriever
            }
            retriever
        } catch (_: Throwable) {
            runCatching { retriever.release() }
            failedUris.add(uriString)
            null
        }
    }

    private fun decodeSampledBitmap(uri: Uri, targetMaxDimPx: Int): Bitmap? {
        val resolver = appContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
        }.getOrNull() ?: return null

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, targetMaxDimPx)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull()
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimPx: Int): Bitmap {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= maxDimPx) return bitmap
        val scale = maxDimPx.toFloat() / maxSide.toFloat()
        val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    private fun calculateInSampleSize(rawW: Int, rawH: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val maxSide = maxOf(rawW, rawH)
        while ((maxSide / inSampleSize) > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }

    companion object {
        private const val MAX_OPEN_RETRIEVERS = 4
        private const val PREVIEW_FRAME_BUCKET_MS = 66L
    }
}
