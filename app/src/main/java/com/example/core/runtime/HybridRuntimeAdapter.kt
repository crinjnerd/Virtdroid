package com.example.core.runtime

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import com.example.core.model.DeviceCapabilitySnapshot
import com.example.core.model.RecommendedBackend
import com.example.core.model.RuntimeExecutionResult
import com.example.data.local.DiskImageEntity
import com.example.data.local.VmProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class HybridRuntimeAdapter(private val context: Context) {

    @Volatile
    private var activeProcess: Process? = null

    @Volatile
    private var stdinWriter: BufferedWriter? = null

    private val _consoleLines = MutableStateFlow<List<String>>(emptyList())
    val consoleLines: StateFlow<List<String>> = _consoleLines.asStateFlow()

    private val _isProcessRunning = MutableStateFlow(false)
    val isProcessRunning: StateFlow<Boolean> = _isProcessRunning.asStateFlow()

    suspend fun attemptLaunch(
        profile: VmProfileEntity,
        probe: DeviceCapabilitySnapshot,
        kernel: DiskImageEntity?,
        initrd: DiskImageEntity?,
        rootfs: DiskImageEntity?
    ): RuntimeExecutionResult = withContext(Dispatchers.IO) {
        val target = ConfigGenerator.resolveEffectiveBackend(profile, probe)
        when (target) {
            RecommendedBackend.AVF_PROTECTED, RecommendedBackend.AVF_STANDARD -> {
                invokeAvfAdapter(profile, probe)
            }
            RecommendedBackend.QEMU_TCG -> {
                invokeQemuAdapter(profile, probe, kernel, initrd, rootfs)
            }
        }
    }

    fun getExpectedNativeBinaryPath(): String {
        val dir = context.applicationInfo?.nativeLibraryDir ?: "<nativeLibraryDir>"
        return "$dir/libqemu-system-aarch64.so"
    }

    suspend fun sendConsoleInput(line: String): Boolean = withContext(Dispatchers.IO) {
        val writer = stdinWriter ?: return@withContext false
        runCatching {
            writer.write(line)
            writer.newLine()
            writer.flush()
            appendConsoleLine("> $line")
            true
        }.getOrDefault(false)
    }

    fun stopActiveProcess() {
        runCatching {
            stdinWriter?.close()
            activeProcess?.destroy()
        }
        stdinWriter = null
        activeProcess = null
        _isProcessRunning.value = false
        appendConsoleLine("[armvirt] Sent termination signal to QEMU process.")
    }

    @SuppressLint("WrongConstant")
    private fun invokeAvfAdapter(
        profile: VmProfileEntity,
        probe: DeviceCapabilitySnapshot
    ): RuntimeExecutionResult {
        if (Build.VERSION.SDK_INT < 34 || !probe.avfServicePresent) {
            return RuntimeExecutionResult.ActionRequired(
                backendTarget = "Android Virtualization Framework (AVF)",
                headline = "AVF System Service Not Present",
                detail = "This device does not expose the Android 14+ virtualization service. Switch this profile to QEMU TCG or export the QEMU launch script.",
                suggestedCommand = ConfigGenerator.buildAdbSetupCommands(context.packageName, profile.name)
            )
        }

        if (!probe.manageVmPermissionGranted) {
            return RuntimeExecutionResult.ActionRequired(
                backendTarget = "Android Virtualization Framework (AVF)",
                headline = "System Permission MANAGE_VIRTUAL_MACHINE Not Granted",
                detail = "AVF APIs (android.system.virtualmachine.VirtualMachineManager) are @SystemApi and require MANAGE_VIRTUAL_MACHINE. Grant the permission over ADB for local development on Pixel/AVF hardware.",
                suggestedCommand = "adb shell pm grant ${context.packageName} android.permission.MANAGE_VIRTUAL_MACHINE"
            )
        }

        return runCatching {
            val vmManager = context.getSystemService("virtualization")
                ?: error("VirtualMachineManager system service returned null.")
            val capsMethod = vmManager.javaClass.getMethod("getCapabilities")
            val caps = capsMethod.invoke(vmManager) as? Int ?: 0
            val getOrCreate = vmManager.javaClass.methods.firstOrNull { it.name == "get" }
            val existingVm = runCatching { getOrCreate?.invoke(vmManager, profile.name) }.getOrNull()

            RuntimeExecutionResult.Executed(
                backendUsed = "AVF VirtualMachineManager",
                exitCode = 0,
                summary = "Connected to VirtualMachineManager (capabilities bitmask = 0x${caps.toString(16)}).",
                outputLines = listOf(
                    "Service class: ${vmManager.javaClass.name}",
                    "Capabilities bitmask: 0x${caps.toString(16)}",
                    "Existing named VM '${profile.name}': ${if (existingVm != null) "Found" else "Not yet provisioned"}",
                    "Note: Full Microdroid / custom Linux payload instantiation requires compiling against AOSP system_current SDK stubs."
                )
            )
        }.getOrElse { error ->
            RuntimeExecutionResult.ActionRequired(
                backendTarget = "AVF VirtualMachineManager",
                headline = "AVF Reflection Handshake Blocked by Runtime",
                detail = error.message ?: "Hidden @SystemApi access restricted by Android ART hiddenapi policy.",
                suggestedCommand = ConfigGenerator.buildAdbSetupCommands(context.packageName, profile.name)
            )
        }
    }

    private fun invokeQemuAdapter(
        profile: VmProfileEntity,
        probe: DeviceCapabilitySnapshot,
        kernel: DiskImageEntity?,
        initrd: DiskImageEntity?,
        rootfs: DiskImageEntity?
    ): RuntimeExecutionResult {
        val qemuBin = probe.bundledQemuPath
        if (qemuBin == null) {
            return RuntimeExecutionResult.ActionRequired(
                backendTarget = "Bundled NDK QEMU",
                headline = "libqemu-system-aarch64.so Not Packaged in This Build",
                detail = "The cloud build container has no Android NDK/Meson/Ninja toolchain to cross-compile QEMU from C source. Export this project, run the included NDK build script locally to produce app/src/main/jniLibs/arm64-v8a/libqemu-system-aarch64.so, and rebuild—ArmVirt will execute it automatically.",
                suggestedCommand = "./native/qemu-android/build_qemu_android.sh"
            )
        }

        stopActiveProcess()
        _consoleLines.value = emptyList()

        val stagingDir = File(context.filesDir, "vm_staging/${profile.id}").apply { mkdirs() }
        val sharedDir = File(stagingDir, "shared").apply { mkdirs() }

        val stagedKernel = kernel?.let { stageSafImage(it, stagingDir) }
        val stagedInitrd = initrd?.let { stageSafImage(it, stagingDir) }
        val stagedRootfs = rootfs?.let { stageSafImage(it, stagingDir) }

        val argv = ConfigGenerator.buildQemuArgv(
            profile = profile,
            probe = probe,
            kernel = kernel,
            initrd = initrd,
            rootfs = rootfs,
            executable = qemuBin,
            kernelPathOverride = stagedKernel?.absolutePath,
            initrdPathOverride = stagedInitrd?.absolutePath,
            rootfsPathOverride = stagedRootfs?.absolutePath,
            sharedDirOverride = sharedDir.absolutePath
        )

        return runCatching {
            val nativeDir = File(qemuBin).parentFile?.absolutePath ?: context.applicationInfo.nativeLibraryDir
            val pb = ProcessBuilder(argv)
                .directory(stagingDir)
                .redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = nativeDir
            pb.environment()["TMPDIR"] = context.cacheDir.absolutePath

            appendConsoleLine("[armvirt] Launching: ${argv.joinToString(" ")}")
            val process = pb.start()
            activeProcess = process
            stdinWriter = BufferedWriter(OutputStreamWriter(process.outputStream))
            _isProcessRunning.value = true

            // Stream stdout/stderr into consoleLines on a dedicated reader thread
            val readerThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            appendConsoleLine(line)
                        }
                    }
                }
                val code = runCatching { process.waitFor() }.getOrNull()
                appendConsoleLine("[armvirt] QEMU exited with code ${code ?: "unknown"}.")
                _isProcessRunning.value = false
                activeProcess = null
                stdinWriter = null
            }
            readerThread.isDaemon = true
            readerThread.start()

            RuntimeExecutionResult.Executed(
                backendUsed = "Bundled NDK QEMU",
                exitCode = null,
                summary = "Started real QEMU process in ${stagingDir.name}. Live serial I/O is streaming below.",
                outputLines = listOf(
                    "Executable: $qemuBin",
                    "Working dir: ${stagingDir.absolutePath}",
                    "Kernel staged: ${stagedKernel?.name ?: "none"}",
                    "Rootfs staged: ${stagedRootfs?.name ?: "none"}"
                )
            )
        }.getOrElse { ex ->
            _isProcessRunning.value = false
            RuntimeExecutionResult.ActionRequired(
                backendTarget = "Bundled NDK QEMU",
                headline = "Local QEMU Execution Error",
                detail = ex.message ?: "ProcessBuilder failed to start bundled QEMU binary.",
                suggestedCommand = ConfigGenerator.buildQemuShellScript(profile, probe, kernel, initrd, rootfs)
            )
        }
    }

    private fun stageSafImage(image: DiskImageEntity, stagingDir: File): File? {
        val safeName = image.displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(stagingDir, safeName)
        if (dest.exists() && image.sizeBytes > 0L && dest.length() == image.sizeBytes) {
            appendConsoleLine("[armvirt] Reusing staged image: ${dest.name}")
            return dest
        }
        return runCatching {
            val uri = Uri.parse(image.uriString)
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 65536)
                }
            } ?: return null
            appendConsoleLine("[armvirt] Staged ${dest.name} (${dest.length()} bytes)")
            dest
        }.onFailure { err ->
            appendConsoleLine("[armvirt] Failed to stage ${image.displayName}: ${err.message}")
        }.getOrNull()
    }

    private fun appendConsoleLine(line: String) {
        _consoleLines.update { existing ->
            val next = existing + line
            if (next.size > 400) next.takeLast(400) else next
        }
    }
}
