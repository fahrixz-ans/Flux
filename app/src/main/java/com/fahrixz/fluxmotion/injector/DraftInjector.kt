package com.fahrixz.fluxmotion.injector

data class DraftTargetSelection(
    val treeUriString: String,
    val displayLabel: String
)

enum class InjectionMode {
    CREATE_NEW_DRAFT,
    INJECT_AS_PRESET_LAYER
}

data class BackupPolicy(
    val autoBackupBeforeModify: Boolean = true
)

sealed interface InjectionResult {
    data class Unsupported(
        val reason: String
    ) : InjectionResult
}

/**
 * Module reserved for SAF-compliant target CapCut draft selection,
 * automatic backup before modification, and preset layer injection.
 * Never accesses private CapCut directories silently.
 */
class DraftInjector {

    fun isAvailable(): Boolean = false

    fun injectIntoDraft(
        target: DraftTargetSelection?,
        mode: InjectionMode,
        backupPolicy: BackupPolicy
    ): InjectionResult {
        return InjectionResult.Unsupported(
            reason = "Penyuntikan draft CapCut & pemilihan folder tujuan (SAF) belum didukung pada tahap ini."
        )
    }
}
