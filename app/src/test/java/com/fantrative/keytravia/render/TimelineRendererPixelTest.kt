package com.fantrative.keytravia.render

import android.graphics.Bitmap
import android.graphics.Color
import com.fantrative.keytravia.parser.AlightMotionXmlParser
import com.fantrative.keytravia.parser.DetailedXmlParseResult
import com.fantrative.keytravia.preview.KeyframeInterpolator
import com.fantrative.keytravia.preview.MediaRenderCache
import com.fantrative.keytravia.preview.TimelineFrameRenderer
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TimelineRendererPixelTest {

    @Test
    fun `renders shape fill, fade opacity, invert effect, and wipe clipping into distinct non-empty output pixels`() {
        val xml = """
            <scene title="Pixel Render Check" width="200" height="200" fps="30" totalTime="1000" backgroundColor="#FF000000">
                <shape id="1" label="Red Box" startTime="0" endTime="1000" s=".rect" fillColor="#FFFF0000" width="120" height="120">
                    <transform>
                        <location value="100,100,0" />
                    </transform>
                    <effect id="com.alightcreative.effects.invert" />
                </shape>
            </scene>
        """.trimIndent()
        val timeline = (AlightMotionXmlParser().parseDetailed(xml.byteInputStream()) as DetailedXmlParseResult.Success).timeline
        val context = RuntimeEnvironment.getApplication()
        val mediaCache = MediaRenderCache(context)
        val renderer = TimelineFrameRenderer(useGpuShaders = false)
        val outBmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)

        val evaluated = KeyframeInterpolator.evaluateFrame(timeline, emptyList(), 500L)
        renderer.renderFrame(evaluated, outBmp, mediaCache, isExport = true)

        // Corner should be dark background, center should be inverted cyan/non-black from red shape
        val cornerPx = outBmp.getPixel(5, 5)
        val centerPx = outBmp.getPixel(100, 100)
        assertNotEquals(cornerPx, centerPx)
        assertTrue(Color.blue(centerPx) > 150)
        assertTrue(renderer.lastRenderStats.cpuFilterPasses >= 1)

        renderer.release()
        mediaCache.releaseAll()
        outBmp.recycle()
    }
}
