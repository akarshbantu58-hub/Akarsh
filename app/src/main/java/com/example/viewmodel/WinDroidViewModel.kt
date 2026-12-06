package com.example.viewmodel

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.WinDroidApplication
import com.example.data.local.UserSettings
import com.example.data.repository.WinDroidRepository
import com.example.diagnostics.CrashReporter
import com.example.firebase.CloudVmProfile
import com.example.firebase.FirestoreCloudRepository
import com.example.model.AudioAdapter
import com.example.model.BootDevice
import com.example.model.DiagnosticReport
import com.example.model.DisplayResolution
import com.example.model.FirmwareType
import com.example.model.GraphicsAdapter
import com.example.model.HostHardwareInfo
import com.example.model.MouseInputMode
import com.example.model.NetworkAdapter
import com.example.model.ValidationResult
import com.example.model.VirtualDiskInfo
import com.example.model.VmActivityItem
import com.example.model.VmConfig
import com.example.model.VmStatus
import com.example.notifications.WinDroidNotificationManager
import com.example.qemu.HostHardwareInspector
import com.example.qemu.IsoInspector
import com.example.qemu.OnlineInstallStage
import com.example.qemu.OnlineInstallState
import com.example.qemu.PcKeySpec
import com.example.qemu.QemuEngineState
import com.example.qemu.QemuFirmwareAsset
import com.example.qemu.QemuOnlineInstaller
import com.example.qemu.QemuRuntimeManager
import com.example.qemu.VirtualDiskManager
import com.example.qemu.VmConfigValidator
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WinDroidUiState(
    val settings: UserSettings = UserSettings(),
    val hardware: HostHardwareInfo? = null,
    val activeConfig: VmConfig = VmConfig(),
    val savedConfigs: List<VmConfig> = emptyList(),
    val virtualDisks: List<VirtualDiskInfo> = emptyList(),
    val recentActivity: List<VmActivityItem> = emptyList(),
    val crashReports: List<DiagnosticReport> = emptyList(),
    val engineState: QemuEngineState? = null,
    val validation: ValidationResult = ValidationResult(emptyList()),
    val isoCurrentlyReadable: Boolean = false,
    val bannerMessage: String? = null,
    val isImportingIso: Boolean = false,
    val isCreatingDisk: Boolean = false,
    val cursorX: Float = 512f,
    val cursorY: Float = 384f,
    val isDragLocked: Boolean = false,
    val isSignedIn: Boolean = false,
    val userDisplayName: String = "",
    val userEmail: String = "",
    val cloudProfiles: List<CloudVmProfile> = emptyList(),
    val cloudCrashCount: Int = 0,
    val cloudSyncError: String? = null,
    val onlineInstallState: OnlineInstallState = OnlineInstallState(),
    val onlineFirmwareAssets: List<QemuFirmwareAsset> = emptyList(),
    val notificationAccessGranted: Boolean = false,
)

class WinDroidViewModel(
    private val currentUserId: String?,
    private val userDisplayName: String,
    private val userEmail: String,
    private val repository: WinDroidRepository,
    private val hardwareInspector: HostHardwareInspector,
    private val isoInspector: IsoInspector,
    private val diskManager: VirtualDiskManager,
    private val qemuManager: QemuRuntimeManager,
    private val cloudRepository: FirestoreCloudRepository?,
    private val onlineInstaller: QemuOnlineInstaller,
    private val notificationManager: WinDroidNotificationManager,
) : ViewModel() {

    private val isAuthenticated: Boolean = !currentUserId.isNullOrBlank() && cloudRepository != null
    private val _hardware = MutableStateFlow(hardwareInspector.inspect())
    private val _bannerMessage = MutableStateFlow<String?>(null)
    private val _isImportingIso = MutableStateFlow(false)
    private val _isCreatingDisk = MutableStateFlow(false)
    private val _cursorPos = MutableStateFlow(512f to 384f)
    private val _isDragLocked = MutableStateFlow(false)
    private val _cloudSyncError = MutableStateFlow<String?>(null)
    private val _notificationAccessGranted = MutableStateFlow(notificationManager.hasNotificationAccess())

    val framebuffer: StateFlow<Bitmap?> = qemuManager.framebuffer
    val displayResolution: StateFlow<Pair<Int, Int>> = qemuManager.displayResolution
    val isDisplayConnected: StateFlow<Boolean> = qemuManager.isDisplayConnected

    private data class CoreCollections(
        val settings: UserSettings,
        val configs: List<VmConfig>,
        val disks: List<VirtualDiskInfo>,
        val activity: List<VmActivityItem>,
        val crashes: List<DiagnosticReport>,
    )

    private val coreFlow = combine(
        repository.settings,
        repository.vmConfigs,
        repository.virtualDisks,
        repository.recentActivity,
        repository.crashReports,
    ) { settings, configs, disks, activity, crashes ->
        CoreCollections(settings, configs, disks, activity, crashes)
    }

    private data class TransientUi(
        val hardware: HostHardwareInfo,
        val engine: QemuEngineState,
        val banner: String?,
        val importingIso: Boolean,
        val creatingDisk: Boolean,
        val cursor: Pair<Float, Float>,
        val dragLocked: Boolean,
        val notificationAccessGranted: Boolean,
    )

    private val transientFlow = combine(
        _hardware,
        qemuManager.engineState,
        _bannerMessage,
        _isImportingIso,
        _isCreatingDisk,
    ) { hw, engine, banner, importing, creating ->
        TransientUi(hw, engine, banner, importing, creating, 512f to 384f, false, false)
    }.combine(_cursorPos) { ui, cursor ->
        ui.copy(cursor = cursor)
    }.combine(_isDragLocked) { ui, drag ->
        ui.copy(dragLocked = drag)
    }.combine(_notificationAccessGranted) { ui, notifGranted ->
        ui.copy(notificationAccessGranted = notifGranted)
    }

    private val cloudVmProfilesFlow = if (currentUserId.isNullOrBlank() || cloudRepository == null) {
        flowOf(emptyList())
    } else {
        cloudRepository.observeVmProfiles(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                _cloudSyncError.value = firestoreError?.localizedMessage
                    ?: error.localizedMessage
                    ?: "Unable to sync VM profiles from Firebase."
                emit(emptyList())
            }
    }

    private val cloudCrashCountFlow = if (currentUserId.isNullOrBlank() || cloudRepository == null) {
        flowOf(0)
    } else {
        cloudRepository.observeCrashReports(currentUserId)
            .map { it.size }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                _cloudSyncError.value = firestoreError?.localizedMessage
                    ?: error.localizedMessage
                    ?: "Unable to sync crash reports from Firebase."
                emit(0)
            }
    }

    private data class CloudAndInstallerState(
        val cloudProfiles: List<CloudVmProfile>,
        val cloudCrashCount: Int,
        val cloudSyncError: String?,
        val onlineInstall: OnlineInstallState,
    )

    private val cloudAndInstallerFlow = combine(
        cloudVmProfilesFlow,
        cloudCrashCountFlow,
        _cloudSyncError,
        onlineInstaller.state,
    ) { profiles, crashCount, syncError, installState ->
        CloudAndInstallerState(profiles, crashCount, syncError, installState)
    }

    val uiState: StateFlow<WinDroidUiState> = combine(
        coreFlow,
        transientFlow,
        cloudAndInstallerFlow,
    ) { core, trans, cloud ->
        val active = core.configs.firstOrNull { it.id == core.settings.activeVmId }
            ?: core.configs.firstOrNull()
            ?: createSafeDefaultConfig(trans.hardware, core.disks.firstOrNull()?.filePath.orEmpty())
        val isoReadable = isoInspector.isUriReadable(active.isoUri)
        val validation = VmConfigValidator.validate(
            config = active,
            hardware = trans.hardware,
            runtimeStatus = trans.engine.runtimeStatus,
            isoCurrentlyReadable = isoReadable,
        )
        WinDroidUiState(
            settings = core.settings,
            hardware = trans.hardware,
            activeConfig = active,
            savedConfigs = core.configs,
            virtualDisks = core.disks,
            recentActivity = core.activity,
            crashReports = core.crashes,
            engineState = trans.engine,
            validation = validation,
            isoCurrentlyReadable = isoReadable,
            bannerMessage = trans.banner,
            isImportingIso = trans.importingIso,
            isCreatingDisk = trans.creatingDisk,
            cursorX = trans.cursor.first,
            cursorY = trans.cursor.second,
            isDragLocked = trans.dragLocked,
            isSignedIn = isAuthenticated,
            userDisplayName = if (isAuthenticated) {
                userDisplayName.ifBlank { "WinDroid User" }
            } else {
                "Offline Local Mode"
            },
            userEmail = if (isAuthenticated) userEmail else "",
            cloudProfiles = cloud.cloudProfiles,
            cloudCrashCount = cloud.cloudCrashCount,
            cloudSyncError = cloud.cloudSyncError,
            onlineInstallState = cloud.onlineInstall,
            onlineFirmwareAssets = onlineInstaller.firmwareAssets,
            notificationAccessGranted = trans.notificationAccessGranted,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = WinDroidUiState(
            hardware = _hardware.value,
            engineState = qemuManager.engineState.value,
            isSignedIn = isAuthenticated,
            userDisplayName = if (isAuthenticated) {
                userDisplayName.ifBlank { "WinDroid User" }
            } else {
                "Offline Local Mode"
            },
            userEmail = if (isAuthenticated) userEmail else "",
            onlineInstallState = onlineInstaller.state.value,
            onlineFirmwareAssets = onlineInstaller.firmwareAssets,
            notificationAccessGranted = _notificationAccessGranted.value,
        ),
    )

    init {
        bootstrapInitialWorkspace()
        if (isAuthenticated) {
            syncInitialCloudProfile()
        }
    }

    private fun bootstrapInitialWorkspace() {
        viewModelScope.launch {
            runCatching {
                onlineInstaller.refreshLocalInstallStatus()
                val existingConfigs = repository.vmConfigs.first()
                val existingDisks = repository.virtualDisks.first()
                var defaultDiskPath = existingDisks.firstOrNull()?.filePath.orEmpty()

                if (defaultDiskPath.isBlank()) {
                    val created = diskManager.createVirtualDisk("windows11_lite_c", 24, "qcow2")
                    created.getOrNull()?.let { file ->
                        defaultDiskPath = file.absolutePath
                        repository.registerVirtualDisk(
                            name = "Windows 11 System (C:)",
                            filePath = file.absolutePath,
                            format = "qcow2",
                            virtualSizeGb = 24,
                        )
                    }
                }

                if (existingConfigs.isEmpty()) {
                    val hw = hardwareInspector.inspect()
                    val defaultCfg = createSafeDefaultConfig(hw, defaultDiskPath)
                    val id = repository.saveVmConfig(defaultCfg)
                    repository.setActiveVmId(id)
                    repository.logActivity(
                        title = "Workstation Initialized",
                        detail = "Safe 4 GB profile created (${defaultCfg.cpuCores} vCPU, ${defaultCfg.ramMb} MB RAM, 24 GB sparse QCOW2).",
                        status = VmStatus.STOPPED,
                    )
                    if (isAuthenticated) {
                        cloudRepository?.syncVmProfile(defaultCfg.copy(id = id))
                    }
                }
            }.onFailure { recordException("Workspace Initialization Failed", it) }
        }
    }

    private fun syncInitialCloudProfile() {
        val cloud = cloudRepository ?: return
        if (!isAuthenticated) return
        viewModelScope.launch {
            val settings = runCatching { repository.settings.first() }.getOrElse { UserSettings() }
            val installState = onlineInstaller.state.value
            val installed = installState.stage == OnlineInstallStage.COMPLETED
            val fwVersion = installState.installedVersion.ifBlank { settings.qemuFirmwareVersion }
            cloud.ensureUserProfile(
                displayName = userDisplayName,
                darkMode = settings.darkMode,
                mouseInputMode = settings.mouseInputMode,
                qemuFirmwareInstalled = installed,
                qemuFirmwareVersion = fwVersion,
            ).onFailure { err ->
                _cloudSyncError.value = err.localizedMessage ?: "Cloud profile sync paused."
            }.onSuccess {
                _cloudSyncError.value = null
            }
        }
    }

    fun refreshNotificationAccess() {
        _notificationAccessGranted.value = notificationManager.hasNotificationAccess()
    }

    fun onNotificationPermissionResult(granted: Boolean) {
        val enabled = granted && notificationManager.hasNotificationAccess()
        _notificationAccessGranted.value = enabled
        if (enabled) {
            notificationManager.notifyAccessEnabled()
            _bannerMessage.value = "Notification access enabled for VM status and firmware downloads."
        } else {
            _bannerMessage.value = "Notification access not granted. You can enable it anytime in Settings."
        }
    }

    private fun createSafeDefaultConfig(hw: HostHardwareInfo, diskPath: String): VmConfig {
        val safeCores = hw.cpuCores.coerceAtMost(2).coerceAtLeast(1)
        return VmConfig(
            id = 0L,
            name = "Windows 11 Lite x64",
            cpuCores = safeCores,
            ramMb = hw.safeDefaultVmRamMb,
            diskSizeGb = 24,
            diskPath = diskPath,
            diskFormat = "qcow2",
            bootDevice = BootDevice.CDROM_FIRST,
            firmware = FirmwareType.UEFI,
            resolution = DisplayResolution.R1024X768,
            graphics = GraphicsAdapter.STD_VGA,
            audioAdapter = AudioAdapter.NONE,
            networkAdapter = NetworkAdapter.USER_E1000,
        )
    }

    fun startOnlineQemuFirmwareInstall() {
        viewModelScope.launch {
            notificationManager.notifyFirmwareDownload(
                title = "Downloading QEMU Firmware",
                detail = "Fetching upstream UEFI OVMF & QEMU PC-BIOS ROMs...",
                progressPercent = 10,
                done = false,
            )
            val result = onlineInstaller.installOnlinePack()
            result.onSuccess { version ->
                qemuManager.refreshRuntimeStatus()
                repository.setQemuFirmwareVersion(version)
                repository.setFirstRunSetupPrompted(true)
                repository.logActivity(
                    title = "QEMU Firmware Installed Online",
                    detail = "Downloaded verified UEFI OVMF & QEMU PC-BIOS ROM pack ($version).",
                    status = VmStatus.STOPPED,
                )
                if (isAuthenticated) {
                    cloudRepository?.updateFirmwareStatus(installed = true, version = version)
                    cloudRepository?.uploadVmActivity(
                        title = "QEMU Firmware Installed Online",
                        detail = "Downloaded verified UEFI OVMF & QEMU PC-BIOS ROM pack ($version).",
                        status = VmStatus.STOPPED,
                    )
                }
                notificationManager.notifyFirmwareDownload(
                    title = "QEMU Firmware Ready",
                    detail = "Installed verified UEFI OVMF & PC-BIOS ROM pack ($version).",
                    done = true,
                )
                _bannerMessage.value = "QEMU UEFI & PC-BIOS firmware pack installed online."
            }.onFailure { err ->
                recordException("Online QEMU Firmware Install Failed", err)
                notificationManager.notifyFirmwareDownload(
                    title = "QEMU Firmware Download Failed",
                    detail = err.message ?: "Check internet connectivity and retry.",
                    done = true,
                )
                _bannerMessage.value = err.message ?: "Online firmware download failed."
            }
        }
    }

    fun dismissFirstRunSetup() {
        viewModelScope.launch {
            runCatching { repository.setFirstRunSetupPrompted(true) }
        }
    }

    fun restoreCloudVmProfile(profile: CloudVmProfile) {
        viewModelScope.launch {
            runCatching {
                val hw = hardwareInspector.inspect()
                val current = uiState.value.activeConfig
                val restored = profile.toLocalVmConfig(
                    existingDiskPath = current.diskPath,
                    existingIsoUri = current.isoUri,
                )
                val safe = restored.copy(
                    id = current.id,
                    ramMb = restored.ramMb.coerceIn(512, hw.recommendedMaxVmRamMb),
                    cpuCores = restored.cpuCores.coerceIn(1, hw.cpuCores),
                )
                val savedId = repository.saveVmConfig(safe)
                repository.setActiveVmId(savedId)
                repository.logActivity(
                    title = "Cloud VM Profile Restored",
                    detail = "Restored ${safe.name} (${safe.cpuCores} vCPU, ${safe.ramMb} MB RAM) from Firebase.",
                    status = VmStatus.STOPPED,
                )
                _bannerMessage.value = "Restored ${safe.name} from Firebase Cloud."
            }.onFailure { recordException("Cloud Profile Restore Error", it) }
        }
    }

    fun clearCloudSyncError() {
        _cloudSyncError.value = null
    }

    fun refreshHardwareAndRuntime() {
        viewModelScope.launch {
            runCatching {
                _hardware.value = hardwareInspector.inspect()
                onlineInstaller.refreshLocalInstallStatus()
                qemuManager.refreshRuntimeStatus()
            }.onFailure { recordException("Hardware Inspection Failed", it) }
        }
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun importIso(uri: Uri) {
        viewModelScope.launch {
            _isImportingIso.value = true
            try {
                val result = isoInspector.importAndValidateIso(uri)
                val current = uiState.value.activeConfig
                val updated = current.copy(
                    isoUri = result.uriString,
                    isoDisplayName = result.displayName,
                    isoSizeBytes = result.sizeBytes,
                    isoFormatValid = result.isValidIso,
                )
                val savedId = repository.saveVmConfig(updated)
                repository.setActiveVmId(savedId)
                syncVmProfileToCloud(updated.copy(id = savedId))

                val summary = if (result.warningMessage != null) {
                    "Imported ${result.displayName} (${result.signatureType}). Note: ${result.warningMessage}"
                } else {
                    "Imported ${result.displayName} — verified ${result.signatureType}."
                }
                logLocalAndCloudActivity(
                    title = "ISO Imported",
                    detail = "${result.displayName} (${result.signatureType})",
                    status = VmStatus.STOPPED,
                )
                _bannerMessage.value = summary
            } catch (t: Throwable) {
                recordException("ISO Import Error", t)
                _bannerMessage.value = "Failed to import ISO: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                _isImportingIso.value = false
            }
        }
    }

    fun clearSelectedIso() {
        viewModelScope.launch {
            runCatching {
                val current = uiState.value.activeConfig
                val updated = current.copy(
                    isoUri = null,
                    isoDisplayName = null,
                    isoSizeBytes = 0L,
                    isoFormatValid = false,
                )
                val savedId = repository.saveVmConfig(updated)
                syncVmProfileToCloud(updated.copy(id = savedId))
                _bannerMessage.value = "ISO media ejected from virtual CD-ROM."
            }.onFailure { recordException("Eject ISO Failed", it) }
        }
    }

    fun importUefiFirmware(uri: Uri) {
        viewModelScope.launch {
            try {
                val result = isoInspector.importUefiFirmware(uri)
                result.onSuccess { file ->
                    qemuManager.refreshRuntimeStatus()
                    onlineInstaller.refreshLocalInstallStatus()
                    logLocalAndCloudActivity(
                        title = "UEFI Firmware Installed",
                        detail = "Saved ${file.name} (${file.length() / 1024} KB) to app firmware store.",
                        status = VmStatus.STOPPED,
                    )
                    if (isAuthenticated) {
                        cloudRepository?.updateFirmwareStatus(installed = true, version = "custom-${file.name}")
                    }
                    _bannerMessage.value = "UEFI firmware (${file.name}) imported successfully."
                }.onFailure { err ->
                    recordException("UEFI Firmware Import Error", err)
                    _bannerMessage.value = err.message ?: "Invalid firmware file."
                }
            } catch (t: Throwable) {
                recordException("UEFI Firmware Import Error", t)
                _bannerMessage.value = "Firmware import failed: ${t.message}"
            }
        }
    }

    fun createVirtualDisk(name: String, sizeGb: Int, format: String = "qcow2") {
        viewModelScope.launch {
            _isCreatingDisk.value = true
            try {
                val res = diskManager.createVirtualDisk(name, sizeGb, format)
                res.onSuccess { file ->
                    repository.registerVirtualDisk(
                        name = name.ifBlank { "Windows Disk ($sizeGb GB)" },
                        filePath = file.absolutePath,
                        format = format,
                        virtualSizeGb = sizeGb,
                    )
                    val updated = uiState.value.activeConfig.copy(
                        diskPath = file.absolutePath,
                        diskSizeGb = sizeGb,
                        diskFormat = format,
                    )
                    val savedId = repository.saveVmConfig(updated)
                    repository.setActiveVmId(savedId)
                    syncVmProfileToCloud(updated.copy(id = savedId))
                    logLocalAndCloudActivity(
                        title = "Virtual Disk Created",
                        detail = "${file.name} — $sizeGb GB sparse ${format.uppercase()}",
                        status = VmStatus.STOPPED,
                    )
                    _bannerMessage.value = "Created $sizeGb GB sparse ${format.uppercase()} virtual disk."
                }.onFailure { err ->
                    recordException("Virtual Disk Creation Error", err)
                    _bannerMessage.value = "Failed to create disk: ${err.message}"
                }
            } finally {
                _isCreatingDisk.value = false
            }
        }
    }

    fun selectVirtualDisk(disk: VirtualDiskInfo) {
        viewModelScope.launch {
            runCatching {
                val updated = uiState.value.activeConfig.copy(
                    diskPath = disk.filePath,
                    diskSizeGb = disk.virtualSizeGb,
                    diskFormat = disk.format,
                )
                val savedId = repository.saveVmConfig(updated)
                syncVmProfileToCloud(updated.copy(id = savedId))
                _bannerMessage.value = "Selected virtual disk: ${disk.name}"
            }.onFailure { recordException("Select Disk Error", it) }
        }
    }

    fun deleteVirtualDisk(disk: VirtualDiskInfo) {
        viewModelScope.launch {
            runCatching {
                diskManager.deleteDiskFile(disk.filePath)
                repository.deleteVirtualDiskRecord(disk.id)
                if (uiState.value.activeConfig.diskPath == disk.filePath) {
                    repository.saveVmConfig(uiState.value.activeConfig.copy(diskPath = ""))
                }
                _bannerMessage.value = "Deleted virtual disk ${disk.name}."
            }.onFailure { recordException("Delete Disk Error", it) }
        }
    }

    fun saveVmConfiguration(config: VmConfig) {
        viewModelScope.launch {
            try {
                val hw = hardwareInspector.inspect()
                _hardware.value = hw
                val safeConfig = config.copy(
                    ramMb = config.ramMb.coerceIn(512, hw.recommendedMaxVmRamMb),
                    cpuCores = config.cpuCores.coerceIn(1, hw.cpuCores),
                )
                val savedId = repository.saveVmConfig(safeConfig)
                repository.setActiveVmId(savedId)
                syncVmProfileToCloud(safeConfig.copy(id = savedId))
                logLocalAndCloudActivity(
                    title = "Configuration Saved",
                    detail = "${safeConfig.name} • ${safeConfig.cpuCores} vCPU • ${safeConfig.ramMb} MB RAM • ${safeConfig.firmware.label}",
                    status = VmStatus.STOPPED,
                )
                _bannerMessage.value = if (isAuthenticated) {
                    "Saved & synced configuration for ${safeConfig.name}."
                } else {
                    "Saved local configuration for ${safeConfig.name}."
                }
            } catch (t: Throwable) {
                recordException("Save Configuration Error", t)
                _bannerMessage.value = "Could not save configuration: ${t.message}"
            }
        }
    }

    fun bootVm(onNavigateToDisplay: (() -> Unit)? = null) {
        viewModelScope.launch {
            try {
                val hw = hardwareInspector.inspect()
                _hardware.value = hw
                val runtime = qemuManager.refreshRuntimeStatus()
                val cfg = uiState.value.activeConfig
                val isoOk = isoInspector.isUriReadable(cfg.isoUri)
                val validation = VmConfigValidator.validate(cfg, hw, runtime, isoOk)

                if (!validation.isValid) {
                    val firstBlocker = validation.blockingIssues.first()
                    _bannerMessage.value = "Cannot boot: ${firstBlocker.message}"
                    logLocalAndCloudActivity(
                        title = "Boot Blocked (${firstBlocker.field})",
                        detail = firstBlocker.message,
                        status = VmStatus.ERROR,
                    )
                    return@launch
                }

                onNavigateToDisplay?.invoke()
                logLocalAndCloudActivity(
                    title = "Booting ${cfg.name}",
                    detail = "${cfg.cpuCores} vCPU, ${cfg.ramMb} MB RAM, ${cfg.firmware.label}",
                    status = VmStatus.STARTING,
                )
                notificationManager.notifyVmStatus(
                    vmName = cfg.name,
                    statusTitle = "Starting",
                    detail = "${cfg.cpuCores} vCPU • ${cfg.ramMb} MB RAM • ${cfg.firmware.label}",
                    ongoing = true,
                )

                val started = qemuManager.startVm(
                    config = cfg,
                    onDiagnosticError = { title, message, exceptionType ->
                        val report = CrashReporter.createReport(
                            title = title,
                            errorMessage = message,
                            exceptionType = exceptionType,
                            hardware = _hardware.value,
                            vmConfig = cfg,
                            qemuLogs = qemuManager.getLogsSnapshot(),
                        )
                        repository.saveCrashReport(report)
                        if (isAuthenticated) {
                            cloudRepository?.uploadCrashReport(report)
                        }
                        logLocalAndCloudActivity(
                            title = title,
                            detail = message.lineSequence().firstOrNull().orEmpty(),
                            status = VmStatus.ERROR,
                        )
                        notificationManager.notifyVmStatus(
                            vmName = cfg.name,
                            statusTitle = "Error",
                            detail = message.lineSequence().firstOrNull().orEmpty().ifBlank { title },
                            ongoing = false,
                        )
                    },
                )
                if (started) {
                    logLocalAndCloudActivity(
                        title = "${cfg.name} Running",
                        detail = "QEMU x86_64 active on ARM64 TCG.",
                        status = VmStatus.RUNNING,
                    )
                    notificationManager.notifyVmStatus(
                        vmName = cfg.name,
                        statusTitle = "Running",
                        detail = "QEMU x86_64 active on ARM64 TCG (${cfg.ramMb} MB RAM).",
                        ongoing = true,
                    )
                }
            } catch (t: Throwable) {
                recordException("Boot PC Error", t)
                _bannerMessage.value = "Boot error: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    fun pauseVm() {
        viewModelScope.launch {
            runCatching {
                val vmName = uiState.value.activeConfig.name
                if (qemuManager.pauseVm()) {
                    logLocalAndCloudActivity("VM Paused", vmName, VmStatus.PAUSED)
                    notificationManager.notifyVmStatus(
                        vmName = vmName,
                        statusTitle = "Paused",
                        detail = "Virtual CPU execution paused.",
                        ongoing = true,
                    )
                } else {
                    _bannerMessage.value = "Pause is only available while the VM is running."
                }
            }.onFailure { recordException("Pause VM Error", it) }
        }
    }

    fun resumeVm() {
        viewModelScope.launch {
            runCatching {
                val vmName = uiState.value.activeConfig.name
                if (qemuManager.resumeVm()) {
                    logLocalAndCloudActivity("VM Resumed", vmName, VmStatus.RUNNING)
                    notificationManager.notifyVmStatus(
                        vmName = vmName,
                        statusTitle = "Running",
                        detail = "Virtual CPU execution resumed.",
                        ongoing = true,
                    )
                } else {
                    _bannerMessage.value = "Resume is only available while the VM is paused."
                }
            }.onFailure { recordException("Resume VM Error", it) }
        }
    }

    fun restartVm() {
        viewModelScope.launch {
            runCatching {
                val cfg = uiState.value.activeConfig
                logLocalAndCloudActivity("VM Restarting", cfg.name, VmStatus.STARTING)
                notificationManager.notifyVmStatus(
                    vmName = cfg.name,
                    statusTitle = "Restarting",
                    detail = "Rebooting virtual machine...",
                    ongoing = true,
                )
                val ok = qemuManager.restartVm { title, message, ex ->
                    val report = CrashReporter.createReport(
                        title = title,
                        errorMessage = message,
                        exceptionType = ex,
                        hardware = _hardware.value,
                        vmConfig = cfg,
                        qemuLogs = qemuManager.getLogsSnapshot(),
                    )
                    repository.saveCrashReport(report)
                    if (isAuthenticated) {
                        cloudRepository?.uploadCrashReport(report)
                    }
                }
                if (ok) {
                    notificationManager.notifyVmStatus(
                        vmName = cfg.name,
                        statusTitle = "Running",
                        detail = "Virtual machine restarted.",
                        ongoing = true,
                    )
                } else {
                    notificationManager.cancelVmNotification()
                    _bannerMessage.value = "Unable to restart VM — inspect Diagnostics for details."
                }
            }.onFailure { recordException("Restart VM Error", it) }
        }
    }

    fun shutdownVm() {
        viewModelScope.launch {
            runCatching {
                qemuManager.shutdownVm()
                notificationManager.cancelVmNotification()
                logLocalAndCloudActivity("VM Shut Down", uiState.value.activeConfig.name, VmStatus.STOPPED)
            }.onFailure { recordException("Shutdown VM Error", it) }
        }
    }

    fun forceStopVm() {
        viewModelScope.launch {
            runCatching {
                qemuManager.forceStopVm()
                notificationManager.cancelVmNotification()
                logLocalAndCloudActivity("VM Force Stopped", uiState.value.activeConfig.name, VmStatus.STOPPED)
            }.onFailure { recordException("Force Stop VM Error", it) }
        }
    }

    fun sendPcKey(spec: PcKeySpec, activeModifiers: Set<PcKeySpec>) {
        viewModelScope.launch {
            runCatching {
                qemuManager.sendKeyPress(spec, activeModifiers)
            }.onFailure { recordException("Keyboard Dispatch Error", it) }
        }
    }

    fun sendHardwareKey(spec: PcKeySpec, down: Boolean) {
        viewModelScope.launch {
            runCatching {
                qemuManager.sendRawKeyEvent(spec, down)
            }.onFailure { recordException("External Keyboard Error", it) }
        }
    }

    fun moveCursorRelative(dx: Float, dy: Float) {
        val (w, h) = displayResolution.value
        val (cx, cy) = _cursorPos.value
        val nx = (cx + dx).coerceIn(0f, (w - 1).coerceAtLeast(1).toFloat())
        val ny = (cy + dy).coerceIn(0f, (h - 1).coerceAtLeast(1).toFloat())
        _cursorPos.value = nx to ny
        val mask = if (_isDragLocked.value) 1 else 0
        viewModelScope.launch {
            qemuManager.sendPointer(nx.toInt(), ny.toInt(), mask)
        }
    }

    fun moveCursorAbsolute(nx: Float, ny: Float, pressLeft: Boolean = false) {
        val (w, h) = displayResolution.value
        val cx = nx.coerceIn(0f, (w - 1).coerceAtLeast(1).toFloat())
        val cy = ny.coerceIn(0f, (h - 1).coerceAtLeast(1).toFloat())
        _cursorPos.value = cx to cy
        val mask = if (pressLeft || _isDragLocked.value) 1 else 0
        viewModelScope.launch {
            qemuManager.sendPointer(cx.toInt(), cy.toInt(), mask)
        }
    }

    fun sendMouseClick(rightButton: Boolean = false) {
        val (cx, cy) = _cursorPos.value
        val buttonBit = if (rightButton) 4 else 1
        val label = if (rightButton) "Right Click" else "Left Click"
        viewModelScope.launch {
            qemuManager.sendPointer(cx.toInt(), cy.toInt(), buttonBit, "$label (${cx.toInt()}, ${cy.toInt()})")
            delay(35L)
            qemuManager.sendPointer(cx.toInt(), cy.toInt(), if (_isDragLocked.value) 1 else 0)
        }
    }

    fun toggleDragLock() {
        val next = !_isDragLocked.value
        _isDragLocked.value = next
        val (cx, cy) = _cursorPos.value
        viewModelScope.launch {
            qemuManager.sendPointer(
                cx.toInt(),
                cy.toInt(),
                if (next) 1 else 0,
                if (next) "Drag Lock ON" else "Drag Lock OFF",
            )
        }
    }

    fun sendMouseScroll(scrollUp: Boolean) {
        val (cx, cy) = _cursorPos.value
        val bit = if (scrollUp) 8 else 16
        val label = if (scrollUp) "Scroll Up" else "Scroll Down"
        viewModelScope.launch {
            qemuManager.sendPointer(cx.toInt(), cy.toInt(), bit, label)
            delay(25L)
            qemuManager.sendPointer(cx.toInt(), cy.toInt(), 0)
        }
    }

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch {
            repository.setDarkMode(enabled)
            val cloud = cloudRepository ?: return@launch
            if (!isAuthenticated) return@launch
            val current = uiState.value
            cloud.ensureUserProfile(
                displayName = userDisplayName,
                darkMode = enabled,
                mouseInputMode = current.settings.mouseInputMode,
                qemuFirmwareInstalled = current.onlineInstallState.stage == OnlineInstallStage.COMPLETED,
                qemuFirmwareVersion = current.onlineInstallState.installedVersion.ifBlank {
                    current.settings.qemuFirmwareVersion
                },
            )
        }
    }

    fun setMouseInputMode(mode: MouseInputMode) {
        viewModelScope.launch {
            repository.setMouseInputMode(mode)
            val cloud = cloudRepository ?: return@launch
            if (!isAuthenticated) return@launch
            val current = uiState.value
            cloud.ensureUserProfile(
                displayName = userDisplayName,
                darkMode = current.settings.darkMode,
                mouseInputMode = mode,
                qemuFirmwareInstalled = current.onlineInstallState.stage == OnlineInstallStage.COMPLETED,
                qemuFirmwareVersion = current.onlineInstallState.installedVersion.ifBlank {
                    current.settings.qemuFirmwareVersion
                },
            )
        }
    }

    fun setKeyboardOpacity(opacity: Float) {
        viewModelScope.launch { repository.setKeyboardOpacity(opacity) }
    }

    fun setKeyboardScale(scale: Float) {
        viewModelScope.launch { repository.setKeyboardScale(scale) }
    }

    fun setAutoLandscapeDisplay(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoLandscapeDisplay(enabled) }
    }

    fun clearQemuLogs() {
        qemuManager.clearLogs()
    }

    fun clearCrashReports() {
        viewModelScope.launch { repository.clearCrashReports() }
    }

    fun buildLatestCrashReportText(selected: DiagnosticReport? = null): String {
        val report = selected ?: uiState.value.crashReports.firstOrNull() ?: CrashReporter.createReport(
            title = "System Diagnostics Snapshot",
            errorMessage = uiState.value.engineState?.lastError ?: "No active error — manual diagnostic export.",
            exceptionType = "DiagnosticSnapshot",
            hardware = uiState.value.hardware,
            vmConfig = uiState.value.activeConfig,
            qemuLogs = qemuManager.getLogsSnapshot(),
        )
        return CrashReporter.formatForClipboard(report)
    }

    private suspend fun syncVmProfileToCloud(config: VmConfig) {
        val cloud = cloudRepository ?: return
        if (!isAuthenticated) return
        cloud.syncVmProfile(config)
            .onSuccess { _cloudSyncError.value = null }
            .onFailure { err -> _cloudSyncError.value = err.localizedMessage ?: "Cloud VM profile sync failed." }
    }

    private suspend fun logLocalAndCloudActivity(title: String, detail: String, status: VmStatus) {
        repository.logActivity(title = title, detail = detail, status = status)
        if (isAuthenticated) {
            cloudRepository?.uploadVmActivity(title = title, detail = detail, status = status)
        }
    }

    private fun recordException(title: String, throwable: Throwable) {
        viewModelScope.launch {
            runCatching {
                val report = CrashReporter.createReport(
                    title = title,
                    errorMessage = throwable.message ?: throwable.javaClass.simpleName,
                    exceptionType = throwable.javaClass.name,
                    hardware = _hardware.value,
                    vmConfig = uiState.value.activeConfig,
                    qemuLogs = qemuManager.getLogsSnapshot(),
                )
                repository.saveCrashReport(report)
                if (isAuthenticated) {
                    cloudRepository?.uploadCrashReport(report)
                }
            }
        }
    }

    companion object {
        fun factory(
            app: WinDroidApplication,
            currentUserId: String?,
            userDisplayName: String,
            userEmail: String,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return WinDroidViewModel(
                        currentUserId = currentUserId,
                        userDisplayName = userDisplayName,
                        userEmail = userEmail,
                        repository = app.repository,
                        hardwareInspector = app.hardwareInspector,
                        isoInspector = app.isoInspector,
                        diskManager = app.diskManager,
                        qemuManager = app.qemuManager,
                        cloudRepository = app.cloudRepository,
                        onlineInstaller = app.onlineInstaller,
                        notificationManager = app.notificationManager,
                    ) as T
                }
            }
    }
}
