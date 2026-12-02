package com.fahrixz.fluxmotion.parser

import com.fahrixz.fluxmotion.model.CanvasSize
import com.fahrixz.fluxmotion.model.EasingCurve
import com.fahrixz.fluxmotion.model.EasingType
import com.fahrixz.fluxmotion.model.KeyframeInfo
import com.fahrixz.fluxmotion.model.LayerType
import com.fahrixz.fluxmotion.model.MotionEffect
import com.fahrixz.fluxmotion.model.MotionLayer
import com.fahrixz.fluxmotion.model.MotionProject
import com.fahrixz.fluxmotion.model.TimelineRange
import com.fahrixz.fluxmotion.model.TransformSummary
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.Locator
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import kotlin.math.roundToLong

sealed interface XmlParseResult {
    data class Success(
        val project: MotionProject,
        val warnings: List<String> = emptyList()
    ) : XmlParseResult

    data class Error(
        val reason: String,
        val detail: String,
        val lineNumber: Int? = null
    ) : XmlParseResult
}

/**
 * Safe, local Alight Motion XML parser backed by streaming SAXParser.
 * Guards against XXE/DOCTYPE, binary/compressed files, malformed XML, and excessive file sizes.
 */
class AlightMotionXmlParser {

    companion object {
        private const val MAX_XML_BYTES = 25 * 1024 * 1024 // 25 MB safety cap
        private val SCENE_ROOT_TAGS = setOf("scene", "project", "amproj")
        private val LAYER_TAGS = setOf(
            "shape",
            "media",
            "image",
            "video",
            "text",
            "audio",
            "nullobj",
            "null",
            "camera",
            "embedscene",
            "group",
            "layer"
        )
        private val KEYFRAME_TAGS = setOf("kf", "keyframe", "key")
        private val TRANSFORM_PROP_TAGS = setOf(
            "location",
            "position",
            "pos",
            "scale",
            "rotation",
            "rot",
            "opacity",
            "alpha",
            "pivot",
            "anchor"
        )
    }

    fun parse(inputStream: InputStream, fallbackTitle: String? = null): XmlParseResult {
        val rawBytes = try {
            readBoundedBytes(inputStream)
        } catch (e: FileTooLargeException) {
            return XmlParseResult.Error(
                reason = "Ukuran file melebihi batas aman",
                detail = "Ukuran XML melebihi batas ${MAX_XML_BYTES / (1024 * 1024)} MB yang diizinkan untuk analisis lokal."
            )
        } catch (e: Exception) {
            return XmlParseResult.Error(
                reason = "Gagal membaca aliran berkas",
                detail = e.message ?: "Terjadi kesalahan I/O saat membaca file."
            )
        }

        if (rawBytes.isEmpty()) {
            return XmlParseResult.Error(
                reason = "File XML kosong",
                detail = "Berkas yang dipilih tidak berisi data apa pun (0 byte)."
            )
        }

        if (looksLikeBinaryOrArchive(rawBytes)) {
            return XmlParseResult.Error(
                reason = "Format berkas bukan XML teks",
                detail = "Berkas terdeteksi sebagai data biner atau arsip terkompresi (misalnya .amproj ZIP). Pilih file .xml hasil export Alight Motion."
            )
        }

        val xmlContent = rawBytes.toString(Charsets.UTF_8)
            .removePrefix("\uFEFF")
            .trimStart()

        if (xmlContent.isBlank() || !xmlContent.startsWith("<")) {
            return XmlParseResult.Error(
                reason = "Isi berkas bukan XML yang valid",
                detail = "Berkas tidak diawali tag XML (<). Pastikan file merupakan export XML Alight Motion yang utuh."
            )
        }

        if (containsUnsafeDoctypeOrEntity(xmlContent)) {
            return XmlParseResult.Error(
                reason = "Deklarasi XML tidak diizinkan",
                detail = "Parser menolak file yang memuat deklarasi DOCTYPE atau ENTITY eksternal demi keamanan."
            )
        }

        return parseXmlString(xmlContent, fallbackTitle)
    }

    private fun parseXmlString(xmlContent: String, fallbackTitle: String?): XmlParseResult {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }

        val handler = AlightMotionSaxHandler(fallbackTitle)

        return try {
            val saxParser = factory.newSAXParser()
            saxParser.parse(InputSource(StringReader(xmlContent)), handler)
            handler.buildResult()
        } catch (e: UnrecognizedRootException) {
            XmlParseResult.Error(
                reason = "Struktur XML bukan project Alight Motion",
                detail = "Tag root <${e.rootTag}> tidak dikenali. Project XML Alight Motion umumnya menggunakan root <scene> atau <project>.",
                lineNumber = e.lineNumber
            )
        } catch (e: SAXParseException) {
            XmlParseResult.Error(
                reason = "XML rusak atau tidak valid",
                detail = "Kesalahan struktur XML pada baris ${e.lineNumber}: ${e.message ?: "Tag tidak sesuai"}",
                lineNumber = e.lineNumber.takeIf { it > 0 }
            )
        } catch (e: Exception) {
            XmlParseResult.Error(
                reason = "Gagal memproses XML",
                detail = e.message ?: "Terjadi galat tak terduga saat membaca struktur XML."
            )
        }
    }

    private inner class AlightMotionSaxHandler(
        private val fallbackTitle: String?
    ) : DefaultHandler() {

        private var locator: Locator? = null
        private var rootTagName: String? = null
        private var hasRecognizedStructure = false
        private var primarySceneParsed = false

        private var projectTitle: String? = null
        private var canvasWidth: Int? = null
        private var canvasHeight: Int? = null
        private var fps: Int? = null
        private var declaredDurationMs: Long? = null
        private var bgColorHex: String? = null
        private var bookmarkCount = 0

        private val parsedLayers = mutableListOf<MotionLayer>()
        private val warnings = mutableListOf<String>()

        private val layerStack = ArrayDeque<MutableLayerBuilder>()
        private val effectStack = ArrayDeque<MutableEffectBuilder>()
        private val propertyNameStack = ArrayDeque<String>()

        private var currentDepth = 0
        private var insideEmbedSceneDepth = 0

        override fun setDocumentLocator(locator: Locator?) {
            this.locator = locator
        }

        override fun startElement(
            uri: String?,
            localName: String?,
            qName: String?,
            attributes: Attributes?
        ) {
            currentDepth++
            val rawTag = (qName?.takeIf { it.isNotBlank() } ?: localName).orEmpty()
            val tag = rawTag.lowercase()

            if (rootTagName == null) {
                rootTagName = rawTag
                if (tag !in SCENE_ROOT_TAGS) {
                    throw UnrecognizedRootException(
                        rootTag = rawTag,
                        lineNumber = locator?.lineNumber?.takeIf { it > 0 }
                    )
                }
                hasRecognizedStructure = true
            }

            if (tag == "scene") {
                hasRecognizedStructure = true
                if (!primarySceneParsed && insideEmbedSceneDepth == 0) {
                    primarySceneParsed = true
                    projectTitle = attr(attributes, "title", "name")
                    val w = parsePositiveInt(attr(attributes, "width", "w", "exportWidth"))
                    val h = parsePositiveInt(attr(attributes, "height", "h", "exportHeight"))
                    if (w != null && h != null) {
                        canvasWidth = w
                        canvasHeight = h
                    }
                    fps = parsePositiveInt(attr(attributes, "fps", "frameRate"))
                    declaredDurationMs = parseDurationMs(attr(attributes, "totalTime", "duration"))
                    bgColorHex = attr(attributes, "bgcolor", "backgroundColor")
                }
            } else if (tag == "project" || tag == "amproj") {
                hasRecognizedStructure = true
                if (projectTitle.isNullOrBlank()) {
                    projectTitle = attr(attributes, "title", "name")
                }
            }

            if (tag == "bookmark") {
                bookmarkCount++
            }

            if (tag in LAYER_TAGS) {
                val layerDepth = layerStack.size
                val layerType = resolveLayerType(tag, attributes)
                val label = attr(attributes, "label", "name", "title")
                    ?.takeIf { it.isNotBlank() }
                    ?: "${layerType.displayLabel} #${parsedLayers.size + layerStack.size + 1}"

                val startTime = parseLongAttr(attr(attributes, "startTime", "start"))
                val endTime = parseLongAttr(attr(attributes, "endTime", "end"))
                val timeline = if (startTime != null && endTime != null && endTime >= startTime) {
                    TimelineRange(startTime, endTime)
                } else {
                    null
                }

                val isMaskAttr = attr(attributes, "mask", "isMask")?.equals("true", ignoreCase = true) == true
                val blend = attr(attributes, "blending", "blendMode")
                val isMaskBlend = blend?.contains("mask", ignoreCase = true) == true

                val builder = MutableLayerBuilder(
                    id = attr(attributes, "id"),
                    label = label,
                    type = layerType,
                    timeline = timeline,
                    parentId = attr(attributes, "parent"),
                    depth = layerDepth,
                    isHidden = attr(attributes, "hidden")?.equals("true", ignoreCase = true) == true,
                    isMask = isMaskAttr || isMaskBlend,
                    blendMode = blend,
                    elementDepth = currentDepth
                )
                layerStack.addLast(builder)

                if (tag == "embedscene" || tag == "group") {
                    insideEmbedSceneDepth++
                }
            } else if (layerStack.isNotEmpty()) {
                val currentLayer = layerStack.last()
                when {
                    tag in TRANSFORM_PROP_TAGS -> {
                        markTransformProperty(currentLayer, tag)
                        propertyNameStack.addLast(tag)
                    }
                    tag == "property" -> {
                        val propName = attr(attributes, "name", "type", "id").orEmpty()
                        if (propName.isNotBlank()) {
                            markTransformProperty(currentLayer, propName.lowercase())
                            propertyNameStack.addLast(propName)
                        }
                        if (effectStack.isNotEmpty()) {
                            effectStack.last().propertyCount++
                        }
                    }
                    tag == "effect" -> {
                        val effectId = attr(attributes, "id", "name") ?: "unknown.effect"
                        effectStack.addLast(
                            MutableEffectBuilder(
                                id = effectId,
                                displayName = formatEffectName(effectId),
                                elementDepth = currentDepth
                            )
                        )
                    }
                    tag == "mask" -> {
                        currentLayer.isMask = true
                    }
                    tag == "path" || tag == "vector" || tag == "shape_path" -> {
                        currentLayer.pathElementCount++
                        if (currentLayer.type == LayerType.SHAPE) {
                            currentLayer.type = LayerType.VECTOR
                        }
                    }
                    tag in KEYFRAME_TAGS -> {
                        val propName = propertyNameStack.lastOrNull()
                            ?: attr(attributes, "property", "name")
                            ?: "property"
                        val tVal = attr(attributes, "t", "time")?.toDoubleOrNull()
                        val rawVal = attr(attributes, "v", "value").orEmpty()
                        val easingRaw = attr(attributes, "e", "easing")
                        val easing = easingRaw?.takeIf { it.isNotBlank() }?.let {
                            EasingCurve(
                                rawExpression = it,
                                type = classifyEasing(it)
                            )
                        }
                        currentLayer.keyframes.add(
                            KeyframeInfo(
                                propertyName = propName,
                                timeValue = tVal,
                                rawValue = rawVal,
                                easing = easing
                            )
                        )
                    }
                }
            }
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val rawTag = (qName?.takeIf { it.isNotBlank() } ?: localName).orEmpty()
            val tag = rawTag.lowercase()

            if (effectStack.isNotEmpty() && effectStack.last().elementDepth == currentDepth) {
                val completedEffect = effectStack.removeLast()
                layerStack.lastOrNull()?.effects?.add(completedEffect.build())
            }

            if ((tag in TRANSFORM_PROP_TAGS || tag == "property") && propertyNameStack.isNotEmpty()) {
                propertyNameStack.removeLast()
            }

            if (layerStack.isNotEmpty() && layerStack.last().elementDepth == currentDepth) {
                val completedLayer = layerStack.removeLast().build()
                parsedLayers.add(completedLayer)
                if (tag == "embedscene" || tag == "group") {
                    insideEmbedSceneDepth = (insideEmbedSceneDepth - 1).coerceAtLeast(0)
                }
            }

            currentDepth--
        }

        fun buildResult(): XmlParseResult {
            if (!hasRecognizedStructure) {
                return XmlParseResult.Error(
                    reason = "Struktur Alight Motion tidak ditemukan",
                    detail = "Berkas XML tidak memuat elemen <scene> atau <project> Alight Motion."
                )
            }

            val maxLayerEndMs = parsedLayers.mapNotNull { it.timeline?.endMs }.maxOrNull()
            val effectiveDurationMs = declaredDurationMs ?: maxLayerEndMs
            val isDurationDerived = declaredDurationMs == null && maxLayerEndMs != null

            val canvasSize = if (canvasWidth != null && canvasHeight != null) {
                CanvasSize(canvasWidth!!, canvasHeight!!)
            } else {
                warnings.add("Dimensi canvas (width/height) tidak tercantum pada atribut scene.")
                null
            }

            if (effectiveDurationMs == null) {
                warnings.add("Durasi project tidak ditemukan pada atribut totalTime maupun timeline layer.")
            }

            if (parsedLayers.isEmpty()) {
                warnings.add("Scene tidak memiliki layer visual/audio yang terdeteksi.")
            }

            val totalKeyframes = parsedLayers.sumOf { it.keyframeCount }
            val totalEffects = parsedLayers.sumOf { it.effectCount }
            val totalEasings = parsedLayers.sumOf { layer -> layer.keyframes.count { it.easing != null } }

            val detectedTitle = projectTitle?.takeIf { it.isNotBlank() }

            return XmlParseResult.Success(
                project = MotionProject(
                    title = detectedTitle,
                    rootTagName = rootTagName ?: "scene",
                    canvasSize = canvasSize,
                    fps = fps,
                    durationMs = effectiveDurationMs,
                    isDurationDerived = isDurationDerived,
                    backgroundColorHex = bgColorHex,
                    layers = parsedLayers,
                    bookmarkCount = bookmarkCount,
                    totalKeyframes = totalKeyframes,
                    totalEffects = totalEffects,
                    totalEasings = totalEasings
                ),
                warnings = warnings
            )
        }
    }

    private fun readBoundedBytes(inputStream: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var totalRead = 0
        while (true) {
            val read = inputStream.read(buffer)
            if (read == -1) break
            totalRead += read
            if (totalRead > MAX_XML_BYTES) {
                throw FileTooLargeException()
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun looksLikeBinaryOrArchive(bytes: ByteArray): Boolean {
        if (bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            return true
        }
        val sampleSize = minOf(bytes.size, 512)
        for (i in 0 until sampleSize) {
            if (bytes[i] == 0.toByte()) return true
        }
        return false
    }

    private fun containsUnsafeDoctypeOrEntity(xml: String): Boolean {
        val headerSample = xml.take(4096).uppercase()
        return headerSample.contains("<!DOCTYPE") || headerSample.contains("<!ENTITY")
    }

    private fun attr(attributes: Attributes?, vararg names: String): String? {
        if (attributes == null) return null
        for (name in names) {
            val value = attributes.getValue(name)
            if (value != null) return value
        }
        return null
    }

    private fun parsePositiveInt(raw: String?): Int? {
        val value = raw?.trim()?.toDoubleOrNull()?.toInt() ?: return null
        return value.takeIf { it > 0 }
    }

    private fun parseLongAttr(raw: String?): Long? {
        val doubleVal = raw?.trim()?.toDoubleOrNull() ?: return null
        return doubleVal.roundToLong()
    }

    private fun parseDurationMs(raw: String?): Long? {
        val numeric = raw?.trim()?.toDoubleOrNull() ?: return null
        if (numeric < 0) return null
        return numeric.roundToLong()
    }

    private fun resolveLayerType(tag: String, attributes: Attributes?): LayerType {
        return when (tag) {
            "shape" -> {
                val shapeKind = attr(attributes, "s", "shape")?.lowercase().orEmpty()
                if (shapeKind.contains("path") || shapeKind.contains("vector")) {
                    LayerType.VECTOR
                } else {
                    LayerType.SHAPE
                }
            }
            "media", "image", "video" -> LayerType.MEDIA
            "text" -> LayerType.TEXT
            "audio" -> LayerType.AUDIO
            "nullobj", "null" -> LayerType.NULL_OBJECT
            "camera" -> LayerType.CAMERA
            "embedscene", "group" -> LayerType.EMBEDDED_SCENE
            "layer" -> {
                when (attr(attributes, "type")?.lowercase()) {
                    "shape" -> LayerType.SHAPE
                    "vector" -> LayerType.VECTOR
                    "media", "image", "video" -> LayerType.MEDIA
                    "text" -> LayerType.TEXT
                    "audio" -> LayerType.AUDIO
                    "null", "nullobj" -> LayerType.NULL_OBJECT
                    "camera" -> LayerType.CAMERA
                    else -> LayerType.UNKNOWN
                }
            }
            else -> LayerType.UNKNOWN
        }
    }

    private fun markTransformProperty(layer: MutableLayerBuilder, propName: String) {
        when {
            propName.contains("loc") || propName.contains("pos") -> layer.hasPosition = true
            propName.contains("scale") -> layer.hasScale = true
            propName.contains("rot") -> layer.hasRotation = true
            propName.contains("opac") || propName.contains("alpha") -> layer.hasOpacity = true
            propName.contains("pivot") || propName.contains("anchor") -> layer.hasPivot = true
        }
    }

    private fun classifyEasing(raw: String): EasingType {
        val normalized = raw.trim().lowercase()
        return when {
            normalized.contains("linear") -> EasingType.LINEAR
            normalized.contains("cubic") || normalized.contains("bezier") ||
                normalized.split(",", " ").count { it.toDoubleOrNull() != null } == 4 -> EasingType.CUBIC_BEZIER
            normalized.contains("step") || normalized.contains("hold") -> EasingType.STEP
            else -> EasingType.CUSTOM
        }
    }

    private fun formatEffectName(rawId: String): String {
        val clean = rawId.substringAfterLast('.').ifBlank { rawId }
        return clean.replaceFirstChar { it.uppercase() }
    }

    private class FileTooLargeException : Exception()

    private class UnrecognizedRootException(
        val rootTag: String,
        val lineNumber: Int?
    ) : SAXException("Unrecognized root: $rootTag")

    private class MutableLayerBuilder(
        val id: String?,
        val label: String,
        var type: LayerType,
        val timeline: TimelineRange?,
        val parentId: String?,
        val depth: Int,
        val isHidden: Boolean,
        var isMask: Boolean,
        val blendMode: String?,
        val elementDepth: Int
    ) {
        var hasPosition = false
        var hasScale = false
        var hasRotation = false
        var hasOpacity = false
        var hasPivot = false
        var pathElementCount = 0
        val keyframes = mutableListOf<KeyframeInfo>()
        val effects = mutableListOf<MotionEffect>()

        fun build(): MotionLayer = MotionLayer(
            id = id,
            label = label,
            type = type,
            timeline = timeline,
            parentId = parentId,
            depth = depth,
            isHidden = isHidden,
            isMask = isMask,
            blendMode = blendMode,
            transform = TransformSummary(
                hasPosition = hasPosition,
                hasScale = hasScale,
                hasRotation = hasRotation,
                hasOpacity = hasOpacity,
                hasPivot = hasPivot
            ),
            keyframes = keyframes.toList(),
            effects = effects.toList(),
            pathElementCount = pathElementCount
        )
    }

    private class MutableEffectBuilder(
        val id: String,
        val displayName: String,
        val elementDepth: Int
    ) {
        var propertyCount = 0

        fun build(): MotionEffect = MotionEffect(
            id = id,
            displayName = displayName,
            propertyCount = propertyCount
        )
    }
}
