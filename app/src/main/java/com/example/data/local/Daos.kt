package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VmProfileDao {
    @Query("SELECT * FROM vm_profiles ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<VmProfileEntity>>

    @Query("SELECT COUNT(*) FROM vm_profiles")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: VmProfileEntity): Long

    @Update
    suspend fun update(profile: VmProfileEntity)

    @Query("DELETE FROM vm_profiles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE vm_profiles SET kernelImageId = NULL WHERE kernelImageId = :imageId")
    suspend fun clearKernelReference(imageId: Long)

    @Query("UPDATE vm_profiles SET initrdImageId = NULL WHERE initrdImageId = :imageId")
    suspend fun clearInitrdReference(imageId: Long)

    @Query("UPDATE vm_profiles SET rootfsImageId = NULL WHERE rootfsImageId = :imageId")
    suspend fun clearRootfsReference(imageId: Long)
}

@Dao
interface DiskImageDao {
    @Query("SELECT * FROM disk_images ORDER BY importedAt DESC")
    fun observeAll(): Flow<List<DiskImageEntity>>

    @Query("SELECT * FROM disk_images WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): DiskImageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(image: DiskImageEntity): Long

    @Update
    suspend fun update(image: DiskImageEntity)

    @Query("DELETE FROM disk_images WHERE id = :id")
    suspend fun deleteById(id: Long)
}
