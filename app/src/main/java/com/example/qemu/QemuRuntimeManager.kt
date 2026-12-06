package com.example.qemu

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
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

    private val _engineState = MutableStateFlow(
        QemuEngineState(runtimeStatus = inspectRuntime()),
    )
    val engineState: StateFlow<QemuEngineState> = _engineState.asStateFlow()

    val framebuffer: StateFlow<Bitmap?> = rfbClient.framebuffer
    val displayResolution: StateFlow<Pair<Int, Int>> = rfbClient.resolution
    val isDisplayConnected: StateFlow<Boolean> = rfbClient.connected

    private var activeProcess: Process? = null
    private var isoPfd: ParcelFileDescriptor? = null
    private var monitorJob: Job? = null
    private var uptimeJob: Job? = null
    private var activeConfig: VmConfig? = null

    private val logBuffer = ArrayDeque<String>(MAX_LOG_LINES)
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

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
            File(nativeDir, "libovmf_code.so"),
        ).firstOrNull { it.exists() && it.length() > 65536 }

        val ovmfVars = File(firmwareDir, "OVMF_VARS.fd").takeIf { it.exists() }

        val binaryExecutable = foundBinary?.canExecute() == true
        val summary = when {
            foundBinary == null ->
                "QEMU ARM64 runtime binary (libqemu_system_x86_64.so) is not bundled in jniLibs/$hostAbi yet. Build via the GitHub Actions workflow with Android ARM64 QEMU binaries packaged in app/src/main/jniLibs/arm64-v8a/."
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
        try {
            stopInternal(force = true)

            val runtime = refreshRuntimeStatus()
            activeConfig = config
            appendLog("Preparing VM '${config.name}' (${config.cpuCores} vCPU, ${config.ramMb} MB RAM, ${config.firmware.label})")

            // Resolve writable OVMF_VARS copy if UEFI code exists
            val ovmfVarsPath = if (config.firmware == FirmwareType.UEFI && !runtime.ovmfCodePath.isNullOrBlank()) {
                ensureOvmfVarsFile(config.id)
            } else {
                null
            }

            // Open SAF ISO descriptor safely so QEMU can read ISO without root or broad storage permissions
            val resolvedIsoPath: String? = if (!config.isoUri.isNullOrBlank()) {
                val uri = Uri.parse(config.isoUri)
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                if (pfd == null) {
                    val err = "Cannot open ISO file via Storage Access Framework. Permission may have been revoked or the file was moved."
                    failBoot("ISO Access Error", err, "FileNotFoundException", "", onDiagnosticError)
                    return@withContext false
                }
                isoPfd = pfd
                "/proc/self/fd/${pfd.fd}"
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
                    appendLine("1. Package a compatible Android arm64-v8a QEMU build as app/src/main/jniLibs/arm64-v8a/libqemu_system_x86_64.so (built via NDK / Termux-compatible Android ELF).")
                    appendLine("2. Import OVMF_CODE.fd UEFI firmware in Settings or VM Config.")
                    appendLine("3. Rebuild and install the APK via GitHub Actions.")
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
            }

            val process = processBuilder.start()
            activeProcess = process
            appendLog("QEMU process started successfully.")

            monitorJob = scope.launch {
                val reader = BufferedReader(InputStreamReader(process.inputStream))
                try {
                    while (true) {
                        val line = reader.readLine() ?: break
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
                        val msg = "QEMU exited unexpectedly with code $exitCode. Check QEMU logs in Diagnostics for firmware, memory, or graphics errors."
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
        runCatching { isoPfd?.close() }
        isoPfd = null
    }

    private fun ensureOvmfVarsFile(vmId: Long): String {
        val dir = File(context.filesDir, "firmware").apply { mkdirs() }
        val varsFile = File(dir, "OVMF_VARS_vm_${vmId}.fd")
        if (!varsFile.exists()) {
            val template = File(dir, "OVMF_VARS.fd")
            if (template.exists()) {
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
