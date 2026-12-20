package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.BackendPreference
import com.example.core.model.BootMode
import com.example.core.model.DeviceCapabilitySnapshot
import com.example.core.model.GuestOsPreset
import com.example.core.model.ImageRole
import com.example.data.local.DiskImageEntity
import com.example.data.local.VmProfileEntity
import com.example.ui.components.SectionHeader
import com.example.ui.components.SurfaceCard
import com.example.ui.theme.ArmVirtThemeTokens
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.EditorValidationState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VmEditorScreen(
    draft: VmProfileEntity,
    validation: EditorValidationState,
    probe: DeviceCapabilitySnapshot,
    images: List<DiskImageEntity>,
    onUpdateDraft: ((VmProfileEntity) -> VmProfileEntity) -> Unit,
    onApplyPreset: (GuestOsPreset) -> Unit,
    onOpenImagesTab: () -> Unit,
    onSave: (openRuntimeAfter: Boolean) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onCancel)

    val maxHostCores = probe.cpuCoreCount.coerceAtLeast(1)
    val maxSliderRamMb = maxOf(2048, probe.totalRamMb / 2).coerceAtLeast(512)
    val kernelImages = images.filter { it.role == ImageRole.KERNEL || it.role == ImageRole.FIRMWARE }
    val initrdImages = images.filter { it.role == ImageRole.INITRD }
    val rootfsImages = images.filter { it.role == ImageRole.ROOTFS }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (draft.id == 0L) stringResource(R.string.editor_title_new) else stringResource(R.string.editor_title_edit),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back to Virtual Machines"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                )
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                tonalElevation = 2.dp
            ) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSave(false) },
                            enabled = validation.isValid,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_vm_profile_button")
                        ) {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.editor_save))
                        }
                        Button(
                            onClick = { onSave(true) },
                            enabled = validation.isValid,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_and_launch_vm_button")
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save & Launch")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Identity & Guest Preset
            item {
                SurfaceCard {
                    SectionHeader(title = "Identity & Guest OS Preset")
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = draft.name,
                        onValueChange = { value -> onUpdateDraft { it.copy(name = value) } },
                        label = { Text("VM Profile Name") },
                        singleLine = true,
                        isError = validation.nameError != null,
                        supportingText = validation.nameError?.let { err -> { Text(err) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vm_name_input")
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Quick Preset Template",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GuestOsPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = draft.guestOsPreset == preset,
                                onClick = { onApplyPreset(preset) },
                                label = { Text(preset.label) },
                                modifier = Modifier.testTag("preset_chip_${preset.name.lowercase()}")
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = draft.guestOsPreset.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Hybrid Backend & Compute Allocation
            item {
                SurfaceCard {
                    SectionHeader(
                        title = "Backend & Compute Resources",
                        subtitle = "Host budget: up to $maxHostCores cores / ${probe.recommendedMaxVmRamMb} MB safe RAM"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BackendPreference.entries.forEach { pref ->
                            FilterChip(
                                selected = draft.backendPreference == pref,
                                onClick = { onUpdateDraft { it.copy(backendPreference = pref) } },
                                label = { Text(pref.shortLabel) },
                                modifier = Modifier.testTag("backend_chip_${pref.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    // vCPU Stepper
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Virtual CPUs (vCPU)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Allocated ${draft.vCpuCount} of $maxHostCores host cores",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    onUpdateDraft { it.copy(vCpuCount = (it.vCpuCount - 1).coerceAtLeast(1)) }
                                },
                                enabled = draft.vCpuCount > 1,
                                modifier = Modifier.testTag("vcpu_decrement_button")
                            ) {
                                Icon(Icons.Outlined.Remove, contentDescription = "Decrease vCPU count")
                            }
                            Text(
                                text = "${draft.vCpuCount}",
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            IconButton(
                                onClick = {
                                    onUpdateDraft { it.copy(vCpuCount = (it.vCpuCount + 1).coerceAtMost(maxHostCores)) }
                                },
                                enabled = draft.vCpuCount < maxHostCores,
                                modifier = Modifier.testTag("vcpu_increment_button")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = "Increase vCPU count")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // RAM Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Guest Memory (RAM)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${draft.ramMb} MiB",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (validation.ramWarning != null) {
                                ArmVirtThemeTokens.statusColors.warning
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                    Slider(
                        value = draft.ramMb.toFloat().coerceIn(128f, maxSliderRamMb.toFloat()),
                        onValueChange = { raw ->
                            val snapped = ((raw / 128f).roundToInt() * 128).coerceIn(128, maxSliderRamMb)
                            onUpdateDraft { it.copy(ramMb = snapped) }
                        },
                        valueRange = 128f..maxSliderRamMb.toFloat(),
                        modifier = Modifier.testTag("vm_ram_slider")
                    )
                    if (validation.ramWarning != null) {
                        Text(
                            text = validation.ramWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = ArmVirtThemeTokens.statusColors.warning
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    VirtToggleRow(
                        title = "Protected VM (EL2 pKVM Isolation)",
                        subtitle = "Requests cryptographic stage-2 memory isolation on AVF hosts",
                        checked = draft.protectedVm,
                        onCheckedChange = { enabled -> onUpdateDraft { it.copy(protectedVm = enabled) } },
                        testTag = "toggle_protected_vm"
                    )
                }
            }

            // Boot Mode & Assigned Images
            item {
                SurfaceCard {
                    SectionHeader(
                        title = "Boot Firmware & Images",
                        trailing = {
                            FilledTonalButton(
                                onClick = onOpenImagesTab,
                                modifier = Modifier.testTag("editor_open_images_button")
                            ) {
                                Text("Import")
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BootMode.entries.forEach { mode ->
                            FilterChip(
                                selected = draft.bootMode == mode,
                                onClick = { onUpdateDraft { it.copy(bootMode = mode) } },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("boot_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    AnimatedVisibility(visible = draft.bootMode == BootMode.DIRECT_KERNEL) {
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            OutlinedTextField(
                                value = draft.kernelCmdline,
                                onValueChange = { value -> onUpdateDraft { it.copy(kernelCmdline = value) } },
                                label = { Text("Kernel Command Line (-append)") },
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("kernel_cmdline_input")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    ImageAssignmentPickerRow(
                        label = if (draft.bootMode == BootMode.DIRECT_KERNEL) "Linux Kernel Image" else "UEFI Firmware Image",
                        selectedId = draft.kernelImageId,
                        options = kernelImages,
                        onSelect = { id -> onUpdateDraft { it.copy(kernelImageId = id) } }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ImageAssignmentPickerRow(
                        label = "Initramfs / Initrd (Optional)",
                        selectedId = draft.initrdImageId,
                        options = initrdImages,
                        onSelect = { id -> onUpdateDraft { it.copy(initrdImageId = id) } }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ImageAssignmentPickerRow(
                        label = "Rootfs Disk (virtio-blk)",
                        selectedId = draft.rootfsImageId,
                        options = rootfsImages,
                        onSelect = { id -> onUpdateDraft { it.copy(rootfsImageId = id) } }
                    )
                }
            }

            // VirtIO Device Topology
            item {
                SurfaceCard {
                    SectionHeader(
                        title = "VirtIO Device Topology",
                        subtitle = "Paravirtualized PCI / MMIO peripherals exposed to the ARM64 guest"
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    VirtToggleRow(
                        title = "virtio-blk (Block Storage)",
                        subtitle = "High-throughput virtual disk mapped to /dev/vda",
                        checked = draft.virtioBlkEnabled,
                        onCheckedChange = { v -> onUpdateDraft { it.copy(virtioBlkEnabled = v) } },
                        testTag = "toggle_virtio_blk"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    VirtToggleRow(
                        title = "virtio-net (User-Mode Networking)",
                        subtitle = "SLIRP NAT interface with optional host-to-guest port forwards",
                        checked = draft.virtioNetEnabled,
                        onCheckedChange = { v -> onUpdateDraft { it.copy(virtioNetEnabled = v) } },
                        testTag = "toggle_virtio_net"
                    )
                    AnimatedVisibility(visible = draft.virtioNetEnabled) {
                        OutlinedTextField(
                            value = draft.portForwardsSpec,
                            onValueChange = { v -> onUpdateDraft { it.copy(portForwardsSpec = v) } },
                            label = { Text("Port Forwards (hostPort:guestPort)") },
                            placeholder = { Text("2222:22, 8080:8080") },
                            isError = validation.portForwardError != null,
                            supportingText = {
                                Text(
                                    validation.portForwardError
                                        ?: "Comma-separated rules, e.g. 2222:22 for SSH"
                                )
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .testTag("port_forward_input")
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    VirtToggleRow(
                        title = "virtio-rng (Entropy Source)",
                        subtitle = "Supplies host hardware entropy for fast TLS/SSH keygen",
                        checked = draft.virtioRngEnabled,
                        onCheckedChange = { v -> onUpdateDraft { it.copy(virtioRngEnabled = v) } },
                        testTag = "toggle_virtio_rng"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    VirtToggleRow(
                        title = "virtio-console (Serial TTY)",
                        subtitle = "Exposes hvc0 / PL011 serial output to stdout or host pipe",
                        checked = draft.virtioConsoleEnabled,
                        onCheckedChange = { v -> onUpdateDraft { it.copy(virtioConsoleEnabled = v) } },
                        testTag = "toggle_virtio_console"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    VirtToggleRow(
                        title = "virtio-gpu (Framebuffer Display)",
                        subtitle = "Enables paravirtualized display adapter (disables -nographic)",
                        checked = draft.virtioGpuEnabled,
                        onCheckedChange = { v -> onUpdateDraft { it.copy(virtioGpuEnabled = v) } },
                        testTag = "toggle_virtio_gpu"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    VirtToggleRow(
                        title = "virtio-fs / 9p Host Share",
                        subtitle = "Mounts a host directory into guest under mount tag hostshare",
                        checked = draft.virtioFsEnabled,
                        onCheckedChange = { v -> onUpdateDraft { it.copy(virtioFsEnabled = v) } },
                        testTag = "toggle_virtio_fs"
                    )
                }
            }
        }
    }
}

@Composable
private fun VirtToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImageAssignmentPickerRow(
    label: String,
    selectedId: Long?,
    options: List<DiskImageEntity>,
    onSelect: (Long?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (options.isEmpty()) {
            Text(
                text = "No matching images imported yet. Tap Import above to pick a file via SAF.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedId == null,
                    onClick = { onSelect(null) },
                    label = { Text("None") }
                )
                options.forEach { image ->
                    FilterChip(
                        selected = selectedId == image.id,
                        onClick = { onSelect(image.id) },
                        label = { Text(image.displayName) }
                    )
                }
            }
        }
    }
}
