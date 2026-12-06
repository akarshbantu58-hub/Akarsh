package com.example.firebase

import androidx.annotation.Keep
import com.example.model.AudioAdapter
import com.example.model.BootDevice
import com.example.model.DiagnosticReport
import com.example.model.DisplayResolution
import com.example.model.FirmwareType
import com.example.model.GraphicsAdapter
import com.example.model.NetworkAdapter
import com.example.model.VmActivityItem
import com.example.model.VmConfig
import com.example.model.VmStatus
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "WinDroid User",
    val darkMode: Boolean = true,
    val mouseInputMode: String = "TOUCHPAD",
    val qemuFirmwareInstalled: Boolean = false,
    val qemuFirmwareVersion: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudVmProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "Windows 11 Lite x64",
    val cpuCores: Long = 2L,
    val ramMb: Long = 1536L,
    val diskSizeGb: Long = 24L,
    val diskFormat: String = "qcow2",
    val bootDevice: String = "CDROM_FIRST",
    val firmware: String = "UEFI",
    val resolution: String = "R1024X768",
    val graphics: String = "STD_VGA",
    val audioAdapter: String = "NONE",
    val networkAdapter: String = "USER_E1000",
    val isoDisplayName: String? = null,
    val isoSizeBytes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toLocalVmConfig(existingDiskPath: String, existingIsoUri: String?): VmConfig {
        return VmConfig(
            id = 1L,
            name = name.ifBlank { "Windows 11 Lite x64" },
            cpuCores = cpuCores.toInt().coerceIn(1, 16),
            ramMb = ramMb.toInt().coerceIn(512, 8192),
            diskSizeGb = diskSizeGb.toInt().coerceIn(4, 256),
            diskPath = existingDiskPath,
            diskFormat = if (diskFormat == "raw") "raw" else "qcow2",
            bootDevice = BootDevice.entries.firstOrNull { it.name == bootDevice } ?: BootDevice.CDROM_FIRST,
            firmware = FirmwareType.entries.firstOrNull { it.name == firmware } ?: FirmwareType.UEFI,
            isoUri = existingIsoUri,
            isoDisplayName = isoDisplayName,
            isoSizeBytes = isoSizeBytes.coerceAtLeast(0L),
            isoFormatValid = !existingIsoUri.isNullOrBlank(),
            resolution = DisplayResolution.entries.firstOrNull { it.name == resolution } ?: DisplayResolution.R1024X768,
            graphics = GraphicsAdapter.entries.firstOrNull { it.name == graphics } ?: GraphicsAdapter.STD_VGA,
            audioAdapter = AudioAdapter.entries.firstOrNull { it.name == audioAdapter } ?: AudioAdapter.NONE,
            networkAdapter = NetworkAdapter.entries.firstOrNull { it.name == networkAdapter } ?: NetworkAdapter.USER_E1000,
            updatedAtMillis = (updatedAt ?: createdAt ?: Timestamp.now()).toDate().time,
        )
    }
}

@Keep
@IgnoreExtraProperties
data class CloudCrashReport(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val errorMessage: String = "",
    val exceptionType: String = "",
    val appVersion: String = "",
    val androidVersion: String = "",
    val deviceModel: String = "",
    val vmConfigSummary: String = "",
    val qemuLogs: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun toDomain(indexSeed: Long): DiagnosticReport = DiagnosticReport(
        id = indexSeed,
        title = title,
        errorMessage = errorMessage,
        exceptionType = exceptionType,
        timestampMillis = (createdAt ?: Timestamp.now()).toDate().time,
        appVersion = appVersion,
        androidVersion = androidVersion,
        deviceModel = deviceModel,
        vmConfigSummary = vmConfigSummary,
        qemuLogs = qemuLogs,
    )
}

@Keep
@IgnoreExtraProperties
data class CloudVmActivity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val detail: String = "",
    val status: String = "STOPPED",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun toDomain(indexSeed: Long): VmActivityItem = VmActivityItem(
        id = indexSeed,
        title = title,
        detail = detail,
        status = VmStatus.entries.firstOrNull { it.name == status } ?: VmStatus.STOPPED,
        timestampMillis = (createdAt ?: Timestamp.now()).toDate().time,
    )
}
