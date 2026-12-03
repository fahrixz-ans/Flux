package com.fantrative.keytravia.assets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AssetIntelligenceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `detects XML AM scene, effect schema, GLSL frag, JSON Lottie, AXML binary, and proprietary IAP via content magic bytes`() {
        val sceneXml = """<scene title="Stage 6 Test"><shape fillType="media" fillImage="am://hero.png" /></scene>"""
        val sceneEntry = AssetInspector.inspectBytes(
            name = "preset.xml",
            relativePath = "preset.xml",
            uriString = "file:///preset.xml",
            bytes = sceneXml.toByteArray(Charsets.UTF_8)
        )
        assertEquals(AssetResourceType.XML_AM_SCENE, sceneEntry.resourceType)
        assertEquals(AssetConversionStatus.RELINK_REQUIRED, sceneEntry.conversionStatus)
        assertTrue(sceneEntry.isReadable)
        assertTrue(sceneEntry.dependencies.any { it.reference == "am://hero.png" && !it.isResolved })

        val effectXml = """<effect id="com.alightcreative.effects.rgbsep" category="color"><pass effect="x" /></effect>"""
        val effectEntry = AssetInspector.inspectBytes(
            name = "rgbsep.xml",
            relativePath = "effects/rgbsep.xml",
            uriString = "file:///rgbsep.xml",
            bytes = effectXml.toByteArray(Charsets.UTF_8)
        )
        assertEquals(AssetResourceType.XML_AM_EFFECT_DEF, effectEntry.resourceType)
        assertEquals(AssetConversionStatus.READY, effectEntry.conversionStatus)

        // Android compiled Binary XML (AXML) disguised with .xml extension
        val axmlBytes = byteArrayOf(0x03, 0x00, 0x08, 0x00, 0x10, 0x00, 0x00, 0x00)
        val axmlEntry = AssetInspector.inspectBytes(
            name = "compiled_layout.xml",
            relativePath = "compiled_layout.xml",
            uriString = "file:///compiled_layout.xml",
            bytes = axmlBytes
        )
        assertEquals(AssetResourceType.XML_ANDROID_BINARY_AXML, axmlEntry.resourceType)
        assertFalse(axmlEntry.isReadable)
        assertEquals(AssetConversionStatus.UNSUPPORTED_FORMAT, axmlEntry.conversionStatus)

        // Proprietary IAP binary (\x00IAP\x02)
        val iapBytes = byteArrayOf(0x00, 'I'.code.toByte(), 'A'.code.toByte(), 'P'.code.toByte(), 0x02, 0x01)
        val iapEntry = AssetInspector.inspectBytes(
            name = "locked_asset",
            relativePath = "locked_asset",
            uriString = "file:///locked_asset",
            bytes = iapBytes
        )
        assertEquals(AssetResourceType.BINARY_PROPRIETARY_IAP, iapEntry.resourceType)
        assertFalse(iapEntry.isReadable)

        // GLSL Fragment Shader
        val fragCode = "precision mediump float; uniform sampler2D uTex; void main() { gl_FragColor = texture2D(uTex, vec2(0.5)); }"
        val fragEntry = AssetInspector.inspectBytes(
            name = "rgb.glsl",
            relativePath = "shaders/rgb.glsl",
            uriString = "file:///rgb.glsl",
            bytes = fragCode.toByteArray(Charsets.UTF_8)
        )
        assertEquals(AssetResourceType.SHADER_GLSL_FRAG, fragEntry.resourceType)
        assertTrue(fragEntry.dependencies.any { it.reference == "uTex" })

        // Lottie JSON
        val lottieJson = """{"v":"5.7.1","fr":30,"ip":0,"op":60,"layers":[]}"""
        val lottieEntry = AssetInspector.inspectBytes(
            name = "anim.json",
            relativePath = "anim.json",
            uriString = "file:///anim.json",
            bytes = lottieJson.toByteArray(Charsets.UTF_8)
        )
        assertEquals(AssetResourceType.JSON_LOTTIE, lottieEntry.resourceType)
    }

    @Test
    fun `incremental AssetRegistry reuses SHA-256 cache cleanly and invalidates on file change`() {
        val dir = tempFolder.newFolder("assets_scan")
        val f1 = File(dir, "scene.xml").apply {
            writeText("""<scene title="Cache Test"><shape s=".circle" /></scene>""")
            setLastModified(1_700_000_000_000L)
        }
        val registry = AssetRegistry(context = null)

        val first = registry.scanDirectory(dir)
        assertEquals(1, first.totalCount)
        assertEquals(0, first.cacheHits)

        val second = registry.scanDirectory(dir)
        assertEquals(1, second.totalCount)
        assertEquals(1, second.cacheHits)
        assertTrue(second.entries.first().fromCache)

        // Modify file & timestamp -> cache invalidates automatically
        f1.writeText("""<scene title="Cache Test Modified"><shape s=".star" /></scene>""")
        f1.setLastModified(1_700_000_005_000L)
        val third = registry.scanDirectory(dir)
        assertEquals(1, third.totalCount)
        assertEquals(0, third.cacheHits)
        assertFalse(third.entries.first().fromCache)
    }

    @Test
    fun `handles corrupt or empty streams safely without throwing`() {
        val emptyEntry = AssetInspector.inspectBytes(
            name = "empty.xml",
            relativePath = "empty.xml",
            uriString = "file:///empty.xml",
            bytes = ByteArray(0)
        )
        assertFalse(emptyEntry.isReadable)
        assertEquals(AssetConversionStatus.CORRUPTED_OR_UNREADABLE, emptyEntry.conversionStatus)

        val nullStreamEntry = AssetInspector.inspectStream(
            name = "missing.xml",
            relativePath = "missing.xml",
            uriString = "file:///missing.xml",
            streamProvider = { null }
        )
        assertFalse(nullStreamEntry.isReadable)
        assertEquals(AssetConversionStatus.CORRUPTED_OR_UNREADABLE, nullStreamEntry.conversionStatus)
    }
}
