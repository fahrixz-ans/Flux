package com.fantrative.keytravia

import com.fantrative.keytravia.capcut.CapCutDraftBuilder
import com.fantrative.keytravia.capcut.CapCutDraftSpec
import com.fantrative.keytravia.capcut.DraftBuildResult
import com.fantrative.keytravia.converter.ConversionResult
import com.fantrative.keytravia.converter.ConverterEngine
import com.fantrative.keytravia.injector.BackupPolicy
import com.fantrative.keytravia.injector.DraftInjector
import com.fantrative.keytravia.injector.InjectionMode
import com.fantrative.keytravia.injector.InjectionResult
import com.fantrative.keytravia.model.CanvasSize
import com.fantrative.keytravia.model.FeatureSupportStatus
import com.fantrative.keytravia.model.MotionProject
import com.fantrative.keytravia.shizuku.ShizukuManager
import com.fantrative.keytravia.shizuku.ShizukuState
import com.fantrative.keytravia.ui.XmlImportViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FluxMotionModulesTest {

    @Test
    fun `converter engine reports Stage 6 active and partial capabilities honestly`() {
        val engine = ConverterEngine()
        val capabilities = engine.getCapabilities()

        assertTrue(capabilities.any { it.status == FeatureSupportStatus.SUPPORTED_PHASE_1 })
        assertTrue(capabilities.any { it.status == FeatureSupportStatus.PARTIAL })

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
        assertTrue(unsupported.headline.isNotBlank())
        assertTrue(unsupported.detail.contains("layer", ignoreCase = true))
    }

    @Test
    fun `capcut builder injector and shizuku manager expose Stage 6 capabilities and guardrails`() {
        val builder = CapCutDraftBuilder()
        assertTrue(builder.isAvailable())
        val emptyBuildResult = builder.buildDraftStructure(
            CapCutDraftSpec("Draft", 1080, 1920, 60, 3000L, 0),
            emptyList()
        )
        assertTrue(emptyBuildResult is DraftBuildResult.Unsupported)

        val injector = DraftInjector()
        assertTrue(injector.isAvailable())
        val injectResult = injector.injectIntoDraft(
            target = null,
            mode = InjectionMode.CREATE_NEW_DRAFT,
            backupPolicy = BackupPolicy(autoBackupBeforeModify = true)
        )
        assertTrue(injectResult is InjectionResult.Failed)

        val shizuku = ShizukuManager().checkStatus()
        assertEquals(ShizukuState.UNAVAILABLE, shizuku.state)
        assertEquals("Tidak aktif / Belum terpasang", shizuku.state.statusLabel)
    }

    @Test
    fun `xml import viewmodel exposes single-arg Application constructor for AndroidViewModelFactory`() {
        val ctor = XmlImportViewModel::class.java
            .getConstructor(android.app.Application::class.java)
        assertEquals(1, ctor.parameterCount)
    }
}
