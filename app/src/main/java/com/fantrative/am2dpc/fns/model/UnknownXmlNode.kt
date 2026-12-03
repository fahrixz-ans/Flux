package com.fantrative.am2dpc.fns.model

/**
 * Preserves unrecognized XML elements, attributes, text values, and nested children
 * encountered during Alight Motion XML parsing so no unknown project metadata is discarded.
 */
data class UnknownXmlNode(
    val tagName: String,
    val attributes: Map<String, String> = emptyMap(),
    val textContent: String? = null,
    val children: List<UnknownXmlNode> = emptyList(),
    val rawFragment: String? = null
) {
    val totalNodeCount: Int
        get() = 1 + children.sumOf { it.totalNodeCount }
}
