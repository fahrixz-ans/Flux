package com.fantrative.keytravia.effects

import com.fantrative.keytravia.graph.EffectGraphEvaluator
import com.fantrative.keytravia.model.EasingType
import com.fantrative.keytravia.model.KeyframePropertyCategory
import com.fantrative.keytravia.model.LayerType
import com.fantrative.keytravia.model.TimelineKeyframe
import com.fantrative.keytravia.parser.AlightMotionXmlParser
import com.fantrative.keytravia.parser.DetailedXmlParseResult
import com.fantrative.keytravia.preview.KeyframeInterpolator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectIntelligenceAndGraphTest {

    @Test
    fun `effect registry indexes all 314 real effect definitions and separates supported from unsupported honestly`() {
        val stats = EffectRegistry.summaryStats()
        assertEquals(314, stats.total)
        assertTrue(stats.fullSupported + stats.partialSupported > 20)
        assertTrue(stats.unsupported + stats.metadataOnly > 0)

        val blurSpec = EffectRegistry.find("com.alightcreative.effects.gaussianblur")
        assertNotNull(blurSpec)
        assertTrue(blurSpec!!.supportLevel == EffectSupportLevel.FULL || blurSpec.supportLevel == EffectSupportLevel.PARTIAL)

        val fakeSpec = EffectRegistry.find("com.nonexistent.unknownfx")
        assertEquals(null, fakeSpec)
    }

    @Test
    fun `xml parser resolves top-level media pool into shape fillImage layers and builds valid EffectGraph DAG`() {
        val xml = """
            <scene title="Stage 6 Media Shape" width="1080" height="1920" fps="60" totalTime="2000">
                <media uri="content://media/external/images/99" filename="photo.jpg" type="image/jpeg" />
                <shape id="10" label="Clipped Circle" startTime="0" endTime="2000" s=".circle" fillType="media" fillImage="content://media/external/images/99" mediaFillMode="fit">
                    <transform>
                        <location value="540,960,0" />
                        <opacity value="1.0" />
                    </transform>
                    <effect id="com.alightcreative.effects.rgbsep">
                        <property name="strength" type="float" value="0.25">
                            <kf t="0.0" v="0.0" />
                            <kf t="1.0" v="0.5" e="cubicBezier(0.25,1.2,0.5,1.0)" />
                        </property>
                    </effect>
                    <effect id="com.custom.completely_unknown_fx">
                        <property name="secret" type="float" value="42" />
                    </effect>
                </shape>
                <text id="11" label="Headline" startTime="0" endTime="2000">
                    <content>KeyTravia Stage 6</content>
                </text>
            </scene>
        """.trimIndent()

        val parsed = AlightMotionXmlParser().parseDetailed(xml.byteInputStream())
        assertTrue(parsed is DetailedXmlParseResult.Success)
        val timeline = (parsed as DetailedXmlParseResult.Success).timeline

        val shapeLayer = timeline.layers.first { it.layerId == "10" }
        assertEquals(LayerType.SHAPE, shapeLayer.type)
        assertEquals("content://media/external/images/99", shapeLayer.mediaReference?.sourceUriOrPath)

        val translation = XmlToEffectTranslator.translate(timeline)
        assertTrue(translation.graph.isValid)
        assertTrue(translation.graph.topologicalOrderIds.isNotEmpty())
        assertTrue(translation.graph.supportedEffectNodeCount >= 1)
        assertTrue(translation.graph.passThroughEffectNodeCount >= 1)

        // Check EffectGraphEvaluator cache hit on repeated evaluation
        val evaluator = EffectGraphEvaluator()
        val evaluated = KeyframeInterpolator.evaluateFrame(timeline, emptyList(), 1000L)
        val activeShape = evaluated.activeLayers.first { it.layerId == "10" }
        val (applied1, stats1) = evaluator.evaluateLayerPlan(activeShape, 540, 960, gpuShaderAvailable = false)
        assertEquals(1, applied1.size) // rgbsep applied, unknown passed through
        assertEquals(1, stats1.passedThroughCount)
        assertEquals(1, stats1.cacheMisses)

        val (_, stats2) = evaluator.evaluateLayerPlan(activeShape, 540, 960, gpuShaderAvailable = false)
        assertEquals(1, stats2.cacheHits)
    }

    @Test
    fun `interpolator handles overshoot bezier, elastic, bounce, cyclic, and negative out-of-range keyframe times`() {
        val xml = """
            <scene title="Easing &amp; Edge Timing" width="1080" height="1920" fps="60" totalTime="1000">
                <shape id="1" label="Bounce Box" startTime="0" endTime="1000" s=".rect">
                    <transform>
                        <location value="540,960,0">
                            <kf t="-0.2" v="100,200,0" e="elasticOut" />
                            <kf t="1.0" v="900,1400,0" />
                        </location>
                        <rotation value="0">
                            <kf t="0.0" v="0" e="bounceOut" />
                            <kf t="1.0" v="360" />
                        </rotation>
                        <opacity value="1">
                            <kf t="0.0" v="0" e="cyclic" />
                            <kf t="1.0" v="1" />
                        </opacity>
                    </transform>
                </shape>
            </scene>
        """.trimIndent()

        val parsed = AlightMotionXmlParser().parseDetailed(xml.byteInputStream()) as DetailedXmlParseResult.Success
        val frameMid = KeyframeInterpolator.evaluateFrame(parsed.timeline, emptyList(), 500L)
        val layer = frameMid.activeLayers.first()

        // Verify negative keyframe start clamped/interpolated cleanly without NaN
        assertFalse(layer.transform.position.x.isNaN())
        assertTrue(layer.transform.position.x > 100.0)
        assertFalse(layer.transform.rotationDegrees.isNaN())
        // Cyclic easing at t=0.5 reaches peak (~1.0)
        assertTrue(layer.transform.opacity > 0.85)
    }
}
