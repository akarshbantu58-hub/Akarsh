package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VmConfigDao {
    @Query("SELECT * FROM vm_configs ORDER BY updatedAtMillis DESC")
    fun observeAllConfigs(): Flow<List<VmConfigEntity>>

    @Query("SELECT * FROM vm_configs WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): VmConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: VmConfigEntity): Long

    @Query("DELETE FROM vm_configs WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface VirtualDiskDao {
    @Query("SELECT * FROM virtual_disks ORDER BY createdAtMillis DESC")
    fun observeAllDisks(): Flow<List<VirtualDiskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(disk: VirtualDiskEntity): Long

    @Query("DELETE FROM virtual_disks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface VmActivityDao {
    @Query("SELECT * FROM vm_activity ORDER BY timestampMillis DESC LIMIT 25")
    fun observeRecentActivity(): Flow<List<VmActivityEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(activity: VmActivityEntity): Long

    @Query("DELETE FROM vm_activity")
    suspend fun clearAll()
}

@Dao
interface CrashReportDao {
    @Query("SELECT * FROM crash_reports ORDER BY timestampMillis DESC LIMIT 50")
    fun observeAllReports(): Flow<List<CrashReportEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(report: CrashReportEntity): Long

    @Query("DELETE FROM crash_reports")
    suspend fun clearAll()
}
