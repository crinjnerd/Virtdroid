package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.DeviceCapabilitySnapshot
import com.example.core.model.PreFlightCheck
import com.example.core.model.PreFlightSeverity
import com.example.core.model.RuntimeExecutionResult
import com.example.core.runtime.ConfigGenerator
import com.example.data.local.DiskImageEntity
import com.example.data.local.VmProfileEntity
import com.example.ui.components.BadgeTone
import com.example.ui.components.MonospaceCodeBlock
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.SurfaceCard
import com.example.ui.theme.ArmVirtThemeTokens
import com.example.ui.theme.MonoCodeStyle
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.OutlinedTextField
import com.example.ui.viewmodel.ExportFormatTab

@Composable
fun RuntimeExportScreen(
    profiles: List<VmProfileEntity>,
    selectedProfileId: Long?,
    images: List<DiskImageEntity>,
    probe: DeviceCapabilitySnapshot,
    runtimeResult: RuntimeExecutionResult,
    expectedQemuPath: String,
    consoleLines: List<String>,
    isQemuRunning: Boolean,
    onSelectProfile: (Long) -> Unit,
    onInvokeBackend: (VmProfileEntity) -> Unit,
    onSendConsoleInput: (String) -> Unit,
    onStopVm: () -> Unit,
    onCreateVm: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selectedFormat by rememberSaveable { mutableStateOf(ExportFormatTab.AVF_JSON) }
    var showIntegrationGuide by rememberSaveable { mutableStateOf(false) }
    var consoleInput by rememberSaveable { mutableStateOf("") }

    val activeProfile = remember(profiles, selectedProfileId) {
        profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.firstOrNull()
    }
    val imageMap = remember(images) { images.associateBy { it.id } }

    val kernel = activeProfile?.kernelImageId?.let { imageMap[it] }
    val initrd = activeProfile?.initrdImageId?.let { imageMap[it] }
    val rootfs = activeProfile?.rootfsImageId?.let { imageMap[it] }

    val generatedText = remember(activeProfile, probe, kernel, initrd, rootfs, selectedFormat) {
        if (activeProfile == null) "" else when (selectedFormat) {
            ExportFormatTab.AVF_JSON -> ConfigGenerator.buildAvfConfigJson(activeProfile, kernel, initrd, rootfs)
            ExportFormatTab.QEMU_SCRIPT -> ConfigGenerator.buildQemuShellScript(activeProfile, probe, kernel, initrd, rootfs)
            ExportFormatTab.ADB_COMMANDS -> ConfigGenerator.buildAdbSetupCommands(context.packageName, activeProfile.name)
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(generatedText.toByteArray(Charsets.UTF_8))
                }
                onNotify("Exported ${selectedFormat.label} successfully")
            }.onFailure {
                onNotify("Export failed: ${it.message}")
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.runtime_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Pre-flight verification, hybrid backend adapter, and AVF/QEMU artifact export",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (activeProfile == null) {
            item {
                SurfaceCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text("No VM profile selected", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Create an ARM64 VM profile first to run pre-flight diagnostics and export launch configs.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onCreateVm) {
                            Text("Create VM Profile")
                        }
                    }
                }
            }
            return@LazyColumn
        }

        // VM selector chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(profiles, key = { it.id }) { profile ->
                    FilterChip(
                        selected = profile.id == activeProfile.id,
                        onClick = { onSelectProfile(profile.id) },
                        label = { Text(profile.name) },
                        modifier = Modifier.testTag("runtime_vm_chip_${profile.id}")
                    )
                }
            }
        }

        // Pre-Flight Diagnostics
        item {
            val checks = remember(activeProfile, probe, kernel, initrd, rootfs) {
                ConfigGenerator.evaluatePreFlight(activeProfile, probe, kernel, initrd, rootfs)
            }
            val effectiveBackend = ConfigGenerator.resolveEffectiveBackend(activeProfile, probe)
            val blockers = checks.count { it.severity == PreFlightSeverity.BLOCKER }
            val warnings = checks.count { it.severity == PreFlightSeverity.WARNING }

            SurfaceCard {
                SectionHeader(
                    title = stringResource(R.string.runtime_preflight),
                    subtitle = "Resolved backend: ${effectiveBackend.title}",
                    trailing = {
                        StatusBadge(
                            text = when {
                                blockers > 0 -> "$blockers Blocker(s)"
                                warnings > 0 -> "$warnings Note(s)"
                                else -> "All Clear"
                            },
                            tone = when {
                                blockers > 0 -> BadgeTone.ERROR
                                warnings > 0 -> BadgeTone.WARNING
                                else -> BadgeTone.SUCCESS
                            }
                        )
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                checks.forEachIndexed { index, check ->
                    PreFlightCheckRow(check)
                    if (index < checks.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = { onInvokeBackend(activeProfile) },
                    enabled = runtimeResult !is RuntimeExecutionResult.Running,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("invoke_backend_button")
                ) {
                    if (runtimeResult is RuntimeExecutionResult.Running) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.runtime_attempt_launch))
                }
            }
        }

        // Honest Runtime Adapter Output Card
        if (runtimeResult !is RuntimeExecutionResult.Idle) {
            item {
                RuntimeResultCard(
                    result = runtimeResult,
                    onCopyCommand = { cmd ->
                        clipboard.setText(AnnotatedString(cmd))
                        onNotify("Copied remediation command to clipboard")
                    }
                )
            }
        }

        // Bundled NDK QEMU Status Card
        item {
            val bundled = probe.bundledQemuPath != null
            SurfaceCard {
                SectionHeader(
                    title = "Bundled NDK QEMU Engine",
                    subtitle = "Generic cross-device ARM64 TCG backend",
                    trailing = {
                        StatusBadge(
                            text = if (bundled) "Bundled ✓" else "Build Script Ready",
                            tone = if (bundled) BadgeTone.SUCCESS else BadgeTone.WARNING
                        )
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (bundled) {
                        "Detected executable at ${probe.bundledQemuPath}. ArmVirt will stage attached SAF images into private storage and pipe serial I/O directly to the live console below."
                    } else {
                        "This cloud container lacks the Android NDK, Meson, and Ninja needed to compile QEMU C source. After exporting this project, run the included build script to drop libqemu-system-aarch64.so into app/src/main/jniLibs/arm64-v8a/ — Gradle is pre-configured with useLegacyPackaging = true."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Expected path: $expectedQemuPath",
                    style = MonoCodeStyle,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!bundled) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val buildCmd = "export ANDROID_NDK_HOME=/path/to/ndk\n./native/qemu-android/build_qemu_android.sh"
                    MonospaceCodeBlock(
                        title = "Local NDK Build Command",
                        code = buildCmd,
                        onCopy = {
                            clipboard.setText(AnnotatedString(buildCmd))
                            onNotify("Copied NDK QEMU build command")
                        },
                        copyTestTag = "copy_ndk_qemu_build_cmd"
                    )
                }
            }
        }

        // Live Serial Console (shown when a real bundled QEMU process runs or emitted output)
        if (isQemuRunning || consoleLines.isNotEmpty()) {
            item {
                SurfaceCard {
                    SectionHeader(
                        title = "Live QEMU Serial Console",
                        subtitle = if (isQemuRunning) "Process active — streaming stdout/stderr" else "Process stopped",
                        trailing = {
                            if (isQemuRunning) {
                                OutlinedButton(
                                    onClick = onStopVm,
                                    modifier = Modifier.testTag("stop_qemu_vm_button")
                                ) {
                                    Icon(Icons.Outlined.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Stop VM")
                                }
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    MonospaceCodeBlock(
                        title = "serial/stdio",
                        code = consoleLines.joinToString("\n"),
                        onCopy = {
                            clipboard.setText(AnnotatedString(consoleLines.joinToString("\n")))
                            onNotify("Copied console output")
                        },
                        copyTestTag = "copy_qemu_console_button"
                    )
                    if (isQemuRunning) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = consoleInput,
                                onValueChange = { consoleInput = it },
                                label = { Text("Send command to guest stdin") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("qemu_console_input")
                            )
                            Button(
                                onClick = {
                                    onSendConsoleInput(consoleInput)
                                    consoleInput = ""
                                },
                                modifier = Modifier.testTag("qemu_console_send_button")
                            ) {
                                Icon(Icons.Outlined.Send, contentDescription = "Send to serial console", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Exportable Config Artifacts
        item {
            SurfaceCard {
                SectionHeader(
                    title = "Generated Launch Artifacts",
                    subtitle = "Validated directly from your VM profile and attached images"
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ExportFormatTab.entries) { tab ->
                        FilterChip(
                            selected = selectedFormat == tab,
                            onClick = { selectedFormat = tab },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag("export_tab_${tab.name.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                MonospaceCodeBlock(
                    title = selectedFormat.label,
                    code = generatedText,
                    onCopy = {
                        clipboard.setText(AnnotatedString(generatedText))
                        onNotify("Copied ${selectedFormat.label}")
                    },
                    copyTestTag = "copy_artifact_inline_button"
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(generatedText))
                            onNotify("Copied ${selectedFormat.label}")
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("runtime_copy_config_button")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.runtime_copy_config))
                    }
                    FilledTonalButton(
                        onClick = {
                            val safeName = activeProfile.name.lowercase().replace(Regex("[^a-z0-9_-]"), "_")
                            val fileName = "${safeName}_${selectedFormat.name.lowercase()}.${selectedFormat.extension}"
                            createDocumentLauncher.launch(fileName)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("runtime_export_file_button")
                    ) {
                        Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.runtime_export_config))
                    }
                }
            }
        }

        // Native Integration Reference Steps
        item {
            SurfaceCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showIntegrationGuide = !showIntegrationGuide }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.runtime_setup_guide),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "How to run real ARM64 Linux guests via AVF pKVM or NDK QEMU",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (showIntegrationGuide) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (showIntegrationGuide) "Collapse integration guide" else "Expand integration guide"
                    )
                }

                AnimatedVisibility(visible = showIntegrationGuide) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GuideStepItem(
                            step = "1. Path A — Android Virtualization Framework (Android 14/15/16 Pixel & ARMv9)",
                            body = "Compile against AOSP system_current stubs or use Android's /apex/com.android.virt/bin/vm CLI. Grant android.permission.MANAGE_VIRTUAL_MACHINE over ADB for local dev, push your ARM64 Linux Image and raw rootfs disk, and pass the exported vm_config.json."
                        )
                        GuideStepItem(
                            step = "2. Path B — Non-Rooted QEMU TCG Fallback (Universal ARM64)",
                            body = "Export the generated QEMU shell script and run it inside Termux (pkg install qemu-system-aarch64-headless), OR cross-compile QEMU with the Android NDK and bundle it at app/src/main/jniLibs/arm64-v8a/libqemu-system-aarch64.so so ArmVirt invokes it directly."
                        )
                        GuideStepItem(
                            step = "3. Booting Real ARM64 Linux Guests",
                            body = "Download an official Alpine Linux aarch64 virt kernel + initramfs or Debian cloud arm64 qcow2 + QEMU_EFI.fd, import them in the Images tab to verify ARMd / QCOW2 headers and SHA-256 digests, then attach them to your VM profile."
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreFlightCheckRow(check: PreFlightCheck) {
    val status = ArmVirtThemeTokens.statusColors
    val (icon, tint) = when (check.severity) {
        PreFlightSeverity.PASS -> Icons.Outlined.CheckCircle to status.success
        PreFlightSeverity.WARNING -> Icons.Outlined.WarningAmber to status.warning
        PreFlightSeverity.BLOCKER -> Icons.Outlined.ErrorOutline to MaterialTheme.colorScheme.error
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = check.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = check.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RuntimeResultCard(
    result: RuntimeExecutionResult,
    onCopyCommand: (String) -> Unit
) {
    val status = ArmVirtThemeTokens.statusColors
    when (result) {
        is RuntimeExecutionResult.Running -> {
            SurfaceCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Probing runtime backend adapter...", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        is RuntimeExecutionResult.Executed -> {
            SurfaceCard(containerColor = status.successContainer) {
                StatusBadge(text = result.backendUsed, tone = BadgeTone.SUCCESS)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = result.summary,
                    style = MaterialTheme.typography.titleMedium,
                    color = status.onSuccessContainer
                )
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        result.outputLines.forEach { line ->
                            Text(text = line, style = MonoCodeStyle)
                        }
                    }
                }
            }
        }
        is RuntimeExecutionResult.ActionRequired -> {
            SurfaceCard(containerColor = status.warningContainer) {
                StatusBadge(
                    text = "Action Required • ${result.backendTarget}",
                    tone = BadgeTone.WARNING,
                    icon = Icons.Outlined.WarningAmber
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = result.headline,
                    style = MaterialTheme.typography.titleMedium,
                    color = status.onWarningContainer,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = result.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = status.onWarningContainer
                )
                Spacer(modifier = Modifier.height(10.dp))
                MonospaceCodeBlock(
                    title = "Remediation / Launch Command",
                    code = result.suggestedCommand,
                    onCopy = { onCopyCommand(result.suggestedCommand) },
                    copyTestTag = "copy_remediation_command_button"
                )
            }
        }
        RuntimeExecutionResult.Idle -> Unit
    }
}

@Composable
private fun GuideStepItem(step: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = step,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
