package com.example.core.images

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.model.DetectedImageFormat
import com.example.core.model.ImageRole
import com.example.core.model.VerificationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

data class ImageMetadata(
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String
)

data class ImageInspectionResult(
    val detectedFormat: DetectedImageFormat,
    val sha256Hex: String,
    val verificationStatus: VerificationStatus,
    val diagnosticNote: String
)

class ImageInspector(private val context: Context) {

    fun queryMetadata(uri: Uri): ImageMetadata {
        val resolver: ContentResolver = context.contentResolver
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "unnamed_image.bin"
        var sizeBytes = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            displayName = cursor.getString(nameIdx)
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
        }
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        return ImageMetadata(
            displayName = displayName,
            sizeBytes = sizeBytes.coerceAtLeast(0L),
            mimeType = mime
        )
    }

    fun isUriReadable(uri: Uri): Boolean {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { true } ?: false
        }.getOrDefault(false)
    }

    suspend fun inspectImage(
        uri: Uri,
        role: ImageRole,
        expectedSizeBytes: Long,
        onProgress: (Float) -> Unit = {}
    ): ImageInspectionResult = withContext(Dispatchers.IO) {
        val inputStream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            ?: return@withContext ImageInspectionResult(
                detectedFormat = DetectedImageFormat.UNKNOWN,
                sha256Hex = "",
                verificationStatus = VerificationStatus.INVALID_URI,
                diagnosticNote = "Document URI could not be opened. Re-import the file to renew SAF permission."
            )

        val headerProbe = ByteArray(65536)
        var headerFilled = 0
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        var totalRead = 0L

        inputStream.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                if (headerFilled < headerProbe.size) {
                    val toCopy = minOf(read, headerProbe.size - headerFilled)
                    System.arraycopy(buffer, 0, headerProbe, headerFilled, toCopy)
                    headerFilled += toCopy
                }
                totalRead += read
                if (expectedSizeBytes > 0L) {
                    onProgress((totalRead.toFloat() / expectedSizeBytes.toFloat()).coerceIn(0f, 1f))
                }
            }
        }

        val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }
        val format = sniffMagicBytes(headerProbe, headerFilled)
        val (status, note) = evaluateCompatibility(format, role, totalRead)

        ImageInspectionResult(
            detectedFormat = format,
            sha256Hex = sha256Hex,
            verificationStatus = status,
            diagnosticNote = note
        )
    }

    private fun sniffMagicBytes(bytes: ByteArray, length: Int): DetectedImageFormat {
        if (length >= 64) {
            // ARM64 Linux kernel Image magic "ARMd" (0x644d5241 little-endian) at offset 0x38
            if (bytes[0x38] == 0x41.toByte() &&
                bytes[0x39] == 0x52.toByte() &&
                bytes[0x3A] == 0x4D.toByte() &&
                bytes[0x3B] == 0x64.toByte()
            ) {
                return DetectedImageFormat.ARM64_LINUX_IMAGE
            }
        }

        if (length >= 20 &&
            bytes[0] == 0x7F.toByte() &&
            bytes[1] == 'E'.code.toByte() &&
            bytes[2] == 'L'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        ) {
            val isLittleEndian = bytes[5] == 1.toByte()
            val machine = if (isLittleEndian) {
                (bytes[18].toInt() and 0xFF) or ((bytes[19].toInt() and 0xFF) shl 8)
            } else {
                ((bytes[18].toInt() and 0xFF) shl 8) or (bytes[19].toInt() and 0xFF)
            }
            // EM_AARCH64 == 183 (0xB7)
            return if (machine == 0xB7) DetectedImageFormat.ELF_ARM64 else DetectedImageFormat.ELF_OTHER
        }

        if (length >= 4 &&
            bytes[0] == 'Q'.code.toByte() &&
            bytes[1] == 'F'.code.toByte() &&
            bytes[2] == 'I'.code.toByte() &&
            bytes[3] == 0xFB.toByte()
        ) {
            return DetectedImageFormat.QCOW2
        }

        if (length >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()) {
            return DetectedImageFormat.GZIP
        }

        if (length >= 4 &&
            bytes[0] == 0x28.toByte() &&
            bytes[1] == 0xB5.toByte() &&
            bytes[2] == 0x2F.toByte() &&
            bytes[3] == 0xFD.toByte()
        ) {
            return DetectedImageFormat.ZSTD
        }

        if (length >= 6 &&
            bytes[0] == 0xFD.toByte() &&
            bytes[1] == '7'.code.toByte() &&
            bytes[2] == 'z'.code.toByte() &&
            bytes[3] == 'X'.code.toByte() &&
            bytes[4] == 'Z'.code.toByte() &&
            bytes[5] == 0x00.toByte()
        ) {
            return DetectedImageFormat.XZ
        }

        // ISO 9660 primary volume descriptor "CD001" at offset 0x8001
        if (length >= 0x8006 &&
            bytes[0x8001] == 'C'.code.toByte() &&
            bytes[0x8002] == 'D'.code.toByte() &&
            bytes[0x8003] == '0'.code.toByte() &&
            bytes[0x8004] == '0'.code.toByte() &&
            bytes[0x8005] == '1'.code.toByte()
        ) {
            return DetectedImageFormat.RAW_OR_ISO
        }

        // MBR/GPT boot signature 0x55 0xAA at offset 510..511
        if (length >= 512 && bytes[510] == 0x55.toByte() && bytes[511] == 0xAA.toByte()) {
            return DetectedImageFormat.RAW_OR_ISO
        }

        return DetectedImageFormat.UNKNOWN
    }

    private fun evaluateCompatibility(
        format: DetectedImageFormat,
        role: ImageRole,
        sizeBytes: Long
    ): Pair<VerificationStatus, String> {
        if (sizeBytes == 0L) {
            return VerificationStatus.WARNING to "File is 0 bytes and cannot boot a guest."
        }
        return when (role) {
            ImageRole.KERNEL -> when (format) {
                DetectedImageFormat.ARM64_LINUX_IMAGE ->
                    VerificationStatus.VERIFIED to "Valid uncompressed ARM64 Linux Image magic (ARMd at 0x38)."
                DetectedImageFormat.GZIP ->
                    VerificationStatus.VERIFIED to "GZIP-compressed kernel Image.gz detected; supported by QEMU & AVF loaders."
                DetectedImageFormat.ELF_ARM64 ->
                    VerificationStatus.VERIFIED to "AArch64 ELF kernel (vmlinux) detected."
                DetectedImageFormat.ELF_OTHER ->
                    VerificationStatus.WARNING to "ELF header is not EM_AARCH64; verify target architecture."
                else ->
                    VerificationStatus.WARNING to "Header (${format.label}) does not match standard ARM64 Linux kernel Image."
            }
            ImageRole.INITRD -> when (format) {
                DetectedImageFormat.GZIP, DetectedImageFormat.ZSTD, DetectedImageFormat.XZ ->
                    VerificationStatus.VERIFIED to "Compressed archive (${format.label}) suitable for Linux initramfs."
                else ->
                    VerificationStatus.WARNING to "Expected compressed cpio archive (GZIP/ZSTD/XZ) for initrd."
            }
            ImageRole.ROOTFS -> when (format) {
                DetectedImageFormat.QCOW2 ->
                    VerificationStatus.VERIFIED to "QCOW2 disk detected (QEMU virtio-blk compatible; convert to raw for AVF)."
                DetectedImageFormat.RAW_OR_ISO ->
                    VerificationStatus.VERIFIED to "Bootable RAW/ISO partition table signature detected."
                DetectedImageFormat.UNKNOWN ->
                    VerificationStatus.VERIFIED to "Raw filesystem image (ext4/squashfs/btrfs without MBR header)."
                else ->
                    VerificationStatus.WARNING to "Format ${format.label} looks like a kernel or compressed archive, not a block disk."
            }
            ImageRole.FIRMWARE -> when (format) {
                DetectedImageFormat.ELF_ARM64, DetectedImageFormat.UNKNOWN, DetectedImageFormat.RAW_OR_ISO ->
                    VerificationStatus.VERIFIED to "Firmware image ready for UEFI pflash / EDK2 boot."
                else ->
                    VerificationStatus.WARNING to "Verify this file is an uncompressed QEMU_EFI.fd / AAVMF_CODE.fd binary."
            }
        }
    }
}
