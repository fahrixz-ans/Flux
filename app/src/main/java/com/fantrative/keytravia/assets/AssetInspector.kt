package com.fantrative.keytravia.assets

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

/**
 * Inspects asset files strictly via magic bytes, structural headers, and SHA-256 digests
 * (never trusting file extensions alone), and extracts declared resource dependencies.
 */
object AssetInspector {

    private const val HEADER_BYTES_LIMIT = 16 * 1024
    private const val TEXT_ANALYSIS_LIMIT = 512 * 1024

    fun inspectBytes(
        name: String,
        relativePath: String,
        uriString: String,
        bytes: ByteArray,
        lastModifiedMs: Long = 0L
    ): AssetInventoryEntry {
        val sha256 = computeSha256(bytes)
        val headerSlice = if (bytes.size <= HEADER_BYTES_LIMIT) bytes else bytes.copyOf(HEADER_BYTES_LIMIT)
        return classifyAndAnalyze(
            name = name,
            relativePath = relativePath,
            uriString = uriString,
            sizeBytes = bytes.size.toLong(),
            lastModifiedMs = lastModifiedMs,
            sha256 = sha256,
            headerBytes = headerSlice,
            fullBytesForText = if (bytes.size <= TEXT_ANALYSIS_LIMIT) bytes else headerSlice
        )
    }

    fun inspectStream(
        name: String,
        relativePath: String,
        uriString: String,
        streamProvider: () -> InputStream?,
        declaredSizeBytes: Long? = null,
        lastModifiedMs: Long = 0L
    ): AssetInventoryEntry {
        val stream = streamProvider() ?: return unreadableEntry(
            name = name,
            relativePath = relativePath,
            uriString = uriString,
            sizeBytes = declaredSizeBytes ?: 0L,
            lastModifiedMs = lastModifiedMs,
            reason = "Stream tidak dapat dibuka."
        )

        return try {
            stream.use { input ->
                val digest = MessageDigest.getInstance("SHA-256")
                val headerAccum = ArrayList<Byte>(HEADER_BYTES_LIMIT)
                val textAccum = ArrayList<Byte>(minOf(TEXT_ANALYSIS_LIMIT, 65536))
                val buffer = ByteArray(16 * 1024)
                var totalRead = 0L

                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                    totalRead += read

                    if (headerAccum.size < HEADER_BYTES_LIMIT) {
                        val take = minOf(read, HEADER_BYTES_LIMIT - headerAccum.size)
                        for (i in 0 until take) headerAccum.add(buffer[i])
                    }
                    if (textAccum.size < TEXT_ANALYSIS_LIMIT) {
                        val take = minOf(read, TEXT_ANALYSIS_LIMIT - textAccum.size)
                        for (i in 0 until take) textAccum.add(buffer[i])
                    }
                }

                val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
                val finalSize = declaredSizeBytes?.takeIf { it > 0L } ?: totalRead
                classifyAndAnalyze(
                    name = name,
                    relativePath = relativePath,
                    uriString = uriString,
                    sizeBytes = finalSize,
                    lastModifiedMs = lastModifiedMs,
                    sha256 = sha256,
                    headerBytes = headerAccum.toByteArray(),
                    fullBytesForText = textAccum.toByteArray()
                )
            }
        } catch (t: Throwable) {
            unreadableEntry(
                name = name,
                relativePath = relativePath,
                uriString = uriString,
                sizeBytes = declaredSizeBytes ?: 0L,
                lastModifiedMs = lastModifiedMs,
                reason = "Gagal membaca aset: ${t.message ?: t.javaClass.simpleName}"
            )
        }
    }

    fun computeSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun classifyAndAnalyze(
        name: String,
        relativePath: String,
        uriString: String,
        sizeBytes: Long,
        lastModifiedMs: Long,
        sha256: String,
        headerBytes: ByteArray,
        fullBytesForText: ByteArray
    ): AssetInventoryEntry {
        if (sizeBytes <= 0L || headerBytes.isEmpty()) {
            return unreadableEntry(name, relativePath, uriString, sizeBytes, lastModifiedMs, "Berkas kosong (0 byte).")
        }

        // 1. Strict binary magic-byte detection
        detectBinaryMagic(headerBytes, name)?.let { binaryMatch ->
            return AssetInventoryEntry(
                name = name,
                relativePath = relativePath,
                uriString = uriString,
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModifiedMs,
                sha256 = sha256,
                resourceType = binaryMatch.type,
                signatureSummary = binaryMatch.signatureSummary,
                isReadable = binaryMatch.type.isReadableAsset,
                conversionStatus = binaryMatch.conversionStatus,
                unsupportedReason = binaryMatch.unsupportedReason
            )
        }

        // 2. Check if content is likely non-text binary without known media/asset signature
        if (containsControlBinaryBytes(headerBytes)) {
            return AssetInventoryEntry(
                name = name,
                relativePath = relativePath,
                uriString = uriString,
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModifiedMs,
                sha256 = sha256,
                resourceType = AssetResourceType.UNKNOWN,
                signatureSummary = "Aliran biner tidak dikenal (byte 0x00 terdeteksi)",
                isReadable = false,
                conversionStatus = AssetConversionStatus.UNSUPPORTED_FORMAT,
                unsupportedReason = "Format biner tidak dikenali oleh engine aset KeyTravia."
            )
        }

        // 3. Text-based structural signature analysis (XML, JSON, GLSL, CSV, JS)
        val text = fullBytesForText.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val trimmed = text.trimStart()

        if (trimmed.startsWith("<")) {
            return analyzeXmlAsset(
                name = name,
                relativePath = relativePath,
                uriString = uriString,
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModifiedMs,
                sha256 = sha256,
                xmlText = text
            )
        }

        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return analyzeJsonAsset(
                name = name,
                relativePath = relativePath,
                uriString = uriString,
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModifiedMs,
                sha256 = sha256,
                jsonText = trimmed
            )
        }

        if (looksLikeGlslShader(trimmed, name)) {
            val isVert = isVertexShader(trimmed, name)
            val type = if (isVert) AssetResourceType.SHADER_GLSL_VERT else AssetResourceType.SHADER_GLSL_FRAG
            return AssetInventoryEntry(
                name = name,
                relativePath = relativePath,
                uriString = uriString,
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModifiedMs,
                sha256 = sha256,
                resourceType = type,
                signatureSummary = if (isVert) "GLSL ES Vertex Shader" else "GLSL ES Fragment Shader",
                isReadable = true,
                conversionStatus = AssetConversionStatus.READY,
                dependencies = extractShaderDependencies(trimmed)
            )
        }

        val lowerName = name.lowercase(Locale.ROOT)
        if (lowerName.endsWith(".csv") || looksLikeCapabilityCsv(trimmed)) {
            return AssetInventoryEntry(
                name = name,
                relativePath = relativePath,
                uriString = uriString,
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModifiedMs,
                sha256 = sha256,
                resourceType = AssetResourceType.DATA_CAPABILITY_CSV,
                signatureSummary = "CSV Kapabilitas / Telemetri GPU",
                isReadable = true,
                conversionStatus = AssetConversionStatus.READY
            )
        }

        if (lowerName.endsWith(".js") || trimmed.startsWith("function ") || trimmed.contains("var ")) {
            return AssetInventoryEntry(
                name = name,
                relativePath = relativePath,
                uriString = uriString,
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModifiedMs,
                sha256 = sha256,
                resourceType = AssetResourceType.SCRIPT_JS,
                signatureSummary = "Skrip JavaScript",
                isReadable = true,
                conversionStatus = AssetConversionStatus.UNSUPPORTED_FORMAT,
                unsupportedReason = "Skrip JS runtime eksternal tidak dieksekusi di sandbox render KeyTravia."
            )
        }

        return AssetInventoryEntry(
            name = name,
            relativePath = relativePath,
            uriString = uriString,
            sizeBytes = sizeBytes,
            lastModifiedMs = lastModifiedMs,
            sha256 = sha256,
            resourceType = AssetResourceType.UNKNOWN,
            signatureSummary = "Teks / format non-standar",
            isReadable = true,
            conversionStatus = AssetConversionStatus.UNSUPPORTED_FORMAT,
            unsupportedReason = "Struktur berkas tidak cocok dengan preset, shader, media, atau skema yang didukung."
        )
    }

    private data class BinaryMagicMatch(
        val type: AssetResourceType,
        val signatureSummary: String,
        val conversionStatus: AssetConversionStatus,
        val unsupportedReason: String? = null
    )

    private fun detectBinaryMagic(header: ByteArray, name: String): BinaryMagicMatch? {
        // Android Binary XML (AXML): 0x03 0x00 0x08 0x00 (little-endian chunk header)
        if (header.size >= 4 &&
            header[0] == 0x03.toByte() &&
            header[1] == 0x00.toByte() &&
            header[2] == 0x08.toByte() &&
            header[3] == 0x00.toByte()
        ) {
            return BinaryMagicMatch(
                type = AssetResourceType.XML_ANDROID_BINARY_AXML,
                signatureSummary = "Magic 03 00 08 00 · Android Binary AXML (compiled APK resource)",
                conversionStatus = AssetConversionStatus.UNSUPPORTED_FORMAT,
                unsupportedReason = "Android Binary XML terkompilasi (bukan XML teks Alight Motion). Tidak dapat diparsing sebagai preset."
            )
        }

        // Proprietary IAP binary: \x00IAP\x02
        if (header.size >= 5 &&
            header[0] == 0x00.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'A'.code.toByte() &&
            header[3] == 'P'.code.toByte()
        ) {
            return BinaryMagicMatch(
                type = AssetResourceType.BINARY_PROPRIETARY_IAP,
                signatureSummary = "Magic 00 49 41 50 · Biner IAP Terproteksi",
                conversionStatus = AssetConversionStatus.UNSUPPORTED_FORMAT,
                unsupportedReason = "Aset biner IAP terproteksi/terenkripsi; tidak dapat didekode atau dikonversi."
            )
        }

        // ART baseline profile: "pro\0" or "p\0"
        if (header.size >= 4 &&
            header[0] == 'p'.code.toByte() &&
            header[1] == 'r'.code.toByte() &&
            header[2] == 'o'.code.toByte() &&
            header[3] == 0x00.toByte()
        ) {
            return BinaryMagicMatch(
                type = AssetResourceType.PROFILE_ART,
                signatureSummary = "Android ART Profile (pro\\0)",
                conversionStatus = AssetConversionStatus.UNSUPPORTED_FORMAT,
                unsupportedReason = "Artefak kompilasi ART Android, bukan aset media/preset."
            )
        }

        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (header.size >= 8 &&
            header[0] == 0x89.toByte() &&
            header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() &&
            header[3] == 0x47.toByte()
        ) {
            return BinaryMagicMatch(
                type = AssetResourceType.MEDIA_IMAGE,
                signatureSummary = "Gambar PNG (89 50 4E 47)",
                conversionStatus = AssetConversionStatus.READY
            )
        }

        // JPEG: FF D8 FF
        if (header.size >= 3 &&
            header[0] == 0xFF.toByte() &&
            header[1] == 0xD8.toByte() &&
            header[2] == 0xFF.toByte()
        ) {
            return BinaryMagicMatch(
                type = AssetResourceType.MEDIA_IMAGE,
                signatureSummary = "Gambar JPEG (FF D8 FF)",
                conversionStatus = AssetConversionStatus.READY
            )
        }

        // WebP: RIFF....WEBP
        if (header.size >= 12 &&
            header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
        ) {
            return BinaryMagicMatch(
                type = AssetResourceType.MEDIA_IMAGE,
                signatureSummary = "Gambar WebP (RIFF/WEBP)",
                conversionStatus = AssetConversionStatus.READY
            )
        }

        // MP4 / ISO BMFF: ....ftyp
        if (header.size >= 12 &&
            header[4] == 'f'.code.toByte() &&
            header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() &&
            header[7] == 'p'.code.toByte()
        ) {
            val isM4a = header.size >= 12 &&
                header[8] == 'M'.code.toByte() && header[9] == '4'.code.toByte() && header[10] == 'A'.code.toByte()
            return if (isM4a) {
                BinaryMagicMatch(
                    type = AssetResourceType.MEDIA_AUDIO,
                    signatureSummary = "Audio M4A/MP4 (ftypM4A)",
                    conversionStatus = AssetConversionStatus.READY
                )
            } else {
                BinaryMagicMatch(
                    type = AssetResourceType.MEDIA_VIDEO,
                    signatureSummary = "Video MP4 ISO BMFF (ftyp)",
                    conversionStatus = AssetConversionStatus.READY
                )
            }
        }

        // WebM / Matroska: 1A 45 DF A3
        if (header.size >= 4 &&
            header[0] == 0x1A.toByte() &&
            header[1] == 0x45.toByte() &&
            header[2] == 0xDF.toByte() &&
            header[3] == 0xA3.toByte()
        ) {
            return BinaryMagicMatch(
                type = AssetResourceType.MEDIA_VIDEO,
                signatureSummary = "Video WebM / Matroska (1A 45 DF A3)",
                conversionStatus = AssetConversionStatus.READY
            )
        }

        // OGG / WAV / MP3 / ID3 / FLAC
        if (header.size >= 4 && header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() && header[2] == 'g'.code.toByte()) {
            return BinaryMagicMatch(AssetResourceType.MEDIA_AUDIO, "Audio OGG", AssetConversionStatus.READY)
        }
        if (header.size >= 12 && header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
            header[8] == 'W'.code.toByte() && header[9] == 'A'.code.toByte()
        ) {
            return BinaryMagicMatch(AssetResourceType.MEDIA_AUDIO, "Audio WAV (RIFF/WAVE)", AssetConversionStatus.READY)
        }
        if (header.size >= 3 && header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()) {
            return BinaryMagicMatch(AssetResourceType.MEDIA_AUDIO, "Audio MP3 (ID3)", AssetConversionStatus.READY)
        }

        // Protobuf firebase_common_keep.xml artifact (starts with \n \x03 \x1a ... and named *.xml)
        if (name.endsWith(".xml", ignoreCase = true) && header.size >= 4 && header[0] == 0x0A.toByte() && header[2] == 0x1A.toByte()) {
            return BinaryMagicMatch(
                type = AssetResourceType.XML_ANDROID_BINARY_AXML,
                signatureSummary = "Protobuf/Binary Resource XML Artifact",
                conversionStatus = AssetConversionStatus.UNSUPPORTED_FORMAT,
                unsupportedReason = "Resource biner Android/Firebase terkompilasi, bukan XML preset."
            )
        }

        return null
    }

    private fun analyzeXmlAsset(
        name: String,
        relativePath: String,
        uriString: String,
        sizeBytes: Long,
        lastModifiedMs: Long,
        sha256: String,
        xmlText: String
    ): AssetInventoryEntry {
        var rootTag: String? = null
        val deps = mutableListOf<AssetDependency>()
        var parseError: String? = null

        try {
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }
            val saxParser = factory.newSAXParser()
            saxParser.parse(
                InputSource(StringReader(xmlText)),
                object : DefaultHandler() {
                    override fun startElement(
                        uri: String?,
                        localName: String?,
                        qName: String?,
                        attributes: Attributes
                    ) {
                        val rawTag = if (!localName.isNullOrBlank()) localName else qName.orEmpty()
                        val tag = rawTag.substringAfter(':').lowercase(Locale.ROOT)
                        if (rootTag == null && tag.isNotBlank()) rootTag = tag

                        when (tag) {
                            "texture" -> {
                                val texId = attributes.getValue("id").orEmpty()
                                val srcType = attributes.getValue("srcType").orEmpty()
                                if (texId.isNotBlank()) {
                                    val kind = if (srcType.equals("buffer", ignoreCase = true)) {
                                        AssetDependencyKind.TEXTURE_BUFFER
                                    } else {
                                        AssetDependencyKind.TEXTURE_CONTENT
                                    }
                                    deps += AssetDependency(texId, kind, isResolved = true, note = "srcType=$srcType")
                                }
                            }
                            "pass" -> {
                                val passEff = attributes.getValue("effect")
                                if (!passEff.isNullOrBlank()) {
                                    deps += AssetDependency(passEff, AssetDependencyKind.EFFECT_PASS, isResolved = true)
                                }
                            }
                            "shape", "media", "image", "video", "audio" -> {
                                val ref = attributes.getValue("fillImage")
                                    ?: attributes.getValue("src")
                                    ?: attributes.getValue("uri")
                                if (!ref.isNullOrBlank()) {
                                    val resolved = ref.startsWith("content://") || ref.startsWith("file://")
                                    deps += AssetDependency(
                                        reference = ref,
                                        kind = AssetDependencyKind.MEDIA_URI,
                                        isResolved = resolved,
                                        note = if (resolved) "URI eksternal/lokal" else "Skema internal perlu relink"
                                    )
                                }
                            }
                            "text" -> {
                                val font = attributes.getValue("font")
                                if (!font.isNullOrBlank()) {
                                    deps += AssetDependency(
                                        reference = font,
                                        kind = AssetDependencyKind.FONT_ASSET,
                                        isResolved = !font.startsWith("imported?"),
                                        note = if (font.startsWith("imported?")) "Font impor eksternal" else "Font sistem/bawaan"
                                    )
                                }
                            }
                        }
                    }
                }
            )
        } catch (t: Throwable) {
            parseError = t.message
        }

        val resourceType = when (rootTag) {
            "scene", "project", "amproj" -> AssetResourceType.XML_AM_SCENE
            "effect" -> AssetResourceType.XML_AM_EFFECT_DEF
            "shape" -> AssetResourceType.XML_AM_SHAPE_DEF
            else -> AssetResourceType.XML_OTHER
        }

        val hasUnresolvedMedia = deps.any { it.kind == AssetDependencyKind.MEDIA_URI && !it.isResolved }
        val status = when {
            parseError != null && rootTag == null -> AssetConversionStatus.CORRUPTED_OR_UNREADABLE
            resourceType == AssetResourceType.XML_AM_SCENE && hasUnresolvedMedia -> AssetConversionStatus.RELINK_REQUIRED
            resourceType == AssetResourceType.XML_AM_SCENE -> AssetConversionStatus.REQUIRES_CONVERSION
            resourceType == AssetResourceType.XML_AM_EFFECT_DEF || resourceType == AssetResourceType.XML_AM_SHAPE_DEF ->
                AssetConversionStatus.READY
            else -> AssetConversionStatus.UNSUPPORTED_FORMAT
        }

        val unsupportedReason = when {
            parseError != null && rootTag == null -> "XML gagal diparsing: $parseError"
            resourceType == AssetResourceType.XML_OTHER -> "Root tag <${rootTag ?: "?"}> bukan preset/efek/shape Alight Motion."
            else -> null
        }

        return AssetInventoryEntry(
            name = name,
            relativePath = relativePath,
            uriString = uriString,
            sizeBytes = sizeBytes,
            lastModifiedMs = lastModifiedMs,
            sha256 = sha256,
            resourceType = resourceType,
            signatureSummary = "XML root <${rootTag ?: "unknown"}> · ${deps.size} dependensi",
            isReadable = parseError == null || rootTag != null,
            conversionStatus = status,
            unsupportedReason = unsupportedReason,
            dependencies = deps.distinctBy { "${it.kind}|${it.reference}" }
        )
    }

    private fun analyzeJsonAsset(
        name: String,
        relativePath: String,
        uriString: String,
        sizeBytes: Long,
        lastModifiedMs: Long,
        sha256: String,
        jsonText: String
    ): AssetInventoryEntry {
        val isLottie = jsonText.contains("\"layers\"") && (jsonText.contains("\"fr\"") || jsonText.contains("\"v\""))
        val isFontDb = name.contains("font", ignoreCase = true) ||
            (jsonText.contains("\"families\"") || jsonText.contains("\"styles\"") && jsonText.contains("\"ttf\""))

        val type = when {
            isLottie -> AssetResourceType.JSON_LOTTIE
            isFontDb -> AssetResourceType.JSON_FONT_DB
            else -> AssetResourceType.JSON_OTHER
        }

        return AssetInventoryEntry(
            name = name,
            relativePath = relativePath,
            uriString = uriString,
            sizeBytes = sizeBytes,
            lastModifiedMs = lastModifiedMs,
            sha256 = sha256,
            resourceType = type,
            signatureSummary = type.label,
            isReadable = true,
            conversionStatus = AssetConversionStatus.READY
        )
    }

    private fun looksLikeGlslShader(text: String, name: String): Boolean {
        val lowerName = name.lowercase(Locale.ROOT)
        if (lowerName.endsWith(".frag") || lowerName.endsWith(".vert") || lowerName.endsWith(".glsl")) {
            return true
        }
        return text.contains("void main()") &&
            (text.contains("gl_FragColor") || text.contains("gl_Position") || text.contains("texture2D"))
    }

    private fun isVertexShader(text: String, name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        if (lower.endsWith(".vert")) return true
        if (lower.endsWith(".frag")) return false
        return text.contains("gl_Position") && !text.contains("gl_FragColor")
    }

    private fun looksLikeCapabilityCsv(text: String): Boolean {
        val firstLine = text.lineSequence().firstOrNull().orEmpty().lowercase(Locale.ROOT)
        return firstLine.contains("manufacturer") || (firstLine.contains(",") && firstLine.contains("gpu"))
    }

    private fun extractShaderDependencies(glslText: String): List<AssetDependency> {
        val samplerRegex = Regex("""uniform\s+sampler2D\s+(\w+)""")
        return samplerRegex.findAll(glslText).map { match ->
            AssetDependency(
                reference = match.groupValues[1],
                kind = AssetDependencyKind.TEXTURE_CONTENT,
                isResolved = true,
                note = "Uniform sampler2D GLSL"
            )
        }.toList()
    }

    private fun containsControlBinaryBytes(bytes: ByteArray): Boolean {
        val inspectLen = minOf(bytes.size, 512)
        for (i in 0 until inspectLen) {
            if (bytes[i] == 0.toByte()) return true
        }
        return false
    }

    private fun unreadableEntry(
        name: String,
        relativePath: String,
        uriString: String,
        sizeBytes: Long,
        lastModifiedMs: Long,
        reason: String
    ): AssetInventoryEntry = AssetInventoryEntry(
        name = name,
        relativePath = relativePath,
        uriString = uriString,
        sizeBytes = sizeBytes,
        lastModifiedMs = lastModifiedMs,
        sha256 = "",
        resourceType = AssetResourceType.UNKNOWN,
        signatureSummary = reason,
        isReadable = false,
        conversionStatus = AssetConversionStatus.CORRUPTED_OR_UNREADABLE,
        unsupportedReason = reason
    )
}
