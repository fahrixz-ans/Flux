package com.fantrative.keytravia.preview

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.fantrative.keytravia.graph.EffectGraphEvaluator
import com.fantrative.keytravia.model.LayerType
import com.fantrative.keytravia.model.MediaType
import com.fantrative.keytravia.render.GlEsOffscreenEffectEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class FrameRenderStats(
    val activeLayerCount: Int = 0,
    val totalEffectsEvaluated: Int = 0,
    val gpuShaderPasses: Int = 0,
    val cpuFilterPasses: Int = 0,
    val passThroughEffects: Int = 0,
    val graphCacheHits: Int = 0,
    val graphCacheMisses: Int = 0,
    val gpuEngineAvailable: Boolean = false
)

/**
 * Unified Stage 6 hybrid rendering engine shared identically by Preview and Video Export.
 * Combines EffectGraphEvaluator + optional GLES 2.0 FBO shader passes + deterministic Skia/Canvas
 * pixel filters, shape media clipping, SVG paths, gradients, blend modes, masks, and procedural effects.
 */
class TimelineFrameRenderer(
    private val useGpuShaders: Boolean = false,
    private val graphEvaluator: EffectGraphEvaluator = EffectGraphEvaluator()
) {
    private val gpuEngine: GlEsOffscreenEffectEngine? = if (useGpuShaders) GlEsOffscreenEffectEngine() else null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val layerComposePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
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
    private val scratchRect2 = RectF()
    private val scratchPath = Path()
    private val scratchMatrix = Matrix()

    private var effectScratchBitmap: Bitmap? = null
    private var effectScratchBitmap2: Bitmap? = null

    @Volatile
    var lastRenderStats: FrameRenderStats = FrameRenderStats()
        private set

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

        val gpuAvailable = gpuEngine?.isHardwareContextAvailable == true
        var totalEffects = 0
        var gpuPasses = 0
        var cpuPasses = 0
        var passThroughs = 0
        var cacheHits = 0
        var cacheMisses = 0

        canvas.save()
        canvas.scale(scaleX, scaleY)

        frame.activeLayers.forEach { layer ->
            val (appliedEffects, stats) = graphEvaluator.evaluateLayerPlan(
                layer = layer,
                targetWidth = targetBitmap.width,
                targetHeight = targetBitmap.height,
                gpuShaderAvailable = gpuAvailable
            )
            totalEffects += stats.totalNodesEvaluated
            passThroughs += stats.passedThroughCount
            cacheHits += stats.cacheHits
            cacheMisses += stats.cacheMisses

            val counts = renderLayer(
                canvas = canvas,
                layer = layer,
                appliedEffects = appliedEffects,
                canvasWidth = frame.canvasWidth.toFloat(),
                canvasHeight = frame.canvasHeight.toFloat(),
                targetMaxMediaDim = targetMaxMediaDim,
                mediaCache = mediaCache,
                isExport = isExport,
                isSelected = !isExport && layer.layerKey == selectedLayerKey,
                gpuAvailable = gpuAvailable
            )
            gpuPasses += counts.first
            cpuPasses += counts.second
        }

        canvas.restore()

        lastRenderStats = FrameRenderStats(
            activeLayerCount = frame.activeLayers.count { it.type != LayerType.AUDIO },
            totalEffectsEvaluated = totalEffects,
            gpuShaderPasses = gpuPasses,
            cpuFilterPasses = cpuPasses,
            passThroughEffects = passThroughs,
            graphCacheHits = cacheHits,
            graphCacheMisses = cacheMisses,
            gpuEngineAvailable = gpuAvailable
        )
    }

    private fun renderLayer(
        canvas: Canvas,
        layer: EvaluatedLayerState,
        appliedEffects: List<EvaluatedEffectState>,
        canvasWidth: Float,
        canvasHeight: Float,
        targetMaxMediaDim: Int,
        mediaCache: MediaRenderCache,
        isExport: Boolean,
        isSelected: Boolean,
        gpuAvailable: Boolean
    ): Pair<Int, Int> {
        if (layer.type == LayerType.AUDIO) return 0 to 0

        val tr = layer.transform
        val proc = computeProceduralAdjustments(layer, appliedEffects)
        val combinedOpacity = (tr.opacity * proc.opacityMultiplier).coerceIn(0.0, 1.0)
        val alphaInt = (combinedOpacity * 255.0).toInt().coerceIn(0, 255)
        if (alphaInt <= 0 && !isSelected) return 0 to proc.cpuPasses

        val porterDuff = resolveBlendMode(layer.blendMode, layer.isMask)
        val needsOffscreenPixelPass = appliedEffects.any { isPixelEffect(it.id) }
        val needsLayerSave = porterDuff != null || needsOffscreenPixelPass

        var gpuPasses = 0
        var cpuPasses = proc.cpuPasses

        canvas.save()
        canvas.translate((tr.position.x + proc.offsetX).toFloat(), (tr.position.y + proc.offsetY).toFloat())
        canvas.rotate((tr.rotationDegrees + proc.rotationDelta).toFloat())
        canvas.scale((tr.scale.x * proc.scaleX).toFloat(), (tr.scale.y * proc.scaleY).toFloat())
        canvas.translate(-tr.anchorPivot.x.toFloat(), -tr.anchorPivot.y.toFloat())

        // Apply directional Wipe clip effect if active
        proc.wipeClip?.let { wipe ->
            canvas.clipRect(wipe.left, wipe.top, wipe.right, wipe.bottom)
        }

        val saveLayerId = if (porterDuff != null && !needsOffscreenPixelPass) {
            layerComposePaint.xfermode = PorterDuffXfermode(porterDuff)
            layerComposePaint.alpha = alphaInt
            canvas.saveLayer(-canvasWidth, -canvasHeight, canvasWidth, canvasHeight, layerComposePaint)
        } else {
            -1
        }

        val effectiveAlpha = if (saveLayerId != -1) 255 else alphaInt

        if (needsOffscreenPixelPass && layer.type != LayerType.NULL_OBJECT) {
            val (boxW, boxH) = estimateLayerBox(layer, canvasWidth, canvasHeight, mediaCache, targetMaxMediaDim)
            val pad = 48f
            val bufW = (boxW + pad * 2f).toInt().coerceIn(32, 1280)
            val bufH = (boxH + pad * 2f).toInt().coerceIn(32, 1280)
            val workBmp = acquireScratchBitmap(bufW, bufH, primary = true)
            workBmp.eraseColor(Color.TRANSPARENT)
            val offCanvas = Canvas(workBmp)
            offCanvas.translate(bufW / 2f, bufH / 2f)

            val drawnBounds = drawLayerContent(
                canvas = offCanvas,
                layer = layer,
                canvasWidth = canvasWidth,
                canvasHeight = canvasHeight,
                targetMaxMediaDim = targetMaxMediaDim,
                mediaCache = mediaCache,
                alphaInt = 255,
                isExport = isExport
            )

            val (gCount, cCount) = applyPixelEffects(
                workBmp = workBmp,
                layer = layer,
                effects = appliedEffects,
                gpuAvailable = gpuAvailable
            )
            gpuPasses += gCount
            cpuPasses += cCount

            scratchRect.set(-bufW / 2f, -bufH / 2f, bufW / 2f, bufH / 2f)
            bitmapPaint.alpha = effectiveAlpha
            bitmapPaint.colorFilter = null
            bitmapPaint.xfermode = porterDuff?.let { PorterDuffXfermode(it) }
            canvas.drawBitmap(workBmp, null, scratchRect, bitmapPaint)
            bitmapPaint.xfermode = null

            if (isSelected) {
                drawSelectionBox(canvas, drawnBounds.first, drawnBounds.second)
            }
        } else {
            val drawnBounds = drawLayerContent(
                canvas = canvas,
                layer = layer,
                canvasWidth = canvasWidth,
                canvasHeight = canvasHeight,
                targetMaxMediaDim = targetMaxMediaDim,
                mediaCache = mediaCache,
                alphaInt = effectiveAlpha,
                isExport = isExport
            )
            if (isSelected && layer.type != LayerType.NULL_OBJECT) {
                drawSelectionBox(canvas, drawnBounds.first, drawnBounds.second)
            }
            if (layer.type == LayerType.NULL_OBJECT && !isExport) {
                drawNullGizmo(canvas, isSelected)
            }
        }

        if (saveLayerId != -1) {
            canvas.restoreToCount(saveLayerId)
            layerComposePaint.xfermode = null
        }

        canvas.restore()
        return gpuPasses to cpuPasses
    }

    private fun drawLayerContent(
        canvas: Canvas,
        layer: EvaluatedLayerState,
        canvasWidth: Float,
        canvasHeight: Float,
        targetMaxMediaDim: Int,
        mediaCache: MediaRenderCache,
        alphaInt: Int,
        isExport: Boolean
    ): Pair<Float, Float> {
        return when (layer.type) {
            LayerType.MEDIA -> renderMediaLayer(
                canvas = canvas,
                layer = layer,
                canvasWidth = canvasWidth,
                canvasHeight = canvasHeight,
                targetMaxMediaDim = targetMaxMediaDim,
                mediaCache = mediaCache,
                alphaInt = alphaInt
            )

            LayerType.SHAPE, LayerType.VECTOR -> {
                val (w, h) = resolveLayerDimensions(layer, defaultW = canvasWidth * 0.42f, defaultH = canvasWidth * 0.42f)
                renderShapeLayer(
                    canvas = canvas,
                    layer = layer,
                    w = w,
                    h = h,
                    targetMaxMediaDim = targetMaxMediaDim,
                    mediaCache = mediaCache,
                    alphaInt = alphaInt,
                    isExport = isExport
                )
                w to h
            }

            LayerType.TEXT -> renderTextLayer(canvas, layer, canvasWidth, alphaInt)

            LayerType.NULL_OBJECT -> {
                if (!isExport) drawNullGizmo(canvas, isSelected = false)
                56f to 56f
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
                    w to h
                } else {
                    0f to 0f
                }
            }

            LayerType.AUDIO -> 0f to 0f
        }
    }

    private fun renderMediaLayer(
        canvas: Canvas,
        layer: EvaluatedLayerState,
        canvasWidth: Float,
        canvasHeight: Float,
        targetMaxMediaDim: Int,
        mediaCache: MediaRenderCache,
        alphaInt: Int
    ): Pair<Float, Float> {
        val bmp = resolveLayerMediaBitmap(layer, targetMaxMediaDim, mediaCache)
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
        targetMaxMediaDim: Int,
        mediaCache: MediaRenderCache,
        alphaInt: Int,
        isExport: Boolean
    ) {
        buildShapePath(scratchPath, layer, w, h)

        val fillType = (layer.rawAttributes["fillType"] ?: layer.extraProperties["fillType"]).orEmpty().lowercase()
        val hasMediaFill = fillType == "media" || !layer.mediaUri.isNullOrBlank() || !layer.rawAttributes["fillImage"].isNullOrBlank()

        if (hasMediaFill) {
            val bmp = resolveLayerMediaBitmap(layer, targetMaxMediaDim, mediaCache)
            if (bmp != null && !bmp.isRecycled) {
                canvas.save()
                canvas.clipPath(scratchPath)
                val fillMode = (layer.rawAttributes["mediaFillMode"] ?: layer.extraProperties["mediaFillMode"]).orEmpty().lowercase()
                drawBitmapIntoBounds(canvas, bmp, w, h, fillMode, alphaInt)
                canvas.restore()
            } else if (!isExport) {
                fillPaint.shader = null
                fillPaint.color = resolveFillColor(layer)
                fillPaint.alpha = (alphaInt * 0.65f).toInt().coerceIn(0, 255)
                canvas.drawPath(scratchPath, fillPaint)
            }
        } else {
            val gradientShader = buildGradientShader(layer, w, h)
            if (gradientShader != null) {
                fillPaint.shader = gradientShader
                fillPaint.alpha = alphaInt
                canvas.drawPath(scratchPath, fillPaint)
                fillPaint.shader = null
            } else {
                val fillColor = resolveFillColor(layer)
                fillPaint.shader = null
                fillPaint.color = fillColor
                fillPaint.alpha = ((Color.alpha(fillColor) / 255f) * alphaInt).toInt().coerceIn(0, 255)
                canvas.drawPath(scratchPath, fillPaint)
            }
        }

        val strokeHex = layer.rawAttributes["strokeColor"]
            ?: layer.rawAttributes["stroke"]
            ?: layer.extraProperties["strokeColor"]
        if (!strokeHex.isNullOrBlank()) {
            val sColor = parseColorSafe(strokeHex, Color.WHITE)
            strokePaint.color = sColor
            strokePaint.alpha = alphaInt
            strokePaint.strokeWidth = (layer.rawAttributes["strokeWidth"] ?: layer.extraProperties["strokeWidth"])
                ?.toFloatOrNull()
                ?.coerceIn(1f, 48f)
                ?: 4f
            canvas.drawPath(scratchPath, strokePaint)
        }
    }

    private fun drawBitmapIntoBounds(
        canvas: Canvas,
        bmp: Bitmap,
        w: Float,
        h: Float,
        fillMode: String,
        alphaInt: Int
    ) {
        val bw = bmp.width.toFloat().coerceAtLeast(1f)
        val bh = bmp.height.toFloat().coerceAtLeast(1f)
        val targetRect = when (fillMode) {
            "fit" -> {
                val s = minOf(w / bw, h / bh)
                val dw = bw * s
                val dh = bh * s
                scratchRect2.set(-dw / 2f, -dh / 2f, dw / 2f, dh / 2f)
                scratchRect2
            }
            "fill", "cover" -> {
                val s = maxOf(w / bw, h / bh)
                val dw = bw * s
                val dh = bh * s
                scratchRect2.set(-dw / 2f, -dh / 2f, dw / 2f, dh / 2f)
                scratchRect2
            }
            else -> {
                scratchRect2.set(-w / 2f, -h / 2f, w / 2f, h / 2f)
                scratchRect2
            }
        }
        bitmapPaint.alpha = alphaInt
        canvas.drawBitmap(bmp, null, targetRect, bitmapPaint)
    }

    private fun buildShapePath(path: Path, layer: EvaluatedLayerState, w: Float, h: Float) {
        path.reset()
        val svgD = layer.rawAttributes["pathD"] ?: layer.extraProperties["pathD"]
        if (!svgD.isNullOrBlank() && parseSvgPathInto(svgD, path, w, h)) {
            return
        }

        val shapeKind = (layer.rawAttributes["s"] ?: layer.rawAttributes["shape"]).orEmpty().lowercase()
        scratchRect.set(-w / 2f, -h / 2f, w / 2f, h / 2f)

        when {
            shapeKind.contains("circle") || shapeKind.contains("oval") || shapeKind.contains("ellipse") -> {
                path.addOval(scratchRect, Path.Direction.CW)
            }
            shapeKind.contains("roundrect") -> {
                val r = (layer.rawAttributes["cornerRadius"]?.toFloatOrNull() ?: (minOf(w, h) * 0.16f))
                    .coerceIn(0f, minOf(w, h) / 2f)
                path.addRoundRect(scratchRect, r, r, Path.Direction.CW)
            }
            shapeKind.contains("triangle") -> {
                path.moveTo(0f, -h / 2f)
                path.lineTo(w / 2f, h / 2f)
                path.lineTo(-w / 2f, h / 2f)
                path.close()
            }
            shapeKind.contains("penta") -> {
                addPolygonPath(path, sides = 5, rx = w / 2f, ry = h / 2f)
            }
            shapeKind.contains("hex") || shapeKind.contains("poly") -> {
                val sides = layer.rawAttributes["sides"]?.toIntOrNull()?.coerceIn(3, 16) ?: 6
                addPolygonPath(path, sides = sides, rx = w / 2f, ry = h / 2f)
            }
            shapeKind.contains("star") || shapeKind.contains("multifoil") -> {
                val pts = layer.rawAttributes["points"]?.toIntOrNull()?.coerceIn(3, 16) ?: 5
                drawStarPath(path, points = pts, outerR = minOf(w, h) / 2f, innerR = minOf(w, h) / 4.2f)
            }
            shapeKind.contains("plus") -> {
                val armW = w * 0.18f
                val armH = h * 0.18f
                path.moveTo(-armW, -h / 2f)
                path.lineTo(armW, -h / 2f)
                path.lineTo(armW, -armH)
                path.lineTo(w / 2f, -armH)
                path.lineTo(w / 2f, armH)
                path.lineTo(armW, armH)
                path.lineTo(armW, h / 2f)
                path.lineTo(-armW, h / 2f)
                path.lineTo(-armW, armH)
                path.lineTo(-w / 2f, armH)
                path.lineTo(-w / 2f, -armH)
                path.lineTo(-armW, -armH)
                path.close()
            }
            shapeKind.contains("arc") || shapeKind.contains("pie") -> {
                val sweep = layer.rawAttributes["sweepAngle"]?.toFloatOrNull()?.coerceIn(10f, 360f) ?: 240f
                val startAngle = layer.rawAttributes["startAngle"]?.toFloatOrNull() ?: -90f
                path.moveTo(0f, 0f)
                path.arcTo(scratchRect, startAngle, sweep, false)
                path.close()
            }
            else -> {
                val r = if (layer.type == LayerType.VECTOR) minOf(w, h) * 0.10f else 4f
                path.addRoundRect(scratchRect, r, r, Path.Direction.CW)
            }
        }
    }

    private fun renderTextLayer(
        canvas: Canvas,
        layer: EvaluatedLayerState,
        canvasWidth: Float,
        alphaInt: Int
    ): Pair<Float, Float> {
        val textContent = (layer.rawAttributes["text"]
            ?: layer.rawAttributes["content"]
            ?: layer.extraProperties["text"]
            ?: layer.name).ifBlank { layer.name }
        val textColor = parseColorSafe(
            layer.rawAttributes["color"] ?: layer.rawAttributes["fillColor"],
            Color.WHITE
        )
        val sizePx = (layer.rawAttributes["fontSize"] ?: layer.rawAttributes["size"])
            ?.toFloatOrNull()
            ?.coerceIn(18f, 220f)
            ?: (canvasWidth * 0.055f).coerceIn(28f, 96f)

        labelTextPaint.color = textColor
        labelTextPaint.alpha = alphaInt
        labelTextPaint.textSize = sizePx

        val align = when (layer.rawAttributes["align"]?.lowercase()) {
            "left", "start" -> Layout.Alignment.ALIGN_NORMAL
            "right", "end" -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        val maxWidth = (canvasWidth * 0.84f).toInt().coerceAtLeast(100)
        val layout = StaticLayout.Builder.obtain(textContent, 0, textContent.length, labelTextPaint, maxWidth)
            .setAlignment(align)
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

    private data class WipeClipBounds(val left: Float, val top: Float, val right: Float, val bottom: Float)

    private data class ProceduralEffectState(
        val offsetX: Double = 0.0,
        val offsetY: Double = 0.0,
        val rotationDelta: Double = 0.0,
        val scaleX: Double = 1.0,
        val scaleY: Double = 1.0,
        val opacityMultiplier: Double = 1.0,
        val wipeClip: WipeClipBounds? = null,
        val cpuPasses: Int = 0
    )

    private fun computeProceduralAdjustments(
        layer: EvaluatedLayerState,
        effects: List<EvaluatedEffectState>
    ): ProceduralEffectState {
        if (effects.isEmpty()) return ProceduralEffectState()
        var ox = 0.0
        var oy = 0.0
        var rotDelta = 0.0
        var sx = 1.0
        var sy = 1.0
        var alphaMul = 1.0
        var wipeClip: WipeClipBounds? = null
        var cpuPasses = 0
        val tSec = layer.localTimeMs / 1000.0
        val layerDurSec = ((layer.endTimeMs - layer.startTimeMs).coerceAtLeast(1L)) / 1000.0

        for (eff in effects) {
            val short = eff.id.substringAfterLast('.').lowercase()
            when {
                short.contains("oscillate") -> {
                    val angleRad = Math.toRadians(eff.scalar("angle", 45.0))
                    val freq = eff.scalar("freq", 2.0)
                    val mag = eff.scalar("mag", 24.0)
                    val phase = eff.scalar("phase", 0.0)
                    val wave = sin((tSec * freq + phase) * 2.0 * PI) * mag
                    ox += cos(angleRad) * wave
                    oy += sin(angleRad) * wave
                    cpuPasses++
                }

                short.contains("swing") -> {
                    val freq = eff.scalar("freq", 2.0)
                    val a1 = eff.scalar("a1", -18.0)
                    val a2 = eff.scalar("a2", 18.0)
                    val phase = eff.scalar("phase", 0.0)
                    val u = 0.5 + 0.5 * sin((tSec * freq + phase) * 2.0 * PI)
                    rotDelta += a1 + (a2 - a1) * u
                    cpuPasses++
                }

                short.contains("shake") -> {
                    val freq = eff.scalar("freq", 6.0)
                    val mag = eff.scalar("mag", 16.0)
                    val evo = eff.scalar("evolution", 0.0)
                    val ph = tSec * freq * 2.0 * PI + evo
                    ox += (sin(ph) * 0.65 + sin(ph * 1.73) * 0.35) * mag
                    oy += (cos(ph * 1.19) * 0.65 + cos(ph * 2.07) * 0.35) * mag
                    rotDelta += sin(ph * 0.87) * (eff.scalar("angle", 2.0))
                    cpuPasses++
                }

                short.contains("stretch") -> {
                    val amount = eff.scalar("scale", eff.scalar("amount", 0.25))
                    val angleRad = Math.toRadians(eff.scalar("angle", 0.0))
                    val factor = (1.0 + amount).coerceIn(0.25, 3.0)
                    sx *= 1.0 + (factor - 1.0) * abs(cos(angleRad))
                    sy *= 1.0 + (factor - 1.0) * abs(sin(angleRad))
                    cpuPasses++
                }

                short == "fade" || short.contains("fade") -> {
                    val inTime = eff.scalar("intime", 0.25).coerceAtLeast(0.0)
                    val outTime = eff.scalar("outtime", 0.25).coerceAtLeast(0.0)
                    val inMul = if (inTime > 0.001) (tSec / inTime).coerceIn(0.0, 1.0) else 1.0
                    val remSec = (layerDurSec - tSec).coerceAtLeast(0.0)
                    val outMul = if (outTime > 0.001) (remSec / outTime).coerceIn(0.0, 1.0) else 1.0
                    alphaMul *= minOf(inMul, outMul)
                    cpuPasses++
                }

                short.contains("blink") -> {
                    val freq = eff.scalar("freq", 4.0).coerceAtLeast(0.1)
                    val cycle = (tSec * freq) % 1.0
                    alphaMul *= if (cycle < 0.5) 1.0 else 0.15
                    cpuPasses++
                }

                short.contains("wipe") -> {
                    val startFrac = eff.scalar("start", 0.0).coerceIn(0.0, 1.0).toFloat()
                    val endFrac = eff.scalar("end", 1.0).coerceIn(0.0, 1.0).toFloat()
                    val lo = minOf(startFrac, endFrac)
                    val hi = maxOf(startFrac, endFrac)
                    val big = 4096f
                    val left = -big + lo * big * 2f
                    val right = -big + hi * big * 2f
                    wipeClip = WipeClipBounds(left, -big, right, big)
                    cpuPasses++
                }
            }
        }

        return ProceduralEffectState(
            offsetX = ox,
            offsetY = oy,
            rotationDelta = rotDelta,
            scaleX = sx,
            scaleY = sy,
            opacityMultiplier = alphaMul.coerceIn(0.0, 1.0),
            wipeClip = wipeClip,
            cpuPasses = cpuPasses
        )
    }

    private fun isPixelEffect(effectId: String): Boolean {
        val short = effectId.substringAfterLast('.').lowercase()
        return short.contains("exposure") ||
            short.contains("brightcont") ||
            short.contains("satvib") ||
            short.contains("hueshift") ||
            short.contains("invert") ||
            short.contains("colorize") ||
            short.contains("gaussianblur") ||
            short.contains("motionblur") ||
            short.contains("zoomblur") ||
            short.contains("sharpen") ||
            short.contains("rgbsep") ||
            short.contains("vignette") ||
            short.contains("glow") ||
            short.contains("longshadow") ||
            short.contains("wavewarp") ||
            short.contains("squeeze") ||
            short.contains("tile") ||
            short.contains("mirror")
    }

    private fun applyPixelEffects(
        workBmp: Bitmap,
        layer: EvaluatedLayerState,
        effects: List<EvaluatedEffectState>,
        gpuAvailable: Boolean
    ): Pair<Int, Int> {
        var gpuCount = 0
        var cpuCount = 0

        for (eff in effects) {
            if (!isPixelEffect(eff.id)) continue
            if (gpuAvailable && gpuEngine?.applySupportedShaderPass(workBmp, eff, layer.localTimeMs) == true) {
                gpuCount++
            } else {
                applyCpuPixelEffect(workBmp, layer, eff)
                cpuCount++
            }
        }
        return gpuCount to cpuCount
    }

    private fun applyCpuPixelEffect(
        workBmp: Bitmap,
        layer: EvaluatedLayerState,
        eff: EvaluatedEffectState
    ) {
        val short = eff.id.substringAfterLast('.').lowercase()
        val w = workBmp.width
        val h = workBmp.height
        val temp = acquireScratchBitmap(w, h, primary = false)
        temp.eraseColor(Color.TRANSPARENT)
        val c = Canvas(temp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        when {
            short.contains("exposure") ||
                short.contains("brightcont") ||
                short.contains("satvib") ||
                short.contains("hueshift") ||
                short.contains("invert") ||
                short.contains("colorize") -> {
                val cm = buildColorMatrixForEffect(short, eff)
                p.colorFilter = ColorMatrixColorFilter(cm)
                c.drawBitmap(workBmp, 0f, 0f, p)
                copyBitmapContent(temp, workBmp)
            }

            short.contains("gaussianblur") || short.contains("glow") -> {
                val strength = eff.scalar("strength", eff.scalar("radius", 0.35)).toFloat().coerceIn(0.05f, 3.0f)
                val radius = (strength * 18f).coerceIn(1f, 36f)
                val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
                }
                c.drawBitmap(workBmp, 0f, 0f, blurPaint)
                if (short.contains("glow")) {
                    // Add soft bloom on top of original
                    val orig = Paint(Paint.ANTI_ALIAS_FLAG)
                    c.drawBitmap(workBmp, 0f, 0f, orig)
                }
                copyBitmapContent(temp, workBmp)
            }

            short.contains("motionblur") || short.contains("zoomblur") -> {
                val samples = 5
                val speed = hypot(layer.velocityPerSec.x, layer.velocityPerSec.y).toFloat()
                val dirX = if (speed > 1f) ((layer.velocityPerSec.x / speed) * 10f).toFloat() else 6f
                val dirY = if (speed > 1f) ((layer.velocityPerSec.y / speed) * 10f).toFloat() else 0f
                val stepPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (255 / samples).coerceIn(30, 128)
                }
                for (i in 0 until samples) {
                    val f = (i - samples / 2f) / samples.toFloat()
                    if (short.contains("zoomblur")) {
                        val s = 1f + f * eff.scalar("strength", 0.15).toFloat().coerceIn(0f, 0.6f)
                        c.save()
                        c.scale(s, s, w / 2f, h / 2f)
                        c.drawBitmap(workBmp, 0f, 0f, stepPaint)
                        c.restore()
                    } else {
                        c.drawBitmap(workBmp, dirX * f, dirY * f, stepPaint)
                    }
                }
                copyBitmapContent(temp, workBmp)
            }

            short.contains("rgbsep") -> {
                val shift = (eff.scalar("strength", 0.15) * 32.0).toFloat().coerceIn(1f, 32f)
                val angle = Math.toRadians(eff.scalar("angle", 0.0))
                val dx = (cos(angle) * shift).toFloat()
                val dy = (sin(angle) * shift).toFloat()

                val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(floatArrayOf(
                        1f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0.8f, 0f
                    ))
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                }
                val bluePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(floatArrayOf(
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 1f, 0f, 0f,
                        0f, 0f, 0f, 0.8f, 0f
                    ))
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                }
                c.drawBitmap(workBmp, 0f, 0f, p)
                c.drawBitmap(workBmp, dx, dy, redPaint)
                c.drawBitmap(workBmp, -dx, -dy, bluePaint)
                copyBitmapContent(temp, workBmp)
            }

            short.contains("vignette") -> {
                c.drawBitmap(workBmp, 0f, 0f, p)
                val strength = eff.scalar("strength", 0.6).toFloat().coerceIn(0f, 1f)
                val alphaEdge = (strength * 210).toInt().coerceIn(0, 235)
                val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w / 2f, h / 2f, maxOf(w, h) * 0.62f,
                        intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(alphaEdge, 0, 0, 0)),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vigPaint)
                copyBitmapContent(temp, workBmp)
            }

            short.contains("tile") || short.contains("mirror") -> {
                val crop = eff.scalar("crop", 1.5).toFloat().coerceIn(1f, 4f)
                val mirror = eff.bool("mirror", short.contains("mirror"))
                val tileMode = if (mirror) Shader.TileMode.MIRROR else Shader.TileMode.REPEAT
                val shader = BitmapShader(workBmp, tileMode, tileMode)
                scratchMatrix.reset()
                scratchMatrix.setScale(1f / crop, 1f / crop, w / 2f, h / 2f)
                shader.setLocalMatrix(scratchMatrix)
                p.shader = shader
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
                copyBitmapContent(temp, workBmp)
            }

            short.contains("wavewarp") -> {
                val cols = 12
                val rows = 12
                val verts = FloatArray((cols + 1) * (rows + 1) * 2)
                val phase = eff.scalar("phase", layer.localTimeMs / 1000.0).toFloat()
                val spacing = eff.scalar("spacing", 6.0).toFloat().coerceIn(1f, 20f)
                val mag = (eff.scalar("magnitude", 2.0) * 6.0).toFloat().coerceIn(0f, 48f)
                var idx = 0
                for (y in 0..rows) {
                    val fy = h * y / rows.toFloat()
                    val vNorm = y / rows.toFloat()
                    val dx = sin((vNorm * spacing + phase) * 2f * PI.toFloat()) * mag
                    for (x in 0..cols) {
                        val fx = w * x / cols.toFloat()
                        verts[idx++] = fx + dx
                        verts[idx++] = fy
                    }
                }
                c.drawBitmapMesh(workBmp, cols, rows, verts, 0, null, 0, p)
                copyBitmapContent(temp, workBmp)
            }

            short.contains("squeeze") -> {
                val strength = eff.scalar("strength", 0.25).toFloat().coerceIn(-0.6f, 0.8f)
                val sx = (1f - strength * 0.4f).coerceIn(0.4f, 1.5f)
                val sy = (1f + strength * 0.25f).coerceIn(0.5f, 1.5f)
                c.save()
                c.scale(sx, sy, w / 2f, h / 2f)
                c.drawBitmap(workBmp, 0f, 0f, p)
                c.restore()
                copyBitmapContent(temp, workBmp)
            }

            short.contains("sharpen") -> {
                val boost = (1.0 + eff.scalar("strength", 0.35) * 0.35).toFloat().coerceIn(1f, 2f)
                val cm = ColorMatrix().apply {
                    val t = (-0.5f * boost) + 0.5f
                    set(floatArrayOf(
                        boost, 0f, 0f, 0f, t * 255f,
                        0f, boost, 0f, 0f, t * 255f,
                        0f, 0f, boost, 0f, t * 255f,
                        0f, 0f, 0f, 1f, 0f
                    ))
                }
                p.colorFilter = ColorMatrixColorFilter(cm)
                c.drawBitmap(workBmp, 0f, 0f, p)
                copyBitmapContent(temp, workBmp)
            }

            short.contains("longshadow") -> {
                val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(floatArrayOf(
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0.45f, 0f
                    ))
                }
                val size = (eff.scalar("size", 0.2) * 40.0).toFloat().coerceIn(4f, 32f)
                val angle = Math.toRadians(eff.scalar("angle", 45.0))
                val stepX = (cos(angle) * size / 4f).toFloat()
                val stepY = (sin(angle) * size / 4f).toFloat()
                for (i in 4 downTo 1) {
                    c.drawBitmap(workBmp, stepX * i, stepY * i, shadowPaint)
                }
                c.drawBitmap(workBmp, 0f, 0f, p)
                copyBitmapContent(temp, workBmp)
            }
        }
    }

    private fun buildColorMatrixForEffect(shortId: String, eff: EvaluatedEffectState): ColorMatrix {
        val cm = ColorMatrix()
        when {
            shortId.contains("invert") -> {
                cm.set(floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                ))
            }
            shortId.contains("satvib") -> {
                val sat = (1.0 + eff.scalar("saturation", 0.0)).toFloat().coerceIn(0f, 3f)
                cm.setSaturation(sat)
            }
            shortId.contains("hueshift") -> {
                val deg = eff.scalar("hue", eff.scalar("angle", 0.0)).toFloat()
                val rad = Math.toRadians(deg.toDouble())
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()
                val lumR = 0.213f
                val lumG = 0.715f
                val lumB = 0.072f
                cm.set(floatArrayOf(
                    lumR + cosA * (1 - lumR) + sinA * (-lumR), lumG + cosA * (-lumG) + sinA * (-lumG), lumB + cosA * (-lumB) + sinA * (1 - lumB), 0f, 0f,
                    lumR + cosA * (-lumR) + sinA * (0.143f), lumG + cosA * (1 - lumG) + sinA * (0.140f), lumB + cosA * (-lumB) + sinA * (-0.283f), 0f, 0f,
                    lumR + cosA * (-lumR) + sinA * (-(1 - lumR)), lumG + cosA * (-lumG) + sinA * (lumG), lumB + cosA * (1 - lumB) + sinA * (lumB), 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))
            }
            shortId.contains("exposure") -> {
                val exp = eff.scalar("exposure", 0.0).toFloat().coerceIn(-3f, 3f)
                val mul = Math.pow(2.0, exp.toDouble()).toFloat().coerceIn(0.12f, 4f)
                cm.setScale(mul, mul, mul, 1f)
            }
            shortId.contains("brightcont") -> {
                val bright = (eff.scalar("brightness", 0.0) * 255.0).toFloat().coerceIn(-255f, 255f)
                val contrast = (1.0 + eff.scalar("contrast", 0.0)).toFloat().coerceIn(0.1f, 3f)
                val t = (-0.5f * contrast + 0.5f) * 255f + bright
                cm.set(floatArrayOf(
                    contrast, 0f, 0f, 0f, t,
                    0f, contrast, 0f, 0f, t,
                    0f, 0f, contrast, 0f, t,
                    0f, 0f, 0f, 1f, 0f
                ))
            }
            shortId.contains("colorize") -> {
                val tintColor = parseColorSafe(eff.string("color"), Color.parseColor("#FF7C4DFF"))
                val r = Color.red(tintColor) / 255f
                val g = Color.green(tintColor) / 255f
                val b = Color.blue(tintColor) / 255f
                cm.set(floatArrayOf(
                    r, 0f, 0f, 0f, 0f,
                    0f, g, 0f, 0f, 0f,
                    0f, 0f, b, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))
            }
        }
        return cm
    }

    private fun copyBitmapContent(src: Bitmap, dst: Bitmap) {
        dst.eraseColor(Color.TRANSPARENT)
        val c = Canvas(dst)
        c.drawBitmap(src, 0f, 0f, null)
    }

    private fun acquireScratchBitmap(w: Int, h: Int, primary: Boolean): Bitmap {
        val current = if (primary) effectScratchBitmap else effectScratchBitmap2
        if (current != null && !current.isRecycled && current.width == w && current.height == h) {
            return current
        }
        current?.recycle()
        val created = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (primary) effectScratchBitmap = created else effectScratchBitmap2 = created
        return created
    }

    private fun estimateLayerBox(
        layer: EvaluatedLayerState,
        canvasWidth: Float,
        canvasHeight: Float,
        mediaCache: MediaRenderCache,
        targetMaxMediaDim: Int
    ): Pair<Float, Float> {
        val (ew, eh) = resolveExplicitSize(layer)
        if (ew != null && eh != null) return ew to eh
        if (layer.type == LayerType.MEDIA || layer.mediaUri != null) {
            val bmp = resolveLayerMediaBitmap(layer, targetMaxMediaDim, mediaCache)
            if (bmp != null && !bmp.isRecycled) {
                val w = fitWidthPreservingAspect(bmp.width.toFloat(), bmp.height.toFloat(), canvasWidth, canvasHeight)
                val h = w * (bmp.height.toFloat() / bmp.width.toFloat().coerceAtLeast(1f))
                return w to h
            }
        }
        return when (layer.type) {
            LayerType.SHAPE, LayerType.VECTOR -> (canvasWidth * 0.48f) to (canvasWidth * 0.48f)
            LayerType.TEXT -> (canvasWidth * 0.72f) to (canvasHeight * 0.24f)
            else -> (canvasWidth * 0.56f) to (canvasHeight * 0.34f)
        }
    }

    private fun resolveLayerMediaBitmap(
        layer: EvaluatedLayerState,
        targetMaxMediaDim: Int,
        mediaCache: MediaRenderCache
    ): Bitmap? {
        val uri = layer.mediaUri ?: return null
        if (layer.mediaStatus?.isResolved == false && uri.isBlank()) return null
        return if (layer.mediaType == MediaType.VIDEO) {
            mediaCache.getVideoFrameBitmap(
                uriString = uri,
                clipTimeMs = layer.localTimeMs + layer.mediaTrimOffsetMs,
                targetMaxDimPx = targetMaxMediaDim,
                exactFrameForExport = false
            )
        } else {
            mediaCache.getImageBitmap(uri, targetMaxMediaDim)
        }
    }

    private fun buildGradientShader(layer: EvaluatedLayerState, w: Float, h: Float): Shader? {
        val gradType = (layer.rawAttributes["gradientType"] ?: layer.extraProperties["gradientType"]).orEmpty().lowercase()
        val colorsRaw = (layer.rawAttributes["gradientColors"] ?: layer.extraProperties["gradientColors"])
            ?: return null
        val colors = colorsRaw.split(",", ";", "|")
            .map { parseColorSafe(it.trim(), Color.TRANSPARENT) }
            .filter { it != Color.TRANSPARENT }
        if (colors.size < 2) return null

        return if (gradType.contains("radial")) {
            RadialGradient(0f, 0f, maxOf(w, h) * 0.6f, colors.toIntArray(), null, Shader.TileMode.CLAMP)
        } else {
            LinearGradient(-w / 2f, -h / 2f, w / 2f, h / 2f, colors.toIntArray(), null, Shader.TileMode.CLAMP)
        }
    }

    private fun parseSvgPathInto(d: String, path: Path, targetW: Float, targetH: Float): Boolean {
        return runCatching {
            val tokens = Regex("""[a-zA-Z]|[-+]?\d*\.?\d+(?:[eE][-+]?\d+)?""")
                .findAll(d)
                .map { it.value }
                .toList()
            if (tokens.isEmpty()) return@runCatching false

            val rawPath = Path()
            var idx = 0
            var cmd = 'M'
            var cx = 0f
            var cy = 0f
            while (idx < tokens.size) {
                val tok = tokens[idx]
                if (tok.length == 1 && tok[0].isLetter()) {
                    cmd = tok[0]
                    idx++
                    if (cmd == 'Z' || cmd == 'z') {
                        rawPath.close()
                        continue
                    }
                }
                fun nextFloat(): Float = tokens.getOrNull(idx++)?.toFloatOrNull() ?: 0f
                when (cmd) {
                    'M' -> {
                        cx = nextFloat(); cy = nextFloat()
                        rawPath.moveTo(cx, cy)
                        cmd = 'L'
                    }
                    'm' -> {
                        cx += nextFloat(); cy += nextFloat()
                        rawPath.moveTo(cx, cy)
                        cmd = 'l'
                    }
                    'L' -> {
                        cx = nextFloat(); cy = nextFloat()
                        rawPath.lineTo(cx, cy)
                    }
                    'l' -> {
                        cx += nextFloat(); cy += nextFloat()
                        rawPath.lineTo(cx, cy)
                    }
                    'H' -> {
                        cx = nextFloat()
                        rawPath.lineTo(cx, cy)
                    }
                    'h' -> {
                        cx += nextFloat()
                        rawPath.lineTo(cx, cy)
                    }
                    'V' -> {
                        cy = nextFloat()
                        rawPath.lineTo(cx, cy)
                    }
                    'v' -> {
                        cy += nextFloat()
                        rawPath.lineTo(cx, cy)
                    }
                    'C' -> {
                        val x1 = nextFloat(); val y1 = nextFloat()
                        val x2 = nextFloat(); val y2 = nextFloat()
                        cx = nextFloat(); cy = nextFloat()
                        rawPath.cubicTo(x1, y1, x2, y2, cx, cy)
                    }
                    'Q' -> {
                        val x1 = nextFloat(); val y1 = nextFloat()
                        cx = nextFloat(); cy = nextFloat()
                        rawPath.quadTo(x1, y1, cx, cy)
                    }
                    else -> idx++
                }
            }
            val bounds = RectF()
            rawPath.computeBounds(bounds, true)
            if (bounds.width() > 0f && bounds.height() > 0f) {
                scratchMatrix.reset()
                scratchMatrix.setTranslate(-bounds.centerX(), -bounds.centerY())
                val scale = minOf(targetW / bounds.width(), targetH / bounds.height())
                scratchMatrix.postScale(scale, scale)
                rawPath.transform(scratchMatrix, path)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    private fun resolveBlendMode(blendMode: String?, isMask: Boolean): PorterDuff.Mode? {
        if (isMask) return PorterDuff.Mode.DST_IN
        return when (blendMode?.trim()?.lowercase()) {
            null, "", "normal", "src_over" -> null
            "screen" -> PorterDuff.Mode.SCREEN
            "multiply" -> PorterDuff.Mode.MULTIPLY
            "overlay" -> PorterDuff.Mode.OVERLAY
            "darken" -> PorterDuff.Mode.DARKEN
            "lighten" -> PorterDuff.Mode.LIGHTEN
            "linear-dodge", "add", "plus" -> PorterDuff.Mode.ADD
            "xor" -> PorterDuff.Mode.XOR
            else -> null
        }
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
        fillPaint.shader = null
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

    private fun addPolygonPath(path: Path, sides: Int, rx: Float, ry: Float) {
        path.reset()
        for (i in 0 until sides) {
            val angle = Math.toRadians((i * 360.0 / sides) - 90.0)
            val x = (cos(angle) * rx).toFloat()
            val y = (sin(angle) * ry).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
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

    fun release() {
        gpuEngine?.release()
        graphEvaluator.clearCache()
        effectScratchBitmap?.recycle()
        effectScratchBitmap = null
        effectScratchBitmap2?.recycle()
        effectScratchBitmap2 = null
    }
}
