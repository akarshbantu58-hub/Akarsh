package com.example.model

enum class VmStatus(val label: String) {
    STOPPED("Stopped"),
    STARTING("Starting"),
    RUNNING("Running"),
    PAUSED("Paused"),
    ERROR("Error"),
}

enum class FirmwareType(val label: String, val description: String) {
    UEFI("UEFI (OVMF x64)", "Required for Windows 11 x64 GPT boot"),
    BIOS("Legacy SeaBIOS", "Lightweight fallback for older x86_64 ISOs"),
}

enum class BootDevice(val label: String, val qemuOrder: String) {
    CDROM_FIRST("ISO / CD-ROM First (Install)", "dc"),
    DISK_FIRST("Virtual Disk First (Installed OS)", "cd"),
    BOOT_MENU("Interactive Firmware Boot Menu", "dc"),
}

enum class GraphicsAdapter(val label: String, val qemuDevice: String) {
    STD_VGA("Standard Bochs VGA (Most Compatible)", "std"),
    VIRTIO_GPU("VirtIO GPU (Lower Overhead)", "virtio"),
    RAMFB("RAMFB (UEFI Safe Fallback)", "ramfb"),
    QXL("QXL Display", "qxl"),
}

enum class AudioAdapter(val label: String, val qemuSoundCard: String) {
    NONE("Disabled (Recommended for 4 GB RAM)", "none"),
    INTEL_HDA("Intel HD Audio (ich9-intel-hda)", "hda"),
    AC97("AC97 Audio", "ac97"),
    SB16("Sound Blaster 16 (Legacy)", "sb16"),
}

enum class NetworkAdapter(val label: String, val qemuDevice: String?) {
    USER_E1000("User NAT (Intel e1000 — Windows Built-in Driver)", "e1000"),
    USER_VIRTIO("User NAT (VirtIO-Net — Requires VirtIO Driver)", "virtio-net-pci"),
    DISABLED("Offline / Disabled", null),
}

enum class DisplayResolution(val label: String, val width: Int, val height: Int) {
    R800X600("800 × 600 (Low RAM)", 800, 600),
    R1024X768("1024 × 768 (4:3 Safe)", 1024, 768),
    R1280X720("1280 × 720 (HD 16:9)", 1280, 720),
    R1340X800("1340 × 800 (Tab A9 Native)", 1340, 800),
    R1280X800("1280 × 800 (WXGA)", 1280, 800),
}

enum class MouseInputMode(val label: String, val description: String) {
    DIRECT_TOUCH("Direct Touch", "Tap where you want the Windows cursor"),
    TOUCHPAD("Trackpad", "Slide finger like a laptop touchpad"),
}

/**
 * Null-safe Machine hardware descriptor explicitly resolving the previously reported
 * NullPointerException in `Machine.getSoundCard()` when a VM machine object or its
 * virtual audio adapter is uninitialized or unavailable on the Android host.
 */
class Machine(
    val id: Long = 0L,
    val name: String = "WINDROID-11 VM",
    private val soundCardBacking: String? = null,
    val audioAdapter: AudioAdapter = AudioAdapter.NONE,
    val isAudioBackendAvailable: Boolean = true,
) {
    /**
     * Never returns null and never throws when the backing sound card is absent or
     * when host audio backend initialization fails.
     */
    fun getSoundCard(): String {
        if (!isAudioBackendAvailable) return AudioAdapter.NONE.qemuSoundCard
        val raw = soundCardBacking?.trim()
        if (raw.isNullOrEmpty() || raw.equals("null", ignoreCase = true)) {
            return audioAdapter.qemuSoundCard
        }
        return raw
    }

    fun hasActiveSoundCard(): Boolean {
        val card = getSoundCard()
        return card.isNotBlank() && !card.equals("none", ignoreCase = true)
    }

    companion object {
        fun safeGetSoundCard(machine: Machine?): String {
            return machine?.getSoundCard() ?: AudioAdapter.NONE.qemuSoundCard
        }

        fun fromConfig(config: VmConfig?, audioAvailable: Boolean = true): Machine {
            if (config == null) {
                return Machine(
                    id = 0L,
                    name = "Uninitialized VM",
                    soundCardBacking = AudioAdapter.NONE.qemuSoundCard,
                    audioAdapter = AudioAdapter.NONE,
                    isAudioBackendAvailable = false,
                )
            }
            return Machine(
                id = config.id,
                name = config.name,
                soundCardBacking = config.audioAdapter.qemuSoundCard,
                audioAdapter = config.audioAdapter,
                isAudioBackendAvailable = audioAvailable,
            )
        }
    }
}

data class VmConfig(
    val id: Long = 1L,
    val name: String = "Windows 11 Lite x64",
    val cpuCores: Int = 2,
    val ramMb: Int = 1536,
    val diskSizeGb: Int = 24,
    val diskPath: String = "",
    val diskFormat: String = "qcow2",
    val bootDevice: BootDevice = BootDevice.CDROM_FIRST,
    val firmware: FirmwareType = FirmwareType.UEFI,
    val isoUri: String? = null,
    val isoDisplayName: String? = null,
    val isoSizeBytes: Long = 0L,
    val isoFormatValid: Boolean = false,
    val resolution: DisplayResolution = DisplayResolution.R1024X768,
    val graphics: GraphicsAdapter = GraphicsAdapter.STD_VGA,
    val audioAdapter: AudioAdapter = AudioAdapter.NONE,
    val networkAdapter: NetworkAdapter = NetworkAdapter.USER_E1000,
    val updatedAtMillis: Long = System.currentTimeMillis(),
) {
    fun toMachine(audioAvailable: Boolean = true): Machine =
        Machine.fromConfig(this, audioAvailable)
}

data class VirtualDiskInfo(
    val id: Long = 0L,
    val name: String,
    val filePath: String,
    val format: String,
    val virtualSizeGb: Int,
    val actualSizeBytes: Long,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

data class IsoValidationResult(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val isReadable: Boolean,
    val signatureType: String,
    val isValidIso: Boolean,
    val warningMessage: String? = null,
)

data class HostHardwareInfo(
    val deviceModel: String,
    val androidVersion: String,
    val sdkInt: Int,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val isArm64Host: Boolean,
    val cpuCores: Int,
    val totalRamMb: Int,
    val availableRamMb: Int,
    val recommendedMaxVmRamMb: Int,
    val safeDefaultVmRamMb: Int,
    val totalStorageBytes: Long,
    val freeStorageBytes: Long,
    val isLowMemoryDevice: Boolean,
)

data class ValidationIssue(
    val field: String,
    val message: String,
    val isBlocking: Boolean,
)

data class ValidationResult(
    val issues: List<ValidationIssue>,
) {
    val isValid: Boolean get() = issues.none { it.isBlocking }
    val blockingIssues: List<ValidationIssue> get() = issues.filter { it.isBlocking }
    val warnings: List<ValidationIssue> get() = issues.filterNot { it.isBlocking }
}

data class QemuRuntimeStatus(
    val qemuBinaryPath: String?,
    val qemuBinaryExists: Boolean,
    val qemuBinaryExecutable: Boolean,
    val qemuImgPath: String?,
    val ovmfCodePath: String?,
    val ovmfVarsPath: String?,
    val nativeLibDir: String,
    val hostAbi: String,
    val summary: String,
) {
    val isReadyForBoot: Boolean get() = qemuBinaryExists && qemuBinaryExecutable
    val hasUefiFirmware: Boolean get() = !ovmfCodePath.isNullOrBlank()
}

data class VmActivityItem(
    val id: Long = 0L,
    val title: String,
    val detail: String,
    val status: VmStatus,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class DiagnosticReport(
    val id: Long = 0L,
    val title: String,
    val errorMessage: String,
    val exceptionType: String,
    val timestampMillis: Long,
    val appVersion: String,
    val androidVersion: String,
    val deviceModel: String,
    val vmConfigSummary: String,
    val qemuLogs: String,
)
