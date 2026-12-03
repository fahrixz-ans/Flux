package com.fantrative.keytravia.render

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

data class CompiledShaderProgram(
    val name: String,
    val programId: Int,
    val posHandle: Int,
    val texHandle: Int,
    val samplerHandle: Int,
    val isFallback: Boolean,
    val errorLog: String? = null
)

/**
 * Compiles, caches, and validates GLES 2.0 fragment shaders for KeyTravia effects,
 * with automatic fallback to a clean passthrough shader if a device GPU driver rejects a shader.
 */
class ShaderProgramManager {

    private val programs = HashMap<String, CompiledShaderProgram>()
    private val diagnosticLogs = mutableListOf<String>()

    val quadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(QUAD_VERTICES.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(QUAD_VERTICES)
        .apply { position(0) }

    fun getOrCompile(shaderKey: String): CompiledShaderProgram? {
        programs[shaderKey]?.let { return it }

        val fragSource = FRAGMENT_SHADERS[shaderKey] ?: FRAGMENT_SHADERS[KEY_PASSTHROUGH]!!
        val compiled = compileProgram(shaderKey, VERTEX_SHADER, fragSource, isFallback = false)
        if (compiled != null) {
            programs[shaderKey] = compiled
            return compiled
        }

        if (shaderKey != KEY_PASSTHROUGH) {
            val fallback = compileProgram(KEY_PASSTHROUGH, VERTEX_SHADER, FRAGMENT_SHADERS[KEY_PASSTHROUGH]!!, isFallback = true)
            if (fallback != null) {
                programs[shaderKey] = fallback
                return fallback
            }
        }
        return null
    }

    fun getDiagnosticLogs(): List<String> = diagnosticLogs.toList()

    fun releaseAll() {
        programs.values.distinctBy { it.programId }.forEach { prog ->
            if (prog.programId != 0) {
                runCatching { GLES20.glDeleteProgram(prog.programId) }
            }
        }
        programs.clear()
    }

    private fun compileProgram(
        name: String,
        vertSrc: String,
        fragSrc: String,
        isFallback: Boolean
    ): CompiledShaderProgram? {
        val vShader = compileSingleShader(GLES20.GL_VERTEX_SHADER, vertSrc, "$name.vert")
        val fShader = compileSingleShader(GLES20.GL_FRAGMENT_SHADER, fragSrc, "$name.frag")
        if (vShader == 0 || fShader == 0) {
            if (vShader != 0) runCatching { GLES20.glDeleteShader(vShader) }
            if (fShader != 0) runCatching { GLES20.glDeleteShader(fShader) }
            return null
        }

        val program = GLES20.glCreateProgram()
        if (program == 0) return null

        GLES20.glAttachShader(program, vShader)
        GLES20.glAttachShader(program, fShader)
        GLES20.glLinkProgram(program)

        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vShader)
        GLES20.glDeleteShader(fShader)

        if (linkStatus[0] != GLES20.GL_TRUE) {
            val log = GLES20.glGetProgramInfoLog(program)
            diagnosticLogs += "Link error ($name): $log"
            GLES20.glDeleteProgram(program)
            return null
        }

        return CompiledShaderProgram(
            name = name,
            programId = program,
            posHandle = GLES20.glGetAttribLocation(program, "aPos"),
            texHandle = GLES20.glGetAttribLocation(program, "aTex"),
            samplerHandle = GLES20.glGetUniformLocation(program, "uTex"),
            isFallback = isFallback
        )
    }

    private fun compileSingleShader(type: Int, source: String, label: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] != GLES20.GL_TRUE) {
            val log = GLES20.glGetShaderInfoLog(shader)
            diagnosticLogs += "Compile error ($label): $log"
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        const val KEY_PASSTHROUGH = "passthrough"
        const val KEY_COLOR_GRADE = "color_grade"
        const val KEY_RGB_SPLIT = "rgb_split"
        const val KEY_VIGNETTE = "vignette"
        const val KEY_BLUR = "blur"
        const val KEY_SHARPEN = "sharpen"
        const val KEY_WAVE_WARP = "wave_warp"
        const val KEY_SQUEEZE = "squeeze"
        const val KEY_TILE_MIRROR = "tile_mirror"

        private val QUAD_VERTICES = floatArrayOf(
            -1f, -1f, 0f, 0f,
             1f, -1f, 1f, 0f,
            -1f,  1f, 0f, 1f,
             1f,  1f, 1f, 1f
        )

        private const val VERTEX_SHADER = """
            attribute vec2 aPos;
            attribute vec2 aTex;
            varying vec2 vTex;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vTex = aTex;
            }
        """

        private val FRAGMENT_SHADERS = mapOf(
            KEY_PASSTHROUGH to """
                precision mediump float;
                varying vec2 vTex;
                uniform sampler2D uTex;
                void main() {
                    gl_FragColor = texture2D(uTex, vTex);
                }
            """.trimIndent(),

            KEY_COLOR_GRADE to """
                precision mediump float;
                varying vec2 vTex;
                uniform sampler2D uTex;
                uniform float uExposure;
                uniform float uBrightness;
                uniform float uContrast;
                uniform float uSaturation;
                uniform float uInvert;
                void main() {
                    vec4 c = texture2D(uTex, vTex);
                    vec3 rgb = c.rgb * pow(2.0, uExposure);
                    rgb += vec3(uBrightness);
                    rgb = (rgb - 0.5) * uContrast + 0.5;
                    float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
                    rgb = mix(vec3(luma), rgb, uSaturation);
                    rgb = mix(rgb, vec3(1.0) - clamp(rgb, 0.0, 1.0), uInvert);
                    gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), c.a);
                }
            """.trimIndent(),

            KEY_RGB_SPLIT to """
                precision mediump float;
                varying vec2 vTex;
                uniform sampler2D uTex;
                uniform vec2 uOffset;
                void main() {
                    float r = texture2D(uTex, clamp(vTex + uOffset, 0.0, 1.0)).r;
                    vec4 ga = texture2D(uTex, vTex);
                    float b = texture2D(uTex, clamp(vTex - uOffset, 0.0, 1.0)).b;
                    gl_FragColor = vec4(r, ga.g, b, ga.a);
                }
            """.trimIndent(),

            KEY_VIGNETTE to """
                precision mediump float;
                varying vec2 vTex;
                uniform sampler2D uTex;
                uniform float uScale;
                uniform float uFeather;
                uniform float uStrength;
                void main() {
                    vec4 c = texture2D(uTex, vTex);
                    float dist = distance(vTex, vec2(0.5, 0.5)) * 1.4142;
                    float edge = smoothstep(max(0.05, uScale - uFeather), min(1.5, uScale + uFeather), dist);
                    vec3 darkened = c.rgb * (1.0 - edge * clamp(uStrength, 0.0, 1.0));
                    gl_FragColor = vec4(darkened, c.a);
                }
            """.trimIndent(),

            KEY_BLUR to """
                precision mediump float;
                varying vec2 vTex;
                uniform sampler2D uTex;
                uniform vec2 uTexelOffset;
                void main() {
                    vec4 sum = texture2D(uTex, vTex) * 0.227027;
                    sum += texture2D(uTex, clamp(vTex + uTexelOffset * 1.3846, 0.0, 1.0)) * 0.316216;
                    sum += texture2D(uTex, clamp(vTex - uTexelOffset * 1.3846, 0.0, 1.0)) * 0.316216;
                    sum += texture2D(uTex, clamp(vTex + uTexelOffset * 3.2307, 0.0, 1.0)) * 0.070270;
                    sum += texture2D(uTex, clamp(vTex - uTexelOffset * 3.2307, 0.0, 1.0)) * 0.070270;
                    gl_FragColor = sum;
                }
            """.trimIndent(),

            KEY_SHARPEN to """
                precision mediump float;
                varying vec2 vTex;
                uniform sampler2D uTex;
                uniform vec2 uTexelSize;
                uniform float uAmount;
                void main() {
                    vec4 center = texture2D(uTex, vTex);
                    vec4 n = texture2D(uTex, clamp(vTex + vec2(0.0, uTexelSize.y), 0.0, 1.0));
                    vec4 s = texture2D(uTex, clamp(vTex - vec2(0.0, uTexelSize.y), 0.0, 1.0));
                    vec4 e = texture2D(uTex, clamp(vTex + vec2(uTexelSize.x, 0.0), 0.0, 1.0));
                    vec4 w = texture2D(uTex, clamp(vTex - vec2(uTexelSize.x, 0.0), 0.0, 1.0));
                    vec3 sharp = center.rgb * (1.0 + 4.0 * uAmount) - (n.rgb + s.rgb + e.rgb + w.rgb) * uAmount;
                    gl_FragColor = vec4(clamp(sharp, 0.0, 1.0), center.a);
                }
            """.trimIndent(),

            KEY_WAVE_WARP to """
                precision mediump float;
                varying vec2 vTex;
                uniform sampler2D uTex;
                uniform float uPhase;
                uniform float uSpacing;
                uniform float uMagnitude;
                void main() {
                    float wave = sin((vTex.y * uSpacing + uPhase) * 6.2831853) * uMagnitude;
                    vec2 uv = clamp(vec2(vTex.x + wave, vTex.y), 0.0, 1.0);
                    gl_FragColor = texture2D(uTex, uv);
                }
            """.trimIndent(),

            KEY_SQUEEZE to """
                precision mediump float;
                varying vec2 vTex;
                uniform sampler2D uTex;
                uniform float uStrength;
                void main() {
                    vec2 d = vTex - vec2(0.5);
                    float r = length(d);
                    float factor = 1.0 + uStrength * (0.5 - r);
                    vec2 uv = clamp(vec2(0.5) + d * factor, 0.0, 1.0);
                    gl_FragColor = texture2D(uTex, uv);
                }
            """.trimIndent(),

            KEY_TILE_MIRROR to """
                precision mediump float;
                varying vec2 vTex;
                uniform sampler2D uTex;
                uniform float uCrop;
                uniform float uMirror;
                void main() {
                    vec2 uv = fract(vTex * max(1.0, uCrop));
                    if (uMirror > 0.5) {
                        vec2 idx = floor(vTex * max(1.0, uCrop));
                        if (mod(idx.x, 2.0) >= 1.0) uv.x = 1.0 - uv.x;
                        if (mod(idx.y, 2.0) >= 1.0) uv.y = 1.0 - uv.y;
                    }
                    gl_FragColor = texture2D(uTex, uv);
                }
            """.trimIndent()
        )
    }
}
