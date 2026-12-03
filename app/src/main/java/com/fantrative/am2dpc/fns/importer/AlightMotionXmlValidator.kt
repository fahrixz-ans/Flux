package com.fantrative.am2dpc.fns.importer

import android.content.ContentResolver
import android.net.Uri
import org.xml.sax.SAXException
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader

sealed interface XmlValidationResult {
    data class ValidAlightMotion(
        val rootTag: String,
        val projectTitleHint: String?,
        val message: String = "Validasi berhasil"
    ) : XmlValidationResult

    data class UnrecognizedFormat(
        val rootTag: String,
        val message: String = "XML valid, tetapi format project belum dikenali."
    ) : XmlValidationResult

    data class InvalidXml(
        val userMessage: String,
        val debugDetail: String
    ) : XmlValidationResult

    data class ReadFailure(
        val userMessage: String,
        val debugDetail: String
    ) : XmlValidationResult
}

/**
 * Streaming XML validator using XmlPullParser.
 * Validates without loading large files completely into memory and without modifying the source file.
 */
class AlightMotionXmlValidator(
    private val maxXmlBytes: Long = DEFAULT_MAX_XML_BYTES,
    private val pullParserProvider: () -> XmlPullParser = {
        XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
        }.newPullParser()
    }
) {

    companion object {
        const val DEFAULT_MAX_XML_BYTES = 25L * 1024L * 1024L // 25 MB streaming limit
        private const val HEADER_PEEK_BYTES = 512

        private val ALIGHT_MOTION_ROOT_TAGS = setOf("scene", "project", "amproj")
        private val ALIGHT_MOTION_SCENE_ATTRS = setOf(
            "totaltime", "duration", "fps", "framerate", "exportwidth", "exportheight", "bgcolor"
        )
        private val ALIGHT_MOTION_CHILD_TAGS = setOf(
            "scene", "shape", "media", "image", "video", "text", "audio",
            "nullobj", "null", "camera", "embedscene", "group", "layer",
            "bookmark", "transform", "property", "effect", "kf"
        )
        private val STANDARD_XML_ENTITIES = setOf("amp", "lt", "gt", "quot", "apos")
        private val BLOCKED_NON_XML_MIME_PREFIXES = setOf("image/", "video/", "audio/")
    }

    fun validate(
        contentResolver: ContentResolver,
        uri: Uri,
        knownSizeBytes: Long? = null,
        mimeType: String? = null
    ): XmlValidationResult {
        if (knownSizeBytes != null && knownSizeBytes == 0L) {
            return XmlValidationResult.InvalidXml(
                userMessage = "File XML kosong dan tidak memiliki data.",
                debugDetail = "Ukuran metadata file adalah 0 byte."
            )
        }

        if (knownSizeBytes != null && knownSizeBytes > maxXmlBytes) {
            return XmlValidationResult.InvalidXml(
                userMessage = "Ukuran file terlalu besar untuk diproses di perangkat.",
                debugDetail = "Ukuran file ($knownSizeBytes byte) melebihi batas aman $maxXmlBytes byte."
            )
        }

        val normalizedMime = mimeType?.lowercase().orEmpty()
        if (BLOCKED_NON_XML_MIME_PREFIXES.any { normalizedMime.startsWith(it) }) {
            return XmlValidationResult.InvalidXml(
                userMessage = "Berkas yang dipilih bertipe media ($mimeType), bukan file XML project.",
                debugDetail = "MIME type $mimeType ditolak sebelum parsing XML."
            )
        }

        return try {
            val stream = contentResolver.openInputStream(uri)
                ?: return XmlValidationResult.ReadFailure(
                    userMessage = "File tidak dapat dibuka atau stream tidak tersedia.",
                    debugDetail = "ContentResolver.openInputStream mengembalikan null untuk URI: $uri"
                )

            stream.use { rawStream ->
                validateStream(rawStream)
            }
        } catch (e: SecurityException) {
            XmlValidationResult.ReadFailure(
                userMessage = "Izin akses ke file tidak tersedia atau telah dicabut. Silakan pilih file kembali.",
                debugDetail = "SecurityException saat membuka stream: ${e.message}"
            )
        } catch (e: FileNotFoundException) {
            XmlValidationResult.ReadFailure(
                userMessage = "File sudah dipindahkan, dihapus, atau tidak lagi tersedia.",
                debugDetail = "FileNotFoundException: ${e.message}"
            )
        } catch (e: IOException) {
            XmlValidationResult.ReadFailure(
                userMessage = "Gagal membaca aliran file dari penyedia dokumen.",
                debugDetail = "IOException saat membaca URI: ${e.message}"
            )
        } catch (e: Exception) {
            XmlValidationResult.ReadFailure(
                userMessage = "Terjadi kendala saat mengakses berkas yang dipilih.",
                debugDetail = "${e.javaClass.simpleName}: ${e.message}"
            )
        }
    }

    fun validateStream(inputStream: InputStream): XmlValidationResult {
        val boundedStream = BoundedInputStream(inputStream, maxXmlBytes)
        val buffered = BufferedInputStream(boundedStream, 8192)

        return try {
            buffered.mark(HEADER_PEEK_BYTES)
            val headerBuffer = ByteArray(HEADER_PEEK_BYTES)
            val headerRead = readUpTo(buffered, headerBuffer)

            if (headerRead <= 0) {
                return XmlValidationResult.InvalidXml(
                    userMessage = "File kosong atau tidak berisi data.",
                    debugDetail = "Stream mengembalikan $headerRead byte."
                )
            }

            val actualHeader = headerBuffer.copyOf(headerRead)
            if (looksLikeBinaryOrArchive(actualHeader)) {
                return XmlValidationResult.InvalidXml(
                    userMessage = "File bukan XML yang valid atau tidak dapat dibaca.",
                    debugDetail = "Terdeteksi header biner, gambar/PDF, atau arsip ZIP (kemungkinan .amproj terkompresi)."
                )
            }

            val hasUtf8Bom = actualHeader.size >= 3 &&
                actualHeader[0] == 0xEF.toByte() &&
                actualHeader[1] == 0xBB.toByte() &&
                actualHeader[2] == 0xBF.toByte()

            val headerText = actualHeader.toString(Charsets.UTF_8)
                .removePrefix("\uFEFF")
                .trimStart()

            if (headerText.isEmpty()) {
                return XmlValidationResult.InvalidXml(
                    userMessage = "File kosong atau hanya berisi spasi.",
                    debugDetail = "Header teks kosong setelah trim."
                )
            }

            if (!headerText.startsWith("<")) {
                return XmlValidationResult.InvalidXml(
                    userMessage = "File bukan XML yang valid atau tidak dapat dibaca.",
                    debugDetail = "Karakter awal bukan '<' setelah melewati BOM/whitespace."
                )
            }

            val upperHeader = headerText.uppercase()
            if (upperHeader.contains("<!DOCTYPE") || upperHeader.contains("<!ENTITY")) {
                return XmlValidationResult.InvalidXml(
                    userMessage = "File XML memuat deklarasi DOCTYPE/ENTITY yang tidak diizinkan.",
                    debugDetail = "Deklarasi DOCTYPE atau ENTITY diblokir untuk keamanan parser."
                )
            }

            buffered.reset()
            if (hasUtf8Bom) {
                skipExactly(buffered, 3)
            }
            skipLeadingWhitespaceBytes(buffered)
            streamAndInspectWithPullParser(buffered)
        } catch (e: FileSizeLimitExceededException) {
            XmlValidationResult.InvalidXml(
                userMessage = "Ukuran file terlalu besar untuk divalidasi (batas ${maxXmlBytes / (1024 * 1024)} MB).",
                debugDetail = "Stream melampaui batas $maxXmlBytes byte saat validasi."
            )
        } catch (e: UnsafeXmlDeclarationException) {
            XmlValidationResult.InvalidXml(
                userMessage = "File XML memuat deklarasi keamanan yang tidak diizinkan.",
                debugDetail = e.message ?: "Unsafe XML declaration"
            )
        } catch (e: XmlPullParserException) {
            XmlValidationResult.InvalidXml(
                userMessage = "File bukan XML yang valid atau tidak dapat dibaca.",
                debugDetail = "XmlPullParserException pada baris ${e.lineNumber}: ${e.message}"
            )
        } catch (e: SAXException) {
            XmlValidationResult.InvalidXml(
                userMessage = "File bukan XML yang valid atau tidak dapat dibaca.",
                debugDetail = "SAXException: ${e.message}"
            )
        } catch (e: IOException) {
            XmlValidationResult.ReadFailure(
                userMessage = "Gagal membaca isi file XML.",
                debugDetail = "IOException saat streaming XmlPullParser: ${e.message}"
            )
        }
    }

    private fun streamAndInspectWithPullParser(stream: InputStream): XmlValidationResult {
        val parser = pullParserProvider()
        parser.setInput(InputStreamReader(stream, Charsets.UTF_8))

        var rootTag: String? = null
        var projectTitleHint: String? = null
        var hasAlightMotionSceneAttr = false
        var hasAlightMotionChild = false

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.DOCDECL -> {
                    throw UnsafeXmlDeclarationException("DOCTYPE declaration encountered during streaming")
                }

                XmlPullParser.ENTITY_REF -> {
                    val entityName = parser.name?.lowercase().orEmpty()
                    if (entityName.isNotEmpty() && entityName !in STANDARD_XML_ENTITIES) {
                        throw UnsafeXmlDeclarationException("Custom entity reference &$entityName; blocked")
                    }
                }

                XmlPullParser.START_TAG -> {
                    val rawTag = parser.name.orEmpty().substringAfter(':')
                    val tagLower = rawTag.lowercase()

                    if (rootTag == null) {
                        rootTag = rawTag
                    }

                    if (tagLower == "scene" || tagLower == "project" || tagLower == "amproj") {
                        for (i in 0 until parser.attributeCount) {
                            val attrName = parser.getAttributeName(i)?.substringAfter(':')?.lowercase().orEmpty()
                            val attrValue = parser.getAttributeValue(i)
                            if (attrName in ALIGHT_MOTION_SCENE_ATTRS) {
                                hasAlightMotionSceneAttr = true
                            }
                            if ((attrName == "title" || attrName == "name") && projectTitleHint.isNullOrBlank()) {
                                projectTitleHint = attrValue?.takeIf { it.isNotBlank() }
                            }
                        }
                    }

                    if (tagLower in ALIGHT_MOTION_CHILD_TAGS && rawTag != rootTag) {
                        hasAlightMotionChild = true
                    }
                }
            }
            eventType = parser.nextToken()
        }

        val detectedRoot = rootTag
            ?: return XmlValidationResult.InvalidXml(
                userMessage = "File bukan XML yang valid atau tidak dapat dibaca.",
                debugDetail = "Dokumen XML tidak memiliki elemen root."
            )

        val rootLower = detectedRoot.lowercase()
        val isRecognizedAlightMotion =
            rootLower in ALIGHT_MOTION_ROOT_TAGS &&
                (rootLower == "scene" || hasAlightMotionSceneAttr || hasAlightMotionChild)

        return if (isRecognizedAlightMotion) {
            XmlValidationResult.ValidAlightMotion(
                rootTag = detectedRoot,
                projectTitleHint = projectTitleHint
            )
        } else {
            XmlValidationResult.UnrecognizedFormat(rootTag = detectedRoot)
        }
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
            return true // ZIP / .amproj
        }
        if (bytes.size >= 4 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        ) {
            return true // PNG
        }
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return true // JPEG
        }
        if (bytes.size >= 4 &&
            bytes[0] == 0x25.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x44.toByte() &&
            bytes[3] == 0x46.toByte()
        ) {
            return true // PDF
        }
        for (byte in bytes) {
            if (byte == 0.toByte()) return true
        }
        return false
    }

    private class FileSizeLimitExceededException : IOException("XML exceeds max byte cap")

    private class UnsafeXmlDeclarationException(message: String) : Exception(message)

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
}
