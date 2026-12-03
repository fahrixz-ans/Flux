package com.fantrative.am2dpc.fns.model

import android.net.Uri

data class SelectedXmlFile(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long?,
    val mimeType: String?,
    val lastModified: Long?,
    val isValidXml: Boolean,
    val validationMessage: String?,
    val isPersistedPermission: Boolean = false
)
