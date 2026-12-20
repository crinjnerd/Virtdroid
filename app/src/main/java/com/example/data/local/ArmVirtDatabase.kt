package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [VmProfileEntity::class, DiskImageEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(VirtTypeConverters::class)
abstract class ArmVirtDatabase : RoomDatabase() {
    abstract fun vmProfileDao(): VmProfileDao
    abstract fun diskImageDao(): DiskImageDao

    companion object {
        @Volatile
        private var INSTANCE: ArmVirtDatabase? = null

        fun getInstance(context: Context): ArmVirtDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ArmVirtDatabase::class.java,
                    "armvirt_control_plane.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
