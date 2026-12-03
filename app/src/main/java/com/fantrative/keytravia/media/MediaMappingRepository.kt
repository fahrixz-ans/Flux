package com.fantrative.keytravia.media

import android.content.Context
import android.content.SharedPreferences

/**
 * Persistence contract for mapping original Alight Motion media references to relinked SAF URIs.
 */
interface MediaMappingStore {
    fun getMapping(originalRefKey: String): PersistedMediaMapping?
    fun getAllMappings(): Map<String, PersistedMediaMapping>
    fun saveMapping(mapping: PersistedMediaMapping)
    fun removeMapping(originalRefKey: String)
    fun clearAll()
}

/**
 * Dependency-free escaping codec so mapping persistence works identically in pure JVM unit tests
 * and on Android SharedPreferences without depending on Android stub classes.
 */
object MediaMappingCodec {
    private const val RECORD_SEPARATOR = "\u001E"
    private const val FIELD_SEPARATOR = "\u001F"

    fun encode(mappings: Map<String, PersistedMediaMapping>): String {
        if (mappings.isEmpty()) return ""
        return mappings.values.joinToString(RECORD_SEPARATOR) { m ->
            listOf(
                escape(m.originalRefKey),
                escape(m.originalRef.orEmpty()),
                escape(m.relinkedUri),
                escape(m.relinkedFileName.orEmpty()),
                escape(m.mimeType.orEmpty()),
                m.durationMs?.toString().orEmpty(),
                m.fileSizeBytes?.toString().orEmpty(),
                m.updatedAtEpochMs.toString()
            ).joinToString(FIELD_SEPARATOR)
        }
    }

    fun decode(raw: String?): Map<String, PersistedMediaMapping> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, PersistedMediaMapping>()
        raw.split(RECORD_SEPARATOR).forEach { record ->
            if (record.isBlank()) return@forEach
            val fields = record.split(FIELD_SEPARATOR)
            if (fields.size < 8) return@forEach
            val key = unescape(fields[0])
            val uri = unescape(fields[2])
            if (key.isBlank() || uri.isBlank()) return@forEach
            result[key] = PersistedMediaMapping(
                originalRefKey = key,
                originalRef = unescape(fields[1]).takeIf { it.isNotEmpty() },
                relinkedUri = uri,
                relinkedFileName = unescape(fields[3]).takeIf { it.isNotEmpty() },
                mimeType = unescape(fields[4]).takeIf { it.isNotEmpty() },
                durationMs = fields[5].toLongOrNull(),
                fileSizeBytes = fields[6].toLongOrNull(),
                updatedAtEpochMs = fields[7].toLongOrNull() ?: 0L
            )
        }
        return result
    }

    private fun escape(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\u001E", "\\r")
            .replace("\u001F", "\\f")
    }

    private fun unescape(value: String): String {
        if (!value.contains('\\')) return value
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (val next = value[i + 1]) {
                    '\\' -> out.append('\\')
                    'r' -> out.append('\u001E')
                    'f' -> out.append('\u001F')
                    else -> out.append(next)
                }
                i += 2
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }
}

class InMemoryMediaMappingStore : MediaMappingStore {
    private val map = LinkedHashMap<String, PersistedMediaMapping>()

    override fun getMapping(originalRefKey: String): PersistedMediaMapping? = map[originalRefKey]

    override fun getAllMappings(): Map<String, PersistedMediaMapping> = map.toMap()

    override fun saveMapping(mapping: PersistedMediaMapping) {
        map[mapping.originalRefKey] = mapping
    }

    override fun removeMapping(originalRefKey: String) {
        map.remove(originalRefKey)
    }

    override fun clearAll() {
        map.clear()
    }
}

class SharedPreferencesMediaMappingRepository(
    context: Context
) : MediaMappingStore {

    private val prefs: SharedPreferences = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    override fun getMapping(originalRefKey: String): PersistedMediaMapping? {
        return getAllMappings()[originalRefKey]
    }

    override fun getAllMappings(): Map<String, PersistedMediaMapping> {
        return MediaMappingCodec.decode(prefs.getString(KEY_MAPPINGS, null))
    }

    override fun saveMapping(mapping: PersistedMediaMapping) {
        val updated = LinkedHashMap(getAllMappings())
        updated[mapping.originalRefKey] = mapping
        prefs.edit().putString(KEY_MAPPINGS, MediaMappingCodec.encode(updated)).apply()
    }

    override fun removeMapping(originalRefKey: String) {
        val updated = LinkedHashMap(getAllMappings())
        if (updated.remove(originalRefKey) != null) {
            prefs.edit().putString(KEY_MAPPINGS, MediaMappingCodec.encode(updated)).apply()
        }
    }

    override fun clearAll() {
        prefs.edit().remove(KEY_MAPPINGS).apply()
    }

    companion object {
        private const val PREFS_NAME = "keytravia_media_mappings_prefs"
        private const val KEY_MAPPINGS = "persisted_media_mappings_v1"
    }
}
