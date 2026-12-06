package com.example.qemu

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import com.example.model.AudioAdapter
import com.example.model.FirmwareType
import com.example.model.QemuRuntimeStatus
import com.example.model.VmConfig
import com.example.model.VmStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class QemuEngineState(
    val status: VmStatus = VmStatus.STOPPED,
    val statusMessage: String = "Virtual machine is powered off.",
    val lastError: String? = null,
    val lastCommand: String = "",
    val logs: List<String> = emptyList(),
    val uptimeSeconds: Long = 0L,
    val runtimeStatus: QemuRuntimeStatus,
    val lastInputEvent: String = "",
)

/**
 * Authentic QEMU process & virtualization lifecycle manager.
 *
 * - Inspects `applicationInfo.nativeLibraryDir` for real ARM64 Android QEMU executables
 *   (`libqemu_system_x86_64.so`) and `filesDir/firmware/OVMF_CODE.fd`.
 * - Launches the real QEMU process, streams stdout/stderr into bounded diagnostic logs,
 *   attaches QMP JSON-RPC + RFB 3.8 framebuffer clients, and supports Start / Pause / Resume /
 *   Restart / Shutdown / Force Stop safely without crashing the Android app.
 * - Never fakes a Windows boot screen when QEMU binary, firmware, or ISO fails.
 */
class QemuRuntimeManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val qmpClient = QmpClient()
    private val rfbClient = RfbDisplayClient()
    private val bootMutex = Mutex()
    private val assetExtractLock = Any()
    @Volatile
    private var bundledAssetsExtracted = false

    private val logBuffer = ArrayDeque<String>(MAX_LOG_LINES)
    private val qemuErrorTail = ArrayDeque<String>(12)
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private var activeProcess: Process? = null
    private var isoNbdServer: SafIsoNbdServer? = null
    private var monitorJob: Job? = null
    private var uptimeJob: Job? = null
    private var activeConfig: VmConfig? = null

    private val _engineState = MutableStateFlow(
        QemuEngineState(runtimeStatus = inspectRuntime()),
    )
    val engineState: StateFlow<QemuEngineState> = _engineState.asStateFlow()

    val framebuffer: StateFlow<Bitmap?> = rfbClient.framebuffer
    val displayResolution: StateFlow<Pair<Int, Int>> = rfbClient.resolution
    val isDisplayConnected: StateFlow<Boolean> = rfbClient.connected

    init {
        // Extract any APK-bundled QEMU BIOS/UEFI assets off the main thread so startup stays instant
        scope.launch {
            ensureBundledQemuDataExtracted()
            refreshRuntimeStatus()
        }
    }

    fun inspectRuntime(): QemuRuntimeStatus {
        val nativeDir = context.applicationInfo.nativeLibraryDir.orEmpty()
        val hostAbi = Build.SUPPORTED_ABIS?.firstOrNull() ?: "unknown"

        val candidateBinaries = listOf(
            File(nativeDir, "libqemu_system_x86_64.so"),
            File(nativeDir, "libqemu-system-x86_64.so"),
        )
        val foundBinary = candidateBinaries.firstOrNull { it.exists() }
        val foundQemuImg = File(nativeDir, "libqemu_img.so").takeIf { it.exists() }

        val firmwareDir = File(context.filesDir, "firmware")
        val ovmfCode = listOf(
            File(firmwareDir, "OVMF_CODE.fd"),
            File(File(context.filesDir, "qemu-data"), "edk2-x86_64-code.fd"),
            File(nativeDir, "libovmf_code.so"),
        ).firstOrNull { it.exists() && it.length() > 65536 }

        val ovmfVars = listOf(
            File(firmwareDir, "OVMF_VARS.fd"),
            File(File(context.filesDir, "qemu-data"), "edk2-i386-vars.fd"),
        ).firstOrNull { it.exists() && it.length() > 0 }

        val binaryExecutable = foundBinary?.canExecute() == true
        val summary = when {
            foundBinary == null ->
                "QEMU ARM64 runtime binary (libqemu_system_x86_64.so) is not bundled in jniLibs/$hostAbi yet. Rebuild and download the APK from GitHub Actions."
            !binaryExecutable ->
                "Found ${foundBinary.name} but execute permission is blocked by host SELinux/ABI policy."
            ovmfCode == null ->
                "QEMU x86_64 binary ready (${foundBinary.name}). Import OVMF_CODE.fd UEFI firmware for Windows 11 x64 boot, or use Legacy SeaBIOS."
            else ->
                "QEMU x86_64 + UEFI OVMF runtime verified and ready on $hostAbi."
        }

        val status = QemuRuntimeStatus(
            qemuBinaryPath = foundBinary?.absolutePath,
            qemuBinaryExists = foundBinary != null,
            qemuBinaryExecutable = binaryExecutable,
            qemuImgPath = foundQemuImg?.absolutePath,
            ovmfCodePath = ovmfCode?.absolutePath,
            ovmfVarsPath = ovmfVars?.absolutePath,
            nativeLibDir = nativeDir,
            hostAbi = hostAbi,
            summary = summary,
        )
        return status
    }

    fun refreshRuntimeStatus(): QemuRuntimeStatus {
        val refreshed = inspectRuntime()
        _engineState.value = _engineState.value.copy(runtimeStatus = refreshed)
        return refreshed
    }

    suspend fun startVm(
        config: VmConfig,
        onDiagnosticError: suspend (title: String, message: String, exceptionType: String) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!bootMutex.tryLock()) {
            appendLog("Ignored duplicate boot request while VM startup is already in progress.")
            return@withContext false
        }
        try {
            stopInternal(force = true)
            synchronized(qemuErrorTail) { qemuErrorTail.clear() }
            ensureBundledQemuDataExtracted()

            val runtime = refreshRuntimeStatus()
            activeConfig = config
            appendLog("Preparing VM '${config.name}' (${config.cpuCores} vCPU, ${config.ramMb} MB RAM, ${config.firmware.label})")

            // Resolve writable OVMF_VARS copy if UEFI code exists
            val ovmfVarsPath = if (config.firmware == FirmwareType.UEFI && !runtime.ovmfCodePath.isNullOrBlank()) {
                ensureOvmfVarsFile(config.id)
            } else {
                null
            }

            // Expose SAF content:// ISO over loopback read-only NBD so ProcessBuilder FD closure
            // on Android 16 never breaks CD-ROM access and zero internal storage is duplicated.
            val resolvedIsoPath: String? = if (!config.isoUri.isNullOrBlank()) {
                val uri = Uri.parse(config.isoUri)
                val directFile = if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                    File(uri.path!!).takeIf { it.isFile && it.canRead() }
                } else {
                    null
                }
                if (directFile != null) {
                    directFile.absolutePath
                } else {
                    val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    if (pfd == null) {
                        val err = "Cannot open ISO file via Storage Access Framework. Permission may have been revoked or the file was moved."
                        failBoot("ISO Access Error", err, "FileNotFoundException", "", onDiagnosticError)
                        return@withContext false
                    }
                    val server = SafIsoNbdServer.fromParcelFileDescriptor(
                        pfd = pfd,
                        onLog = { appendLog(it) },
                    )
                    server.start(scope)
                    isoNbdServer = server
                    server.qemuNbdUri
                }
            } else {
                null
            }

            val binaryPath = runtime.qemuBinaryPath
                ?: File(runtime.nativeLibDir, "libqemu_system_x86_64.so").absolutePath

            val biosDir = File(context.filesDir, "qemu-data").takeIf { it.exists() && it.isDirectory }?.absolutePath
            val launchSpec = QemuCommandBuilder.build(
                binaryPath = binaryPath,
                config = config,
                isoResolvedPath = resolvedIsoPath,
                ovmfCodePath = runtime.ovmfCodePath,
                ovmfVarsPath = ovmfVarsPath,
                biosDataDir = biosDir,
                isAudioBackendAvailable = true,
            )

            appendLog("Generated QEMU command: ${launchSpec.commandPreview}")

            if (!runtime.isReadyForBoot) {
                closeIsoDescriptor()
                val err = buildString {
                    appendLine("QEMU native executable is missing or not executable on this device.")
                    appendLine("Expected binary: $binaryPath")
                    appendLine("Host ABI: ${runtime.hostAbi}")
                    appendLine()
                    appendLine("WINDROID-11 does not simulate a fake Windows boot screen. To boot real Windows x86_64 ISOs:")
                    appendLine("1. Build the APK via the GitHub Actions workflow (which bundles verified Android arm64-v8a QEMU binaries).")
                    appendLine("2. Install the newly built APK from GitHub Actions Artifacts.")
                    appendLine("3. Attach your Windows 11 x64 ISO and press Boot PC.")
                }
                failBoot(
                    title = "QEMU Runtime Not Packaged",
                    message = err.trim(),
                    exceptionType = "QemuBinaryMissingException",
                    commandPreview = launchSpec.commandPreview,
                    onDiagnosticError = onDiagnosticError,
                )
                return@withContext false
            }

            if (config.firmware == FirmwareType.UEFI && !runtime.hasUefiFirmware) {
                closeIsoDescriptor()
                val err = "UEFI firmware (OVMF_CODE.fd) is required for UEFI boot mode. Import OVMF_CODE.fd in Settings or VM Configuration, or switch Firmware to Legacy SeaBIOS."
                failBoot(
                    title = "UEFI Firmware Missing",
                    message = err,
                    exceptionType = "MissingFirmwareException",
                    commandPreview = launchSpec.commandPreview,
                    onDiagnosticError = onDiagnosticError,
                )
                return@withContext false
            }

            _engineState.value = _engineState.value.copy(
                status = VmStatus.STARTING,
                statusMessage = "Launching QEMU x86_64 process & initializing ${config.firmware.label}...",
                lastError = null,
                lastCommand = launchSpec.commandPreview,
                uptimeSeconds = 0L,
            )

            val processBuilder = ProcessBuilder(launchSpec.fullCommand).apply {
                directory(context.filesDir)
                redirectErrorStream(true)
                environment()["LD_LIBRARY_PATH"] = runtime.nativeLibDir
                environment()["HOME"] = context.filesDir.absolutePath
                environment()["TMPDIR"] = context.cacheDir.absolutePath
                environment()["XDG_RUNTIME_DIR"] = context.cacheDir.absolutePath
                if (config.audioAdapter == AudioAdapter.NONE) {
                    environment()["QEMU_AUDIO_DRV"] = "none"
                }
            }

            val process = processBuilder.start()
            activeProcess = process
            appendLog("QEMU process started successfully.")

            monitorJob = scope.launch {
                val reader = BufferedReader(InputStreamReader(process.inputStream))
                try {
                    while (true) {
                        val line = reader.readLine() ?: break
                        synchronized(qemuErrorTail) {
                            if (qemuErrorTail.size >= 12) qemuErrorTail.removeFirst()
                            qemuErrorTail.addLast(line)
                        }
                        appendLog("[QEMU] $line")
                    }
                } catch (t: Throwable) {
                    appendLog("[QEMU-IO] Stream closed: ${t.message}")
                }
                val exitCode = runCatching { process.waitFor() }.getOrDefault(-1)
                appendLog("QEMU process exited with code $exitCode.")
                rfbClient.disconnect()
                qmpClient.disconnect()
                closeIsoDescriptor()
                uptimeJob?.cancel()

                val currentStatus = _engineState.value.status
                if (currentStatus == VmStatus.RUNNING || currentStatus == VmStatus.STARTING || currentStatus == VmStatus.PAUSED) {
                    if (exitCode == 0) {
                        _engineState.value = _engineState.value.copy(
                            status = VmStatus.STOPPED,
                            statusMessage = "Virtual machine shut down cleanly (exit code 0).",
                            lastError = null,
                        )
                    } else {
                        val stderrTail = synchronized(qemuErrorTail) {
                            qemuErrorTail.joinToString("\n").trim()
                        }
                        val msg = buildString {
                            append("QEMU exited unexpectedly with code $exitCode.")
                            if (stderrTail.isNotEmpty()) {
                                append("\n\nQEMU output:\n")
                                append(stderrTail)
                            } else {
                                append(" Check QEMU logs in Diagnostics for firmware, memory, or graphics errors.")
                            }
                        }
                        _engineState.value = _engineState.value.copy(
                            status = VmStatus.ERROR,
                            statusMessage = "VM exited with error ($exitCode)",
                            lastError = msg,
                        )
                        onDiagnosticError("QEMU Process Terminated", msg, "QemuExitCode($exitCode)")
                    }
                }
            }

            // Wait briefly for QEMU to open QMP & VNC loopback sockets
            var qmpConnected = false
            for (attempt in 1..10) {
                delay(250L)
                if (!process.isAliveCompat()) break
                val res = qmpClient.connect(launchSpec.qmpPort)
                if (res.isSuccess) {
                    qmpConnected = true
                    appendLog("QMP connected on 127.0.0.1:${launchSpec.qmpPort}")
                    break
                }
            }

            if (!process.isAliveCompat()) {
                return@withContext false
            }

            rfbClient.connect(
                scope = scope,
                port = launchSpec.vncDisplayPort,
                onLog = { appendLog(it) },
                onDisconnected = { reason -> appendLog("Display disconnected: $reason") },
            )

            _engineState.value = _engineState.value.copy(
                status = VmStatus.RUNNING,
                statusMessage = if (qmpConnected) {
                    "VM running — QMP & RFB display attached."
                } else {
                    "QEMU process running — waiting for display initialization."
                },
                lastError = null,
            )

            uptimeJob?.cancel()
            uptimeJob = scope.launch {
                while (activeProcess?.isAliveCompat() == true) {
                    delay(1000L)
                    if (_engineState.value.status == VmStatus.RUNNING) {
                        _engineState.value = _engineState.value.copy(
                            uptimeSeconds = _engineState.value.uptimeSeconds + 1L,
                        )
                    }
                }
            }

            true
        } catch (t: Throwable) {
            closeIsoDescriptor()
            val msg = t.message ?: "Unexpected failure launching QEMU process."
            failBoot(
                title = "VM Launch Failure",
                message = msg,
                exceptionType = t.javaClass.simpleName,
                commandPreview = _engineState.value.lastCommand,
                onDiagnosticError = onDiagnosticError,
            )
            false
        } finally {
            bootMutex.unlock()
        }
    }

    suspend fun pauseVm(): Boolean = withContext(Dispatchers.IO) {
        if (_engineState.value.status != VmStatus.RUNNING) return@withContext false
        val res = qmpClient.pause()
        if (res.isSuccess) {
            appendLog("VM paused via QMP stop command.")
            _engineState.value = _engineState.value.copy(
                status = VmStatus.PAUSED,
                statusMessage = "Virtual machine paused.",
            )
            true
        } else {
            appendLog("Pause failed: ${res.exceptionOrNull()?.message}")
            false
        }
    }

    suspend fun resumeVm(): Boolean = withContext(Dispatchers.IO) {
        if (_engineState.value.status != VmStatus.PAUSED) return@withContext false
        val res = qmpClient.resume()
        if (res.isSuccess) {
            appendLog("VM resumed via QMP cont command.")
            _engineState.value = _engineState.value.copy(
                status = VmStatus.RUNNING,
                statusMessage = "Virtual machine running.",
            )
            true
        } else {
            appendLog("Resume failed: ${res.exceptionOrNull()?.message}")
            false
        }
    }

    suspend fun restartVm(
        onDiagnosticError: suspend (String, String, String) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        val alive = activeProcess?.isAliveCompat() == true
        if (alive && qmpClient.isConnected) {
            val resetRes = qmpClient.systemReset()
            if (resetRes.isSuccess) {
                appendLog("Sent ACPI/hardware system_reset via QMP.")
                _engineState.value = _engineState.value.copy(
                    status = VmStatus.RUNNING,
                    statusMessage = "Virtual machine restarted.",
                    uptimeSeconds = 0L,
                )
                return@withContext true
            }
        }
        val cfg = activeConfig ?: return@withContext false
        appendLog("Performing clean process restart for '${cfg.name}'...")
        stopInternal(force = false)
        delay(350L)
        startVm(cfg, onDiagnosticError)
    }

    suspend fun shutdownVm(): Boolean = withContext(Dispatchers.IO) {
        appendLog("Requesting graceful ACPI shutdown...")
        if (qmpClient.isConnected) {
            qmpClient.systemPowerdown()
            delay(500L)
            qmpClient.quit()
        }
        stopInternal(force = false)
        _engineState.value = _engineState.value.copy(
            status = VmStatus.STOPPED,
            statusMessage = "Virtual machine shut down.",
            lastError = null,
            uptimeSeconds = 0L,
        )
        true
    }

    suspend fun forceStopVm(): Boolean = withContext(Dispatchers.IO) {
        appendLog("Force stopping QEMU process...")
        stopInternal(force = true)
        _engineState.value = _engineState.value.copy(
            status = VmStatus.STOPPED,
            statusMessage = "Virtual machine force stopped.",
            lastError = null,
            uptimeSeconds = 0L,
        )
        true
    }

    suspend fun sendKeyPress(spec: PcKeySpec, modifiers: Set<PcKeySpec> = emptySet()) {
        val label = if (modifiers.isEmpty()) spec.label else "${modifiers.joinToString("+") { it.label }}+${spec.label}"
        _engineState.value = _engineState.value.copy(lastInputEvent = "Key: $label")
        if (qmpClient.isConnected) {
            val codes = modifiers.map { it.qKeyCode } + spec.qKeyCode
            qmpClient.sendKeyCombo(codes)
        }
        if (rfbClient.connected.value) {
            modifiers.forEach { rfbClient.sendKeyEvent(it.x11KeySym, true) }
            rfbClient.sendKeyEvent(spec.x11KeySym, true)
            delay(18L)
            rfbClient.sendKeyEvent(spec.x11KeySym, false)
            modifiers.reversed().forEach { rfbClient.sendKeyEvent(it.x11KeySym, false) }
        }
    }

    suspend fun sendRawKeyEvent(spec: PcKeySpec, down: Boolean) {
        _engineState.value = _engineState.value.copy(
            lastInputEvent = "HW Key ${if (down) "↓" else "↑"}: ${spec.label}",
        )
        if (qmpClient.isConnected) {
            qmpClient.sendKey(spec.qKeyCode, down)
        }
        if (rfbClient.connected.value) {
            rfbClient.sendKeyEvent(spec.x11KeySym, down)
        }
    }

    suspend fun sendPointer(x: Int, y: Int, buttonMask: Int, description: String = "") {
        if (description.isNotEmpty()) {
            _engineState.value = _engineState.value.copy(lastInputEvent = description)
        }
        if (rfbClient.connected.value) {
            rfbClient.sendPointerEvent(x, y, buttonMask)
        }
    }

    fun getLogsSnapshot(): String = synchronized(logBuffer) {
        logBuffer.joinToString("\n")
    }

    fun clearLogs() {
        synchronized(logBuffer) {
            logBuffer.clear()
        }
        _engineState.value = _engineState.value.copy(logs = emptyList())
    }

    private suspend fun failBoot(
        title: String,
        message: String,
        exceptionType: String,
        commandPreview: String,
        onDiagnosticError: suspend (String, String, String) -> Unit,
    ) {
        appendLog("[ERROR] $title: $message")
        _engineState.value = _engineState.value.copy(
            status = VmStatus.ERROR,
            statusMessage = title,
            lastError = message,
            lastCommand = commandPreview,
            uptimeSeconds = 0L,
        )
        onDiagnosticError(title, message, exceptionType)
    }

    private suspend fun stopInternal(force: Boolean) {
        uptimeJob?.cancel()
        uptimeJob = null
        rfbClient.disconnect()
        qmpClient.disconnect()

        val proc = activeProcess
        activeProcess = null
        if (proc != null) {
            runCatching {
                if (force) {
                    proc.destroyForciblyCompat()
                } else {
                    proc.destroy()
                    delay(200L)
                    if (proc.isAliveCompat()) proc.destroyForciblyCompat()
                }
            }
        }
        monitorJob?.cancel()
        monitorJob = null
        closeIsoDescriptor()
    }

    private fun closeIsoDescriptor() {
        runCatching { isoNbdServer?.close() }
        isoNbdServer = null
    }

    private fun ensureBundledQemuDataExtracted() {
        if (bundledAssetsExtracted) return
        synchronized(assetExtractLock) {
            if (bundledAssetsExtracted) return
            runCatching {
                val assetManager = context.assets ?: return
                val entries = assetManager.list("qemu-data") ?: return
                if (entries.isEmpty()) return

                val targetDir = File(context.filesDir, "qemu-data").apply { mkdirs() }
                extractAssetTree(assetManager, "qemu-data", targetDir)

                // If APK bundled EDK2 UEFI firmware, seed firmware/OVMF_CODE.fd & OVMF_VARS.fd offline
                val firmwareDir = File(context.filesDir, "firmware").apply { mkdirs() }
                val bundledCode = File(targetDir, "edk2-x86_64-code.fd")
                val destCode = File(firmwareDir, "OVMF_CODE.fd")
                if (bundledCode.isFile && bundledCode.length() > 65536 && (!destCode.exists() || destCode.length() <= 65536)) {
                    bundledCode.copyTo(destCode, overwrite = true)
                }
                val bundledVars = File(targetDir, "edk2-i386-vars.fd")
                val destVars = File(firmwareDir, "OVMF_VARS.fd")
                if (bundledVars.isFile && bundledVars.length() > 0 && (!destVars.exists() || destVars.length() == 0L)) {
                    bundledVars.copyTo(destVars, overwrite = true)
                }
            }
            bundledAssetsExtracted = true
        }
    }

    private fun extractAssetTree(
        assetManager: android.content.res.AssetManager,
        assetPath: String,
        targetDir: File,
    ) {
        val children = assetManager.list(assetPath) ?: return
        for (name in children) {
            val childAssetPath = "$assetPath/$name"
            val grandChildren = assetManager.list(childAssetPath)
            if (grandChildren != null && grandChildren.isNotEmpty()) {
                val subDir = File(targetDir, name).apply { mkdirs() }
                extractAssetTree(assetManager, childAssetPath, subDir)
            } else {
                val outFile = File(targetDir, name)
                if (!outFile.exists() || outFile.length() == 0L) {
                    runCatching {
                        assetManager.open(childAssetPath).use { input ->
                            outFile.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun ensureOvmfVarsFile(vmId: Long): String {
        val dir = File(context.filesDir, "firmware").apply { mkdirs() }
        val varsFile = File(dir, "OVMF_VARS_vm_${vmId}.fd")
        if (!varsFile.exists()) {
            val template = listOf(
                File(dir, "OVMF_VARS.fd"),
                File(File(context.filesDir, "qemu-data"), "edk2-i386-vars.fd"),
            ).firstOrNull { it.exists() && it.length() > 0 }
            if (template != null) {
                template.copyTo(varsFile, overwrite = true)
            } else {
                // Allocate standard 528 KiB blank UEFI NVRAM store
                varsFile.writeBytes(ByteArray(528 * 1024))
            }
        }
        return varsFile.absolutePath
    }

    private fun appendLog(line: String) {
        val stamped = "[${timeFormat.format(Date())}] $line"
        val snapshot = synchronized(logBuffer) {
            if (logBuffer.size >= MAX_LOG_LINES) logBuffer.removeFirst()
            logBuffer.addLast(stamped)
            logBuffer.toList()
        }
        _engineState.value = _engineState.value.copy(logs = snapshot)
    }

    fun release() {
        scope.launch { stopInternal(force = true) }
    }

    private fun Process.isAliveCompat(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            isAlive
        } else {
            try {
                exitValue()
                false
            } catch (_: IllegalThreadStateException) {
                true
            }
        }
    }

    private fun Process.destroyForciblyCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            destroyForcibly()
        } else {
            destroy()
        }
    }

    companion object {
        private const val MAX_LOG_LINES = 250
    }
}
