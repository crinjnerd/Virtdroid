package com.example.data.repository

import android.net.Uri
import com.example.core.images.ImageInspector
import com.example.core.model.BackendPreference
import com.example.core.model.BootMode
import com.example.core.model.DeviceCapabilitySnapshot
import com.example.core.model.GuestOsPreset
import com.example.core.model.ImageRole
import com.example.core.model.VerificationStatus
import com.example.data.local.DiskImageDao
import com.example.data.local.DiskImageEntity
import com.example.data.local.VmProfileDao
import com.example.data.local.VmProfileEntity
import kotlinx.coroutines.flow.Flow

class ArmVirtRepository(
    private val vmProfileDao: VmProfileDao,
    private val diskImageDao: DiskImageDao,
    private val imageInspector: ImageInspector
) {
    val profiles: Flow<List<VmProfileEntity>> = vmProfileDao.observeAll()
    val images: Flow<List<DiskImageEntity>> = diskImageDao.observeAll()

    suspend fun ensureStarterTemplates(probe: DeviceCapabilitySnapshot) {
        if (vmProfileDao.count() > 0) return

        val safeCores = probe.cpuCoreCount.coerceAtLeast(1)
        val safeMaxRam = probe.recommendedMaxVmRamMb.coerceAtLeast(256)
        val now = System.currentTimeMillis()

        val templates = listOf(
            VmProfileEntity(
                name = "Alpine ARM64 Minimal",
                guestOsPreset = GuestOsPreset.ALPINE,
                backendPreference = BackendPreference.AUTO_HYBRID,
                vCpuCount = minOf(2, safeCores),
                ramMb = minOf(512, safeMaxRam),
                bootMode = BootMode.DIRECT_KERNEL,
                kernelCmdline = GuestOsPreset.ALPINE.defaultCmdline,
                protectedVm = false,
                virtioBlkEnabled = true,
                virtioNetEnabled = true,
                portForwardsSpec = "2222:22",
                virtioRngEnabled = true,
                virtioConsoleEnabled = true,
                virtioGpuEnabled = false,
                virtioFsEnabled = false,
                createdAt = now,
                updatedAt = now + 2
            ),
            VmProfileEntity(
                name = "Debian ARM64 Workstation",
                guestOsPreset = GuestOsPreset.DEBIAN,
                backendPreference = BackendPreference.AUTO_HYBRID,
                vCpuCount = minOf(4, safeCores),
                ramMb = minOf(1536, safeMaxRam),
                bootMode = BootMode.UEFI,
                kernelCmdline = GuestOsPreset.DEBIAN.defaultCmdline,
                protectedVm = false,
                virtioBlkEnabled = true,
                virtioNetEnabled = true,
                portForwardsSpec = "2222:22, 8080:8080",
                virtioRngEnabled = true,
                virtioConsoleEnabled = true,
                virtioGpuEnabled = true,
                virtioFsEnabled = true,
                createdAt = now,
                updatedAt = now + 1
            ),
            VmProfileEntity(
                name = "Microdroid pKVM Isolated",
                guestOsPreset = GuestOsPreset.MICRODROID,
                backendPreference = BackendPreference.AVF_PKVM,
                vCpuCount = minOf(2, safeCores),
                ramMb = minOf(512, safeMaxRam),
                bootMode = BootMode.DIRECT_KERNEL,
                kernelCmdline = GuestOsPreset.MICRODROID.defaultCmdline,
                protectedVm = true,
                virtioBlkEnabled = true,
                virtioNetEnabled = false,
                portForwardsSpec = "",
                virtioRngEnabled = true,
                virtioConsoleEnabled = true,
                virtioGpuEnabled = false,
                virtioFsEnabled = false,
                createdAt = now,
                updatedAt = now
            )
        )

        templates.forEach { vmProfileDao.insert(it) }
    }

    suspend fun saveProfile(profile: VmProfileEntity): Long {
        val stamped = profile.copy(updatedAt = System.currentTimeMillis())
        return if (stamped.id == 0L) {
            vmProfileDao.insert(stamped)
        } else {
            vmProfileDao.update(stamped)
            stamped.id
        }
    }

    suspend fun duplicateProfile(source: VmProfileEntity): Long {
        val now = System.currentTimeMillis()
        val copy = source.copy(
            id = 0L,
            name = "${source.name} Copy",
            createdAt = now,
            updatedAt = now
        )
        return vmProfileDao.insert(copy)
    }

    suspend fun deleteProfile(id: Long) {
        vmProfileDao.deleteById(id)
    }

    suspend fun importAndInspectImage(
        uri: Uri,
        role: ImageRole,
        onInserted: (Long) -> Unit,
        onProgress: (Long, Float) -> Unit
    ): DiskImageEntity {
        val meta = imageInspector.queryMetadata(uri)
        val initialEntity = DiskImageEntity(
            displayName = meta.displayName,
            uriString = uri.toString(),
            mimeType = meta.mimeType,
            sizeBytes = meta.sizeBytes,
            role = role,
            verificationStatus = VerificationStatus.PENDING,
            diagnosticNote = "Inspecting magic bytes and calculating SHA-256..."
        )
        val id = diskImageDao.insert(initialEntity)
        onInserted(id)

        val result = imageInspector.inspectImage(
            uri = uri,
            role = role,
            expectedSizeBytes = meta.sizeBytes,
            onProgress = { pct -> onProgress(id, pct) }
        )

        val finalized = initialEntity.copy(
            id = id,
            detectedFormat = result.detectedFormat,
            sha256Hex = result.sha256Hex,
            verificationStatus = result.verificationStatus,
            diagnosticNote = result.diagnosticNote
        )
        diskImageDao.update(finalized)
        return finalized
    }

    suspend fun updateImageRoleAndReinspect(
        image: DiskImageEntity,
        newRole: ImageRole,
        onProgress: (Long, Float) -> Unit
    ) {
        val pending = image.copy(
            role = newRole,
            verificationStatus = VerificationStatus.PENDING,
            diagnosticNote = "Re-verifying image compatibility for ${newRole.label}..."
        )
        diskImageDao.update(pending)

        val result = imageInspector.inspectImage(
            uri = Uri.parse(image.uriString),
            role = newRole,
            expectedSizeBytes = image.sizeBytes,
            onProgress = { pct -> onProgress(image.id, pct) }
        )
        diskImageDao.update(
            pending.copy(
                detectedFormat = result.detectedFormat,
                sha256Hex = result.sha256Hex,
                verificationStatus = result.verificationStatus,
                diagnosticNote = result.diagnosticNote
            )
        )
    }

    suspend fun verifyUriHealth(image: DiskImageEntity): Boolean {
        val readable = imageInspector.isUriReadable(Uri.parse(image.uriString))
        if (!readable && image.verificationStatus != VerificationStatus.INVALID_URI) {
            diskImageDao.update(
                image.copy(
                    verificationStatus = VerificationStatus.INVALID_URI,
                    diagnosticNote = "SAF URI permission expired or file moved. Re-import to restore access."
                )
            )
        }
        return readable
    }

    suspend fun deleteImage(imageId: Long) {
        vmProfileDao.clearKernelReference(imageId)
        vmProfileDao.clearInitrdReference(imageId)
        vmProfileDao.clearRootfsReference(imageId)
        diskImageDao.deleteById(imageId)
    }
}
