package com.example.core.model

enum class GuestOsPreset(val label: String, val defaultCmdline: String, val description: String) {
    ALPINE(
        label = "Alpine ARM64",
        defaultCmdline = "console=ttyAMA0 earlycon=pl011,0x09000000 root=/dev/vda rw quiet",
        description = "Lightweight musl Linux guest ideal for fast ARM64 boots and minimal RAM."
    ),
    DEBIAN(
        label = "Debian ARM64",
        defaultCmdline = "console=ttyAMA0 root=/dev/vda1 rw net.ifnames=0",
        description = "Full Debian aarch64 userland for developer toolchains and containers."
    ),
    MICRODROID(
        label = "Microdroid (AVF)",
        defaultCmdline = "console=hvc0 panic=-1",
        description = "Android Virtualization Framework minimal payload guest over pKVM."
    ),
    CUSTOM(
        label = "Custom Kernel",
        defaultCmdline = "console=ttyAMA0 root=/dev/vda rw",
        description = "Manual kernel, initramfs, and VirtIO block topology for custom images."
    )
}

enum class BackendPreference(val label: String, val shortLabel: String) {
    AUTO_HYBRID("Auto Hybrid (AVF → QEMU)", "Auto Hybrid"),
    AVF_PKVM("AVF Protected VM (pKVM)", "AVF pKVM"),
    AVF_NON_PROTECTED("AVF Standard VM", "AVF Standard"),
    QEMU_TCG("QEMU TCG Emulation", "QEMU TCG")
}

enum class RecommendedBackend(val title: String, val subtitle: String) {
    AVF_PROTECTED(
        title = "AVF Protected VM (pKVM)",
        subtitle = "Hardware EL2 isolation detected on this ARM64 host."
    ),
    AVF_STANDARD(
        title = "AVF Standard VM",
        subtitle = "Android Virtualization Framework detected; non-protected VM path available."
    ),
    QEMU_TCG(
        title = "QEMU TCG Fallback",
        subtitle = "Hardware AVF/KVM unavailable or restricted to system apps; software emulation recommended."
    )
}

enum class BootMode(val label: String) {
    DIRECT_KERNEL("Direct Linux Kernel"),
    UEFI("UEFI / EDK2 Firmware")
}

enum class ImageRole(val label: String, val shortLabel: String) {
    KERNEL("Linux Kernel", "Kernel"),
    INITRD("Initramfs / Initrd", "Initrd"),
    ROOTFS("Rootfs Disk", "Rootfs"),
    FIRMWARE("UEFI Firmware", "Firmware")
}

enum class DetectedImageFormat(val label: String) {
    ARM64_LINUX_IMAGE("ARM64 Linux Image"),
    ELF_ARM64("ELF (AArch64)"),
    ELF_OTHER("ELF (Non-ARM64)"),
    QCOW2("QCOW2 Virtual Disk"),
    RAW_OR_ISO("RAW / ISO Disk"),
    GZIP("GZIP Archive"),
    ZSTD("ZSTD Archive"),
    XZ("XZ Archive"),
    UNKNOWN("Unrecognized Binary")
}

enum class VerificationStatus(val label: String) {
    PENDING("Inspecting"),
    VERIFIED("Verified"),
    WARNING("Check Role"),
    INVALID_URI("Unreadable URI")
}

enum class PreFlightSeverity {
    PASS,
    WARNING,
    BLOCKER
}

data class PortForwardRule(
    val hostPort: Int,
    val guestPort: Int,
    val protocol: String = "tcp"
) {
    fun format(): String = "$protocol:$hostPort:$guestPort"

    companion object {
        fun parseAll(spec: String): List<PortForwardRule> {
            return spec.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .mapNotNull { entry ->
                    val parts = entry.split(":")
                    when (parts.size) {
                        2 -> {
                            val h = parts[0].toIntOrNull()
                            val g = parts[1].toIntOrNull()
                            if (h != null && g != null && h in 1024..65535 && g in 1..65535) {
                                PortForwardRule(h, g, "tcp")
                            } else null
                        }
                        3 -> {
                            val proto = parts[0].lowercase()
                            val h = parts[1].toIntOrNull()
                            val g = parts[2].toIntOrNull()
                            if ((proto == "tcp" || proto == "udp") && h != null && g != null && h in 1024..65535 && g in 1..65535) {
                                PortForwardRule(h, g, proto)
                            } else null
                        }
                        else -> null
                    }
                }
        }

        fun validateSpec(spec: String): String? {
            if (spec.isBlank()) return null
            val tokens = spec.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            for (token in tokens) {
                val parsed = parseAll(token)
                if (parsed.isEmpty()) {
                    return "Invalid rule \"$token\". Use hostPort:guestPort (host 1024-65535), e.g. 2222:22"
                }
            }
            return null
        }
    }
}

data class DeviceCapabilitySnapshot(
    val deviceLabel: String = "",
    val androidVersion: String = "",
    val sdkInt: Int = 0,
    val abis: List<String> = emptyList(),
    val isArm64Host: Boolean = false,
    val cpuHardware: String = "Unknown",
    val cpuCoreCount: Int = 1,
    val cpuFeatures: List<String> = emptyList(),
    val totalRamMb: Int = 0,
    val availableRamMb: Int = 0,
    val recommendedMaxVmRamMb: Int = 512,
    val freeStorageGb: Double = 0.0,
    val devKvmExists: Boolean = false,
    val devKvmReadable: Boolean = false,
    val devKvmWritable: Boolean = false,
    val hypervisorVersion: String? = null,
    val hypervisorVmSupported: Boolean = false,
    val hypervisorProtectedVmSupported: Boolean = false,
    val avfFeaturePresent: Boolean = false,
    val avfServicePresent: Boolean = false,
    val avfCapabilitiesBitmask: Int? = null,
    val manageVmPermissionGranted: Boolean = false,
    val bundledQemuPath: String? = null,
    val recommendedBackend: RecommendedBackend = RecommendedBackend.QEMU_TCG,
    val verdictExplanation: String = "",
    val probedAtMillis: Long = 0L
)

data class PreFlightCheck(
    val id: String,
    val title: String,
    val detail: String,
    val severity: PreFlightSeverity
)

sealed class RuntimeExecutionResult {
    data object Idle : RuntimeExecutionResult()
    data object Running : RuntimeExecutionResult()
    data class Executed(
        val backendUsed: String,
        val exitCode: Int?,
        val summary: String,
        val outputLines: List<String>
    ) : RuntimeExecutionResult()

    data class ActionRequired(
        val backendTarget: String,
        val headline: String,
        val detail: String,
        val suggestedCommand: String
    ) : RuntimeExecutionResult()
}
