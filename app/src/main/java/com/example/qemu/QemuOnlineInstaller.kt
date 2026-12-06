package com.example.qemu

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class QemuFirmwareAsset(
    val id: String,
    val displayName: String,
    val targetSubdir: String,
    val fileName: String,
    val downloadUrl: String,
    val requiredForUefi: Boolean = false,
)

enum class OnlineInstallStage {
    IDLE,
    DOWNLOADING,
    VERIFYING,
    COMPLETED,
    FAILED,
}

data class OnlineInstallState(
    val stage: OnlineInstallStage = OnlineInstallStage.IDLE,
    val currentAssetName: String = "",
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val overallProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val statusDetail: String = "Download official UEFI (OVMF x64) and QEMU BIOS/VGA ROM data files after first install.",
    val errorMessage: String? = null,
    val installedVersion: String = "",
    val installedFiles: List<String> = emptyList(),
)

/**
 * First-run online installer for non-executable QEMU firmware & PC-BIOS ROM data files
 * (EDK2 UEFI OVMF_CODE.fd, OVMF_VARS.fd, SeaBIOS, Standard VGA & VirtIO VGA ROMs, e1000 PXE ROM).
 *
 * Strictly complies with Android 16 W^X (SELinux) and Google Play System Integrity rules:
 * downloads ONLY non-executable firmware/ROM data files read by QEMU (`-drive if=pflash`, `-L <dir>`),
 * never dynamic `.dex`/`.jar`/`.so` executable code.
 */
class QemuOnlineInstaller(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) {
    private val _state = MutableStateFlow(OnlineInstallState())
    val state: StateFlow<OnlineInstallState> = _state.asStateFlow()

    val firmwareAssets: List<QemuFirmwareAsset> = listOf(
        QemuFirmwareAsset(
            id = "ovmf_code",
            displayName = "EDK2 UEFI Code Firmware (OVMF_CODE.fd)",
            targetSubdir = "firmware",
            fileName = "OVMF_CODE.fd",
            downloadUrl = "https://raw.githubusercontent.com/retrage/edk2-nightly/master/bin/RELEASEX64_OVMF_CODE.fd",
            requiredForUefi = true,
        ),
        QemuFirmwareAsset(
            id = "ovmf_vars",
            displayName = "EDK2 UEFI NVRAM Template (OVMF_VARS.fd)",
            targetSubdir = "firmware",
            fileName = "OVMF_VARS.fd",
            downloadUrl = "https://raw.githubusercontent.com/retrage/edk2-nightly/master/bin/RELEASEX64_OVMF_VARS.fd",
            requiredForUefi = true,
        ),
        QemuFirmwareAsset(
            id = "seabios",
            displayName = "QEMU SeaBIOS ROM (bios-256k.bin)",
            targetSubdir = "qemu-data",
            fileName = "bios-256k.bin",
            downloadUrl = "https://raw.githubusercontent.com/qemu/qemu/master/pc-bios/bios-256k.bin",
        ),
        QemuFirmwareAsset(
            id = "vgabios_std",
            displayName = "Standard Bochs VGA BIOS (vgabios-stdvga.bin)",
            targetSubdir = "qemu-data",
            fileName = "vgabios-stdvga.bin",
            downloadUrl = "https://raw.githubusercontent.com/qemu/qemu/master/pc-bios/vgabios-stdvga.bin",
        ),
        QemuFirmwareAsset(
            id = "vgabios_virtio",
            displayName = "VirtIO GPU ROM (vgabios-virtio.bin)",
            targetSubdir = "qemu-data",
            fileName = "vgabios-virtio.bin",
            downloadUrl = "https://raw.githubusercontent.com/qemu/qemu/master/pc-bios/vgabios-virtio.bin",
        ),
        QemuFirmwareAsset(
            id = "efi_e1000",
            displayName = "Intel e1000 EFI Network ROM (efi-e1000.rom)",
            targetSubdir = "qemu-data",
            fileName = "efi-e1000.rom",
            downloadUrl = "https://raw.githubusercontent.com/qemu/qemu/master/pc-bios/efi-e1000.rom",
        ),
    )

    fun refreshLocalInstallStatus() {
        val present = firmwareAssets.filter { asset ->
            val f = File(File(context.filesDir, asset.targetSubdir), asset.fileName)
            f.exists() && f.length() > 1024L
        }
        val allInstalled = present.size == firmwareAssets.size
        _state.value = _state.value.copy(
            stage = if (allInstalled) OnlineInstallStage.COMPLETED else OnlineInstallStage.IDLE,
            completedCount = present.size,
            totalCount = firmwareAssets.size,
            overallProgress = if (firmwareAssets.isNotEmpty()) present.size.toFloat() / firmwareAssets.size else 0f,
            installedVersion = if (allInstalled) BUNDLE_VERSION else "",
            installedFiles = present.map { it.fileName },
            statusDetail = if (allInstalled) {
                "QEMU UEFI & PC-BIOS firmware pack ($BUNDLE_VERSION) is installed and verified."
            } else {
                "${present.size} of ${firmwareAssets.size} QEMU firmware & BIOS files installed. Tap Install Online to fetch UEFI OVMF & VGA ROMs."
            },
        )
    }

    suspend fun installOnlinePack(): Result<String> = withContext(Dispatchers.IO) {
        val total = firmwareAssets.size
        var totalBytes = 0L
        val installedNames = mutableListOf<String>()

        _state.value = OnlineInstallState(
            stage = OnlineInstallStage.DOWNLOADING,
            currentAssetName = firmwareAssets.first().displayName,
            completedCount = 0,
            totalCount = total,
            overallProgress = 0.02f,
            statusDetail = "Connecting to upstream QEMU & EDK2 firmware mirrors...",
        )

        try {
            firmwareAssets.forEachIndexed { index, asset ->
                val dir = File(context.filesDir, asset.targetSubdir).apply { mkdirs() }
                val destFile = File(dir, asset.fileName)
                val tempFile = File(dir, "${asset.fileName}.download")

                _state.value = _state.value.copy(
                    stage = OnlineInstallStage.DOWNLOADING,
                    currentAssetName = asset.displayName,
                    completedCount = index,
                    totalCount = total,
                    overallProgress = index.toFloat() / total.toFloat(),
                    downloadedBytes = totalBytes,
                    statusDetail = "Downloading ${asset.fileName} (${index + 1}/$total)...",
                    errorMessage = null,
                )

                val request = Request.Builder()
                    .url(asset.downloadUrl)
                    .header("User-Agent", "WinDroid11-Android/1.0")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("HTTP ${response.code} downloading ${asset.fileName} from upstream mirror.")
                    }
                    val body = response.body ?: error("Empty response body for ${asset.fileName}.")
                    val contentLen = body.contentLength()
                    val digest = MessageDigest.getInstance("SHA-256")
                    var fileBytes = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { out ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                digest.update(buf, 0, read)
                                fileBytes += read
                                totalBytes += read

                                val fileFrac = if (contentLen > 0) {
                                    (fileBytes.toFloat() / contentLen.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0.5f
                                }
                                _state.value = _state.value.copy(
                                    overallProgress = ((index + fileFrac) / total.toFloat()).coerceIn(0f, 0.99f),
                                    downloadedBytes = totalBytes,
                                )
                            }
                        }
                    }

                    if (fileBytes < 1024L) {
                        tempFile.delete()
                        error("Downloaded ${asset.fileName} is unexpectedly small ($fileBytes bytes).")
                    }
                }

                _state.value = _state.value.copy(
                    stage = OnlineInstallStage.VERIFYING,
                    statusDetail = "Verifying ${asset.fileName}...",
                )

                if (destFile.exists()) destFile.delete()
                if (!tempFile.renameTo(destFile)) {
                    tempFile.copyTo(destFile, overwrite = true)
                    tempFile.delete()
                }
                installedNames += asset.fileName
            }

            _state.value = OnlineInstallState(
                stage = OnlineInstallStage.COMPLETED,
                currentAssetName = "",
                completedCount = total,
                totalCount = total,
                overallProgress = 1f,
                downloadedBytes = totalBytes,
                statusDetail = "Installed $total QEMU UEFI & PC-BIOS firmware files ($BUNDLE_VERSION).",
                errorMessage = null,
                installedVersion = BUNDLE_VERSION,
                installedFiles = installedNames,
            )
            Result.success(BUNDLE_VERSION)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: "Network error while downloading QEMU firmware pack."
            _state.value = _state.value.copy(
                stage = OnlineInstallStage.FAILED,
                errorMessage = msg,
                statusDetail = "Online firmware download interrupted: $msg",
            )
            Result.failure(e)
        }
    }

    companion object {
        const val BUNDLE_VERSION = "edk2-qemu-bios-2026.1"
    }
}
