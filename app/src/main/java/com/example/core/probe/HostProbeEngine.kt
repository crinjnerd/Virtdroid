package com.example.core.probe

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import androidx.core.content.ContextCompat
import com.example.core.model.DeviceCapabilitySnapshot
import com.example.core.model.RecommendedBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class HostProbeEngine(private val context: Context) {

    suspend fun probe(includeDeepProbe: Boolean = true): DeviceCapabilitySnapshot = withContext(Dispatchers.IO) {
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val isArm64 = abis.any { it.equals("arm64-v8a", ignoreCase = true) }
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        val (cpuHardware, cpuFeatures) = parseProcCpuInfo()
        val (totalRamMb, availableRamMb) = readMemoryStats()
        val recommendedMaxVmRamMb = calculateSafeVmRamBudget(totalRamMb, availableRamMb)
        val freeStorageGb = readFreeStorageGb()

        val kvmFile = File("/dev/kvm")
        val devKvmExists = runCatching { kvmFile.exists() }.getOrDefault(false)
        val devKvmReadable = runCatching { devKvmExists && kvmFile.canRead() }.getOrDefault(false)
        val devKvmWritable = runCatching { devKvmExists && kvmFile.canWrite() }.getOrDefault(false)

        val hypervisorVersion = if (includeDeepProbe) {
            readSystemProperty("ro.boot.hypervisor.version")?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val hypervisorVmSupported = if (includeDeepProbe) {
            readSystemProperty("ro.boot.hypervisor.vm.supported").equals("1", ignoreCase = true) ||
                readSystemProperty("ro.boot.hypervisor.vm.supported").equals("true", ignoreCase = true)
        } else {
            false
        }
        val hypervisorProtectedSupported = if (includeDeepProbe) {
            readSystemProperty("ro.boot.hypervisor.protected_vm.supported").equals("1", ignoreCase = true) ||
                readSystemProperty("ro.boot.hypervisor.protected_vm.supported").equals("true", ignoreCase = true)
        } else {
            false
        }

        val avfFeaturePresent = runCatching {
            context.packageManager.hasSystemFeature("android.software.virtualization_framework")
        }.getOrDefault(false)

        val (avfServicePresent, avfCapsBitmask) = if (includeDeepProbe) {
            probeAvfService()
        } else {
            false to null
        }
        val manageVmGranted = runCatching {
            ContextCompat.checkSelfPermission(
                context,
                PERMISSION_MANAGE_VIRTUAL_MACHINE
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        val bundledQemuPath = runCatching { detectBundledQemuBinary() }.getOrNull()

        val supportsProtected = hypervisorProtectedSupported ||
            ((avfCapsBitmask ?: 0) and CAPABILITY_PROTECTED_VM != 0)
        val supportsNonProtected = hypervisorVmSupported ||
            ((avfCapsBitmask ?: 0) and CAPABILITY_NON_PROTECTED_VM != 0) ||
            avfFeaturePresent ||
            avfServicePresent

        val recommendedBackend = when {
            isArm64 && Build.VERSION.SDK_INT >= 34 && supportsProtected -> RecommendedBackend.AVF_PROTECTED
            isArm64 && Build.VERSION.SDK_INT >= 34 && supportsNonProtected -> RecommendedBackend.AVF_STANDARD
            else -> RecommendedBackend.QEMU_TCG
        }

        val verdictExplanation = buildVerdictExplanation(
            isArm64 = isArm64,
            recommendedBackend = recommendedBackend,
            manageVmGranted = manageVmGranted,
            devKvmReadable = devKvmReadable,
            devKvmWritable = devKvmWritable,
            bundledQemuPath = bundledQemuPath
        )

        val manufacturer = (Build.MANUFACTURER ?: "Android").replaceFirstChar { it.uppercase() }
        val model = Build.MODEL ?: "Device"
        val deviceLabel = "$manufacturer $model".trim()

        DeviceCapabilitySnapshot(
            deviceLabel = deviceLabel,
            androidVersion = "Android ${Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT}",
            sdkInt = Build.VERSION.SDK_INT,
            abis = abis,
            isArm64Host = isArm64,
            cpuHardware = cpuHardware,
            cpuCoreCount = cores,
            cpuFeatures = cpuFeatures,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            recommendedMaxVmRamMb = recommendedMaxVmRamMb,
            freeStorageGb = freeStorageGb,
            devKvmExists = devKvmExists,
            devKvmReadable = devKvmReadable,
            devKvmWritable = devKvmWritable,
            hypervisorVersion = hypervisorVersion,
            hypervisorVmSupported = hypervisorVmSupported,
            hypervisorProtectedVmSupported = hypervisorProtectedSupported,
            avfFeaturePresent = avfFeaturePresent,
            avfServicePresent = avfServicePresent,
            avfCapabilitiesBitmask = avfCapsBitmask,
            manageVmPermissionGranted = manageVmGranted,
            bundledQemuPath = bundledQemuPath,
            recommendedBackend = recommendedBackend,
            verdictExplanation = verdictExplanation,
            probedAtMillis = System.currentTimeMillis()
        )
    }

    private fun parseProcCpuInfo(): Pair<String, List<String>> {
        val defaultHw = Build.HARDWARE ?: "Unknown"
        val file = File("/proc/cpuinfo")
        if (!runCatching { file.exists() && file.canRead() }.getOrDefault(false)) {
            return defaultHw to emptyList()
        }
        var hardware = defaultHw
        val features = LinkedHashSet<String>()
        runCatching {
            file.useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim()
                    if (line.startsWith("Hardware", ignoreCase = true) ||
                        line.startsWith("model name", ignoreCase = true)
                    ) {
                        val value = line.substringAfter(":", "").trim()
                        if (value.isNotEmpty()) hardware = value
                    } else if (line.startsWith("Features", ignoreCase = true) ||
                        line.startsWith("flags", ignoreCase = true)
                    ) {
                        val tokens = line.substringAfter(":", "")
                            .trim()
                            .split(Regex("\\s+"))
                            .filter { it.isNotBlank() }
                        features.addAll(tokens)
                    }
                }
            }
        }
        return hardware to features.toList()
    }

    private fun readMemoryStats(): Pair<Int, Int> {
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return@runCatching 2048 to 1024
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            val totalMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(512)
            val availMb = (memInfo.availMem / (1024L * 1024L)).toInt().coerceAtLeast(256)
            totalMb to availMb
        }.getOrDefault(2048 to 1024)
    }

    private fun calculateSafeVmRamBudget(totalRamMb: Int, availableRamMb: Int): Int {
        val capByTotal = (totalRamMb * 0.5).toInt()
        val capByAvail = (availableRamMb * 0.65).toInt()
        val raw = minOf(capByTotal, capByAvail).coerceAtLeast(256)
        // Round down to nearest 128 MB step for clean VM sizing
        return ((raw / 128) * 128).coerceAtLeast(256)
    }

    private fun readFreeStorageGb(): Double {
        return runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            val bytes = stat.availableBytes
            bytes / (1024.0 * 1024.0 * 1024.0)
        }.getOrDefault(0.0)
    }

    @SuppressLint("PrivateApi")
    private fun readSystemProperty(key: String): String? {
        return runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val method = clazz.getMethod("get", String::class.java, String::class.java)
            method.invoke(null, key, "") as? String
        }.getOrNull()
    }

    @SuppressLint("WrongConstant")
    private fun probeAvfService(): Pair<Boolean, Int?> {
        if (Build.VERSION.SDK_INT < 34) return false to null
        return runCatching {
            val service = context.getSystemService("virtualization") ?: return false to null
            val capsMethod = service.javaClass.methods.firstOrNull {
                it.name == "getCapabilities" && it.parameterTypes.isEmpty()
            }
            val caps = runCatching { capsMethod?.invoke(service) as? Int }.getOrNull()
            true to caps
        }.getOrDefault(false to null)
    }

    private fun detectBundledQemuBinary(): String? {
        val nativeDir = context.applicationInfo?.nativeLibraryDir ?: return null
        val candidate = File(nativeDir, "libqemu-system-aarch64.so")
        return if (runCatching { candidate.exists() && candidate.canExecute() }.getOrDefault(false)) {
            candidate.absolutePath
        } else {
            null
        }
    }

    private fun buildVerdictExplanation(
        isArm64: Boolean,
        recommendedBackend: RecommendedBackend,
        manageVmGranted: Boolean,
        devKvmReadable: Boolean,
        devKvmWritable: Boolean,
        bundledQemuPath: String?
    ): String {
        return when (recommendedBackend) {
            RecommendedBackend.AVF_PROTECTED -> {
                if (manageVmGranted) {
                    "ARM64 host with pKVM EL2 support and MANAGE_VIRTUAL_MACHINE permission granted. Ready for AVF VirtualMachineManager invocation."
                } else {
                    "pKVM hardware isolation is present, but Android restricts MANAGE_VIRTUAL_MACHINE to privileged apps or ADB-granted dev builds. Grant via ADB or export QEMU fallback."
                }
            }
            RecommendedBackend.AVF_STANDARD -> {
                if (manageVmGranted) {
                    "AVF non-protected VM path is accessible with MANAGE_VIRTUAL_MACHINE granted."
                } else {
                    "AVF framework detected, but permission is not granted to this user APK. Use ADB pm grant for AVF testing or run the generated QEMU TCG command."
                }
            }
            RecommendedBackend.QEMU_TCG -> {
                when {
                    !isArm64 -> "Non-ARM64 host ABI detected (${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"}). Hardware ARM64 KVM/AVF requires an ARM64 SoC; QEMU TCG cross-emulation is recommended."
                    devKvmReadable && devKvmWritable -> "/dev/kvm is accessible on this host, enabling hardware-accelerated QEMU KVM when paired with an NDK-bundled QEMU binary."
                    bundledQemuPath != null -> "Bundled libqemu-system-aarch64.so detected. Ready for local QEMU TCG execution without root."
                    else -> "AVF/pKVM is unavailable or restricted on this host. Configure your VM profile and VirtIO topology here, then export the validated QEMU TCG launch script or bundle libqemu-system-aarch64.so in an NDK build."
                }
            }
        }
    }

    companion object {
        const val PERMISSION_MANAGE_VIRTUAL_MACHINE = "android.permission.MANAGE_VIRTUAL_MACHINE"
        const val CAPABILITY_PROTECTED_VM = 1
        const val CAPABILITY_NON_PROTECTED_VM = 2
    }
}
