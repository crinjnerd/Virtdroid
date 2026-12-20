package com.example.core.runtime

import com.example.core.model.BackendPreference
import com.example.core.model.BootMode
import com.example.core.model.DetectedImageFormat
import com.example.core.model.DeviceCapabilitySnapshot
import com.example.core.model.PortForwardRule
import com.example.core.model.PreFlightCheck
import com.example.core.model.PreFlightSeverity
import com.example.core.model.RecommendedBackend
import com.example.core.model.VerificationStatus
import com.example.data.local.DiskImageEntity
import com.example.data.local.VmProfileEntity

object ConfigGenerator {

    fun resolveEffectiveBackend(
        profile: VmProfileEntity,
        probe: DeviceCapabilitySnapshot
    ): RecommendedBackend {
        return when (profile.backendPreference) {
            BackendPreference.AUTO_HYBRID -> probe.recommendedBackend
            BackendPreference.AVF_PKVM -> RecommendedBackend.AVF_PROTECTED
            BackendPreference.AVF_NON_PROTECTED -> RecommendedBackend.AVF_STANDARD
            BackendPreference.QEMU_TCG -> RecommendedBackend.QEMU_TCG
        }
    }

    fun evaluatePreFlight(
        profile: VmProfileEntity,
        probe: DeviceCapabilitySnapshot,
        kernel: DiskImageEntity?,
        initrd: DiskImageEntity?,
        rootfs: DiskImageEntity?
    ): List<PreFlightCheck> {
        val checks = mutableListOf<PreFlightCheck>()
        val targetBackend = resolveEffectiveBackend(profile, probe)

        // 1. Host ABI check
        if (probe.isArm64Host) {
            checks += PreFlightCheck(
                id = "abi",
                title = "ARM64 Host Architecture",
                detail = "Host supports ${probe.abis.joinToString(", ")} (${probe.cpuCoreCount} cores).",
                severity = PreFlightSeverity.PASS
            )
        } else {
            checks += PreFlightCheck(
                id = "abi",
                title = "Non-ARM64 Host ABI",
                detail = "Host reports ${probe.abis.joinToString(", ").ifBlank { "unknown" }}. Hardware AVF/KVM is unavailable; QEMU TCG will emulate AArch64.",
                severity = if (targetBackend == RecommendedBackend.QEMU_TCG) PreFlightSeverity.WARNING else PreFlightSeverity.BLOCKER
            )
        }

        // 2. Backend & Hypervisor readiness
        when (targetBackend) {
            RecommendedBackend.AVF_PROTECTED, RecommendedBackend.AVF_STANDARD -> {
                val hasAvf = probe.avfFeaturePresent || probe.avfServicePresent || probe.hypervisorVmSupported
                if (!hasAvf) {
                    checks += PreFlightCheck(
                        id = "backend",
                        title = "AVF Hypervisor Missing",
                        detail = "This device does not expose Android Virtualization Framework. Switch backend to Auto Hybrid or QEMU TCG.",
                        severity = PreFlightSeverity.BLOCKER
                    )
                } else if (!probe.manageVmPermissionGranted) {
                    checks += PreFlightCheck(
                        id = "backend",
                        title = "MANAGE_VIRTUAL_MACHINE Permission Required",
                        detail = "AVF hardware is present, but Android restricts VirtualMachineManager to privileged or ADB-granted apps.",
                        severity = PreFlightSeverity.WARNING
                    )
                } else {
                    checks += PreFlightCheck(
                        id = "backend",
                        title = "AVF Hypervisor Authorized",
                        detail = "VirtualMachineManager service and permission are active.",
                        severity = PreFlightSeverity.PASS
                    )
                }
            }
            RecommendedBackend.QEMU_TCG -> {
                if (probe.bundledQemuPath != null) {
                    checks += PreFlightCheck(
                        id = "backend",
                        title = "Local QEMU Binary Bundled",
                        detail = "Found executable at ${probe.bundledQemuPath}.",
                        severity = PreFlightSeverity.PASS
                    )
                } else {
                    checks += PreFlightCheck(
                        id = "backend",
                        title = "QEMU Binary Export Mode",
                        detail = "No NDK libqemu-system-aarch64.so is bundled in this Play-compliant APK. Export the generated launch script to run via Termux or NDK build.",
                        severity = PreFlightSeverity.WARNING
                    )
                }
            }
        }

        // 3. RAM & vCPU allocation budget
        if (profile.ramMb > probe.recommendedMaxVmRamMb) {
            checks += PreFlightCheck(
                id = "ram",
                title = "RAM Exceeds Safe Host Budget",
                detail = "Requested ${profile.ramMb} MB exceeds safe limit (${probe.recommendedMaxVmRamMb} MB of ${probe.totalRamMb} MB host RAM).",
                severity = PreFlightSeverity.WARNING
            )
        } else {
            checks += PreFlightCheck(
                id = "ram",
                title = "Compute & Memory Headroom",
                detail = "${profile.vCpuCount} vCPU(s) / ${profile.ramMb} MB RAM within ${probe.recommendedMaxVmRamMb} MB safe host budget.",
                severity = PreFlightSeverity.PASS
            )
        }

        // 4. Boot images & magic-byte validation
        if (profile.bootMode == BootMode.DIRECT_KERNEL) {
            when {
                kernel == null -> checks += PreFlightCheck(
                    id = "kernel",
                    title = "Linux Kernel Missing",
                    detail = "Direct Kernel Boot requires an imported ARM64 Linux Image kernel.",
                    severity = PreFlightSeverity.BLOCKER
                )
                kernel.verificationStatus == VerificationStatus.INVALID_URI -> checks += PreFlightCheck(
                    id = "kernel",
                    title = "Kernel URI Unreadable",
                    detail = "Re-import \"${kernel.displayName}\" via the Images tab.",
                    severity = PreFlightSeverity.BLOCKER
                )
                kernel.verificationStatus == VerificationStatus.WARNING -> checks += PreFlightCheck(
                    id = "kernel",
                    title = "Kernel Header Warning",
                    detail = "${kernel.displayName}: ${kernel.diagnosticNote}",
                    severity = PreFlightSeverity.WARNING
                )
                else -> checks += PreFlightCheck(
                    id = "kernel",
                    title = "Verified ARM64 Kernel",
                    detail = "${kernel.displayName} (${kernel.detectedFormat.label})",
                    severity = PreFlightSeverity.PASS
                )
            }
        } else {
            checks += PreFlightCheck(
                id = "uefi",
                title = "UEFI / EDK2 Boot Mode",
                detail = "Expects AAVMF_CODE.fd / QEMU_EFI.fd firmware with GPT EFI System Partition.",
                severity = PreFlightSeverity.PASS
            )
        }

        if (profile.virtioBlkEnabled) {
            when {
                rootfs == null -> checks += PreFlightCheck(
                    id = "rootfs",
                    title = "Rootfs Disk Not Assigned",
                    detail = "virtio-blk is enabled, but no rootfs disk image is attached.",
                    severity = PreFlightSeverity.WARNING
                )
                rootfs.detectedFormat == DetectedImageFormat.QCOW2 &&
                    targetBackend != RecommendedBackend.QEMU_TCG -> checks += PreFlightCheck(
                    id = "rootfs",
                    title = "QCOW2 Requires Raw Conversion for AVF",
                    detail = "AVF/crosvm expects raw ext4/gpt disk images; convert QCOW2 using qemu-img convert -O raw.",
                    severity = PreFlightSeverity.WARNING
                )
                else -> checks += PreFlightCheck(
                    id = "rootfs",
                    title = "Rootfs Block Device Ready",
                    detail = "${rootfs.displayName} (${rootfs.detectedFormat.label})",
                    severity = PreFlightSeverity.PASS
                )
            }
        }

        if (initrd != null) {
            checks += PreFlightCheck(
                id = "initrd",
                title = "Initramfs Attached",
                detail = "${initrd.displayName} (${initrd.detectedFormat.label})",
                severity = if (initrd.verificationStatus == VerificationStatus.VERIFIED) {
                    PreFlightSeverity.PASS
                } else {
                    PreFlightSeverity.WARNING
                }
            )
        }

        return checks
    }

    fun buildAvfConfigJson(
        profile: VmProfileEntity,
        kernel: DiskImageEntity?,
        initrd: DiskImageEntity?,
        rootfs: DiskImageEntity?
    ): String {
        val kernelPath = kernel?.displayName?.let { "/data/local/tmp/armvirt/$it" } ?: "/data/local/tmp/armvirt/Image"
        val initrdLine = initrd?.let { "  \"initrd\": \"/data/local/tmp/armvirt/${escapeJson(it.displayName)}\",\n" } ?: ""
        val rootfsEntry = if (profile.virtioBlkEnabled && rootfs != null) {
            """    {
      "image": "/data/local/tmp/armvirt/${escapeJson(rootfs.displayName)}",
      "writable": true
    }"""
        } else if (profile.virtioBlkEnabled) {
            """    {
      "image": "/data/local/tmp/armvirt/rootfs.img",
      "writable": true
    }"""
        } else {
            ""
        }

        val disksBlock = if (rootfsEntry.isNotEmpty()) "[\n$rootfsEntry\n  ]" else "[]"

        return buildString {
            appendLine("{")
            appendLine("  \"name\": \"${escapeJson(profile.name)}\",")
            appendLine("  \"protected\": ${profile.protectedVm},")
            appendLine("  \"cpu_topology\": \"${if (profile.vCpuCount <= 1) "one_cpu" else "match_host"}\",")
            appendLine("  \"vcpu_count\": ${profile.vCpuCount},")
            appendLine("  \"memory_mib\": ${profile.ramMb},")
            appendLine("  \"boot_mode\": \"${profile.bootMode.name.lowercase()}\",")
            appendLine("  \"kernel\": \"${escapeJson(kernelPath)}\",")
            append(initrdLine)
            appendLine("  \"params\": \"${escapeJson(profile.kernelCmdline)}\",")
            appendLine("  \"disks\": $disksBlock,")
            appendLine("  \"network\": ${profile.virtioNetEnabled},")
            appendLine("  \"console_input_device\": \"${if (profile.virtioConsoleEnabled) "hvc0" else "none"}\",")
            appendLine("  \"virtio\": {")
            appendLine("    \"blk\": ${profile.virtioBlkEnabled},")
            appendLine("    \"net\": ${profile.virtioNetEnabled},")
            appendLine("    \"rng\": ${profile.virtioRngEnabled},")
            appendLine("    \"console\": ${profile.virtioConsoleEnabled},")
            appendLine("    \"gpu\": ${profile.virtioGpuEnabled},")
            appendLine("    \"fs_9p\": ${profile.virtioFsEnabled}")
            appendLine("  }")
            append("}")
        }
    }

    fun buildQemuArgv(
        profile: VmProfileEntity,
        probe: DeviceCapabilitySnapshot,
        kernel: DiskImageEntity?,
        initrd: DiskImageEntity?,
        rootfs: DiskImageEntity?,
        executable: String = "qemu-system-aarch64",
        kernelPathOverride: String? = null,
        initrdPathOverride: String? = null,
        rootfsPathOverride: String? = null,
        sharedDirOverride: String? = null
    ): List<String> {
        val args = mutableListOf(executable)
        val useKvm = probe.isArm64Host && probe.devKvmReadable && probe.devKvmWritable &&
            profile.backendPreference != BackendPreference.QEMU_TCG
        val machineFlag = if (useKvm) {
            "${profile.machineType},accel=kvm,gic-version=host"
        } else {
            "${profile.machineType},accel=tcg,gic-version=3"
        }

        args += listOf("-machine", machineFlag)
        args += listOf("-cpu", if (useKvm) "host" else "cortex-a72")
        args += listOf("-smp", profile.vCpuCount.toString())
        args += listOf("-m", "${profile.ramMb}M")

        if (profile.bootMode == BootMode.DIRECT_KERNEL) {
            val kernelArg = kernelPathOverride ?: "./${kernel?.displayName ?: "Image"}"
            args += listOf("-kernel", kernelArg)
            if (initrd != null || initrdPathOverride != null) {
                args += listOf("-initrd", initrdPathOverride ?: "./${initrd?.displayName}")
            }
            if (profile.kernelCmdline.isNotBlank()) {
                args += listOf("-append", profile.kernelCmdline)
            }
        } else {
            args += listOf("-bios", kernelPathOverride ?: "./QEMU_EFI.fd")
        }

        if (profile.virtioBlkEnabled) {
            val diskName = rootfs?.displayName ?: "rootfs.qcow2"
            val diskArg = rootfsPathOverride ?: "./$diskName"
            val fmt = if (rootfs?.detectedFormat == DetectedImageFormat.QCOW2 || diskName.endsWith(".qcow2", true)) {
                "qcow2"
            } else {
                "raw"
            }
            args += listOf("-drive", "if=none,file=$diskArg,format=$fmt,id=hd0")
            args += listOf("-device", "virtio-blk-pci,drive=hd0")
        }

        if (profile.virtioNetEnabled) {
            val forwards = PortForwardRule.parseAll(profile.portForwardsSpec)
            val fwdSuffix = forwards.joinToString("") { ",hostfwd=${it.protocol}::${it.hostPort}-:${it.guestPort}" }
            args += listOf("-netdev", "user,id=net0$fwdSuffix")
            args += listOf("-device", "virtio-net-pci,netdev=net0")
        } else {
            args += listOf("-nic", "none")
        }

        if (profile.virtioRngEnabled) {
            args += listOf("-device", "virtio-rng-pci")
        }

        if (profile.virtioGpuEnabled) {
            args += listOf("-device", "virtio-gpu-pci")
        } else {
            args += "-nographic"
        }

        if (profile.virtioConsoleEnabled) {
            args += listOf("-serial", "mon:stdio")
        }

        if (profile.virtioFsEnabled) {
            val sharePath = sharedDirOverride ?: "./shared"
            args += listOf("-virtfs", "local,path=$sharePath,mount_tag=hostshare,security_model=mapped-xattr")
        }

        return args
    }

    fun buildQemuShellScript(
        profile: VmProfileEntity,
        probe: DeviceCapabilitySnapshot,
        kernel: DiskImageEntity?,
        initrd: DiskImageEntity?,
        rootfs: DiskImageEntity?
    ): String {
        val argv = buildQemuArgv(profile, probe, kernel, initrd, rootfs)
        val formattedCommand = formatShellCommand(argv)
        return buildString {
            appendLine("#!/usr/bin/env sh")
            appendLine("# ArmVirt generated launch script for: ${profile.name}")
            appendLine("# Guest preset: ${profile.guestOsPreset.label} | vCPU: ${profile.vCpuCount} | RAM: ${profile.ramMb} MiB")
            appendLine("set -eu")
            appendLine()
            append(formattedCommand)
        }
    }

    fun buildAdbSetupCommands(packageName: String, vmName: String): String {
        val safeName = vmName.lowercase().replace(Regex("[^a-z0-9_-]"), "_")
        return buildString {
            appendLine("# 1. Check device AVF / pKVM capabilities (Android 14+)")
            appendLine("adb shell /apex/com.android.virt/bin/vm info")
            appendLine()
            appendLine("# 2. Grant MANAGE_VIRTUAL_MACHINE for local AVF development")
            appendLine("adb shell pm grant $packageName android.permission.MANAGE_VIRTUAL_MACHINE")
            appendLine()
            appendLine("# 3. Push exported vm_config.json & run custom Linux VM via AVF")
            appendLine("adb push ${safeName}_vm_config.json /data/local/tmp/armvirt/vm_config.json")
            append("adb shell /apex/com.android.virt/bin/vm run-app /data/local/tmp/armvirt/vm_config.json")
        }
    }

    private fun formatShellCommand(argv: List<String>): String {
        if (argv.isEmpty()) return ""
        val sb = StringBuilder(argv.first())
        var i = 1
        while (i < argv.size) {
            val token = argv[i]
            val next = argv.getOrNull(i + 1)
            if (token.startsWith("-") && next != null && !next.startsWith("-")) {
                sb.append(" \\\n  ").append(token).append(" ").append(shellQuote(next))
                i += 2
            } else {
                sb.append(" \\\n  ").append(shellQuote(token))
                i += 1
            }
        }
        return sb.toString()
    }

    private fun shellQuote(value: String): String {
        return if (value.any { it.isWhitespace() || it == '"' || it == '\'' || it == ';' }) {
            "'${value.replace("'", "'\"'\"'")}'"
        } else {
            value
        }
    }

    private fun escapeJson(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
    }
}
