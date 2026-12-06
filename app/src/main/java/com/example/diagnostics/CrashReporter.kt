package com.example.diagnostics

import android.os.Build
import com.example.BuildConfig
import com.example.model.DiagnosticReport
import com.example.model.HostHardwareInfo
import com.example.model.VmConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashReporter {

    private val isoDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)

    /**
     * Strips sensitive user paths, external storage directory names, and SAF document IDs
     * so crash reports never leak private files or personal identifiers.
     */
    fun redactSensitivePaths(input: String): String {
        return input
            .replace(Regex("content://[^\\s\"']+"), "<redacted-saf-uri>")
            .replace(Regex("/storage/emulated/\\d+/[^\\s\"']+"), "<redacted-storage-path>")
            .replace(Regex("/data/user/\\d+/[^\\s\"']+/files/"), "<app-files>/")
            .replace(Regex("/data/data/[^\\s\"']+/files/"), "<app-files>/")
    }

    fun createReport(
        title: String,
        errorMessage: String,
        exceptionType: String,
        hardware: HostHardwareInfo?,
        vmConfig: VmConfig?,
        qemuLogs: String,
    ): DiagnosticReport {
        val configSummary = if (vmConfig != null) {
            "Name=${vmConfig.name}, vCPU=${vmConfig.cpuCores}, RAM=${vmConfig.ramMb}MB, " +
                "Disk=${vmConfig.diskSizeGb}GB (${vmConfig.diskFormat}), Firmware=${vmConfig.firmware.name}, " +
                "Boot=${vmConfig.bootDevice.name}, Graphics=${vmConfig.graphics.name}, " +
                "Audio=${vmConfig.toMachine().getSoundCard()}, Net=${vmConfig.networkAdapter.name}, " +
                "ISOAttached=${!vmConfig.isoUri.isNullOrBlank()}"
        } else {
            "No active VM configuration"
        }

        val deviceModel = hardware?.deviceModel
            ?: "${Build.MANUFACTURER ?: ""} ${Build.MODEL ?: ""}".trim().ifBlank { "Android Device" }
        val androidVer = hardware?.androidVersion
            ?: "Android ${Build.VERSION.RELEASE ?: "Unknown"} (API ${Build.VERSION.SDK_INT})"

        return DiagnosticReport(
            title = title,
            errorMessage = redactSensitivePaths(errorMessage),
            exceptionType = exceptionType,
            timestampMillis = System.currentTimeMillis(),
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            androidVersion = androidVer,
            deviceModel = deviceModel,
            vmConfigSummary = redactSensitivePaths(configSummary),
            qemuLogs = redactSensitivePaths(qemuLogs.ifBlank { "No QEMU stdout/stderr logs captured." }),
        )
    }

    fun formatForClipboard(report: DiagnosticReport): String {
        val formattedTime = isoDateFormat.format(Date(report.timestampMillis))
        return buildString {
            appendLine("=== WINDROID-11 DIAGNOSTIC / CRASH REPORT ===")
            appendLine("Title:           ${report.title}")
            appendLine("Timestamp:       $formattedTime")
            appendLine("Exception Type:  ${report.exceptionType}")
            appendLine("Error Message:   ${report.errorMessage}")
            appendLine("App Version:     ${report.appVersion}")
            appendLine("Android Version: ${report.androidVersion}")
            appendLine("Device Model:    ${report.deviceModel}")
            appendLine("VM Config:       ${report.vmConfigSummary}")
            appendLine("--- QEMU Logs (Redacted) ---")
            appendLine(report.qemuLogs)
            appendLine("=============================================")
        }
    }
}
