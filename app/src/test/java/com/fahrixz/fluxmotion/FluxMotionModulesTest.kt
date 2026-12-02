package com.fahrixz.fluxmotion

import com.fahrixz.fluxmotion.capcut.CapCutDraftBuilder
import com.fahrixz.fluxmotion.capcut.CapCutDraftSpec
import com.fahrixz.fluxmotion.capcut.DraftBuildResult
import com.fahrixz.fluxmotion.converter.ConversionResult
import com.fahrixz.fluxmotion.converter.ConverterEngine
import com.fahrixz.fluxmotion.injector.BackupPolicy
import com.fahrixz.fluxmotion.injector.DraftInjector
import com.fahrixz.fluxmotion.injector.InjectionMode
import com.fahrixz.fluxmotion.injector.InjectionResult
import com.fahrixz.fluxmotion.model.CanvasSize
import com.fahrixz.fluxmotion.model.FeatureSupportStatus
import com.fahrixz.fluxmotion.model.MotionProject
import com.fahrixz.fluxmotion.shizuku.ShizukuManager
import com.fahrixz.fluxmotion.shizuku.ShizukuState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FluxMotionModulesTest {

    @Test
    fun `converter engine reports Phase 1 active and Phase 2 unsupported honestly`() {
        val engine = ConverterEngine()
        val capabilities = engine.getCapabilities()

        assertTrue(capabilities.any { it.status == FeatureSupportStatus.SUPPORTED_PHASE_1 })
        assertTrue(capabilities.any { it.status == FeatureSupportStatus.UNSUPPORTED })

        val sampleProject = MotionProject(
            title = "Test Motion",
            rootTagName = "scene",
            canvasSize = CanvasSize(1080, 1920),
            fps = 60,
            durationMs = 4000L,
            isDurationDerived = false,
            backgroundColorHex = "#ff0b0914",
            layers = emptyList(),
            bookmarkCount = 0,
            totalKeyframes = 12,
            totalEffects = 2,
            totalEasings = 6
        )

        val result = engine.evaluateAndPrepareConversion(sampleProject)
        assertTrue(result is ConversionResult.Unsupported)
        val unsupported = result as ConversionResult.Unsupported
        assertEquals("Belum didukung", unsupported.headline)
        assertTrue(unsupported.pendingModules.isNotEmpty())
    }

    @Test
    fun `capcut builder injector and shizuku manager report honest unavailable status`() {
        val builder = CapCutDraftBuilder()
        assertFalse(builder.isAvailable())
        val buildResult = builder.buildDraftStructure(
            CapCutDraftSpec("Draft", 1080, 1920, 60, 3000L, 2),
            emptyList()
        )
        assertTrue(buildResult is DraftBuildResult.Unsupported)

        val injector = DraftInjector()
        assertFalse(injector.isAvailable())
        val injectResult = injector.injectIntoDraft(
            target = null,
            mode = InjectionMode.CREATE_NEW_DRAFT,
            backupPolicy = BackupPolicy(autoBackupBeforeModify = true)
        )
        assertTrue(injectResult is InjectionResult.Unsupported)

        val shizuku = ShizukuManager().checkStatus()
        assertEquals(ShizukuState.NOT_INTEGRATED, shizuku.state)
        assertEquals("Belum didukung", shizuku.state.statusLabel)
    }

    @Test
    fun `xml import viewmodel exposes single-arg Application constructor for AndroidViewModelFactory`() {
        val ctor = com.fahrixz.fluxmotion.ui.XmlImportViewModel::class.java
            .getConstructor(android.app.Application::class.java)
        assertEquals(1, ctor.parameterCount)
    }
}
