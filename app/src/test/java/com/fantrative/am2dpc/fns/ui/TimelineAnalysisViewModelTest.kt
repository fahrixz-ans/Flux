package com.fantrative.am2dpc.fns.ui

import com.fantrative.am2dpc.fns.parser.AlightMotionXmlParser
import com.fantrative.am2dpc.fns.parser.DetailedXmlParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineAnalysisViewModelTest {

    @Test
    fun `filters layers and tracks selected layer detail accurately`() {
        val xml = """
            <scene title="VM Test" width="1080" height="1920" fps="60" totalTime="4000">
                <media id="1" label="Video Clip" startTime="0" endTime="4000" src="content://clip.mp4" />
                <audio id="2" label="Audio Track" startTime="0" endTime="4000" src="content://audio.mp3" />
                <shape id="3" label="Shape FX" startTime="500" endTime="2500">
                    <transform>
                        <location value="540,960">
                            <kf t="0.0" v="540,1200" />
                        </location>
                    </transform>
                    <effect id="com.unknown.fx" />
                </shape>
                <nullobj id="4" label="Master Null" startTime="0" endTime="4000" />
            </scene>
        """.trimIndent()

        val timeline = (AlightMotionXmlParser().parseDetailed(xml.byteInputStream()) as DetailedXmlParseResult.Success).timeline
        val viewModel = TimelineAnalysisViewModel()
        viewModel.loadTimeline(timeline)

        assertEquals(4, viewModel.uiState.value.filteredLayers.size)
        assertNull(viewModel.uiState.value.selectedLayer)

        viewModel.setFilter(TimelineLayerFilter.MEDIA)
        assertEquals(1, viewModel.uiState.value.filteredLayers.size)
        assertEquals("Video Clip", viewModel.uiState.value.filteredLayers.first().name)

        viewModel.setFilter(TimelineLayerFilter.WITH_WARNINGS)
        assertEquals(1, viewModel.uiState.value.filteredLayers.size)
        assertEquals("Shape FX", viewModel.uiState.value.filteredLayers.first().name)

        val shapeKey = viewModel.uiState.value.filteredLayers.first().internalKey
        viewModel.selectLayer(shapeKey)
        assertNotNull(viewModel.uiState.value.selectedLayer)
        assertEquals("Shape FX", viewModel.uiState.value.selectedLayer?.name)

        viewModel.setZoom(2.5f)
        assertEquals(2.5f, viewModel.uiState.value.timelineZoom, 0.001f)

        viewModel.clearSelection()
        assertNull(viewModel.uiState.value.selectedLayer)
    }
}
