package com.fantrative.keytravia.shizuku

import android.content.Context
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

enum class ShizukuState(val statusLabel: String) {
    UNAVAILABLE("Tidak aktif / Belum terpasang"),
    PERMISSION_REQUIRED("Izin Shizuku diperlukan"),
    READY_ADB("Aktif (ADB UID 2000)"),
    READY_ROOT("Aktif (Root UID 0)")
}

data class ShizukuStatusSnapshot(
    val state: ShizukuState,
    val detail: String,
    val isManagerInstalled: Boolean = false,
    val isBinderAlive: Boolean = false,
    val hasPermission: Boolean = false,
    val uid: Int? = null,
    val apiVersion: Int? = null
) {
    val isReady: Boolean
        get() = state == ShizukuState.READY_ADB || state == ShizukuState.READY_ROOT
}

/**
 * Real Shizuku API (dev.rikka.shizuku:api:13.1.5) wrapper with binder & permission listeners,
 * safe fallback on devices/emulators without Shizuku, and transparent disclosure of Android
 * UID 2000 (ADB) vs UID 0 (Root) sandbox boundaries.
 */
class ShizukuManager(
    private val context: Context? = null
) {
    private var binderReceivedListener: Shizuku.OnBinderReceivedListener? = null
    private var binderDeadListener: Shizuku.OnBinderDeadListener? = null
    private var permissionResultListener: Shizuku.OnRequestPermissionResultListener? = null

    fun checkStatus(): ShizukuStatusSnapshot {
        val managerInstalled = isShizukuManagerInstalled()
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            val detail = if (managerInstalled) {
                "Aplikasi Shizuku terpasang, tetapi layanan binder belum aktif. Jalankan Shizuku melalui Wireless Debugging / ADB terlebih dahulu."
            } else {
                "Layanan Shizuku tidak terdeteksi. Anda tetap dapat memilih folder draft CapCut melalui SAF (Documents)."
            }
            return ShizukuStatusSnapshot(
                state = ShizukuState.UNAVAILABLE,
                detail = detail,
                isManagerInstalled = managerInstalled,
                isBinderAlive = false,
                hasPermission = false
            )
        }

        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val version = runCatching { Shizuku.getVersion() }.getOrNull()

        if (!granted) {
            return ShizukuStatusSnapshot(
                state = ShizukuState.PERMISSION_REQUIRED,
                detail = "Binder Shizuku aktif (API v${version ?: "?"}), tetapi KeyTravia belum diberi izin Shizuku.",
                isManagerInstalled = managerInstalled,
                isBinderAlive = true,
                hasPermission = false,
                apiVersion = version
            )
        }

        val uid = runCatching { Shizuku.getUid() }.getOrNull()
        return if (uid == 0) {
            ShizukuStatusSnapshot(
                state = ShizukuState.READY_ROOT,
                detail = "Shizuku aktif dalam mode Root (UID 0 · API v${version ?: "?"}). Tetap ikuti verifikasi backup & konfirmasi pengguna sebelum mengubah draft.",
                isManagerInstalled = managerInstalled,
                isBinderAlive = true,
                hasPermission = true,
                uid = uid,
                apiVersion = version
            )
        } else {
            ShizukuStatusSnapshot(
                state = ShizukuState.READY_ADB,
                detail = "Shizuku aktif dalam mode ADB Shell (UID ${uid ?: 2000} · API v${version ?: "?"}). Catatan keamanan Android: UID 2000 tidak dapat membuka /data/user/0 milik CapCut tanpa root; gunakan folder SAF atau lokasi yang dapat diakses.",
                isManagerInstalled = managerInstalled,
                isBinderAlive = true,
                hasPermission = true,
                uid = uid,
                apiVersion = version
            )
        }
    }

    fun requestPermission(requestCode: Int = DEFAULT_REQUEST_CODE): Boolean {
        return runCatching {
            if (!Shizuku.pingBinder()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true
            if (Shizuku.isPreV11() || Shizuku.shouldShowRequestPermissionRationale()) {
                Shizuku.requestPermission(requestCode)
                true
            } else {
                Shizuku.requestPermission(requestCode)
                true
            }
        }.getOrDefault(false)
    }

    fun registerListeners(
        requestCode: Int = DEFAULT_REQUEST_CODE,
        onStatusChanged: (ShizukuStatusSnapshot) -> Unit
    ) {
        unregisterListeners()
        val received = Shizuku.OnBinderReceivedListener {
            onStatusChanged(checkStatus())
        }
        val dead = Shizuku.OnBinderDeadListener {
            onStatusChanged(checkStatus())
        }
        val perm = Shizuku.OnRequestPermissionResultListener { code, _ ->
            if (code == requestCode) {
                onStatusChanged(checkStatus())
            }
        }
        binderReceivedListener = received
        binderDeadListener = dead
        permissionResultListener = perm

        runCatching { Shizuku.addBinderReceivedListenerSticky(received) }
        runCatching { Shizuku.addBinderDeadListener(dead) }
        runCatching { Shizuku.addRequestPermissionResultListener(perm) }
    }

    fun unregisterListeners() {
        binderReceivedListener?.let { listener ->
            runCatching { Shizuku.removeBinderReceivedListener(listener) }
        }
        binderDeadListener?.let { listener ->
            runCatching { Shizuku.removeBinderDeadListener(listener) }
        }
        permissionResultListener?.let { listener ->
            runCatching { Shizuku.removeRequestPermissionResultListener(listener) }
        }
        binderReceivedListener = null
        binderDeadListener = null
        permissionResultListener = null
    }

    private fun isShizukuManagerInstalled(): Boolean {
        val pm = context?.packageManager ?: return false
        return runCatching {
            pm.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val DEFAULT_REQUEST_CODE = 6101
    }
}
