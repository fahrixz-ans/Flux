package com.fahrixz.fluxmotion.shizuku

enum class ShizukuState(val statusLabel: String) {
    NOT_INTEGRATED("Belum didukung"),
    UNAVAILABLE("Tidak terpasang"),
    PERMISSION_REQUIRED("Izin diperlukan"),
    READY("Siap")
}

data class ShizukuStatusSnapshot(
    val state: ShizukuState,
    val detail: String
)

/**
 * Module reserved for Shizuku system access status & permission checks in future phases.
 */
class ShizukuManager {

    fun checkStatus(): ShizukuStatusSnapshot {
        return ShizukuStatusSnapshot(
            state = ShizukuState.NOT_INTEGRATED,
            detail = "Integrasi Shizuku belum didukung di tahap pertama. Pemeriksaan status dan izin akan ditambahkan pada rilis berikutnya."
        )
    }
}
