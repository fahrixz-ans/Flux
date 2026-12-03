package com.fantrative.keytravia.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoExportPlannerTest {

    @Test
    fun `produces even H264 dimensions preserving vertical and horizontal aspect ratios`() {
        val (vw, vh) = VideoExportPlanner.computeExportDimensions(1080, 1920, 720)
        assertEquals(720, vw)
        assertEquals(1280, vh)
        assertEquals(0, vw % 2)
        assertEquals(0, vh % 2)

        val (lw, lh) = VideoExportPlanner.computeExportDimensions(1920, 1080, 480)
        assertEquals(854, lw)
        assertEquals(480, lh)
        assertEquals(0, lw % 2)
        assertEquals(0, lh % 2)
    }

    @Test
    fun `creates accurate plans across presets and sanitizes export filenames`() {
        val plan60 = VideoExportPlanner.createPlan(
            canvasWidth = 1080,
            canvasHeight = 1920,
            durationMs = 2500L,
            resolution = ExportResolutionPreset.P1080,
            fpsPreset = ExportFpsPreset.FPS_60,
            quality = ExportQualityPreset.HIGH
        )
        assertEquals(1080, plan60.outputWidth)
        assertEquals(1920, plan60.outputHeight)
        assertEquals(60, plan60.fps)
        assertEquals(150L, plan60.totalFrames)
        assertTrue(plan60.videoBitrateBps > 10_000_000)

        assertEquals("CC_5K_237.mp4", VideoExportPlanner.sanitizeVideoFileName("CC 5K @237!"))
        assertEquals("KeyTravia_export.mp4", VideoExportPlanner.sanitizeVideoFileName("   "))
    }

    @Test
    fun `estimates ETA only from real measured throughput and avoids fake early estimates`() {
        assertNull(VideoExportPlanner.estimateRemainingMs(completedFrames = 2L, totalFrames = 100L, elapsedMs = 1500L))
        assertNull(VideoExportPlanner.estimateRemainingMs(completedFrames = 10L, totalFrames = 100L, elapsedMs = 400L))
        assertEquals("Menghitung estimasi...", VideoExportPlanner.formatEtaText(null))

        val eta = VideoExportPlanner.estimateRemainingMs(completedFrames = 20L, totalFrames = 100L, elapsedMs = 2000L)
        assertEquals(8000L, eta)
        assertEquals("Sisa waktu ~8 detik", VideoExportPlanner.formatEtaText(eta))
        assertEquals("Hampir selesai...", VideoExportPlanner.formatEtaText(200L))
    }
}
