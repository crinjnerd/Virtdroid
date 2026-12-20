package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ImagesScreen
import com.example.ui.screens.RuntimeExportScreen
import com.example.ui.screens.VmEditorScreen
import com.example.ui.screens.VmMachinesScreen
import com.example.ui.viewmodel.ArmVirtTab
import com.example.ui.viewmodel.ArmVirtViewModel

private data class NavDestination(
    val tab: ArmVirtTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val Destinations = listOf(
    NavDestination(
        tab = ArmVirtTab.OVERVIEW,
        labelRes = R.string.nav_dashboard,
        selectedIcon = Icons.Filled.DeveloperBoard,
        unselectedIcon = Icons.Outlined.DeveloperBoard,
        testTag = "nav_tab_overview"
    ),
    NavDestination(
        tab = ArmVirtTab.MACHINES,
        labelRes = R.string.nav_vms,
        selectedIcon = Icons.Filled.Dns,
        unselectedIcon = Icons.Outlined.Dns,
        testTag = "nav_tab_machines"
    ),
    NavDestination(
        tab = ArmVirtTab.IMAGES,
        labelRes = R.string.nav_images,
        selectedIcon = Icons.Filled.Folder,
        unselectedIcon = Icons.Outlined.Folder,
        testTag = "nav_tab_images"
    ),
    NavDestination(
        tab = ArmVirtTab.RUNTIME,
        labelRes = R.string.nav_runtime,
        selectedIcon = Icons.Filled.Terminal,
        unselectedIcon = Icons.Outlined.Terminal,
        testTag = "nav_tab_runtime"
    )
)

@Composable
fun ArmVirtApp(viewModel: ArmVirtViewModel) {
    val probe by viewModel.probeState.collectAsStateWithLifecycle()
    val isProbing by viewModel.isProbing.collectAsStateWithLifecycle()
    val deepProbeCompleted by viewModel.deepProbeCompleted.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val images by viewModel.images.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val editorDraft by viewModel.editorDraft.collectAsStateWithLifecycle()
    val editorValidation by viewModel.editorValidation.collectAsStateWithLifecycle()
    val selectedRuntimeProfileId by viewModel.selectedRuntimeProfileId.collectAsStateWithLifecycle()
    val runtimeResult by viewModel.runtimeResult.collectAsStateWithLifecycle()
    val inspectionProgress by viewModel.inspectionProgress.collectAsStateWithLifecycle()
    val qemuConsoleLines by viewModel.qemuConsoleLines.collectAsStateWithLifecycle()
    val isQemuProcessActive by viewModel.isQemuProcessActive.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    if (editorDraft != null) {
        VmEditorScreen(
            draft = editorDraft!!,
            validation = editorValidation,
            probe = probe,
            images = images,
            onUpdateDraft = viewModel::updateDraft,
            onApplyPreset = viewModel::applyPresetToDraft,
            onOpenImagesTab = {
                viewModel.closeProfileEditor()
                viewModel.selectTab(ArmVirtTab.IMAGES)
            },
            onSave = { openRuntime -> viewModel.saveEditorDraft(openRuntime) },
            onCancel = viewModel::closeProfileEditor
        )
        return
    }

    if (selectedTab != ArmVirtTab.OVERVIEW) {
        BackHandler {
            viewModel.selectTab(ArmVirtTab.OVERVIEW)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        Destinations.forEach { dest ->
                            val selected = selectedTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        Destinations.forEach { dest ->
                            val selected = selectedTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = 840.dp)

                    when (selectedTab) {
                        ArmVirtTab.OVERVIEW -> DashboardScreen(
                            probe = probe,
                            isProbing = isProbing,
                            deepProbeCompleted = deepProbeCompleted,
                            profiles = profiles,
                            imageCount = images.size,
                            onReprobe = {
                                viewModel.refreshHardwareProbe(
                                    seedIfEmpty = false,
                                    includeDeepProbe = true
                                )
                            },
                            onNewVm = { viewModel.openNewProfileEditor() },
                            onOpenVm = viewModel::openEditProfile,
                            onLaunchVm = viewModel::openProfileInRuntime,
                            onViewAllMachines = { viewModel.selectTab(ArmVirtTab.MACHINES) },
                            modifier = contentModifier
                        )
                        ArmVirtTab.MACHINES -> VmMachinesScreen(
                            profiles = profiles,
                            images = images,
                            probe = probe,
                            onCreateNew = { viewModel.openNewProfileEditor() },
                            onEdit = viewModel::openEditProfile,
                            onDuplicate = viewModel::duplicateProfile,
                            onDelete = viewModel::deleteProfile,
                            onOpenRuntime = viewModel::openProfileInRuntime,
                            modifier = contentModifier
                        )
                        ArmVirtTab.IMAGES -> ImagesScreen(
                            images = images,
                            profiles = profiles,
                            inspectionProgress = inspectionProgress,
                            onImportImage = viewModel::importImage,
                            onChangeImageRole = viewModel::changeImageRole,
                            onVerifyUriHealth = viewModel::checkImageHealth,
                            onAssignImageToProfile = viewModel::assignImageToProfile,
                            onDeleteImage = viewModel::deleteImage,
                            onNotify = viewModel::notifyUser,
                            modifier = contentModifier
                        )
                        ArmVirtTab.RUNTIME -> RuntimeExportScreen(
                            profiles = profiles,
                            selectedProfileId = selectedRuntimeProfileId,
                            images = images,
                            probe = probe,
                            runtimeResult = runtimeResult,
                            expectedQemuPath = viewModel.expectedQemuPath,
                            consoleLines = qemuConsoleLines,
                            isQemuRunning = isQemuProcessActive,
                            onSelectProfile = viewModel::selectRuntimeProfile,
                            onInvokeBackend = viewModel::invokeRuntimeAdapter,
                            onSendConsoleInput = viewModel::sendConsoleCommand,
                            onStopVm = viewModel::stopRunningVm,
                            onCreateVm = { viewModel.openNewProfileEditor() },
                            onNotify = viewModel::notifyUser,
                            modifier = contentModifier
                        )
                    }
                }
            }
        }
    }
}
