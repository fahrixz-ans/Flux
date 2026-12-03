package com.fantrative.keytravia.effects

enum class EffectSupportLevel(val label: String) {
    FULL("Didukung Penuh (Preview & Export)"),
    PARTIAL("Didukung Sebagian (Adaptasi Canvas/Shader)"),
    METADATA_ONLY("Hanya Metadata XML (Pass-through)"),
    UNSUPPORTED("Tidak Didukung (Pass-through Aman)")
}

enum class EffectRendererBackend(val label: String) {
    GLES_SHADER("GLES 2.0 / GLSL Fragment"),
    CANVAS_FILTER("Skia / Android Canvas Filter"),
    TRANSFORM_MODIFIER("Transformasi Geometri"),
    COMPOSITE_MASK("Blending & Masking"),
    NONE("Tanpa Render Visual")
}

data class EffectParamSpec(
    val id: String,
    val controlType: String,
    val defaultValue: String,
    val minValue: String = "",
    val maxValue: String = ""
)

data class EffectDefinitionSpec(
    val id: String,
    val category: String,
    val displayName: String,
    val hasShader: Boolean,
    val hasScript: Boolean,
    val passCount: Int,
    val supportLevel: EffectSupportLevel,
    val backend: EffectRendererBackend,
    val params: List<EffectParamSpec> = emptyList(),
    val note: String? = null
)
