package com.example

import android.app.Application
import com.example.data.local.AppPreferences
import com.example.data.local.WinDroidDatabase
import com.example.data.repository.WinDroidRepository
import com.example.diagnostics.CrashReporter
import com.example.firebase.FirestoreCloudRepository
import com.example.notifications.WinDroidNotificationManager
import com.example.qemu.HostHardwareInspector
import com.example.qemu.IsoInspector
import com.example.qemu.QemuOnlineInstaller
import com.example.qemu.QemuRuntimeManager
import com.example.qemu.VirtualDiskManager
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

class WinDroidApplication : Application() {

    lateinit var database: WinDroidDatabase
        private set
    lateinit var preferences: AppPreferences
        private set
    lateinit var repository: WinDroidRepository
        private set
    lateinit var hardwareInspector: HostHardwareInspector
        private set
    lateinit var isoInspector: IsoInspector
        private set
    lateinit var diskManager: VirtualDiskManager
        private set
    lateinit var qemuManager: QemuRuntimeManager
        private set
    lateinit var onlineInstaller: QemuOnlineInstaller
        private set
    lateinit var notificationManager: WinDroidNotificationManager
        private set
    val cloudRepository: FirestoreCloudRepository? by lazy {
        runCatching {
            if (FirebaseApp.getApps(this).isNotEmpty()) {
                FirestoreCloudRepository(this)
            } else {
                null
            }
        }.getOrNull()
    }

    override fun onCreate() {
        super.onCreate()
        installUncaughtExceptionLogger()

        if (FirebaseApp.getApps(this).isEmpty()) {
            runCatching { FirebaseApp.initializeApp(this) }
        }
        database = WinDroidDatabase.getInstance(this)
        preferences = AppPreferences(this)
        repository = WinDroidRepository(
            vmConfigDao = database.vmConfigDao(),
            virtualDiskDao = database.virtualDiskDao(),
            vmActivityDao = database.vmActivityDao(),
            crashReportDao = database.crashReportDao(),
            preferences = preferences,
        )
        hardwareInspector = HostHardwareInspector(this)
        isoInspector = IsoInspector(this)
        diskManager = VirtualDiskManager(this)
        qemuManager = QemuRuntimeManager(this)
        onlineInstaller = QemuOnlineInstaller(this).also { it.refreshLocalInstallStatus() }
        notificationManager = WinDroidNotificationManager(this).also { it.ensureChannelsCreated() }

        importPendingFallbackCrashIfAny()
    }

    private fun importPendingFallbackCrashIfAny() {
        runCatching {
            val crashFile = java.io.File(filesDir, FALLBACK_CRASH_FILE)
            if (crashFile.isFile && crashFile.length() > 0L) {
                val text = crashFile.readText(Charsets.UTF_8)
                crashFile.delete()
                val hw = runCatching { hardwareInspector.inspect() }.getOrNull()
                val report = CrashReporter.createReport(
                    title = "Previous Startup Crash Recovered",
                    errorMessage = text.take(2000),
                    exceptionType = "RecoveredStartupCrash",
                    hardware = hw,
                    vmConfig = null,
                    qemuLogs = "",
                )
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    runCatching { repository.saveCrashReport(report) }
                }
            }
        }
    }

    private fun installUncaughtExceptionLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val stackSummary = throwable.stackTraceToString().take(2000)
                runCatching {
                    java.io.File(filesDir, FALLBACK_CRASH_FILE).writeText(
                        "Thread: ${thread.name}\nType: ${throwable.javaClass.name}\n$stackSummary",
                        Charsets.UTF_8,
                    )
                }
                if (::repository.isInitialized) {
                    val hw = if (::hardwareInspector.isInitialized) {
                        runCatching { hardwareInspector.inspect() }.getOrNull()
                    } else {
                        null
                    }
                    val logs = if (::qemuManager.isInitialized) {
                        runCatching { qemuManager.getLogsSnapshot() }.getOrDefault("")
                    } else {
                        ""
                    }
                    val report = CrashReporter.createReport(
                        title = "Uncaught Exception on ${thread.name}",
                        errorMessage = throwable.message ?: stackSummary,
                        exceptionType = throwable.javaClass.name,
                        hardware = hw,
                        vmConfig = null,
                        qemuLogs = logs,
                    )
                    runBlocking(Dispatchers.IO) {
                        withTimeoutOrNull(1200L) {
                            repository.saveCrashReport(report)
                            java.io.File(filesDir, FALLBACK_CRASH_FILE).delete()
                        }
                    }
                }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        private const val FALLBACK_CRASH_FILE = "last_uncaught_crash.txt"
    }
}
