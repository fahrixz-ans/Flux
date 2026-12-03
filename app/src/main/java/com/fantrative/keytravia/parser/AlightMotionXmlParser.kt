package com.fantrative.keytravia.parser

import com.fantrative.keytravia.effects.EffectRegistry
import com.fantrative.keytravia.model.CanvasSize
import com.fantrative.keytravia.model.CubicBezierControlPoints
import com.fantrative.keytravia.model.EasingType
import com.fantrative.keytravia.model.EffectParameter
import com.fantrative.keytravia.model.KeyframePropertyCategory
import com.fantrative.keytravia.model.LayerTransform
import com.fantrative.keytravia.model.LayerType
import com.fantrative.keytravia.model.MediaReference
import com.fantrative.keytravia.model.MediaReferenceStatus
import com.fantrative.keytravia.model.MediaType
import com.fantrative.keytravia.model.TimeUnitSource
import com.fantrative.keytravia.model.TransformSummary
import com.fantrative.keytravia.model.UnknownXmlNode
import com.fantrative.keytravia.model.Vector2D
import com.fantrative.keytravia.timeline.TimelineReconstructionEngine
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.Locator
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import javax.xml.parsers.SAXParserFactory
import kotlin.math.roundToLong

/**
 * Streaming Alight Motion XML parser using namespace-aware SAX parsing over a bounded BufferedInputStream.
 * Preserves layer order, transform properties, keyframes, effects, media references, raw attributes,
 * and unknown XML subtrees without loading the whole file into DOM memory.
 */
class AlightMotionXmlParser(
    private val reconstructionEngine: TimelineReconstructionEngine = TimelineReconstructionEngine(),
    private val maxXmlBytes: Long = DEFAULT_MAX_XML_BYTES
) {

    companion object {
        const val DEFAULT_MAX_XML_BYTES = 25L * 1024L * 1024L // 25 MB streaming safety cap
        private const val HEADER_PEEK_BYTES = 512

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
            "layer",
            "vector",
            "sprite",
            "adjustment"
        )
        private val KEYFRAME_TAGS = setOf("kf", "keyframe", "key")
        private val STRUCTURAL_CONTAINER_TAGS = setOf("transform", "resources", "assets")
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
            "anchor",
            "skew",
            "size"
        )
        private val KNOWN_EFFECT_CATEGORIES = mapOf(
            "gaussianblur" to "Blur",
            "boxblur" to "Blur",
            "motionblur" to "Blur",
            "directionalblur" to "Blur",
            "radialblur" to "Blur",
            "lensblur" to "Blur",
            "glow" to "Color & Light",
            "bloom" to "Color & Light",
            "exposure" to "Color & Light",
            "brightness" to "Color & Light",
            "contrast" to "Color & Light",
            "hue" to "Color & Light",
            "saturation" to "Color & Light",
            "vignette" to "Color & Light",
            "colorize" to "Color & Light",
            "channelmap" to "Color & Light",
            "rgb" to "Color & Light",
            "tiles" to "Distortion / Motion",
            "mirror" to "Distortion / Motion",
            "oscillate" to "Distortion / Motion",
            "swing" to "Distortion / Motion",
            "wave" to "Distortion / Motion",
            "turbulentdisplace" to "Distortion / Motion",
            "pinch" to "Distortion / Motion",
            "swirl" to "Distortion / Motion",
            "shake" to "Distortion / Motion",
            "fractalwarp" to "Distortion / Motion",
            "wipemask" to "Stylize",
            "stretch" to "Stylize",
            "gradient" to "Stylize",
            "stroke" to "Stylize",
            "border" to "Stylize",
            "shadow" to "Stylize",
            "dropshadow" to "Stylize",
            "textprogress" to "Text",
            "textspacing" to "Text"
        )
    }

    fun parse(inputStream: InputStream, fallbackTitle: String? = null): XmlParseResult {
        return when (val detailed = parseDetailed(inputStream, fallbackTitle)) {
            is DetailedXmlParseResult.Success -> XmlParseResult.Success(
                project = detailed.project,
                warnings = detailed.warnings
            )
            is DetailedXmlParseResult.Unsupported -> XmlParseResult.Error(
                reason = detailed.reason,
                detail = detailed.detail,
                lineNumber = detailed.lineNumber
            )
            is DetailedXmlParseResult.Error -> XmlParseResult.Error(
                reason = detailed.reason,
                detail = detailed.detail,
                lineNumber = detailed.lineNumber
            )
        }
    }

    fun parseDetailed(inputStream: InputStream, fallbackTitle: String? = null): DetailedXmlParseResult {
        val boundedStream = BoundedInputStream(inputStream, maxXmlBytes)
        val buffered = BufferedInputStream(boundedStream, 8192)

        return try {
            buffered.mark(HEADER_PEEK_BYTES)
            val headerBuffer = ByteArray(HEADER_PEEK_BYTES)
            val headerRead = readUpTo(buffered, headerBuffer)

            if (headerRead <= 0) {
                return DetailedXmlParseResult.Error(
                    reason = "File XML kosong",
                    detail = "Berkas yang dipilih tidak berisi data apa pun (0 byte)."
                )
            }

            val actualHeader = headerBuffer.copyOf(headerRead)
            if (looksLikeBinaryOrArchive(actualHeader)) {
                return DetailedXmlParseResult.Error(
                    reason = "Format berkas bukan XML teks",
                    detail = "Berkas terdeteksi sebagai data biner atau arsip terkompresi (misalnya .amproj ZIP). Pilih file .xml hasil export Alight Motion."
                )
            }

            val hasUtf8Bom = actualHeader.size >= 3 &&
                actualHeader[0] == 0xEF.toByte() &&
                actualHeader[1] == 0xBB.toByte() &&
                actualHeader[2] == 0xBF.toByte()

            val headerText = actualHeader.toString(Charsets.UTF_8)
                .removePrefix("\uFEFF")
                .trimStart()

            if (headerText.isBlank() || !headerText.startsWith("<")) {
                return DetailedXmlParseResult.Error(
                    reason = "Isi berkas bukan XML yang valid",
                    detail = "Berkas tidak diawali tag XML (<). Pastikan file merupakan export XML Alight Motion yang utuh."
                )
            }

            val upperHeader = headerText.uppercase()
            if (upperHeader.contains("<!DOCTYPE") || upperHeader.contains("<!ENTITY")) {
                return DetailedXmlParseResult.Error(
                    reason = "Deklarasi XML tidak diizinkan",
                    detail = "Parser menolak file yang memuat deklarasi DOCTYPE atau ENTITY eksternal demi keamanan."
                )
            }

            buffered.reset()
            if (hasUtf8Bom) {
                skipExactly(buffered, 3)
            }
            skipLeadingWhitespaceBytes(buffered)

            streamXml(buffered, fallbackTitle)
        } catch (e: FileSizeLimitExceededException) {
            DetailedXmlParseResult.Error(
                reason = "Ukuran file melebihi batas aman",
                detail = "Ukuran XML melebihi batas ${maxXmlBytes / (1024 * 1024)} MB yang diizinkan untuk analisis lokal."
            )
        } catch (e: IOException) {
            DetailedXmlParseResult.Error(
                reason = "Gagal membaca aliran berkas",
                detail = e.message ?: "Terjadi kesalahan I/O saat membaca file."
            )
        } catch (e: Exception) {
            DetailedXmlParseResult.Error(
                reason = "Gagal memproses XML",
                detail = e.message ?: "Terjadi galat tak terduga saat membaca berkas."
            )
        }
    }

    private fun streamXml(stream: InputStream, fallbackTitle: String?): DetailedXmlParseResult {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }

        val handler = AlightMotionSaxHandler(fallbackTitle)

        return try {
            val saxParser = factory.newSAXParser()
            saxParser.parse(InputSource(InputStreamReader(stream, Charsets.UTF_8)), handler)
            val rawProject = handler.buildRawProject()
                ?: return DetailedXmlParseResult.Error(
                    reason = "Struktur Alight Motion tidak ditemukan",
                    detail = "Berkas XML tidak memuat elemen <scene> atau <project> Alight Motion."
                )

            val reconstructed = reconstructionEngine.reconstruct(rawProject)
            DetailedXmlParseResult.Success(
                project = reconstructed.motionProject,
                timeline = reconstructed.timeline,
                warnings = reconstructed.timeline.warnings
            )
        } catch (e: UnrecognizedRootException) {
            DetailedXmlParseResult.Unsupported(
                rootTag = e.rootTag,
                reason = "Struktur XML bukan project Alight Motion",
                detail = "Tag root <${e.rootTag}> tidak dikenali. Project XML Alight Motion umumnya menggunakan root <scene> atau <project>.",
                lineNumber = e.lineNumber
            )
        } catch (e: SAXParseException) {
            DetailedXmlParseResult.Error(
                reason = "XML rusak atau tidak valid",
                detail = "Kesalahan struktur XML pada baris ${e.lineNumber}: ${e.message ?: "Tag tidak sesuai"}",
                lineNumber = e.lineNumber.takeIf { it > 0 }
            )
        } catch (e: FileSizeLimitExceededException) {
            DetailedXmlParseResult.Error(
                reason = "Ukuran file melebihi batas aman",
                detail = "Ukuran XML melebihi batas ${maxXmlBytes / (1024 * 1024)} MB yang diizinkan untuk analisis lokal."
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
        private var sourceAppVersion: String? = null
        private var formatVersion: String? = null
        private var sceneTimeUnit: String? = null
        private var canvasWidth: Int? = null
        private var canvasHeight: Int? = null
        private var fps: Int? = null
        private var declaredDurationSpec: ParsedTimeSpec? = null
        private var bgColorHex: String? = null
        private val sceneInfo = linkedMapOf<String, String>()
        private val bookmarkTimesMs = mutableListOf<Long>()
        private val sceneAssets = linkedMapOf<String, MediaReference>()
        private val sceneUnknownElements = mutableListOf<UnknownXmlNode>()

        private val parsedLayers = mutableListOf<RawParsedLayer>()
        private val parserWarnings = mutableListOf<String>()

        private val layerStack = ArrayDeque<MutableLayerBuilder>()
        private val effectStack = ArrayDeque<MutableEffectBuilder>()
        private val propertyStack = ArrayDeque<MutablePropertyContext>()
        private val unknownNodeStack = ArrayDeque<MutableUnknownNodeBuilder>()

        private var currentDepth = 0
        private var insideEmbedSceneDepth = 0
        private var insideResourcesBlock = false
        private var nextLayerZOrder = 0
        private var nextKeyframeOrder = 0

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
            val rawTag = resolveLocalTagName(localName, qName)
            val tag = rawTag.lowercase()

            if (unknownNodeStack.isNotEmpty()) {
                val attrsMap = linkedMapOf<String, String>()
                collectAttributes(attributes, attrsMap)
                unknownNodeStack.addLast(
                    MutableUnknownNodeBuilder(
                        tagName = rawTag,
                        attributes = attrsMap,
                        elementDepth = currentDepth
                    )
                )
                return
            }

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

            if (tag == "resources" || tag == "assets") {
                insideResourcesBlock = true
            }

            if (tag == "scene") {
                hasRecognizedStructure = true
                if (!primarySceneParsed && insideEmbedSceneDepth == 0) {
                    primarySceneParsed = true
                    projectTitle = attr(attributes, "title", "name") ?: fallbackTitle
                    sourceAppVersion = attr(attributes, "appVersion", "amVersion", "amver", "version") ?: sourceAppVersion
                    formatVersion = attr(attributes, "formatVersion", "xmlVersion") ?: formatVersion
                    sceneTimeUnit = attr(attributes, "timeUnit", "unit")
                    val w = parsePositiveInt(attr(attributes, "width", "w", "exportWidth"))
                    val h = parsePositiveInt(attr(attributes, "height", "h", "exportHeight"))
                    if (w != null && h != null) {
                        canvasWidth = w
                        canvasHeight = h
                    }
                    fps = parsePositiveInt(attr(attributes, "fps", "frameRate"))
                    val rawDur = attr(attributes, "totalTime", "duration")
                    if (rawDur != null) {
                        declaredDurationSpec = parseTimeSpec(rawDur, sceneTimeUnit, fps)
                    }
                    bgColorHex = attr(attributes, "bgcolor", "backgroundColor")
                    collectAttributes(attributes, sceneInfo)
                }
                return
            } else if (tag == "project" || tag == "amproj") {
                hasRecognizedStructure = true
                if (projectTitle.isNullOrBlank()) {
                    projectTitle = attr(attributes, "title", "name") ?: fallbackTitle
                }
                if (sourceAppVersion.isNullOrBlank()) {
                    sourceAppVersion = attr(attributes, "appVersion", "amVersion", "amver", "version")
                }
                if (formatVersion.isNullOrBlank()) {
                    formatVersion = attr(attributes, "formatVersion", "xmlVersion")
                }
                collectAttributes(attributes, sceneInfo)
                return
            }

            if (tag == "bookmark") {
                attr(attributes, "t", "time")?.let { rawBookmark ->
                    val bookmarkTime = parseTimeSpec(rawBookmark, sceneTimeUnit, fps)
                    bookmarkTime.ms?.let { bookmarkTimesMs.add(it) }
                }
                return
            }

            val isRootMediaPoolEntry = tag == "media" &&
                layerStack.isEmpty() &&
                attr(attributes, "startTime", "start", "endTime", "end", "inTime", "outTime", "id") == null &&
                attr(attributes, "uri", "src", "sig", "infoUpdated") != null

            if ((tag == "asset" || isRootMediaPoolEntry ||
                    (insideResourcesBlock && tag in setOf("media", "image", "video", "audio"))) &&
                layerStack.isEmpty()
            ) {
                val uriKey = attr(attributes, "uri", "src")
                val assetId = attr(attributes, "id", "assetId") ?: uriKey
                val ref = extractMediaReference(
                    attributes = attributes,
                    tag = tag,
                    layerId = assetId,
                    layerName = attr(attributes, "name", "label", "title", "filename"),
                    fallbackId = assetId ?: "asset_${sceneAssets.size + 1}"
                )
                if (ref != null) {
                    if (assetId != null) sceneAssets[assetId] = ref
                    if (!uriKey.isNullOrBlank()) sceneAssets[uriKey] = ref
                }
                return
            }

            val inLayerContainer = layerStack.isEmpty() || layerStack.last().type == LayerType.EMBEDDED_SCENE
            val isExplicitOrProbableLayer = !insideResourcesBlock && (
                tag in LAYER_TAGS ||
                    (inLayerContainer && tag !in STRUCTURAL_CONTAINER_TAGS && hasLayerTimingOrIdentity(attributes))
                )

            if (isExplicitOrProbableLayer) {
                startLayerElement(rawTag, tag, attributes)
            } else if (layerStack.isNotEmpty()) {
                val currentLayer = layerStack.last()
                handleLayerChildElement(rawTag, tag, attributes, currentLayer)
            } else if (tag !in STRUCTURAL_CONTAINER_TAGS) {
                val attrsMap = linkedMapOf<String, String>()
                collectAttributes(attributes, attrsMap)
                unknownNodeStack.addLast(
                    MutableUnknownNodeBuilder(
                        tagName = rawTag,
                        attributes = attrsMap,
                        elementDepth = currentDepth
                    )
                )
            }
        }

        private fun hasLayerTimingOrIdentity(attributes: Attributes?): Boolean {
            if (attributes == null) return false
            if (attr(attributes, "startTime", "start", "endTime", "end", "duration", "length") != null) {
                return true
            }
            val hasId = attr(attributes, "id") != null
            val hasLabel = attr(attributes, "label", "name", "title") != null
            return hasId && hasLabel
        }

        private fun startLayerElement(rawTag: String, tag: String, attributes: Attributes?) {
            val layerDepth = layerStack.size
            val zOrder = nextLayerZOrder++
            val (layerType, isUnknownType) = resolveLayerType(tag, attributes)
            val label = attr(attributes, "label", "name", "title")
                ?.takeIf { it.isNotBlank() }
                ?: "${layerType.displayLabel} #${zOrder + 1}"

            val explicitStart = attr(attributes, "startTime", "start")
            val rawStart = explicitStart ?: attr(attributes, "inTime")
            val rawEnd = attr(attributes, "endTime", "end", "outTime")
            val rawDur = attr(attributes, "duration", "length")
            val rawAudioTrim = attr(attributes, "trimStart", "audioOffset", "offset", "inPoint")
                ?: if (explicitStart != null) attr(attributes, "inTime") else null
            val layerUnit = attr(attributes, "timeUnit", "unit") ?: sceneTimeUnit

            val startSpec = rawStart?.let { parseTimeSpec(it, layerUnit, fps) }
            val endSpec = rawEnd?.let { parseTimeSpec(it, layerUnit, fps) }
            val durSpec = rawDur?.let { parseTimeSpec(it, layerUnit, fps) }
            val audioTrimSpec = rawAudioTrim?.let { parseTimeSpec(it, layerUnit, fps) }

            val missingAttrs = mutableListOf<String>()
            val invalidAttrs = mutableListOf<String>()

            if (startSpec != null && !startSpec.isValid) {
                invalidAttrs.add("startTime='$rawStart'")
            }
            if (endSpec != null && !endSpec.isValid) {
                invalidAttrs.add("endTime='$rawEnd'")
            }
            if (durSpec != null && !durSpec.isValid) {
                invalidAttrs.add("duration='$rawDur'")
            }
            if (startSpec == null && endSpec == null && durSpec == null) {
                missingAttrs.add("startTime/endTime")
            }
            if (isUnknownType) {
                parserWarnings.add("Tipe layer tidak dikenal (<$rawTag>) pada '$label'.")
            }

            val isHiddenAttr = attr(attributes, "hidden")?.equals("true", ignoreCase = true) == true
            val isVisibleAttr = attr(attributes, "visible")?.equals("false", ignoreCase = true) == true
            val isMaskAttr = attr(attributes, "mask", "isMask")?.equals("true", ignoreCase = true) == true
            val blend = attr(attributes, "blending", "blendMode")
            val isMaskBlend = blend?.contains("mask", ignoreCase = true) == true
            val layerOpacity = attr(attributes, "opacity", "alpha")?.let(::parseOpacityValue)

            val mediaRef = extractMediaReference(
                attributes = attributes,
                tag = tag,
                layerId = attr(attributes, "id"),
                layerName = label,
                fallbackId = "media_layer_${zOrder + 1}"
            )

            val rawAttrs = linkedMapOf<String, String>()
            collectAttributes(attributes, rawAttrs)

            val builder = MutableLayerBuilder(
                id = attr(attributes, "id"),
                zOrder = zOrder,
                label = label,
                type = layerType,
                rawTypeTag = rawTag,
                isUnknownType = isUnknownType,
                parentId = attr(attributes, "parent"),
                depth = layerDepth,
                startTimeSpec = startSpec,
                endTimeSpec = endSpec,
                durationSpec = durSpec,
                audioTrimOffsetSpec = audioTrimSpec,
                isVisible = !(isHiddenAttr || isVisibleAttr),
                isMask = isMaskAttr || isMaskBlend,
                blendMode = blend,
                initialOpacity = layerOpacity,
                mediaReference = mediaRef,
                missingAttributes = missingAttrs,
                invalidAttributes = invalidAttrs,
                rawAttributes = rawAttrs,
                elementDepth = currentDepth
            )

            parseInlineTransformAttributes(attributes, builder)
            layerStack.addLast(builder)

            if (tag == "embedscene" || tag == "group") {
                insideEmbedSceneDepth++
            }
        }

        private fun handleLayerChildElement(
            rawTag: String,
            tag: String,
            attributes: Attributes?,
            currentLayer: MutableLayerBuilder
        ) {
            when {
                tag in TRANSFORM_PROP_TAGS -> {
                    val rawVal = attr(attributes, "value", "v")
                    val activeEffect = effectStack.lastOrNull()
                    if (activeEffect != null) {
                        val rawAttrs = linkedMapOf<String, String>()
                        collectAttributes(attributes, rawAttrs)
                        val paramBuilder = MutableEffectParameterBuilder(
                            name = tag,
                            type = attr(attributes, "type"),
                            rawValue = rawVal,
                            rawAttributes = rawAttrs
                        )
                        activeEffect.parameters.add(paramBuilder)
                        propertyStack.addLast(
                            MutablePropertyContext(
                                name = tag,
                                category = KeyframePropertyCategory.EFFECT,
                                effectId = activeEffect.id,
                                effectParamBuilder = paramBuilder,
                                elementDepth = currentDepth
                            )
                        )
                    } else {
                        applyTransformProperty(currentLayer, tag, rawVal, attributes)
                        propertyStack.addLast(
                            MutablePropertyContext(
                                name = tag,
                                category = KeyframePropertyCategory.TRANSFORM,
                                effectId = null,
                                elementDepth = currentDepth
                            )
                        )
                    }
                }

                tag == "property" || tag == "param" -> {
                    val propName = attr(attributes, "name", "type", "id").orEmpty()
                    val propType = attr(attributes, "type")
                    val propVal = attr(attributes, "value", "v")
                    val activeEffect = effectStack.lastOrNull()
                    val rawAttrs = linkedMapOf<String, String>()
                    collectAttributes(attributes, rawAttrs)

                    if (activeEffect != null) {
                        val paramBuilder = MutableEffectParameterBuilder(
                            name = propName.ifBlank { "param_${activeEffect.parameters.size + 1}" },
                            type = propType,
                            rawValue = propVal,
                            rawAttributes = rawAttrs
                        )
                        activeEffect.parameters.add(paramBuilder)
                        propertyStack.addLast(
                            MutablePropertyContext(
                                name = paramBuilder.name,
                                category = KeyframePropertyCategory.EFFECT,
                                effectId = activeEffect.id,
                                effectParamBuilder = paramBuilder,
                                elementDepth = currentDepth
                            )
                        )
                    } else if (propName.isNotBlank()) {
                        val lowerName = propName.lowercase()
                        if (lowerName in setOf("src", "uri", "media", "mediauri", "audio", "source", "path", "file")) {
                            updateLayerMediaFromChild(currentLayer, propVal, attributes, tag)
                        } else {
                            applyTransformProperty(currentLayer, lowerName, propVal, attributes)
                        }
                        propertyStack.addLast(
                            MutablePropertyContext(
                                name = propName,
                                category = KeyframePropertyCategory.TRANSFORM,
                                effectId = null,
                                elementDepth = currentDepth
                            )
                        )
                    } else {
                        unknownNodeStack.addLast(
                            MutableUnknownNodeBuilder(
                                tagName = rawTag,
                                attributes = rawAttrs,
                                elementDepth = currentDepth
                            )
                        )
                    }
                }

                tag == "effect" -> {
                    val effectId = attr(attributes, "id", "name") ?: "unknown.effect"
                    val explicitName = attr(attributes, "label", "name")
                    val explicitCategory = attr(attributes, "category")
                    val enabled = attr(attributes, "enabled")?.equals("false", ignoreCase = true) != true
                    val catalogCategory = resolveEffectCategory(effectId)
                    val isKnown = catalogCategory != null
                    val rawAttrs = linkedMapOf<String, String>()
                    collectAttributes(attributes, rawAttrs)
                    effectStack.addLast(
                        MutableEffectBuilder(
                            id = effectId,
                            displayName = explicitName?.takeIf { it.isNotBlank() } ?: formatEffectName(effectId),
                            category = explicitCategory ?: catalogCategory,
                            isKnownEffect = isKnown,
                            isEnabled = enabled,
                            orderIndex = currentLayer.effects.size,
                            rawAttributes = rawAttrs,
                            elementDepth = currentDepth
                        )
                    )
                }

                tag == "fillcolor" -> {
                    val cVal = attr(attributes, "value", "color")
                    if (!cVal.isNullOrBlank()) {
                        currentLayer.extraTransformProperties["fillColor"] = cVal
                    }
                    propertyStack.addLast(
                        MutablePropertyContext(
                            name = "fillColor",
                            category = KeyframePropertyCategory.TRANSFORM,
                            effectId = null,
                            elementDepth = currentDepth
                        )
                    )
                }

                tag == "gradient" -> {
                    attr(attributes, "type")?.let { currentLayer.extraTransformProperties["gradientType"] = it }
                    attr(attributes, "startColor")?.let { currentLayer.extraTransformProperties["gradientStartColor"] = it }
                    attr(attributes, "endColor")?.let { currentLayer.extraTransformProperties["gradientEndColor"] = it }
                    attr(attributes, "start")?.let { currentLayer.extraTransformProperties["gradientStart"] = it }
                    attr(attributes, "end")?.let { currentLayer.extraTransformProperties["gradientEnd"] = it }
                }

                tag == "stroke" -> {
                    attr(attributes, "color", "value")?.let { currentLayer.extraTransformProperties["strokeColor"] = it }
                    attr(attributes, "size", "width", "strokeWidth")?.let { currentLayer.extraTransformProperties["strokeWidth"] = it }
                }

                tag == "gain" -> {
                    val gVal = attr(attributes, "value")
                    if (!gVal.isNullOrBlank()) {
                        currentLayer.extraTransformProperties["gain"] = gVal
                    }
                    propertyStack.addLast(
                        MutablePropertyContext(
                            name = "gain",
                            category = KeyframePropertyCategory.OTHER,
                            effectId = null,
                            elementDepth = currentDepth
                        )
                    )
                }

                tag == "content" -> {
                    val rawAttrs = linkedMapOf<String, String>()
                    collectAttributes(attributes, rawAttrs)
                    unknownNodeStack.addLast(
                        MutableUnknownNodeBuilder(
                            tagName = rawTag,
                            attributes = rawAttrs,
                            elementDepth = currentDepth
                        )
                    )
                }

                tag in setOf("source", "asset", "mediaref", "fillimage") -> {
                    updateLayerMediaFromChild(currentLayer, attr(attributes, "src", "uri", "path", "ref", "value"), attributes, tag)
                }

                tag == "mask" -> {
                    currentLayer.isMask = true
                }

                tag == "path" || tag == "vector" || tag == "shape_path" -> {
                    currentLayer.pathElementCount++
                    attr(attributes, "d", "path", "data")?.let {
                        currentLayer.extraTransformProperties["pathData"] = it
                    }
                    if (currentLayer.type == LayerType.SHAPE) {
                        currentLayer.type = LayerType.VECTOR
                    }
                }

                tag in KEYFRAME_TAGS -> {
                    val activeProp = propertyStack.lastOrNull()
                    val propName = activeProp?.name
                        ?: attr(attributes, "property", "name")
                        ?: "property"
                    val category = activeProp?.category
                        ?: if (effectStack.isNotEmpty()) KeyframePropertyCategory.EFFECT else KeyframePropertyCategory.OTHER
                    val rawTime = attr(attributes, "t", "time", "timeMs")
                    val parsedTime = rawTime?.let { parseKeyframeTime(it, attr(attributes, "unit")) }
                    val rawVal = attr(attributes, "v", "value").orEmpty()
                    val easingRaw = attr(attributes, "e", "easing", "interpolation")
                    val (easingType, bezier) = parseEasing(easingRaw)

                    val kf = RawParsedKeyframe(
                        orderIndex = nextKeyframeOrder++,
                        propertyName = propName,
                        category = category,
                        effectId = activeProp?.effectId ?: effectStack.lastOrNull()?.id,
                        rawTime = rawTime,
                        rawTimeNumeric = parsedTime?.first,
                        timeUnit = parsedTime?.second ?: TimeUnitSource.UNKNOWN,
                        rawValue = rawVal,
                        numericValues = parseNumericList(rawVal),
                        easingType = easingType,
                        rawEasing = easingRaw?.takeIf { it.isNotBlank() },
                        cubicBezier = bezier
                    )

                    currentLayer.keyframes.add(kf)
                    effectStack.lastOrNull()?.keyframes?.add(kf)
                    activeProp?.effectParamBuilder?.keyframes?.add(kf)
                }

                tag in STRUCTURAL_CONTAINER_TAGS -> Unit

                else -> {
                    val rawAttrs = linkedMapOf<String, String>()
                    collectAttributes(attributes, rawAttrs)
                    unknownNodeStack.addLast(
                        MutableUnknownNodeBuilder(
                            tagName = rawTag,
                            attributes = rawAttrs,
                            elementDepth = currentDepth
                        )
                    )
                }
            }
        }

        override fun characters(ch: CharArray?, start: Int, length: Int) {
            if (ch == null || length <= 0) return
            val currentUnknown = unknownNodeStack.lastOrNull() ?: return
            currentUnknown.textBuffer.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val rawTag = resolveLocalTagName(localName, qName)
            val tag = rawTag.lowercase()

            if (unknownNodeStack.isNotEmpty() && unknownNodeStack.last().elementDepth == currentDepth) {
                val completedUnknown = unknownNodeStack.removeLast().build()
                val parentUnknown = unknownNodeStack.lastOrNull()
                if (parentUnknown != null) {
                    parentUnknown.children.add(completedUnknown)
                } else {
                    val activeEffect = effectStack.lastOrNull()
                    val activeLayer = layerStack.lastOrNull()
                    if (activeLayer != null && tag == "content" && !completedUnknown.textContent.isNullOrBlank()) {
                        activeLayer.extraTransformProperties["text"] = completedUnknown.textContent
                    }
                    when {
                        activeEffect != null -> activeEffect.unknownChildren.add(completedUnknown)
                        activeLayer != null -> activeLayer.unknownChildren.add(completedUnknown)
                        else -> sceneUnknownElements.add(completedUnknown)
                    }
                }
                currentDepth--
                return
            }

            if (tag == "resources" || tag == "assets") {
                insideResourcesBlock = false
            }

            if (propertyStack.isNotEmpty() && propertyStack.last().elementDepth == currentDepth) {
                propertyStack.removeLast()
            }

            if (effectStack.isNotEmpty() && effectStack.last().elementDepth == currentDepth) {
                val completedEffect = effectStack.removeLast()
                layerStack.lastOrNull()?.effects?.add(completedEffect.build())
            }

            if (layerStack.isNotEmpty() && layerStack.last().elementDepth == currentDepth) {
                val completedLayer = layerStack.removeLast().build(sceneAssets)
                parsedLayers.add(completedLayer)
                if (tag == "embedscene" || tag == "group") {
                    insideEmbedSceneDepth = (insideEmbedSceneDepth - 1).coerceAtLeast(0)
                }
            }

            currentDepth--
        }

        fun buildRawProject(): RawParsedProject? {
            if (!hasRecognizedStructure) return null

            val canvasSize = if (canvasWidth != null && canvasHeight != null) {
                CanvasSize(canvasWidth!!, canvasHeight!!)
            } else {
                null
            }

            return RawParsedProject(
                title = projectTitle?.takeIf { it.isNotBlank() },
                rootTagName = rootTagName ?: "scene",
                sourceAppVersion = sourceAppVersion,
                formatVersion = formatVersion,
                canvasSize = canvasSize,
                fps = fps,
                declaredDurationSpec = declaredDurationSpec,
                backgroundColorHex = bgColorHex,
                sceneInfo = sceneInfo.toMap(),
                layers = parsedLayers.sortedBy { it.zOrder },
                sceneAssets = sceneAssets.toMap(),
                bookmarkTimesMs = bookmarkTimesMs.toList(),
                unknownElements = sceneUnknownElements.toList(),
                warnings = parserWarnings.toList()
            )
        }
    }

    private fun resolveLocalTagName(localName: String?, qName: String?): String {
        val cleanLocal = localName?.trim().orEmpty()
        if (cleanLocal.isNotEmpty()) return cleanLocal
        val cleanQ = qName?.trim().orEmpty()
        return cleanQ.substringAfter(':')
    }

    private fun attr(attributes: Attributes?, vararg names: String): String? {
        if (attributes == null) return null
        for (target in names) {
            val direct = attributes.getValue(target)
            if (direct != null) return direct
            for (i in 0 until attributes.length) {
                val qName = attributes.getQName(i).orEmpty()
                if (qName == "xmlns" || qName.startsWith("xmlns:")) continue
                val local = attributes.getLocalName(i).takeIf { !it.isNullOrBlank() }
                    ?: qName.substringAfter(':')
                if (local.equals(target, ignoreCase = true)) {
                    return attributes.getValue(i)
                }
            }
        }
        return null
    }

    private fun collectAttributes(attributes: Attributes?, target: MutableMap<String, String>) {
        if (attributes == null) return
        for (i in 0 until attributes.length) {
            val qName = attributes.getQName(i).orEmpty()
            if (qName == "xmlns" || qName.startsWith("xmlns:")) continue
            val local = attributes.getLocalName(i).takeIf { !it.isNullOrBlank() }
                ?: qName.substringAfter(':')
            val value = attributes.getValue(i)
            if (local.isNotBlank() && value != null) {
                target[local] = value
            }
        }
    }

    private fun parseTimeSpec(raw: String, explicitUnit: String?, fps: Int?): ParsedTimeSpec {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ParsedTimeSpec(null, raw, null, TimeUnitSource.UNKNOWN, isValid = false)
        }

        val lower = trimmed.lowercase()
        val unitFromSuffix: Pair<String, TimeUnitSource>? = when {
            lower.endsWith("ms") -> lower.removeSuffix("ms").trim() to TimeUnitSource.MILLISECONDS
            lower.endsWith("us") -> lower.removeSuffix("us").trim() to TimeUnitSource.MICROSECONDS
            lower.endsWith("sec") -> lower.removeSuffix("sec").trim() to TimeUnitSource.SECONDS
            lower.endsWith("s") -> lower.removeSuffix("s").trim() to TimeUnitSource.SECONDS
            lower.endsWith("f") -> lower.removeSuffix("f").trim() to TimeUnitSource.FRAMES
            else -> null
        }

        val numStr = unitFromSuffix?.first ?: lower
        val numeric = numStr.toDoubleOrNull()
            ?: return ParsedTimeSpec(null, raw, null, TimeUnitSource.UNKNOWN, isValid = false)

        if (numeric < 0.0 || numeric.isNaN() || numeric.isInfinite()) {
            return ParsedTimeSpec(null, raw, numeric, TimeUnitSource.UNKNOWN, isValid = false)
        }

        val detectedUnit = unitFromSuffix?.second ?: when (explicitUnit?.trim()?.lowercase()) {
            "s", "sec", "second", "seconds" -> TimeUnitSource.SECONDS
            "us", "micro", "microseconds" -> TimeUnitSource.MICROSECONDS
            "f", "frame", "frames" -> TimeUnitSource.FRAMES
            else -> TimeUnitSource.MILLISECONDS
        }

        val ms = when (detectedUnit) {
            TimeUnitSource.MILLISECONDS -> numeric.roundToLong()
            TimeUnitSource.SECONDS -> (numeric * 1000.0).roundToLong()
            TimeUnitSource.MICROSECONDS -> (numeric / 1000.0).roundToLong()
            TimeUnitSource.FRAMES -> if (fps != null && fps > 0) ((numeric * 1000.0) / fps).roundToLong() else null
            TimeUnitSource.NORMALIZED_LAYER_PROGRESS, TimeUnitSource.UNKNOWN -> null
        }

        return ParsedTimeSpec(
            ms = ms,
            rawValue = raw,
            numericValue = numeric,
            unit = detectedUnit,
            isValid = ms != null
        )
    }

    private fun parseKeyframeTime(raw: String, unitAttr: String?): Pair<Double, TimeUnitSource>? {
        val lower = raw.trim().lowercase()
        if (lower.isEmpty()) return null

        return when {
            lower.endsWith("ms") -> {
                val n = lower.removeSuffix("ms").trim().toDoubleOrNull() ?: return null
                n to TimeUnitSource.MILLISECONDS
            }
            lower.endsWith("us") -> {
                val n = lower.removeSuffix("us").trim().toDoubleOrNull() ?: return null
                n to TimeUnitSource.MICROSECONDS
            }
            lower.endsWith("sec") || lower.endsWith("s") -> {
                val stripped = lower.removeSuffix("sec").removeSuffix("s").trim()
                val n = stripped.toDoubleOrNull() ?: return null
                n to TimeUnitSource.SECONDS
            }
            else -> {
                val n = lower.toDoubleOrNull() ?: return null
                val unit = when (unitAttr?.trim()?.lowercase()) {
                    "ms", "milliseconds" -> TimeUnitSource.MILLISECONDS
                    "s", "sec", "seconds" -> TimeUnitSource.SECONDS
                    "us", "microseconds" -> TimeUnitSource.MICROSECONDS
                    else -> if (n in 0.0..1.0) TimeUnitSource.NORMALIZED_LAYER_PROGRESS else TimeUnitSource.MILLISECONDS
                }
                n to unit
            }
        }
    }

    private fun parseInlineTransformAttributes(attributes: Attributes?, builder: MutableLayerBuilder) {
        val x = attr(attributes, "x")?.toDoubleOrNull()
        val y = attr(attributes, "y")?.toDoubleOrNull()
        if (x != null && y != null) {
            builder.position = Vector2D(x, y)
            builder.hasPosition = true
        }
        val rot = attr(attributes, "rotation", "rot")?.toDoubleOrNull()
        if (rot != null) {
            builder.rotationDegrees = rot
            builder.hasRotation = true
        }
        val scaleAttr = attr(attributes, "scale")
        if (scaleAttr != null) {
            applyTransformProperty(builder, "scale", scaleAttr, null)
        }
    }

    private fun applyTransformProperty(
        layer: MutableLayerBuilder,
        propName: String,
        rawVal: String?,
        attributes: Attributes?
    ) {
        val nums = parseNumericList(rawVal)
        val attrX = attr(attributes, "x")?.toDoubleOrNull()
        val attrY = attr(attributes, "y")?.toDoubleOrNull()
        val attrZ = attr(attributes, "z")?.toDoubleOrNull()

        when {
            propName.contains("loc") || propName.contains("pos") -> {
                layer.hasPosition = true
                if (nums.size >= 2) {
                    layer.position = Vector2D(nums[0], nums[1])
                    if (nums.size >= 3) layer.positionZ = nums[2]
                } else if (attrX != null && attrY != null) {
                    layer.position = Vector2D(attrX, attrY)
                    if (attrZ != null) layer.positionZ = attrZ
                }
            }
            propName.contains("scale") -> {
                layer.hasScale = true
                if (nums.size >= 2) {
                    layer.scale = Vector2D(nums[0], nums[1])
                } else if (nums.size == 1) {
                    layer.scale = Vector2D(nums[0], nums[0])
                } else if (attrX != null && attrY != null) {
                    layer.scale = Vector2D(attrX, attrY)
                }
            }
            propName.contains("rot") -> {
                layer.hasRotation = true
                nums.firstOrNull()?.let { layer.rotationDegrees = it }
            }
            propName.contains("pivot") || propName.contains("anchor") -> {
                layer.hasPivot = true
                if (nums.size >= 2) {
                    layer.anchorPivot = Vector2D(nums[0], nums[1])
                } else if (attrX != null && attrY != null) {
                    layer.anchorPivot = Vector2D(attrX, attrY)
                }
            }
            propName.contains("opac") || propName.contains("alpha") -> {
                layer.hasOpacity = true
                parseOpacityValue(rawVal)?.let { layer.opacity = it }
            }
            else -> {
                if (!rawVal.isNullOrBlank()) {
                    layer.extraTransformProperties[propName] = rawVal
                }
            }
        }
    }

    private fun parseOpacityValue(raw: String?): Double? {
        val trimmed = raw?.trim() ?: return null
        return if (trimmed.endsWith("%")) {
            trimmed.removeSuffix("%").trim().toDoubleOrNull()?.div(100.0)
        } else {
            trimmed.toDoubleOrNull()
        }
    }

    private fun extractMediaReference(
        attributes: Attributes?,
        tag: String,
        layerId: String?,
        layerName: String?,
        fallbackId: String
    ): MediaReference? {
        val uriOrPath = attr(
            attributes,
            "fillImage", "src", "uri", "mediaUri", "path", "source", "file", "filePath", "asset", "ref", "res"
        )?.takeIf { it.isNotBlank() }
        val explicitFileName = attr(attributes, "fileName", "filename", "mediaName")?.takeIf { it.isNotBlank() }
        val mimeType = attr(attributes, "mimeType", "mime", "type")?.takeIf { it.contains('/') }
        val rawType = attr(attributes, "mediaType", "type", "fillType")?.lowercase()
        val isEmbedded = attr(attributes, "embedded")?.equals("true", ignoreCase = true) == true ||
            uriOrPath?.startsWith("data:", ignoreCase = true) == true

        val isMediaLayer = tag in setOf("media", "image", "video", "audio", "asset") ||
            (tag == "shape" && attr(attributes, "fillType")?.equals("media", ignoreCase = true) == true)
        if (!isMediaLayer && uriOrPath == null && explicitFileName == null) {
            return null
        }

        val resolvedFileName = explicitFileName ?: uriOrPath?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.substringAfterLast(':')
            ?.takeIf { it.isNotBlank() }

        val mediaType = inferMediaType(tag, rawType, mimeType, uriOrPath ?: resolvedFileName)
        val status = when {
            isEmbedded -> MediaReferenceStatus.EMBEDDED
            uriOrPath != null -> MediaReferenceStatus.REFERENCED
            explicitFileName != null -> MediaReferenceStatus.UNRESOLVED
            else -> MediaReferenceStatus.MISSING
        }
        val detail = when (status) {
            MediaReferenceStatus.REFERENCED -> "Referensi sumber terbaca dari XML (belum diverifikasi ketersediaan file)."
            MediaReferenceStatus.EMBEDDED -> "Aset media tertanam atau berbasis skema internal."
            MediaReferenceStatus.UNRESOLVED -> "Nama file tersedia, tetapi path/URI sumber tidak tercantum."
            MediaReferenceStatus.MISSING -> "Layer media/audio tidak mencantumkan URI atau path sumber pada XML."
        }

        return MediaReference(
            id = attr(attributes, "mediaId", "assetId", "id") ?: fallbackId,
            layerId = layerId,
            layerName = layerName,
            mediaType = mediaType,
            sourceUriOrPath = uriOrPath,
            fileName = resolvedFileName,
            mimeType = mimeType,
            status = status,
            statusDetail = detail
        )
    }

    private fun updateLayerMediaFromChild(
        layer: MutableLayerBuilder,
        directValue: String?,
        attributes: Attributes?,
        tag: String
    ) {
        val candidateUri = directValue?.takeIf { it.isNotBlank() }
            ?: attr(attributes, "src", "uri", "path", "ref", "file", "asset")
            ?: return
        val existing = layer.mediaReference
        val fileName = attr(attributes, "fileName", "filename")
            ?: candidateUri.substringAfterLast('/').substringAfterLast('\\').substringAfterLast(':')
                .takeIf { it.isNotBlank() }
        val inferredType = inferMediaType(tag, attr(attributes, "type"), attr(attributes, "mimeType"), candidateUri)
        layer.mediaReference = MediaReference(
            id = existing?.id ?: attr(attributes, "id", "ref") ?: "media_layer_${layer.zOrder + 1}",
            layerId = layer.id,
            layerName = layer.label,
            mediaType = if (inferredType != MediaType.UNKNOWN) inferredType else (existing?.mediaType ?: MediaType.UNKNOWN),
            sourceUriOrPath = candidateUri,
            fileName = fileName ?: existing?.fileName,
            mimeType = attr(attributes, "mimeType") ?: existing?.mimeType,
            status = if (candidateUri.startsWith("data:", ignoreCase = true)) {
                MediaReferenceStatus.EMBEDDED
            } else {
                MediaReferenceStatus.REFERENCED
            },
            statusDetail = "Referensi media diambil dari elemen <$tag>."
        )
    }

    private fun inferMediaType(tag: String, rawType: String?, mime: String?, path: String?): MediaType {
        val combined = listOfNotNull(tag, rawType, mime, path).joinToString(" ").lowercase()
        return when {
            tag == "audio" || combined.contains("audio/") ||
                combined.endsWith(".mp3") || combined.endsWith(".wav") ||
                combined.endsWith(".aac") || combined.endsWith(".m4a") || combined.endsWith(".ogg") -> MediaType.AUDIO
            tag == "video" || combined.contains("video/") ||
                combined.endsWith(".mp4") || combined.endsWith(".mov") ||
                combined.endsWith(".mkv") || combined.endsWith(".webm") -> MediaType.VIDEO
            tag == "image" || combined.contains("image/") ||
                combined.endsWith(".png") || combined.endsWith(".jpg") ||
                combined.endsWith(".jpeg") || combined.endsWith(".webp") -> MediaType.IMAGE
            combined.contains("vector") || combined.endsWith(".svg") -> MediaType.VECTOR
            combined.contains("font") || combined.endsWith(".ttf") || combined.endsWith(".otf") -> MediaType.FONT
            else -> MediaType.UNKNOWN
        }
    }

    private fun parseNumericList(raw: String?): List<Double> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.trim()
            .split(",", " ", ";")
            .mapNotNull { token -> token.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull() }
    }

    private fun parseEasing(raw: String?): Pair<EasingType?, CubicBezierControlPoints?> {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null to null
        val lower = trimmed.lowercase()

        val bezierNumbers = trimmed
            .replace("cubicBezier", "", ignoreCase = true)
            .replace("cubic-bezier", "", ignoreCase = true)
            .replace("bezier", "", ignoreCase = true)
            .replace("(", " ")
            .replace(")", " ")
            .split(",", " ")
            .mapNotNull { it.trim().takeIf { t -> t.isNotEmpty() }?.toDoubleOrNull() }

        val bezier = if (bezierNumbers.size == 4) {
            CubicBezierControlPoints(
                x1 = bezierNumbers[0],
                y1 = bezierNumbers[1],
                x2 = bezierNumbers[2],
                y2 = bezierNumbers[3]
            )
        } else null

        val type = when {
            lower.contains("linear") -> EasingType.LINEAR
            bezier != null || lower.contains("cubic") || lower.contains("bezier") -> EasingType.CUBIC_BEZIER
            lower.contains("step") || lower.contains("hold") -> EasingType.STEP
            lower.contains("reverse") && lower.contains("elastic") -> EasingType.REVERSE_ELASTIC
            lower.contains("elastic") -> EasingType.ELASTIC
            lower.contains("bounce") -> EasingType.BOUNCE
            lower.contains("cyclic") || lower.contains("osc") -> EasingType.CYCLIC
            lower.contains("random") -> EasingType.RANDOM
            else -> EasingType.CUSTOM
        }
        return type to bezier
    }

    private fun resolveEffectCategory(effectId: String): String? {
        EffectRegistry.resolveCategoryLabel(effectId)?.let { return it }
        val clean = effectId.substringAfterLast('.').lowercase().replace("_", "").replace("-", "")
        KNOWN_EFFECT_CATEGORIES.entries.firstOrNull { (key, _) ->
            clean.contains(key)
        }?.let { return it.value }
        return null
    }

    private fun formatEffectName(rawId: String): String {
        val clean = rawId.substringAfterLast('.').ifBlank { rawId }
        return clean.replaceFirstChar { it.uppercase() }
    }

    private fun resolveLayerType(tag: String, attributes: Attributes?): Pair<LayerType, Boolean> {
        return when (tag) {
            "shape" -> {
                val shapeKind = attr(attributes, "s", "shape")?.lowercase().orEmpty()
                if (shapeKind.contains("path") || shapeKind.contains("vector")) {
                    LayerType.VECTOR to false
                } else {
                    LayerType.SHAPE to false
                }
            }
            "vector" -> LayerType.VECTOR to false
            "media", "image", "video" -> LayerType.MEDIA to false
            "text" -> LayerType.TEXT to false
            "audio" -> LayerType.AUDIO to false
            "nullobj", "null" -> LayerType.NULL_OBJECT to false
            "camera" -> LayerType.CAMERA to false
            "embedscene", "group" -> LayerType.EMBEDDED_SCENE to false
            "layer" -> {
                when (attr(attributes, "type")?.lowercase()) {
                    "shape" -> LayerType.SHAPE to false
                    "vector" -> LayerType.VECTOR to false
                    "media", "image", "video" -> LayerType.MEDIA to false
                    "text" -> LayerType.TEXT to false
                    "audio" -> LayerType.AUDIO to false
                    "null", "nullobj" -> LayerType.NULL_OBJECT to false
                    "camera" -> LayerType.CAMERA to false
                    "embedscene", "group" -> LayerType.EMBEDDED_SCENE to false
                    else -> LayerType.UNKNOWN to true
                }
            }
            else -> LayerType.UNKNOWN to true
        }
    }

    private fun parsePositiveInt(raw: String?): Int? {
        val value = raw?.trim()?.toDoubleOrNull()?.toInt() ?: return null
        return value.takeIf { it > 0 }
    }

    private fun readUpTo(stream: InputStream, target: ByteArray): Int {
        var total = 0
        while (total < target.size) {
            val read = stream.read(target, total, target.size - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    private fun skipExactly(stream: InputStream, count: Int) {
        var remaining = count
        while (remaining > 0) {
            if (stream.read() == -1) break
            remaining--
        }
    }

    private fun skipLeadingWhitespaceBytes(stream: BufferedInputStream) {
        while (true) {
            stream.mark(1)
            val b = stream.read()
            if (b == -1) break
            if (b != ' '.code && b != '\t'.code && b != '\n'.code && b != '\r'.code) {
                stream.reset()
                break
            }
        }
    }

    private fun looksLikeBinaryOrArchive(bytes: ByteArray): Boolean {
        if (bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            return true
        }
        for (byte in bytes) {
            if (byte == 0.toByte()) return true
        }
        return false
    }

    private class FileSizeLimitExceededException : IOException("XML exceeds max byte cap")

    private class UnrecognizedRootException(
        val rootTag: String,
        val lineNumber: Int?
    ) : SAXException("Unrecognized root: $rootTag")

    private class BoundedInputStream(
        inputStream: InputStream,
        private val maxBytes: Long
    ) : FilterInputStream(inputStream) {
        private var bytesRead: Long = 0L

        override fun read(): Int {
            val b = super.read()
            if (b != -1) {
                bytesRead++
                if (bytesRead > maxBytes) throw FileSizeLimitExceededException()
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val count = super.read(b, off, len)
            if (count > 0) {
                bytesRead += count
                if (bytesRead > maxBytes) throw FileSizeLimitExceededException()
            }
            return count
        }
    }

    private class MutableUnknownNodeBuilder(
        val tagName: String,
        val attributes: Map<String, String>,
        val elementDepth: Int
    ) {
        val textBuffer = StringBuilder()
        val children = mutableListOf<UnknownXmlNode>()

        fun build(): UnknownXmlNode {
            val cleanText = textBuffer.toString().trim().takeIf { it.isNotEmpty() }
            val builtChildren = children.toList()
            val fragment = buildFragment(tagName, attributes, cleanText, builtChildren)
            return UnknownXmlNode(
                tagName = tagName,
                attributes = attributes,
                textContent = cleanText,
                children = builtChildren,
                rawFragment = fragment
            )
        }

        private fun buildFragment(
            tag: String,
            attrs: Map<String, String>,
            text: String?,
            childNodes: List<UnknownXmlNode>
        ): String {
            val attrPart = if (attrs.isEmpty()) {
                ""
            } else {
                attrs.entries.joinToString("") { (k, v) -> " $k=\"${v.replace("\"", "&quot;")}\"" }
            }
            if (text == null && childNodes.isEmpty()) {
                return "<$tag$attrPart />"
            }
            val inner = buildString {
                if (text != null) append(text)
                childNodes.forEach { child ->
                    append(child.rawFragment ?: "<${child.tagName} />")
                }
            }
            return "<$tag$attrPart>$inner</$tag>"
        }
    }

    private class MutablePropertyContext(
        val name: String,
        val category: KeyframePropertyCategory,
        val effectId: String?,
        val effectParamBuilder: MutableEffectParameterBuilder? = null,
        val elementDepth: Int
    )

    private class MutableEffectParameterBuilder(
        val name: String,
        val type: String?,
        val rawValue: String?,
        val rawAttributes: Map<String, String> = emptyMap()
    ) {
        val keyframes = mutableListOf<RawParsedKeyframe>()

        fun build(): EffectParameter = EffectParameter(
            name = name,
            type = type,
            rawValue = rawValue,
            keyframes = keyframes.mapIndexed { idx, kf ->
                com.fantrative.keytravia.model.TimelineKeyframe(
                    id = "eff_kf_${name}_$idx",
                    orderIndex = kf.orderIndex,
                    propertyName = kf.propertyName,
                    propertyCategory = kf.category,
                    effectId = kf.effectId,
                    rawTime = kf.rawTime,
                    rawTimeNumeric = kf.rawTimeNumeric,
                    timeUnit = kf.timeUnit,
                    rawValue = kf.rawValue,
                    numericValues = kf.numericValues,
                    easingType = kf.easingType,
                    rawEasing = kf.rawEasing,
                    cubicBezier = kf.cubicBezier
                )
            },
            rawAttributes = rawAttributes
        )
    }

    private class MutableEffectBuilder(
        val id: String,
        val displayName: String,
        val category: String?,
        val isKnownEffect: Boolean,
        val isEnabled: Boolean,
        val orderIndex: Int,
        val rawAttributes: Map<String, String>,
        val elementDepth: Int
    ) {
        val parameters = mutableListOf<MutableEffectParameterBuilder>()
        val keyframes = mutableListOf<RawParsedKeyframe>()
        val unknownChildren = mutableListOf<UnknownXmlNode>()

        fun build(): RawParsedEffect = RawParsedEffect(
            id = id,
            displayName = displayName,
            category = category,
            isKnownEffect = isKnownEffect,
            isEnabled = isEnabled,
            parameters = parameters.map { it.build() },
            keyframes = keyframes.toList(),
            orderIndex = orderIndex,
            rawAttributes = rawAttributes,
            unknownChildren = unknownChildren.toList()
        )
    }

    private class MutableLayerBuilder(
        val id: String?,
        val zOrder: Int,
        val label: String,
        var type: LayerType,
        val rawTypeTag: String,
        val isUnknownType: Boolean,
        val parentId: String?,
        val depth: Int,
        val startTimeSpec: ParsedTimeSpec?,
        val endTimeSpec: ParsedTimeSpec?,
        val durationSpec: ParsedTimeSpec?,
        val audioTrimOffsetSpec: ParsedTimeSpec?,
        val isVisible: Boolean,
        var isMask: Boolean,
        val blendMode: String?,
        initialOpacity: Double?,
        var mediaReference: MediaReference?,
        val missingAttributes: MutableList<String>,
        val invalidAttributes: MutableList<String>,
        val rawAttributes: Map<String, String>,
        val elementDepth: Int
    ) {
        var hasPosition = false
        var hasScale = false
        var hasRotation = false
        var hasOpacity = initialOpacity != null
        var hasPivot = false

        var position: Vector2D? = null
        var positionZ: Double? = null
        var scale: Vector2D? = null
        var rotationDegrees: Double? = null
        var anchorPivot: Vector2D? = null
        var opacity: Double? = initialOpacity
        val extraTransformProperties = linkedMapOf<String, String>()

        var pathElementCount = 0
        val keyframes = mutableListOf<RawParsedKeyframe>()
        val effects = mutableListOf<RawParsedEffect>()
        val unknownChildren = mutableListOf<UnknownXmlNode>()

        fun build(sceneAssets: Map<String, MediaReference>): RawParsedLayer {
            val resolvedMedia = resolveMedia(sceneAssets)
            return RawParsedLayer(
                id = id,
                zOrder = zOrder,
                name = label,
                type = type,
                rawTypeTag = rawTypeTag,
                isUnknownType = isUnknownType,
                depth = depth,
                parentId = parentId,
                startTimeSpec = startTimeSpec,
                endTimeSpec = endTimeSpec,
                durationSpec = durationSpec,
                audioTrimOffsetSpec = audioTrimSpecOrNull(),
                isVisible = isVisible,
                isMask = isMask,
                blendMode = blendMode,
                opacity = opacity,
                transform = LayerTransform(
                    position = position,
                    positionZ = positionZ,
                    scale = scale,
                    rotationDegrees = rotationDegrees,
                    anchorPivot = anchorPivot,
                    opacity = opacity,
                    extraProperties = extraTransformProperties.toMap(),
                    summary = TransformSummary(
                        hasPosition = hasPosition,
                        hasScale = hasScale,
                        hasRotation = hasRotation,
                        hasOpacity = hasOpacity,
                        hasPivot = hasPivot
                    )
                ),
                mediaReference = resolvedMedia,
                effects = effects.toList(),
                keyframes = keyframes.toList(),
                pathElementCount = pathElementCount,
                missingAttributes = missingAttributes.toList(),
                invalidAttributes = invalidAttributes.toList(),
                rawAttributes = rawAttributes,
                unknownChildren = unknownChildren.toList()
            )
        }

        private fun audioTrimSpecOrNull(): ParsedTimeSpec? = audioTrimOffsetSpec

        private fun resolveMedia(sceneAssets: Map<String, MediaReference>): MediaReference? {
            val current = mediaReference
            if (current?.sourceUriOrPath != null) {
                val assetMatch = sceneAssets[current.sourceUriOrPath]
                if (assetMatch != null) {
                    return assetMatch.copy(
                        layerId = id,
                        layerName = label
                    )
                }
                return current
            }
            if (type == LayerType.MEDIA || type == LayerType.AUDIO) {
                return current ?: MediaReference(
                    id = "media_missing_${zOrder + 1}",
                    layerId = id,
                    layerName = label,
                    mediaType = if (type == LayerType.AUDIO) MediaType.AUDIO else MediaType.UNKNOWN,
                    sourceUriOrPath = null,
                    fileName = null,
                    status = MediaReferenceStatus.MISSING,
                    statusDetail = "Atribut sumber media (src/uri/path) tidak ditemukan pada XML."
                )
            }
            return current
        }
    }
}
