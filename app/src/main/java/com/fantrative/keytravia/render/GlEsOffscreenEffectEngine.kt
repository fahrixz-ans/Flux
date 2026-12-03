package com.fantrative.keytravia.render

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import com.fantrative.keytravia.preview.EvaluatedEffectState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

/**
 * Offscreen EGL14 + GLES20 ping-pong Framebuffer Object (FBO) effect processor.
 * Runs shader passes offscreen on GPU when EGL Pbuffer is supported by the device;
 * gracefully reports [isHardwareContextAvailable] = false on headless/test runtimes so the
 * Canvas/Skia hybrid fallback produces deterministic parity without crashing.
 */
class GlEsOffscreenEffectEngine {

    private var eglDisplay: EGLDisplay? = null
    private var eglContext: EGLContext? = null
    private var eglSurface: EGLSurface? = null
    private var initialized = false
    private var available = false

    private val shaderManager = ShaderProgramManager()
    private val fbos = IntArray(2)
    private val textures = IntArray(3) // 0=src, 1=ping, 2=pong
    private var currentFboWidth = 0
    private var currentFboHeight = 0
    private var pixelReadBuffer: ByteBuffer? = null

    val isHardwareContextAvailable: Boolean
        get() {
            ensureInitialized()
            return available
        }

    fun applySupportedShaderPass(
        bitmap: Bitmap,
        effect: EvaluatedEffectState,
        localTimeMs: Long
    ): Boolean {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return false
        ensureInitialized()
        if (!available) return false

        val short = effect.id.substringAfterLast('.').lowercase()
        val shaderKey = mapEffectToShaderKey(short) ?: return false

        return runCatching {
            makeCurrent()
            ensureFboAndTextures(bitmap.width, bitmap.height)

            // Upload input bitmap into texture[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[0])
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)

            val w = bitmap.width
            val h = bitmap.height
            GLES20.glViewport(0, 0, w, h)

            var activeInputTex = textures[0]
            var activeTargetFboIndex = 0

            if (shaderKey == ShaderProgramManager.KEY_BLUR) {
                val strength = effect.scalar("strength", 0.25).toFloat().coerceIn(0.02f, 2.5f)
                val radiusPx = (strength * 14f).coerceIn(1f, 32f)
                val passes = if (radiusPx > 12f) 2 else 1
                for (p in 0 until passes) {
                    // Horizontal pass -> FBO 0 (texture 1)
                    renderPass(
                        shaderKey = shaderKey,
                        inputTex = activeInputTex,
                        targetFbo = fbos[0]
                    ) { progId ->
                        val off = GLES20.glGetUniformLocation(progId, "uTexelOffset")
                        GLES20.glUniform2f(off, radiusPx / w.toFloat(), 0f)
                    }
                    // Vertical pass -> FBO 1 (texture 2)
                    renderPass(
                        shaderKey = shaderKey,
                        inputTex = textures[1],
                        targetFbo = fbos[1]
                    ) { progId ->
                        val off = GLES20.glGetUniformLocation(progId, "uTexelOffset")
                        GLES20.glUniform2f(off, 0f, radiusPx / h.toFloat())
                    }
                    activeInputTex = textures[2]
                    activeTargetFboIndex = 1
                }
            } else {
                renderPass(
                    shaderKey = shaderKey,
                    inputTex = activeInputTex,
                    targetFbo = fbos[0]
                ) { progId ->
                    bindEffectUniforms(progId, shaderKey, short, effect, localTimeMs, w, h)
                }
                activeTargetFboIndex = 0
            }

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbos[activeTargetFboIndex])
            val neededBytes = w * h * 4
            val buf = pixelReadBuffer?.takeIf { it.capacity() >= neededBytes }
                ?: ByteBuffer.allocateDirect(neededBytes).order(ByteOrder.LITTLE_ENDIAN).also {
                    pixelReadBuffer = it
                }
            buf.clear()
            GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
            buf.rewind()
            bitmap.copyPixelsFromBuffer(buf)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            true
        }.getOrDefault(false)
    }

    private fun renderPass(
        shaderKey: String,
        inputTex: Int,
        targetFbo: Int,
        bindUniforms: (Int) -> Unit
    ) {
        val prog = shaderManager.getOrCompile(shaderKey) ?: return
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targetFbo)
        GLES20.glUseProgram(prog.programId)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, inputTex)
        if (prog.samplerHandle >= 0) {
            GLES20.glUniform1i(prog.samplerHandle, 0)
        }
        bindUniforms(prog.programId)

        val quad = shaderManager.quadBuffer
        quad.position(0)
        GLES20.glVertexAttribPointer(prog.posHandle, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(prog.posHandle)

        quad.position(2)
        GLES20.glVertexAttribPointer(prog.texHandle, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(prog.texHandle)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun bindEffectUniforms(
        progId: Int,
        shaderKey: String,
        shortId: String,
        effect: EvaluatedEffectState,
        localTimeMs: Long,
        width: Int,
        height: Int
    ) {
        when (shaderKey) {
            ShaderProgramManager.KEY_COLOR_GRADE -> {
                val exposure = if (shortId.contains("exposure")) effect.scalar("exposure", 0.0).toFloat() else 0f
                val brightness = if (shortId.contains("brightcont")) effect.scalar("brightness", 0.0).toFloat() else 0f
                val contrast = if (shortId.contains("brightcont")) (1.0 + effect.scalar("contrast", 0.0)).toFloat().coerceIn(0.1f, 3f) else 1f
                val sat = if (shortId.contains("satvib")) (1.0 + effect.scalar("saturation", 0.0)).toFloat().coerceIn(0f, 3f) else 1f
                val inv = if (shortId.contains("invert")) 1f else 0f

                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uExposure"), exposure)
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uBrightness"), brightness)
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uContrast"), contrast)
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uSaturation"), sat)
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uInvert"), inv)
            }

            ShaderProgramManager.KEY_RGB_SPLIT -> {
                val strength = effect.scalar("strength", 0.15).toFloat().coerceIn(0f, 1f) * 0.035f
                val angleRad = Math.toRadians(effect.scalar("angle", 0.0))
                val dx = (cos(angleRad) * strength).toFloat()
                val dy = (sin(angleRad) * strength).toFloat()
                GLES20.glUniform2f(GLES20.glGetUniformLocation(progId, "uOffset"), dx, dy)
            }

            ShaderProgramManager.KEY_VIGNETTE -> {
                val scale = effect.scalar("size", effect.scalar("scale", 0.72)).toFloat().coerceIn(0.1f, 1.4f)
                val feather = effect.scalar("feather", 0.35).toFloat().coerceIn(0.05f, 1f)
                val strength = effect.scalar("strength", 0.6).toFloat().coerceIn(0f, 1f)
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uScale"), scale)
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uFeather"), feather)
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uStrength"), strength)
            }

            ShaderProgramManager.KEY_SHARPEN -> {
                val amount = effect.scalar("strength", 0.35).toFloat().coerceIn(0f, 2f)
                GLES20.glUniform2f(GLES20.glGetUniformLocation(progId, "uTexelSize"), 1f / width.toFloat(), 1f / height.toFloat())
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uAmount"), amount)
            }

            ShaderProgramManager.KEY_WAVE_WARP -> {
                val phase = effect.scalar("phase", (localTimeMs / 1000.0)).toFloat()
                val spacing = effect.scalar("spacing", 8.0).toFloat().coerceIn(1f, 60f)
                val mag = effect.scalar("magnitude", 2.0).toFloat().coerceIn(0f, 40f) * 0.008f
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uPhase"), phase)
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uSpacing"), spacing)
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uMagnitude"), mag)
            }

            ShaderProgramManager.KEY_SQUEEZE -> {
                val strength = effect.scalar("strength", 0.35).toFloat().coerceIn(-1.5f, 1.5f)
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uStrength"), strength)
            }

            ShaderProgramManager.KEY_TILE_MIRROR -> {
                val crop = effect.scalar("crop", 1.0).toFloat().coerceIn(1f, 8f)
                val mirror = if (effect.bool("mirror", shortId.contains("mirror"))) 1f else 0f
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uCrop"), crop)
                GLES20.glUniform1f(GLES20.glGetUniformLocation(progId, "uMirror"), mirror)
            }
        }
    }

    private fun mapEffectToShaderKey(shortId: String): String? = when {
        shortId.contains("exposure") ||
            shortId.contains("brightcont") ||
            shortId.contains("satvib") ||
            shortId.contains("invert") -> ShaderProgramManager.KEY_COLOR_GRADE
        shortId.contains("rgbsep") -> ShaderProgramManager.KEY_RGB_SPLIT
        shortId.contains("vignette") -> ShaderProgramManager.KEY_VIGNETTE
        shortId.contains("gaussianblur") -> ShaderProgramManager.KEY_BLUR
        shortId.contains("sharpen") -> ShaderProgramManager.KEY_SHARPEN
        shortId.contains("wavewarp") -> ShaderProgramManager.KEY_WAVE_WARP
        shortId.contains("squeeze") -> ShaderProgramManager.KEY_SQUEEZE
        shortId.contains("tile") || shortId.contains("mirror") -> ShaderProgramManager.KEY_TILE_MIRROR
        else -> null
    }

    private fun ensureInitialized() {
        if (initialized) return
        initialized = true
        available = runCatching {
            val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            eglDisplay = dpy
            if (dpy == null || dpy === EGL14.EGL_NO_DISPLAY) return@runCatching false
            val ver = IntArray(2)
            if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) return@runCatching false

            val configAttribs = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(dpy, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
                return@runCatching false
            }

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            val ctx = EGL14.eglCreateContext(dpy, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            eglContext = ctx
            if (ctx == null || ctx === EGL14.EGL_NO_CONTEXT) return@runCatching false

            val pbufferAttribs = intArrayOf(EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE)
            val surf = EGL14.eglCreatePbufferSurface(dpy, configs[0], pbufferAttribs, 0)
            eglSurface = surf
            if (surf == null || surf === EGL14.EGL_NO_SURFACE) return@runCatching false

            makeCurrent()
            true
        }.getOrDefault(false)

        if (!available) {
            release()
            initialized = true
            available = false
        }
    }

    private fun makeCurrent() {
        val dpy = eglDisplay
        val surf = eglSurface
        val ctx = eglContext
        if (dpy != null && dpy !== EGL14.EGL_NO_DISPLAY &&
            surf != null && surf !== EGL14.EGL_NO_SURFACE &&
            ctx != null && ctx !== EGL14.EGL_NO_CONTEXT
        ) {
            EGL14.eglMakeCurrent(dpy, surf, surf, ctx)
        }
    }

    private fun ensureFboAndTextures(width: Int, height: Int) {
        if (currentFboWidth == width && currentFboHeight == height && textures[0] != 0) return

        if (textures[0] != 0) GLES20.glDeleteTextures(3, textures, 0)
        if (fbos[0] != 0) GLES20.glDeleteFramebuffers(2, fbos, 0)

        GLES20.glGenTextures(3, textures, 0)
        for (tex in textures) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        }

        GLES20.glGenFramebuffers(2, fbos, 0)
        for (i in 0..1) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbos[i])
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER,
                GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D,
                textures[i + 1],
                0
            )
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        currentFboWidth = width
        currentFboHeight = height
    }

    fun release() {
        val dpy = eglDisplay
        if (dpy != null && dpy !== EGL14.EGL_NO_DISPLAY) {
            runCatching {
                makeCurrent()
                shaderManager.releaseAll()
                if (textures[0] != 0) GLES20.glDeleteTextures(3, textures, 0)
                if (fbos[0] != 0) GLES20.glDeleteFramebuffers(2, fbos, 0)
            }
            runCatching {
                EGL14.eglMakeCurrent(
                    dpy,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
            }
            val surf = eglSurface
            if (surf != null && surf !== EGL14.EGL_NO_SURFACE) runCatching { EGL14.eglDestroySurface(dpy, surf) }
            val ctx = eglContext
            if (ctx != null && ctx !== EGL14.EGL_NO_CONTEXT) runCatching { EGL14.eglDestroyContext(dpy, ctx) }
            runCatching { EGL14.eglTerminate(dpy) }
        }
        for (i in textures.indices) textures[i] = 0
        for (i in fbos.indices) fbos[i] = 0
        eglSurface = null
        eglContext = null
        eglDisplay = null
        currentFboWidth = 0
        currentFboHeight = 0
        pixelReadBuffer = null
        available = false
        initialized = false
    }
}
