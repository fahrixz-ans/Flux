package com.fantrative.am2dpc.fns.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.Locator
import org.xml.sax.helpers.DefaultHandler
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.Reader
import javax.xml.parsers.SAXParserFactory

class AlightMotionXmlValidatorTest {

    private fun createValidator(maxBytes: Long = AlightMotionXmlValidator.DEFAULT_MAX_XML_BYTES): AlightMotionXmlValidator {
        return AlightMotionXmlValidator(
            maxXmlBytes = maxBytes,
            pullParserProvider = { TestSaxBackedXmlPullParser() }
        )
    }

    @Test
    fun `validates genuine Alight Motion XML as ValidAlightMotion`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <scene title="Stage 4 Test" width="1080" height="1920" fps="60" totalTime="3000">
                <shape id="1" label="Box" startTime="0" endTime="3000" />
            </scene>
        """.trimIndent()

        val result = createValidator().validateStream(xml.byteInputStream())
        assertTrue(result is XmlValidationResult.ValidAlightMotion)
        val valid = result as XmlValidationResult.ValidAlightMotion
        assertEquals("scene", valid.rootTag)
        assertEquals("Stage 4 Test", valid.projectTitleHint)
        assertEquals("Validasi berhasil", valid.message)
    }

    @Test
    fun `validates Alight Motion XML with UTF-8 BOM and leading whitespace`() {
        val bomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val xmlBytes = "\n  <?xml version=\"1.0\" encoding=\"UTF-8\"?><scene title=\"BOM Project\" fps=\"60\" totalTime=\"2000\"><shape id=\"1\" /></scene>"
            .toByteArray(Charsets.UTF_8)
        val combined = bomBytes + xmlBytes

        val result = createValidator().validateStream(ByteArrayInputStream(combined))
        assertTrue(result is XmlValidationResult.ValidAlightMotion)
        assertEquals("BOM Project", (result as XmlValidationResult.ValidAlightMotion).projectTitleHint)
    }

    @Test
    fun `validates well-formed non-Alight-Motion XML as UnrecognizedFormat`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <manifest package="com.other.app">
                <application />
            </manifest>
        """.trimIndent()

        val result = createValidator().validateStream(xml.byteInputStream())
        assertTrue(result is XmlValidationResult.UnrecognizedFormat)
        val unrecognized = result as XmlValidationResult.UnrecognizedFormat
        assertEquals("XML valid, tetapi format project belum dikenali.", unrecognized.message)
    }

    @Test
    fun `rejects empty file and whitespace-only file`() {
        val emptyResult = createValidator().validateStream(ByteArrayInputStream(ByteArray(0)))
        assertTrue(emptyResult is XmlValidationResult.InvalidXml)

        val blankResult = createValidator().validateStream("   \n\t  ".byteInputStream())
        assertTrue(blankResult is XmlValidationResult.InvalidXml)
    }

    @Test
    fun `rejects non-XML plain text ZIP PNG and JPEG binaries`() {
        val textResult = createValidator().validateStream("Ini bukan file XML".byteInputStream())
        assertTrue(textResult is XmlValidationResult.InvalidXml)

        val zipBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        assertTrue(createValidator().validateStream(ByteArrayInputStream(zipBytes)) is XmlValidationResult.InvalidXml)

        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertTrue(createValidator().validateStream(ByteArrayInputStream(pngBytes)) is XmlValidationResult.InvalidXml)

        val jpgBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        assertTrue(createValidator().validateStream(ByteArrayInputStream(jpgBytes)) is XmlValidationResult.InvalidXml)
    }

    @Test
    fun `rejects malformed XML`() {
        val malformed = "<scene title=\"Broken\"><shape id=\"1\"></scene>"
        val result = createValidator().validateStream(malformed.byteInputStream())
        assertTrue(result is XmlValidationResult.InvalidXml)
        val invalid = result as XmlValidationResult.InvalidXml
        assertEquals("File bukan XML yang valid atau tidak dapat dibaca.", invalid.userMessage)
    }

    @Test
    fun `rejects file exceeding size limit without loading everything`() {
        val xml = "<scene title=\"Big\"><shape id=\"1\" /></scene>"
        val result = createValidator(maxBytes = 20L).validateStream(xml.byteInputStream())
        assertTrue(result is XmlValidationResult.InvalidXml)
    }

    private class TestSaxBackedXmlPullParser : XmlPullParser {
        private data class Token(
            val type: Int,
            val name: String? = null,
            val attrs: List<Pair<String, String>> = emptyList(),
            val line: Int = 1
        )

        private val tokens = mutableListOf<Token>()
        private var index = -1

        override fun setInput(reader: Reader) {
            tokens.clear()
            tokens.add(Token(XmlPullParser.START_DOCUMENT))
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = false
                isValidating = false
            }
            val saxParser = factory.newSAXParser()
            saxParser.parse(InputSource(reader), object : DefaultHandler() {
                private var locator: Locator? = null
                override fun setDocumentLocator(locator: Locator?) {
                    this.locator = locator
                }

                override fun startElement(
                    uri: String?,
                    localName: String?,
                    qName: String?,
                    attributes: Attributes?
                ) {
                    val tag = qName?.takeIf { it.isNotEmpty() } ?: localName.orEmpty()
                    val attrList = buildList {
                        if (attributes != null) {
                            for (i in 0 until attributes.length) {
                                add(attributes.getQName(i) to attributes.getValue(i))
                            }
                        }
                    }
                    tokens.add(
                        Token(
                            type = XmlPullParser.START_TAG,
                            name = tag,
                            attrs = attrList,
                            line = locator?.lineNumber ?: 1
                        )
                    )
                }

                override fun endElement(uri: String?, localName: String?, qName: String?) {
                    val tag = qName?.takeIf { it.isNotEmpty() } ?: localName.orEmpty()
                    tokens.add(
                        Token(
                            type = XmlPullParser.END_TAG,
                            name = tag,
                            line = locator?.lineNumber ?: 1
                        )
                    )
                }
            })
            tokens.add(Token(XmlPullParser.END_DOCUMENT))
            index = 0
        }

        override fun next(): Int = nextToken()
        override fun nextToken(): Int {
            if (index + 1 < tokens.size) index++
            return eventType
        }

        override fun getEventType(): Int = tokens.getOrNull(index)?.type ?: XmlPullParser.END_DOCUMENT
        override fun getName(): String? = tokens.getOrNull(index)?.name
        override fun getAttributeCount(): Int = tokens.getOrNull(index)?.attrs?.size ?: 0
        override fun getAttributeName(idx: Int): String? = tokens.getOrNull(index)?.attrs?.getOrNull(idx)?.first
        override fun getAttributeValue(idx: Int): String? = tokens.getOrNull(index)?.attrs?.getOrNull(idx)?.second
        override fun getAttributeValue(namespace: String?, name: String): String? =
            tokens.getOrNull(index)?.attrs?.firstOrNull { it.first == name }?.second

        override fun getLineNumber(): Int = tokens.getOrNull(index)?.line ?: 1
        override fun setFeature(name: String, state: Boolean) {}
        override fun getFeature(name: String): Boolean = false
        override fun setProperty(name: String, value: Any?) {}
        override fun getProperty(name: String): Any? = null
        override fun setInput(inputStream: InputStream, inputEncoding: String?) {
            setInput(inputStream.reader(Charsets.UTF_8))
        }
        override fun getInputEncoding(): String? = "UTF-8"
        override fun defineEntityReplacementText(entityName: String, replacementText: String) {}
        override fun getNamespaceCount(depth: Int): Int = 0
        override fun getNamespacePrefix(pos: Int): String? = null
        override fun getNamespaceUri(pos: Int): String? = null
        override fun getNamespace(prefix: String?): String? = null
        override fun getDepth(): Int = 0
        override fun getPositionDescription(): String = ""
        override fun getColumnNumber(): Int = 0
        override fun isWhitespace(): Boolean = false
        override fun getText(): String? = null
        override fun getTextCharacters(holderForStartAndLength: IntArray): CharArray? = null
        override fun getNamespace(): String = ""
        override fun getPrefix(): String? = null
        override fun isEmptyElementTag(): Boolean = false
        override fun getAttributeNamespace(index: Int): String = ""
        override fun getAttributePrefix(index: Int): String? = null
        override fun getAttributeType(index: Int): String = "CDATA"
        override fun isAttributeDefault(index: Int): Boolean = false
        override fun nextText(): String = ""
        override fun nextTag(): Int = nextToken()
        override fun require(type: Int, namespace: String?, name: String?) {}
    }
}
