package com.fantrative.keytravia.preview

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.fantrative.keytravia.model.LayerType
import com.fantrative.keytravia.model.MediaType
import kotlin.math.cos
import kotlin.math.sin

/**
 * Unified Android Canvas frame renderer shared identically by both KeyTravia Preview and Video Export.
 * Reuses Paint, TextPaint, RectF, and Path instances to avoid per-frame GC spikes on entry-level devices.
 */
class TimelineFrameRenderer {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#FFB69DF8")
        strokeWidth = 4f
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val gizmoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#FF7C4DFF")
        strokeWidth = 2.5f
    }
    private val labelTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 28f
        isFakeBoldText = true
    }
    private val scratchRect = RectF()
    private val scratchPath = Path()

    fun renderFrame(
        frame: EvaluatedProjectFrame,
        targetBitmap: Bitmap,
        mediaCache: MediaRenderCache,
        isExport: Boolean,
        selectedLayerKey: String? = null
    ) {
        if (targetBitmap.isRecycled) return
        val canvas = Canvas(targetBitmap)
        val outW = targetBitmap.width.toFloat().coerceAtLeast(1f)
        val outH = targetBitmap.height.toFloat().coerceAtLeast(1f)
        val scaleX = outW / frame.canvasWidth.toFloat()
        val scaleY = outH / frame.canvasHeight.toFloat()
        val targetMaxMediaDim = maxOf(targetBitmap.width, targetBitmap.height)

        canvas.drawColor(parseColorSafe(frame.backgroundColorHex, Color.parseColor("#FF0B0914")))

        canvas.save()
        canvas.scale(scaleX, scaleY)

        frame.activeLayers.forEach { layer ->
            renderLayer(
                canvas = canvas,
                layer = layer,
                canvasWidth = frame.canvasWidth.toFloat(),
                canvasHeight = frame.canvasHeight.toFloat(),
                targetMaxMediaDim = targetMaxMediaDim,
                mediaCache = mediaCache,
                isExport = isExport,
                isSelected = !isExport && layer.layerKey == selectedLayerKey
            )
        }

        canvas.restore()
    }

    private fun renderLayer(
        canvas: Canvas,
        layer: EvaluatedLayerState,
        canvasWidth: Float,
        canvasHeight: Float,
        targetMaxMediaDim: Int,
        mediaCache: MediaRenderCache,
        isExport: Boolean,
        isSelected: Boolean
    ) {
        if (layer.type == LayerType.AUDIO) return

        val tr = layer.transform
        val alphaInt = (tr.opacity.coerceIn(0.0, 1.0) * 255.0).toInt().coerceIn(0, 255)
        if (alphaInt <= 0 && !isSelected) return

        canvas.save()
        canvas.translate(tr.position.x.toFloat(), tr.position.y.toFloat())
        canvas.rotate(tr.rotationDegrees.toFloat())
        canvas.scale(tr.scale.x.toFloat(), tr.scale.y.toFloat())
        canvas.translate(-tr.anchorPivot.x.toFloat(), -tr.anchorPivot.y.toFloat())

        when (layer.type) {
            LayerType.MEDIA -> {
                val (drawW, drawH) = renderMediaLayer(
                    canvas = canvas,
                    layer = layer,
                    canvasWidth = canvasWidth,
                    canvasHeight = canvasHeight,
                    targetMaxMediaDim = targetMaxMediaDim,
                    mediaCache = mediaCache,
                    alphaInt = alphaInt,
                    isExport = isExport
                )
                if (isSelected) {
                    drawSelectionBox(canvas, drawW, drawH)
                }
            }

            LayerType.SHAPE, LayerType.VECTOR -> {
                val (w, h) = resolveLayerDimensions(layer, defaultW = canvasWidth * 0.42f, defaultH = canvasWidth * 0.42f)
                renderShapeLayer(canvas, layer, w, h, alphaInt)
                if (isSelected) {
                    drawSelectionBox(canvas, w, h)
                }
            }

            LayerType.TEXT -> {
                val (w, h) = renderTextLayer(canvas, layer, canvasWidth, alphaInt)
                if (isSelected) {
                    drawSelectionBox(canvas, w, h)
                }
            }

            LayerType.NULL_OBJECT -> {
                if (!isExport) {
                    drawNullGizmo(canvas, isSelected)
                }
            }

            LayerType.EMBEDDED_SCENE,
            LayerType.CAMERA,
            LayerType.UNKNOWN -> {
                if (!isExport) {
                    val w = canvasWidth * 0.34f
                    val h = canvasHeight * 0.16f
                    renderFallbackBadge(
                        canvas = canvas,
                        w = w,
                        h = h,
                        title = layer.name,
                        subtitle = layer.type.displayLabel,
                        accentColor = Color.parseColor("#FFFFB74D"),
                        alphaInt = alphaInt
                    )
                    if (isSelected) {
                        drawSelectionBox(canvas, w, h)
                    }
                }
            }

            LayerType.AUDIO -> Unit
        }

        canvas.restore()
    }

    private fun renderMediaLayer(
        canvas: Canvas,
        layer: EvaluatedLayerState,
        canvasWidth: Float,
        canvasHeight: Float,
        targetMaxMediaDim: Int,
        mediaCache: MediaRenderCache,
        alphaInt: Int,
        isExport: Boolean
    ): Pair<Float, Float> {
        val isVideo = layer.mediaType == MediaType.VIDEO
        val bmp = if (layer.mediaStatus?.isResolved == true || !layer.mediaUri.isNullOrBlank()) {
            if (isVideo) {
                mediaCache.getVideoFrameBitmap(
                    uriString = layer.mediaUri,
                    clipTimeMs = layer.localTimeMs + layer.mediaTrimOffsetMs,
                    targetMaxDimPx = targetMaxMediaDim,
                    exactFrameForExport = isExport
                )
            } else {
                mediaCache.getImageBitmap(layer.mediaUri, targetMaxMediaDim)
            }
        } else {
            null
        }

        val (explicitW, explicitH) = resolveExplicitSize(layer)
        if (bmp != null && !bmp.isRecycled) {
            val targetW = explicitW ?: fitWidthPreservingAspect(bmp.width.toFloat(), bmp.height.toFloat(), canvasWidth, canvasHeight)
            val targetH = explicitH ?: (targetW * (bmp.height.toFloat() / bmp.width.toFloat().coerceAtLeast(1f)))
            scratchRect.set(-targetW / 2f, -targetH / 2f, targetW / 2f, targetH / 2f)
            bitmapPaint.alpha = alphaInt
            canvas.drawBitmap(bmp, null, scratchRect, bitmapPaint)
            return targetW to targetH
        }

        val fallbackW = explicitW ?: (canvasWidth * 0.56f)
        val fallbackH = explicitH ?: (canvasHeight * 0.32f)
        renderFallbackBadge(
            canvas = canvas,
            w = fallbackW,
            h = fallbackH,
            title = layer.name,
            subtitle = if (layer.mediaStatus?.isResolved == true) {
                "Gagal decode frame ${layer.mediaType.label}"
            } else {
                "Media hilang (${layer.mediaType.label})"
            },
            accentColor = Color.parseColor("#FFEF5350"),
            alphaInt = alphaInt
        )
        return fallbackW to fallbackH
    }

    private fun renderShapeLayer(
        canvas: Canvas,
        layer: EvaluatedLayerState,
        w: Float,
        h: Float,
        alphaInt: Int
    ) {
        val fillColor = resolveFillColor(layer)
        fillPaint.color = fillColor
        fillPaint.alpha = ((Color.alpha(fillColor) / 255f) * alphaInt).toInt().coerceIn(0, 255)

        val shapeKind = (layer.rawAttributes["s"] ?: layer.rawAttributes["shape"]).orEmpty().lowercase()
        scratchRect.set(-w / 2f, -h / 2f, w / 2f, h / 2f)

        when {
            shapeKind.contains("circle") || shapeKind.contains("oval") || shapeKind.contains("ellipse") -> {
                canvas.drawOval(scratchRect, fillPaint)
            }
            shapeKind.contains("roundrect") -> {
                val radius = minOf(w, h) * 0.16f
                canvas.drawRoundRect(scratchRect, radius, radius, fillPaint)
            }
            shapeKind.contains("triangle") || shapeKind.contains("poly") -> {
                scratchPath.reset()
                scratchPath.moveTo(0f, -h / 2f)
                scratchPath.lineTo(w / 2f, h / 2f)
                scratchPath.lineTo(-w / 2f, h / 2f)
                scratchPath.close()
                canvas.drawPath(scratchPath, fillPaint)
            }
            shapeKind.contains("star") -> {
                drawStarPath(scratchPath, points = 5, outerR = minOf(w, h) / 2f, innerR = minOf(w, h) / 4.2f)
                canvas.drawPath(scratchPath, fillPaint)
            }
            else -> {
                val radius = if (layer.type == LayerType.VECTOR) minOf(w, h) * 0.12f else 8f
                canvas.drawRoundRect(scratchRect, radius, radius, fillPaint)
            }
        }

        val strokeHex = layer.rawAttributes["strokeColor"] ?: layer.rawAttributes["stroke"]
        if (!strokeHex.isNullOrBlank()) {
            val sColor = parseColorSafe(strokeHex, Color.WHITE)
            strokePaint.color = sColor
            strokePaint.alpha = alphaInt
            strokePaint.strokeWidth = layer.rawAttributes["strokeWidth"]?.toFloatOrNull()?.coerceIn(1f, 32f) ?: 4f
            canvas.drawRoundRect(scratchRect, 8f, 8f, strokePaint)
        }
    }

    private fun renderTextLayer(
        canvas: Canvas,
        layer: EvaluatedLayerState,
        canvasWidth: Float,
        alphaInt: Int
    ): Pair<Float, Float> {
        val textContent = layer.rawAttributes["text"]
            ?: layer.extraProperties["text"]
            ?: layer.name
        val textColor = parseColorSafe(
            layer.rawAttributes["color"] ?: layer.rawAttributes["fillColor"],
            Color.WHITE
        )
        val sizePx = (layer.rawAttributes["fontSize"] ?: layer.rawAttributes["size"])
            ?.toFloatOrNull()
            ?.coerceIn(20f, 180f)
            ?: (canvasWidth * 0.055f).coerceIn(28f, 96f)

        labelTextPaint.color = textColor
        labelTextPaint.alpha = alphaInt
        labelTextPaint.textSize = sizePx

        val maxWidth = (canvasWidth * 0.8f).toInt().coerceAtLeast(100)
        val layout = StaticLayout.Builder.obtain(textContent, 0, textContent.length, labelTextPaint, maxWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .build()

        val w = layout.width.toFloat()
        val h = layout.height.toFloat()
        canvas.save()
        canvas.translate(-w / 2f, -h / 2f)
        layout.draw(canvas)
        canvas.restore()
        return w to h
    }

    private fun renderFallbackBadge(
        canvas: Canvas,
        w: Float,
        h: Float,
        title: String,
        subtitle: String,
        accentColor: Int,
        alphaInt: Int
    ) {
        scratchRect.set(-w / 2f, -h / 2f, w / 2f, h / 2f)
        fillPaint.color = Color.parseColor("#241F36")
        fillPaint.alpha = (alphaInt * 0.88f).toInt()
        canvas.drawRoundRect(scratchRect, 18f, 18f, fillPaint)

        strokePaint.color = accentColor
        strokePaint.alpha = alphaInt
        strokePaint.strokeWidth = 4f
        canvas.drawRoundRect(scratchRect, 18f, 18f, strokePaint)

        labelTextPaint.color = Color.WHITE
        labelTextPaint.alpha = alphaInt
        labelTextPaint.textSize = (minOf(w, h) * 0.11f).coerceIn(20f, 40f)
        labelTextPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(title.take(26), 0f, -6f, labelTextPaint)

        labelTextPaint.color = accentColor
        labelTextPaint.textSize = (minOf(w, h) * 0.085f).coerceIn(16f, 30f)
        canvas.drawText(subtitle.take(32), 0f, 30f, labelTextPaint)
        labelTextPaint.textAlign = Paint.Align.LEFT
    }

    private fun drawNullGizmo(canvas: Canvas, isSelected: Boolean) {
        gizmoPaint.color = if (isSelected) Color.parseColor("#FFB69DF8") else Color.parseColor("#FF7C4DFF")
        gizmoPaint.strokeWidth = if (isSelected) 5f else 3f
        val r = 28f
        canvas.drawCircle(0f, 0f, r, gizmoPaint)
        canvas.drawLine(-r * 1.6f, 0f, r * 1.6f, 0f, gizmoPaint)
        canvas.drawLine(0f, -r * 1.6f, 0f, r * 1.6f, gizmoPaint)
    }

    private fun drawSelectionBox(canvas: Canvas, w: Float, h: Float) {
        scratchRect.set(-w / 2f - 8f, -h / 2f - 8f, w / 2f + 8f, h / 2f + 8f)
        canvas.drawRoundRect(scratchRect, 12f, 12f, selectionPaint)
    }

    private fun drawStarPath(path: Path, points: Int, outerR: Float, innerR: Float) {
        path.reset()
        val total = points * 2
        for (i in 0 until total) {
            val angle = Math.toRadians((i * 360.0 / total) - 90.0)
            val r = if (i % 2 == 0) outerR else innerR
            val x = (cos(angle) * r).toFloat()
            val y = (sin(angle) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    private fun resolveExplicitSize(layer: EvaluatedLayerState): Pair<Float?, Float?> {
        val rawSize = layer.extraProperties["size"] ?: layer.rawAttributes["size"]
        if (!rawSize.isNullOrBlank()) {
            val parts = rawSize.split(",", " ", ";").mapNotNull { it.trim().toFloatOrNull() }
            if (parts.size >= 2) return parts[0].coerceAtLeast(8f) to parts[1].coerceAtLeast(8f)
        }
        val w = layer.rawAttributes["width"]?.toFloatOrNull()?.takeIf { it > 0f }
        val h = layer.rawAttributes["height"]?.toFloatOrNull()?.takeIf { it > 0f }
        return w to h
    }

    private fun resolveLayerDimensions(
        layer: EvaluatedLayerState,
        defaultW: Float,
        defaultH: Float
    ): Pair<Float, Float> {
        val (w, h) = resolveExplicitSize(layer)
        return (w ?: defaultW) to (h ?: defaultH)
    }

    private fun fitWidthPreservingAspect(bmpW: Float, bmpH: Float, canvasW: Float, canvasH: Float): Float {
        if (bmpW <= 0f || bmpH <= 0f) return canvasW * 0.7f
        val scale = minOf((canvasW * 0.85f) / bmpW, (canvasH * 0.85f) / bmpH)
        return (bmpW * scale).coerceAtLeast(32f)
    }

    private fun resolveFillColor(layer: EvaluatedLayerState): Int {
        val raw = layer.rawAttributes["fillColor"]
            ?: layer.rawAttributes["color"]
            ?: layer.rawAttributes["tint"]
            ?: layer.extraProperties["fillColor"]
        if (!raw.isNullOrBlank()) {
            return parseColorSafe(raw, defaultShapePaletteColor(layer.zOrder))
        }
        return defaultShapePaletteColor(layer.zOrder)
    }

    private fun defaultShapePaletteColor(zOrder: Int): Int {
        val palette = intArrayOf(
            Color.parseColor("#FF7C4DFF"),
            Color.parseColor("#FFB69DF8"),
            Color.parseColor("#FF26A69A"),
            Color.parseColor("#FFFFB74D"),
            Color.parseColor("#FFEC407A")
        )
        return palette[zOrder.mod(palette.size)]
    }

    private fun parseColorSafe(raw: String?, fallback: Int): Int {
        if (raw.isNullOrBlank()) return fallback
        val clean = raw.trim()
        val withHash = if (clean.startsWith("#")) clean else "#$clean"
        return runCatching { Color.parseColor(withHash) }.getOrDefault(fallback)
    }
}
