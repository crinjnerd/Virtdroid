package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.DeviceCapabilitySnapshot
import com.example.core.model.RecommendedBackend
import com.example.data.local.VmProfileEntity
import com.example.ui.components.BadgeTone
import com.example.ui.components.MetricTile
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.SurfaceCard
import com.example.ui.theme.ArmVirtThemeTokens
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    probe: DeviceCapabilitySnapshot,
    isProbing: Boolean,
    deepProbeCompleted: Boolean,
    profiles: List<VmProfileEntity>,
    imageCount: Int,
    onReprobe: () -> Unit,
    onNewVm: () -> Unit,
    onOpenVm: (VmProfileEntity) -> Unit,
    onLaunchVm: (Long) -> Unit,
    onViewAllMachines: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCpuFlags by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "ARM64 Virtualization Control Plane",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = onReprobe,
                    enabled = !isProbing,
                    modifier = Modifier.testTag("reprobe_hardware_button")
                ) {
                    if (isProbing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Re-probe hardware",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.dashboard_reprobe))
                }
            }
        }

        // Hero Hybrid Verdict Card with custom architectural illustration
        item {
            HeroBackendVerdictCard(
                probe = probe,
                onNewVm = onNewVm
            )
        }

        // Hardware Telemetry 2x2 Grid
        item {
            SurfaceCard {
                SectionHeader(
                    title = stringResource(R.string.dashboard_hardware_telemetry),
                    subtitle = "${probe.deviceLabel} • ${probe.androidVersion} (API ${probe.sdkInt})"
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        label = "Primary ABI",
                        value = probe.abis.firstOrNull() ?: "Unknown",
                        sublabel = if (probe.isArm64Host) "AArch64 Native" else "Cross-Emulate",
                        icon = Icons.Outlined.DeveloperBoard,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Host CPUs",
                        value = "${probe.cpuCoreCount} Cores",
                        sublabel = probe.cpuHardware.ifBlank { "SoC" },
                        icon = Icons.Outlined.Speed,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        label = "Safe VM RAM",
                        value = "${probe.recommendedMaxVmRamMb} MB",
                        sublabel = "${probe.availableRamMb} / ${probe.totalRamMb} MB free",
                        icon = Icons.Outlined.Memory,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Free Storage",
                        value = String.format(Locale.US, "%.1f GB", probe.freeStorageGb),
                        sublabel = "$imageCount imported image(s)",
                        icon = Icons.Outlined.Storage,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Hypervisor & AVF Live Checks
        item {
            SurfaceCard {
                SectionHeader(
                    title = stringResource(R.string.dashboard_hypervisor_checks),
                    subtitle = "Live OS & kernel node inspection"
                )
                Spacer(modifier = Modifier.height(12.dp))
                ProbeCheckRow(
                    label = "AVF System Feature",
                    value = if (probe.avfFeaturePresent) "Present" else "Not Declared",
                    ok = probe.avfFeaturePresent
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ProbeCheckRow(
                    label = "VirtualMachineManager Service",
                    value = when {
                        !deepProbeCompleted -> "Tap Re-probe"
                        probe.avfServicePresent -> {
                            val caps = probe.avfCapabilitiesBitmask?.let { " (0x${it.toString(16)})" } ?: ""
                            "Active$caps"
                        }
                        else -> "Unavailable"
                    },
                    ok = deepProbeCompleted && probe.avfServicePresent
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ProbeCheckRow(
                    label = "MANAGE_VIRTUAL_MACHINE",
                    value = if (probe.manageVmPermissionGranted) "Granted" else "Restricted (@SystemApi)",
                    ok = probe.manageVmPermissionGranted,
                    isWarning = !probe.manageVmPermissionGranted && probe.avfServicePresent
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ProbeCheckRow(
                    label = "pKVM Protected VM Prop",
                    value = when {
                        !deepProbeCompleted -> "Tap Re-probe"
                        probe.hypervisorProtectedVmSupported -> probe.hypervisorVersion ?: "Supported"
                        else -> probe.hypervisorVersion ?: "Not Advertised"
                    },
                    ok = deepProbeCompleted && probe.hypervisorProtectedVmSupported
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ProbeCheckRow(
                    label = "/dev/kvm Node",
                    value = when {
                        probe.devKvmReadable && probe.devKvmWritable -> "Read/Write Accessible"
                        probe.devKvmExists -> "Exists (SELinux Restricted)"
                        else -> "Absent"
                    },
                    ok = probe.devKvmReadable && probe.devKvmWritable,
                    isWarning = probe.devKvmExists && !(probe.devKvmReadable && probe.devKvmWritable)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ProbeCheckRow(
                    label = "Bundled NDK QEMU Binary",
                    value = if (probe.bundledQemuPath != null) "Detected in jniLibs" else "Export / Termux Mode",
                    ok = probe.bundledQemuPath != null,
                    isWarning = probe.bundledQemuPath == null
                )
            }
        }

        // Expandable CPU ISA Extensions
        item {
            SurfaceCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showCpuFlags = !showCpuFlags }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.dashboard_cpu_extensions),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (probe.cpuFeatures.isEmpty()) {
                                "No /proc/cpuinfo feature flags exposed on this kernel"
                            } else {
                                "${probe.cpuFeatures.size} hardware ISA flags read from /proc/cpuinfo"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (showCpuFlags) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (showCpuFlags) "Collapse CPU extensions" else "Expand CPU extensions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AnimatedVisibility(
                    visible = showCpuFlags && probe.cpuFeatures.isNotEmpty(),
                    enter = fadeIn(spring()) + expandVertically(spring()),
                    exit = fadeOut(spring()) + shrinkVertically(spring())
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        probe.cpuFeatures.forEach { flag ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Text(
                                    text = flag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick VM Profiles Section
        item {
            SectionHeader(
                title = stringResource(R.string.dashboard_quick_profiles),
                subtitle = "Configured ARM64 guest templates on this device",
                trailing = {
                    TextButton(
                        onClick = onViewAllMachines,
                        modifier = Modifier.testTag("dashboard_view_all_vms_button")
                    ) {
                        Text("Manage All")
                    }
                }
            )
        }

        items(profiles.take(3), key = { it.id }) { profile ->
            SurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${profile.vCpuCount} vCPU • ${profile.ramMb} MB RAM • ${profile.backendPreference.shortLabel}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { onOpenVm(profile) },
                            modifier = Modifier.testTag("quick_edit_vm_${profile.id}")
                        ) {
                            Text("Edit")
                        }
                        FilledTonalButton(
                            onClick = { onLaunchVm(profile.id) },
                            modifier = Modifier.testTag("quick_launch_vm_${profile.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = "Pre-flight launch ${profile.name}",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroBackendVerdictCard(
    probe: DeviceCapabilitySnapshot,
    onNewVm: () -> Unit
) {
    val (tone, badgeText) = when (probe.recommendedBackend) {
        RecommendedBackend.AVF_PROTECTED -> {
            if (probe.manageVmPermissionGranted) BadgeTone.SUCCESS to "pKVM Ready"
            else BadgeTone.WARNING to "AVF Detected • Grant Required"
        }
        RecommendedBackend.AVF_STANDARD -> {
            if (probe.manageVmPermissionGranted) BadgeTone.SUCCESS to "AVF Ready"
            else BadgeTone.WARNING to "AVF Restricted"
        }
        RecommendedBackend.QEMU_TCG -> BadgeTone.PRIMARY to "Hybrid Fallback • QEMU TCG"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_hypervisor_banner),
                contentDescription = "ARM64 hypervisor layers illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(108.dp)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatusBadge(
                    text = badgeText,
                    tone = tone,
                    icon = Icons.Outlined.Security
                )
                Text(
                    text = probe.recommendedBackend.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = probe.verdictExplanation.ifBlank { probe.recommendedBackend.subtitle },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onNewVm,
                    modifier = Modifier.testTag("hero_new_vm_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Create ARM64 VM Profile")
                }
            }
        }
    }
}

@Composable
private fun ProbeCheckRow(
    label: String,
    value: String,
    ok: Boolean,
    isWarning: Boolean = false
) {
    val status = ArmVirtThemeTokens.statusColors
    val icon = when {
        ok -> Icons.Outlined.CheckCircle
        isWarning -> Icons.Outlined.WarningAmber
        else -> Icons.Outlined.Info
    }
    val tint = when {
        ok -> status.success
        isWarning -> status.warning
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.SemiBold
        )
    }
}
