package com.fantrative.am2dpc.fns.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class XmlFileMetadataReaderTest {

    @Test
    fun `formatFileSize formats bytes KB MB and unknown gracefully`() {
        assertEquals("Tidak diketahui", XmlFileMetadataReader.formatFileSize(null))
        assertEquals("Tidak diketahui", XmlFileMetadataReader.formatFileSize(-1L))
        assertEquals("0 Bytes", XmlFileMetadataReader.formatFileSize(0L))
        assertEquals("512 Bytes", XmlFileMetadataReader.formatFileSize(512L))
        assertEquals("1.5 KB", XmlFileMetadataReader.formatFileSize(1536L))
        assertEquals("2.50 MB", XmlFileMetadataReader.formatFileSize((2.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun `formatLastModified returns null for missing or non-positive timestamps`() {
        assertNull(XmlFileMetadataReader.formatLastModified(null))
        assertNull(XmlFileMetadataReader.formatLastModified(0L))
        assertNull(XmlFileMetadataReader.formatLastModified(-100L))
    }
}
