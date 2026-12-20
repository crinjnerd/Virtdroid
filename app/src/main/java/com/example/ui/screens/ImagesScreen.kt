package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.ImageRole
import com.example.core.model.VerificationStatus
import com.example.data.local.DiskImageEntity
import com.example.data.local.VmProfileEntity
import com.example.ui.components.BadgeTone
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.SurfaceCard
import com.example.ui.components.formatBytes
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImagesScreen(
    images: List<DiskImageEntity>,
    profiles: List<VmProfileEntity>,
    inspectionProgress: Map<Long, Float>,
    onImportImage: (android.net.Uri, ImageRole) -> Unit,
    onChangeImageRole: (DiskImageEntity, ImageRole) -> Unit,
    onVerifyUriHealth: (DiskImageEntity) -> Unit,
    onAssignImageToProfile: (DiskImageEntity, VmProfileEntity) -> Unit,
    onDeleteImage: (DiskImageEntity) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selectedImportRole by rememberSaveable { mutableStateOf(ImageRole.KERNEL) }
    var imageToAssign by remember { mutableStateOf<DiskImageEntity?>(null) }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onImportImage(uri, selectedImportRole)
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
                    text = stringResource(R.string.images_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Zero-permission SAF picker with magic-byte classification & SHA-256 verification",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Import Card
        item {
            SurfaceCard {
                SectionHeader(
                    title = "Import Boot Artifact",
                    subtitle = "Select intended image role before picking from device storage"
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ImageRole.entries.forEach { role ->
                        FilterChip(
                            selected = selectedImportRole == role,
                            onClick = { selectedImportRole = role },
                            label = { Text(role.label) },
                            modifier = Modifier.testTag("import_role_${role.name.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { documentPickerLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_image_saf_button")
                ) {
                    Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pick ${selectedImportRole.label} via Document Picker")
                }
            }
        }

        if (images.isEmpty()) {
            item {
                SurfaceCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = stringResource(R.string.images_empty_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.images_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Detected headers: ARM64 Image (ARMd), AArch64 ELF, QCOW2, GZIP/ZSTD/XZ initramfs, ISO/MBR RAW",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(images, key = { it.id }) { image ->
                val progress = inspectionProgress[image.id]
                val statusTone = when (image.verificationStatus) {
                    VerificationStatus.VERIFIED -> BadgeTone.SUCCESS
                    VerificationStatus.WARNING -> BadgeTone.WARNING
                    VerificationStatus.INVALID_URI -> BadgeTone.ERROR
                    VerificationStatus.PENDING -> BadgeTone.PRIMARY
                }
                val statusIcon = when (image.verificationStatus) {
                    VerificationStatus.VERIFIED -> Icons.Outlined.CheckCircle
                    VerificationStatus.WARNING -> Icons.Outlined.WarningAmber
                    VerificationStatus.INVALID_URI -> Icons.Outlined.ErrorOutline
                    VerificationStatus.PENDING -> Icons.Outlined.VerifiedUser
                }

                SurfaceCard(modifier = Modifier.testTag("disk_image_card_${image.id}")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = image.displayName,
                                style = MaterialTheme.typography.titleMedium,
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
                                    text = image.verificationStatus.label,
                                    tone = statusTone,
                                    icon = statusIcon
                                )
                                StatusBadge(
                                    text = image.detectedFormat.label,
                                    tone = BadgeTone.NEUTRAL
                                )
                                StatusBadge(
                                    text = image.role.shortLabel,
                                    tone = BadgeTone.PRIMARY
                                )
                            }
                        }
                        IconButton(
                            onClick = { onDeleteImage(image) },
                            modifier = Modifier.testTag("delete_image_${image.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Remove ${image.displayName}",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (progress != null || image.verificationStatus == VerificationStatus.PENDING) {
                        Spacer(modifier = Modifier.height(10.dp))
                        if (progress != null && progress > 0f) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = image.diagnosticNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Size: ${formatBytes(image.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (image.sha256Hex.isNotBlank()) {
                                Text(
                                    text = "SHA-256: ${image.sha256Hex.take(24)}…",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (image.sha256Hex.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(image.sha256Hex))
                                    onNotify("Copied SHA-256 digest for ${image.displayName}")
                                },
                                modifier = Modifier.testTag("copy_sha_${image.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy SHA-256 digest",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ImageRole.entries.forEach { roleOption ->
                            FilterChip(
                                selected = image.role == roleOption,
                                onClick = {
                                    if (image.role != roleOption) {
                                        onChangeImageRole(image, roleOption)
                                    }
                                },
                                label = { Text(roleOption.shortLabel) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onVerifyUriHealth(image) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("verify_image_uri_${image.id}")
                        ) {
                            Text("Verify Access")
                        }
                        FilledTonalButton(
                            onClick = { imageToAssign = image },
                            enabled = profiles.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("assign_image_vm_${image.id}")
                        ) {
                            Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Assign to VM")
                        }
                    }
                }
            }
        }
    }

    imageToAssign?.let { image ->
        AlertDialog(
            onDismissRequest = { imageToAssign = null },
            title = { Text("Assign ${image.role.shortLabel} to VM") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Attach \"${image.displayName}\" as the ${image.role.label} for:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    profiles.forEach { profile ->
                        FilledTonalButton(
                            onClick = {
                                onAssignImageToProfile(image, profile)
                                imageToAssign = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(profile.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { imageToAssign = null }) {
                    Text("Close")
                }
            }
        )
    }
}
