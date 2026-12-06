package com.example.qemu

import com.example.model.AudioAdapter
import com.example.model.BootDevice
import com.example.model.FirmwareType
import com.example.model.HostHardwareInfo
import com.example.model.Machine
import com.example.model.QemuRuntimeStatus
import com.example.model.ValidationIssue
import com.example.model.ValidationResult
import com.example.model.VmConfig
import java.io.File

object VmConfigValidator {

    private const val MIN_RAM_MB = 512
    private const val MIN_FREE_STORAGE_BYTES = 512L * 1024L * 1024L // 512 MB minimum headroom

    fun validate(
        config: VmConfig,
        hardware: HostHardwareInfo,
        runtimeStatus: QemuRuntimeStatus?,
        isoCurrentlyReadable: Boolean,
    ): ValidationResult {
        val issues = mutableListOf<ValidationIssue>()

        if (config.name.isBlank()) {
            issues += ValidationIssue(
                field = "VM Name",
                message = "Enter a name for this virtual machine.",
                isBlocking = true,
            )
        }

        val maxSafeCores = (hardware.cpuCores - 1).coerceAtLeast(1).coerceAtMost(8)
        if (config.cpuCores < 1 || config.cpuCores > hardware.cpuCores) {
            issues += ValidationIssue(
                field = "CPU Cores",
                message = "CPU cores must be between 1 and ${hardware.cpuCores} on this device.",
                isBlocking = true,
            )
        } else if (config.cpuCores > maxSafeCores && hardware.cpuCores >= 2) {
            issues += ValidationIssue(
                field = "CPU Cores",
                message = "Allocating all ${hardware.cpuCores} cores may starve Android UI responsiveness; $maxSafeCores or fewer is recommended.",
                isBlocking = false,
            )
        }

        if (config.ramMb < MIN_RAM_MB) {
            issues += ValidationIssue(
                field = "RAM",
                message = "Minimum VM memory is $MIN_RAM_MB MB.",
                isBlocking = true,
            )
        } else if (config.ramMb > hardware.recommendedMaxVmRamMb) {
            issues += ValidationIssue(
                field = "RAM",
                message = "Requested ${config.ramMb} MB exceeds the safe host limit of ${hardware.recommendedMaxVmRamMb} MB (Device total: ${hardware.totalRamMb} MB). Reduce RAM to avoid Android out-of-memory crashes.",
                isBlocking = true,
            )
        } else if (config.ramMb > hardware.availableRamMb && hardware.availableRamMb > 0) {
            issues += ValidationIssue(
                field = "RAM",
                message = "Currently free RAM (${hardware.availableRamMb} MB) is below ${config.ramMb} MB. Close background apps before booting.",
                isBlocking = false,
            )
        }

        if (hardware.isLowMemoryDevice && config.ramMb < 2048) {
            issues += ValidationIssue(
                field = "Windows 11 Memory",
                message = "Standard Windows 11 x64 requires 4 GB RAM; under ARM64 TCG emulation on a 4 GB tablet, Windows 11 Lite or lightweight x86_64 OSes may still run slowly or fail to boot.",
                isBlocking = false,
            )
        }

        if (config.diskSizeGb < 4 || config.diskSizeGb > 256) {
            issues += ValidationIssue(
                field = "Virtual Disk",
                message = "Virtual disk size must be between 4 GB and 256 GB.",
                isBlocking = true,
            )
        }

        if (config.diskPath.isBlank()) {
            issues += ValidationIssue(
                field = "Virtual Disk",
                message = "Select or create a virtual hard disk before booting.",
                isBlocking = true,
            )
        } else {
            val diskFile = File(config.diskPath)
            if (!diskFile.exists()) {
                issues += ValidationIssue(
                    field = "Virtual Disk",
                    message = "Selected virtual disk file no longer exists. Create or choose another disk.",
                    isBlocking = true,
                )
            }
        }

        if (hardware.freeStorageBytes in 1 until MIN_FREE_STORAGE_BYTES) {
            issues += ValidationIssue(
                field = "Storage",
                message = "Less than 512 MB of free device storage remains. Free up space before running a Windows VM.",
                isBlocking = true,
            )
        }

        val needsIso = config.bootDevice == BootDevice.CDROM_FIRST
        if (config.isoUri.isNullOrBlank()) {
            if (needsIso) {
                issues += ValidationIssue(
                    field = "Windows ISO",
                    message = "Import a Windows or x86_64 ISO image to boot from CD-ROM, or switch Boot Device to Virtual Disk.",
                    isBlocking = true,
                )
            }
        } else {
            if (!isoCurrentlyReadable) {
                issues += ValidationIssue(
                    field = "Windows ISO",
                    message = "The saved ISO file is missing or permission was revoked. Re-import the ISO via Storage Access Framework.",
                    isBlocking = true,
                )
            } else if (!config.isoFormatValid) {
                issues += ValidationIssue(
                    field = "Windows ISO",
                    message = "Selected file did not contain a standard ISO-9660 or UDF volume header. Booting may fail.",
                    isBlocking = false,
                )
            }
        }

        if (config.firmware == FirmwareType.UEFI && runtimeStatus != null && !runtimeStatus.hasUefiFirmware) {
            issues += ValidationIssue(
                field = "UEFI Firmware",
                message = "OVMF_CODE.fd UEFI firmware is not installed yet. Import OVMF_CODE.fd in Settings/VM Config or switch Firmware to Legacy SeaBIOS for BIOS-compatible ISOs.",
                isBlocking = false,
            )
        }

        val machine = config.toMachine()
        val resolvedSound = Machine.safeGetSoundCard(machine)
        if (config.audioAdapter != AudioAdapter.NONE && resolvedSound == AudioAdapter.NONE.qemuSoundCard) {
            issues += ValidationIssue(
                field = "Audio",
                message = "Virtual audio device could not be initialized and will safely fall back to disabled.",
                isBlocking = false,
            )
        }

        return ValidationResult(issues)
    }
}
