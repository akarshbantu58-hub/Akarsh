package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        VmConfigEntity::class,
        VirtualDiskEntity::class,
        VmActivityEntity::class,
        CrashReportEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class WinDroidDatabase : RoomDatabase() {
    abstract fun vmConfigDao(): VmConfigDao
    abstract fun virtualDiskDao(): VirtualDiskDao
    abstract fun vmActivityDao(): VmActivityDao
    abstract fun crashReportDao(): CrashReportDao

    companion object {
        @Volatile
        private var INSTANCE: WinDroidDatabase? = null

        fun getInstance(context: Context): WinDroidDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    WinDroidDatabase::class.java,
                    "windroid11_local.db",
                ).fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
