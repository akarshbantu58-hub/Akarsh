package com.example.data.repository

import com.example.data.local.AppPreferences
import com.example.data.local.CrashReportDao
import com.example.data.local.CrashReportEntity
import com.example.data.local.UserSettings
import com.example.data.local.VirtualDiskDao
import com.example.data.local.VirtualDiskEntity
import com.example.data.local.VmActivityDao
import com.example.data.local.VmActivityEntity
import com.example.data.local.VmConfigDao
import com.example.data.local.VmConfigEntity
import com.example.model.DiagnosticReport
import com.example.model.MouseInputMode
import com.example.model.VirtualDiskInfo
import com.example.model.VmActivityItem
import com.example.model.VmConfig
import com.example.model.VmStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

class WinDroidRepository(
    private val vmConfigDao: VmConfigDao,
    private val virtualDiskDao: VirtualDiskDao,
    private val vmActivityDao: VmActivityDao,
    private val crashReportDao: CrashReportDao,
    private val preferences: AppPreferences,
) {
    val settings: Flow<UserSettings> = preferences.settingsFlow

    val vmConfigs: Flow<List<VmConfig>> = vmConfigDao.observeAllConfigs().map { entities ->
        entities.map { it.toDomain() }
    }

    val virtualDisks: Flow<List<VirtualDiskInfo>> = virtualDiskDao.observeAllDisks().map { entities ->
        entities.map { entity ->
            val actualBytes = runCatching {
                val f = File(entity.filePath)
                if (f.exists()) f.length() else 0L
            }.getOrDefault(0L)
            entity.toDomain(actualBytes)
        }
    }

    val recentActivity: Flow<List<VmActivityItem>> = vmActivityDao.observeRecentActivity().map { list ->
        list.map { it.toDomain() }
    }

    val crashReports: Flow<List<DiagnosticReport>> = crashReportDao.observeAllReports().map { list ->
        list.map { it.toDomain() }
    }

    suspend fun saveVmConfig(config: VmConfig): Long {
        val updated = config.copy(updatedAtMillis = System.currentTimeMillis())
        return vmConfigDao.upsert(VmConfigEntity.fromDomain(updated))
    }

    suspend fun getVmConfigById(id: Long): VmConfig? = vmConfigDao.getById(id)?.toDomain()

    suspend fun registerVirtualDisk(
        name: String,
        filePath: String,
        format: String,
        virtualSizeGb: Int,
    ): Long {
        return virtualDiskDao.insert(
            VirtualDiskEntity(
                name = name,
                filePath = filePath,
                format = format,
                virtualSizeGb = virtualSizeGb,
                createdAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun deleteVirtualDiskRecord(id: Long) {
        virtualDiskDao.deleteById(id)
    }

    suspend fun logActivity(title: String, detail: String, status: VmStatus) {
        vmActivityDao.insert(
            VmActivityEntity(
                title = title,
                detail = detail,
                status = status.name,
                timestampMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun saveCrashReport(report: DiagnosticReport): Long {
        return crashReportDao.insert(CrashReportEntity.fromDomain(report))
    }

    suspend fun clearCrashReports() {
        crashReportDao.clearAll()
    }

    suspend fun setDarkMode(enabled: Boolean) = preferences.setDarkMode(enabled)
    suspend fun setActiveVmId(id: Long) = preferences.setActiveVmId(id)
    suspend fun setMouseInputMode(mode: MouseInputMode) = preferences.setMouseInputMode(mode)
    suspend fun setKeyboardOpacity(opacity: Float) = preferences.setKeyboardOpacity(opacity)
    suspend fun setKeyboardScale(scale: Float) = preferences.setKeyboardScale(scale)
    suspend fun setAutoLandscapeDisplay(enabled: Boolean) = preferences.setAutoLandscapeDisplay(enabled)
    suspend fun setFirstRunSetupPrompted(prompted: Boolean) = preferences.setFirstRunSetupPrompted(prompted)
    suspend fun setQemuFirmwareVersion(version: String) = preferences.setQemuFirmwareVersion(version)
    suspend fun setSignInSkipped(skipped: Boolean) = preferences.setSignInSkipped(skipped)
}
