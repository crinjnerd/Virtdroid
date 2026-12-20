package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.BackendPreference
import com.example.core.model.BootMode
import com.example.core.model.DeviceCapabilitySnapshot
import com.example.core.model.RecommendedBackend
import com.example.core.runtime.ConfigGenerator
import com.example.data.local.DiskImageEntity
import com.example.data.local.VmProfileEntity
import com.example.ui.components.BadgeTone
import com.example.ui.components.StatusBadge
import com.example.ui.components.SurfaceCard
import com.example.ui.theme.JetBrainsMonoFontFamily

private enum class MachineFilter(val label: String) {
    ALL("All"),
    AVF("AVF / pKVM"),
    QEMU("QEMU TCG"),
    DIRECT_KERNEL("Direct Kernel"),
    UEFI("UEFI")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VmMachinesScreen(
    profiles: List<VmProfileEntity>,
    images: List<DiskImageEntity>,
    probe: DeviceCapabilitySnapshot,
    onCreateNew: () -> Unit,
    onEdit: (VmProfileEntity) -> Unit,
    onDuplicate: (VmProfileEntity) -> Unit,
    onDelete: (VmProfileEntity) -> Unit,
    onOpenRuntime: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by rememberSaveable { mutableStateOf(MachineFilter.ALL) }
    var pendingDelete by remember { mutableStateOf<VmProfileEntity?>(null) }
    val imageMap = remember(images) { images.associateBy { it.id } }

    val filteredProfiles = remember(profiles, selectedFilter, probe) {
        profiles.filter { profile ->
            when (selectedFilter) {
                MachineFilter.ALL -> true
                MachineFilter.AVF -> profile.backendPreference == BackendPreference.AVF_PKVM ||
                    profile.backendPreference == BackendPreference.AVF_NON_PROTECTED
                MachineFilter.QEMU -> ConfigGenerator.resolveEffectiveBackend(profile, probe) == RecommendedBackend.QEMU_TCG
                MachineFilter.DIRECT_KERNEL -> profile.bootMode == BootMode.DIRECT_KERNEL
                MachineFilter.UEFI -> profile.bootMode == BootMode.UEFI
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.vms_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${profiles.size} saved ARM64 profile(s)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = onCreateNew,
                    modifier = Modifier.testTag("machines_new_vm_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.vms_new_profile))
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MachineFilter.entries) { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("machine_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        if (filteredProfiles.isEmpty()) {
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
                            imageVector = Icons.Outlined.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = stringResource(R.string.vms_empty_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.vms_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(onClick = onCreateNew) {
                            Text("Create ARM64 Profile")
                        }
                    }
                }
            }
        } else {
            items(filteredProfiles, key = { it.id }) { profile ->
                val effective = ConfigGenerator.resolveEffectiveBackend(profile, probe)
                val kernel = profile.kernelImageId?.let { imageMap[it] }
                val rootfs = profile.rootfsImageId?.let { imageMap[it] }

                SurfaceCard(modifier = Modifier.testTag("vm_profile_card_${profile.id}")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StatusBadge(
                                    text = profile.guestOsPreset.label,
                                    tone = BadgeTone.NEUTRAL
                                )
                                StatusBadge(
                                    text = effective.title,
                                    tone = when (effective) {
                                        RecommendedBackend.AVF_PROTECTED -> BadgeTone.SUCCESS
                                        RecommendedBackend.AVF_STANDARD -> BadgeTone.PRIMARY
                                        RecommendedBackend.QEMU_TCG -> BadgeTone.WARNING
                                    }
                                )
                                StatusBadge(
                                    text = profile.bootMode.label,
                                    tone = BadgeTone.NEUTRAL
                                )
                            }
                        }
                        Row {
                            IconButton(
                                onClick = { onDuplicate(profile) },
                                modifier = Modifier.testTag("duplicate_vm_${profile.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Duplicate ${profile.name}",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = { pendingDelete = profile },
                                modifier = Modifier.testTag("delete_vm_${profile.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete ${profile.name}",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "${profile.vCpuCount} vCPU  •  ${profile.ramMb} MiB RAM  •  machine=${profile.machineType}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val activeVirtio = buildList {
                        if (profile.virtioBlkEnabled) add("virtio-blk")
                        if (profile.virtioNetEnabled) add("virtio-net")
                        if (profile.virtioRngEnabled) add("virtio-rng")
                        if (profile.virtioConsoleEnabled) add("virtio-console")
                        if (profile.virtioGpuEnabled) add("virtio-gpu")
                        if (profile.virtioFsEnabled) add("virtio-fs")
                    }
                    Text(
                        text = "VirtIO: ${activeVirtio.joinToString(", ").ifBlank { "None" }}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Kernel: ${kernel?.displayName ?: "Not attached"}  |  Rootfs: ${rootfs?.displayName ?: "Not attached"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { onEdit(profile) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("configure_vm_${profile.id}")
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Configure")
                        }
                        Button(
                            onClick = { onOpenRuntime(profile.id) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("preflight_vm_${profile.id}")
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pre-Flight")
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete VM Profile?") },
            text = { Text("Remove \"${target.name}\"? Imported disk images will remain untouched in your Images library.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(target)
                        pendingDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_vm_button")
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
