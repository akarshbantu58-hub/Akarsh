package com.example.qemu

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import com.example.model.HostHardwareInfo
import kotlin.math.max
import kotlin.math.min

class HostHardwareInspector(private val context: Context) {

    fun inspect(): HostHardwareInfo {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val totalRamMb = if (memInfo.totalMem > 0L) {
            (memInfo.totalMem / (1024L * 1024L)).toInt()
        } else {
            4096
        }
        val availRamMb = if (memInfo.availMem > 0L) {
            (memInfo.availMem / (1024L * 1024L)).toInt()
        } else {
            1536
        }

        val (safeDefaultRam, recommendedMaxRam) = computeSafeRamBounds(totalRamMb)

        val statFs = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        val totalStorage = statFs?.totalBytes ?: 0L
        val freeStorage = statFs?.availableBytes ?: 0L

        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val primaryAbi = abis.firstOrNull() ?: "unknown"
        val isArm64 = abis.any { it.equals("arm64-v8a", ignoreCase = true) }

        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        val deviceModel = if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model".trim()
        }.ifBlank { "Android Device" }

        return HostHardwareInfo(
            deviceModel = deviceModel,
            androidVersion = "Android ${Build.VERSION.RELEASE ?: "Unknown"} (API ${Build.VERSION.SDK_INT})",
            sdkInt = Build.VERSION.SDK_INT,
            primaryAbi = primaryAbi,
            supportedAbis = abis,
            isArm64Host = isArm64,
            cpuCores = max(1, Runtime.getRuntime().availableProcessors()),
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            recommendedMaxVmRamMb = recommendedMaxRam,
            safeDefaultVmRamMb = safeDefaultRam,
            totalStorageBytes = totalStorage,
            freeStorageBytes = freeStorage,
            isLowMemoryDevice = totalRamMb <= 4608 || memInfo.lowMemory,
        )
    }

    companion object {
        /**
         * Computes safe VM RAM bounds so Android never invokes LMK/OOM killer against the VM or UI.
         * For a 4 GB RAM device (e.g. Samsung Galaxy Tab A9 Wi-Fi, ~3700-4096 MB usable):
         *   - Safe default: 1536 MB
         *   - Recommended max: 2048 MB (keeps >= 1.5 GB for Android OS, GPU, and QEMU TCG JIT buffers)
         */
        fun computeSafeRamBounds(totalRamMb: Int): Pair<Int, Int> {
            val safeMaxByRatio = ((totalRamMb * 0.52).toInt() / 128) * 128
            val safeMaxByReserve = (((totalRamMb - 1536).coerceAtLeast(512)) / 128) * 128
            val recommendedMax = min(safeMaxByRatio, safeMaxByReserve).coerceIn(512, 8192)
            val safeDefault = when {
                totalRamMb <= 3200 -> 1024
                totalRamMb <= 4608 -> 1536
                totalRamMb <= 6656 -> 2048
                else -> min(4096, recommendedMax)
            }.coerceAtMost(recommendedMax)
            return safeDefault to recommendedMax
        }
    }
}
