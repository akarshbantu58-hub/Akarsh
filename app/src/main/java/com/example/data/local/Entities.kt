package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.AudioAdapter
import com.example.model.BootDevice
import com.example.model.DiagnosticReport
import com.example.model.DisplayResolution
import com.example.model.FirmwareType
import com.example.model.GraphicsAdapter
import com.example.model.NetworkAdapter
import com.example.model.VirtualDiskInfo
import com.example.model.VmActivityItem
import com.example.model.VmConfig
import com.example.model.VmStatus

@Entity(tableName = "vm_configs")
data class VmConfigEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val cpuCores: Int,
    val ramMb: Int,
    val diskSizeGb: Int,
    val diskPath: String,
    val diskFormat: String,
    val bootDevice: String,
    val firmware: String,
    val isoUri: String?,
    val isoDisplayName: String?,
    val isoSizeBytes: Long,
    val isoFormatValid: Boolean,
    val resolution: String,
    val graphics: String,
    val audioAdapter: String,
    val networkAdapter: String,
    val updatedAtMillis: Long,
) {
    fun toDomain(): VmConfig = VmConfig(
        id = id,
        name = name,
        cpuCores = cpuCores,
        ramMb = ramMb,
        diskSizeGb = diskSizeGb,
        diskPath = diskPath,
        diskFormat = diskFormat,
        bootDevice = runCatching { BootDevice.valueOf(bootDevice) }.getOrDefault(BootDevice.CDROM_FIRST),
        firmware = runCatching { FirmwareType.valueOf(firmware) }.getOrDefault(FirmwareType.UEFI),
        isoUri = isoUri,
        isoDisplayName = isoDisplayName,
        isoSizeBytes = isoSizeBytes,
        isoFormatValid = isoFormatValid,
        resolution = runCatching { DisplayResolution.valueOf(resolution) }.getOrDefault(DisplayResolution.R1024X768),
        graphics = runCatching { GraphicsAdapter.valueOf(graphics) }.getOrDefault(GraphicsAdapter.STD_VGA),
        audioAdapter = runCatching { AudioAdapter.valueOf(audioAdapter) }.getOrDefault(AudioAdapter.NONE),
        networkAdapter = runCatching { NetworkAdapter.valueOf(networkAdapter) }.getOrDefault(NetworkAdapter.USER_E1000),
        updatedAtMillis = updatedAtMillis,
    )

    companion object {
        fun fromDomain(config: VmConfig): VmConfigEntity = VmConfigEntity(
            id = config.id,
            name = config.name,
            cpuCores = config.cpuCores,
            ramMb = config.ramMb,
            diskSizeGb = config.diskSizeGb,
            diskPath = config.diskPath,
            diskFormat = config.diskFormat,
            bootDevice = config.bootDevice.name,
            firmware = config.firmware.name,
            isoUri = config.isoUri,
            isoDisplayName = config.isoDisplayName,
            isoSizeBytes = config.isoSizeBytes,
            isoFormatValid = config.isoFormatValid,
            resolution = config.resolution.name,
            graphics = config.graphics.name,
            audioAdapter = config.audioAdapter.name,
            networkAdapter = config.networkAdapter.name,
            updatedAtMillis = config.updatedAtMillis,
        )
    }
}

@Entity(tableName = "virtual_disks")
data class VirtualDiskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val filePath: String,
    val format: String,
    val virtualSizeGb: Int,
    val createdAtMillis: Long,
) {
    fun toDomain(actualSizeBytes: Long): VirtualDiskInfo = VirtualDiskInfo(
        id = id,
        name = name,
        filePath = filePath,
        format = format,
        virtualSizeGb = virtualSizeGb,
        actualSizeBytes = actualSizeBytes,
        createdAtMillis = createdAtMillis,
    )
}

@Entity(tableName = "vm_activity")
data class VmActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val detail: String,
    val status: String,
    val timestampMillis: Long,
) {
    fun toDomain(): VmActivityItem = VmActivityItem(
        id = id,
        title = title,
        detail = detail,
        status = runCatching { VmStatus.valueOf(status) }.getOrDefault(VmStatus.STOPPED),
        timestampMillis = timestampMillis,
    )
}

@Entity(tableName = "crash_reports")
data class CrashReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val errorMessage: String,
    val exceptionType: String,
    val timestampMillis: Long,
    val appVersion: String,
    val androidVersion: String,
    val deviceModel: String,
    val vmConfigSummary: String,
    val qemuLogs: String,
) {
    fun toDomain(): DiagnosticReport = DiagnosticReport(
        id = id,
        title = title,
        errorMessage = errorMessage,
        exceptionType = exceptionType,
        timestampMillis = timestampMillis,
        appVersion = appVersion,
        androidVersion = androidVersion,
        deviceModel = deviceModel,
        vmConfigSummary = vmConfigSummary,
        qemuLogs = qemuLogs,
    )

    companion object {
        fun fromDomain(report: DiagnosticReport): CrashReportEntity = CrashReportEntity(
            id = report.id,
            title = report.title,
            errorMessage = report.errorMessage,
            exceptionType = report.exceptionType,
            timestampMillis = report.timestampMillis,
            appVersion = report.appVersion,
            androidVersion = report.androidVersion,
            deviceModel = report.deviceModel,
            vmConfigSummary = report.vmConfigSummary,
            qemuLogs = report.qemuLogs,
        )
    }
}
