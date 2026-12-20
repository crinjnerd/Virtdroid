package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.example.core.model.BackendPreference
import com.example.core.model.BootMode
import com.example.core.model.DetectedImageFormat
import com.example.core.model.GuestOsPreset
import com.example.core.model.ImageRole
import com.example.core.model.VerificationStatus

@Entity(tableName = "vm_profiles")
data class VmProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val guestOsPreset: GuestOsPreset = GuestOsPreset.ALPINE,
    val backendPreference: BackendPreference = BackendPreference.AUTO_HYBRID,
    val vCpuCount: Int = 2,
    val ramMb: Int = 1024,
    val bootMode: BootMode = BootMode.DIRECT_KERNEL,
    val kernelCmdline: String = GuestOsPreset.ALPINE.defaultCmdline,
    val protectedVm: Boolean = false,
    val machineType: String = "virt",
    val virtioBlkEnabled: Boolean = true,
    val virtioNetEnabled: Boolean = true,
    val portForwardsSpec: String = "2222:22",
    val virtioRngEnabled: Boolean = true,
    val virtioConsoleEnabled: Boolean = true,
    val virtioGpuEnabled: Boolean = false,
    val virtioFsEnabled: Boolean = false,
    val kernelImageId: Long? = null,
    val initrdImageId: Long? = null,
    val rootfsImageId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "disk_images")
data class DiskImageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val displayName: String,
    val uriString: String,
    val mimeType: String,
    val sizeBytes: Long,
    val role: ImageRole,
    val detectedFormat: DetectedImageFormat = DetectedImageFormat.UNKNOWN,
    val sha256Hex: String = "",
    val verificationStatus: VerificationStatus = VerificationStatus.PENDING,
    val diagnosticNote: String = "Inspecting image header and SHA-256 digest...",
    val importedAt: Long = System.currentTimeMillis()
)

class VirtTypeConverters {
    @TypeConverter fun fromGuestOsPreset(v: GuestOsPreset): String = v.name
    @TypeConverter fun toGuestOsPreset(v: String): GuestOsPreset =
        runCatching { GuestOsPreset.valueOf(v) }.getOrDefault(GuestOsPreset.CUSTOM)

    @TypeConverter fun fromBackendPreference(v: BackendPreference): String = v.name
    @TypeConverter fun toBackendPreference(v: String): BackendPreference =
        runCatching { BackendPreference.valueOf(v) }.getOrDefault(BackendPreference.AUTO_HYBRID)

    @TypeConverter fun fromBootMode(v: BootMode): String = v.name
    @TypeConverter fun toBootMode(v: String): BootMode =
        runCatching { BootMode.valueOf(v) }.getOrDefault(BootMode.DIRECT_KERNEL)

    @TypeConverter fun fromImageRole(v: ImageRole): String = v.name
    @TypeConverter fun toImageRole(v: String): ImageRole =
        runCatching { ImageRole.valueOf(v) }.getOrDefault(ImageRole.ROOTFS)

    @TypeConverter fun fromDetectedFormat(v: DetectedImageFormat): String = v.name
    @TypeConverter fun toDetectedFormat(v: String): DetectedImageFormat =
        runCatching { DetectedImageFormat.valueOf(v) }.getOrDefault(DetectedImageFormat.UNKNOWN)

    @TypeConverter fun fromVerificationStatus(v: VerificationStatus): String = v.name
    @TypeConverter fun toVerificationStatus(v: String): VerificationStatus =
        runCatching { VerificationStatus.valueOf(v) }.getOrDefault(VerificationStatus.PENDING)
}
