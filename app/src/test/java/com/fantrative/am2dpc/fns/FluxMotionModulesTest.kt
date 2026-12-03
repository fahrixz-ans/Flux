package com.fantrative.am2dpc.fns

import com.fantrative.am2dpc.fns.capcut.CapCutDraftBuilder
import com.fantrative.am2dpc.fns.capcut.CapCutDraftSpec
import com.fantrative.am2dpc.fns.capcut.DraftBuildResult
import com.fantrative.am2dpc.fns.converter.ConversionResult
import com.fantrative.am2dpc.fns.converter.ConverterEngine
import com.fantrative.am2dpc.fns.injector.BackupPolicy
import com.fantrative.am2dpc.fns.injector.DraftInjector
import com.fantrative.am2dpc.fns.injector.InjectionMode
import com.fantrative.am2dpc.fns.injector.InjectionResult
import com.fantrative.am2dpc.fns.model.CanvasSize
import com.fantrative.am2dpc.fns.model.FeatureSupportStatus
import com.fantrative.am2dpc.fns.model.MotionProject
import com.fantrative.am2dpc.fns.shizuku.ShizukuManager
import com.fantrative.am2dpc.fns.shizuku.ShizukuState
import com.fantrative.am2dpc.fns.ui.XmlImportViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FluxMotionModulesTest {

    @Test
    fun `converter engine reports Stage 2-4 active and CapCut export unsupported honestly`() {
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
        val ctor = XmlImportViewModel::class.java
            .getConstructor(android.app.Application::class.java)
        assertEquals(1, ctor.parameterCount)
    }
}
