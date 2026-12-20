package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.model.BackendPreference
import com.example.core.model.BootMode
import com.example.core.model.DeviceCapabilitySnapshot
import com.example.core.model.GuestOsPreset
import com.example.core.model.ImageRole
import com.example.core.model.PortForwardRule
import com.example.core.model.RuntimeExecutionResult
import com.example.core.probe.HostProbeEngine
import com.example.core.runtime.HybridRuntimeAdapter
import com.example.data.local.DiskImageEntity
import com.example.data.local.VmProfileEntity
import com.example.data.repository.ArmVirtRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ArmVirtTab {
    OVERVIEW,
    MACHINES,
    IMAGES,
    RUNTIME
}

enum class ExportFormatTab(val label: String, val extension: String, val mimeType: String) {
    AVF_JSON("AVF vm_config.json", "json", "application/json"),
    QEMU_SCRIPT("QEMU aarch64 Script", "sh", "text/x-shellscript"),
    ADB_COMMANDS("ADB AVF Setup", "sh", "text/plain")
}

data class EditorValidationState(
    val nameError: String? = null,
    val portForwardError: String? = null,
    val ramWarning: String? = null
) {
    val isValid: Boolean get() = nameError == null && portForwardError == null
}

class ArmVirtViewModel(
    private val probeEngine: HostProbeEngine,
    private val repository: ArmVirtRepository,
    private val runtimeAdapter: HybridRuntimeAdapter
) : ViewModel() {

    val profiles: StateFlow<List<VmProfileEntity>> = repository.profiles.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val images: StateFlow<List<DiskImageEntity>> = repository.images.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _probeState = MutableStateFlow(DeviceCapabilitySnapshot())
    val probeState: StateFlow<DeviceCapabilitySnapshot> = _probeState.asStateFlow()

    private val _isProbing = MutableStateFlow(true)
    val isProbing: StateFlow<Boolean> = _isProbing.asStateFlow()

    private val _deepProbeCompleted = MutableStateFlow(false)
    val deepProbeCompleted: StateFlow<Boolean> = _deepProbeCompleted.asStateFlow()

    private val _selectedTab = MutableStateFlow(ArmVirtTab.OVERVIEW)
    val selectedTab: StateFlow<ArmVirtTab> = _selectedTab.asStateFlow()

    private val _editorDraft = MutableStateFlow<VmProfileEntity?>(null)
    val editorDraft: StateFlow<VmProfileEntity?> = _editorDraft.asStateFlow()

    private val _editorValidation = MutableStateFlow(EditorValidationState())
    val editorValidation: StateFlow<EditorValidationState> = _editorValidation.asStateFlow()

    private val _selectedRuntimeProfileId = MutableStateFlow<Long?>(null)
    val selectedRuntimeProfileId: StateFlow<Long?> = _selectedRuntimeProfileId.asStateFlow()

    private val _runtimeResult = MutableStateFlow<RuntimeExecutionResult>(RuntimeExecutionResult.Idle)
    val runtimeResult: StateFlow<RuntimeExecutionResult> = _runtimeResult.asStateFlow()

    private val _inspectionProgress = MutableStateFlow<Map<Long, Float>>(emptyMap())
    val inspectionProgress: StateFlow<Map<Long, Float>> = _inspectionProgress.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    val qemuConsoleLines: StateFlow<List<String>> = runtimeAdapter.consoleLines
    val isQemuProcessActive: StateFlow<Boolean> = runtimeAdapter.isProcessRunning
    val expectedQemuPath: String get() = runtimeAdapter.getExpectedNativeBinaryPath()

    init {
        refreshHardwareProbe(seedIfEmpty = true, includeDeepProbe = false)
    }

    fun refreshHardwareProbe(seedIfEmpty: Boolean = false, includeDeepProbe: Boolean = true) {
        viewModelScope.launch {
            _isProbing.value = true
            try {
                val snapshot = probeEngine.probe(includeDeepProbe = includeDeepProbe)
                _probeState.value = snapshot
                if (includeDeepProbe) {
                    _deepProbeCompleted.value = true
                }
                if (seedIfEmpty) {
                    runCatching { repository.ensureStarterTemplates(snapshot) }
                }
            } catch (t: Throwable) {
                _snackbarMessage.value = "Hardware probe limited on this device: ${t.message ?: "unknown error"}"
            } finally {
                _isProbing.value = false
            }
        }
    }

    fun selectTab(tab: ArmVirtTab) {
        _selectedTab.value = tab
    }

    fun openNewProfileEditor(preset: GuestOsPreset = GuestOsPreset.ALPINE) {
        val probe = _probeState.value
        val draft = VmProfileEntity(
            name = "${preset.label} VM",
            guestOsPreset = preset,
            backendPreference = if (preset == GuestOsPreset.MICRODROID) {
                BackendPreference.AVF_PKVM
            } else {
                BackendPreference.AUTO_HYBRID
            },
            vCpuCount = minOf(2, probe.cpuCoreCount.coerceAtLeast(1)),
            ramMb = minOf(1024, probe.recommendedMaxVmRamMb.coerceAtLeast(256)),
            bootMode = if (preset == GuestOsPreset.DEBIAN) BootMode.UEFI else BootMode.DIRECT_KERNEL,
            kernelCmdline = preset.defaultCmdline,
            protectedVm = preset == GuestOsPreset.MICRODROID,
            virtioNetEnabled = preset != GuestOsPreset.MICRODROID,
            portForwardsSpec = if (preset != GuestOsPreset.MICRODROID) "2222:22" else ""
        )
        _editorDraft.value = draft
        validateDraft(draft)
    }

    fun openEditProfile(profile: VmProfileEntity) {
        _editorDraft.value = profile
        validateDraft(profile)
    }

    fun closeProfileEditor() {
        _editorDraft.value = null
        _editorValidation.value = EditorValidationState()
    }

    fun updateDraft(transform: (VmProfileEntity) -> VmProfileEntity) {
        val current = _editorDraft.value ?: return
        val updated = transform(current)
        _editorDraft.value = updated
        validateDraft(updated)
    }

    fun applyPresetToDraft(preset: GuestOsPreset) {
        updateDraft { current ->
            current.copy(
                guestOsPreset = preset,
                kernelCmdline = preset.defaultCmdline,
                protectedVm = preset == GuestOsPreset.MICRODROID,
                backendPreference = if (preset == GuestOsPreset.MICRODROID) {
                    BackendPreference.AVF_PKVM
                } else {
                    current.backendPreference
                }
            )
        }
    }

    private fun validateDraft(draft: VmProfileEntity) {
        val probe = _probeState.value
        val nameError = when {
            draft.name.isBlank() -> "VM name cannot be empty."
            draft.name.length > 48 -> "Keep VM name under 48 characters."
            else -> null
        }
        val portError = if (draft.virtioNetEnabled) {
            PortForwardRule.validateSpec(draft.portForwardsSpec)
        } else {
            null
        }
        val ramWarning = if (draft.ramMb > probe.recommendedMaxVmRamMb) {
            "Exceeds recommended safe host budget (${probe.recommendedMaxVmRamMb} MB)."
        } else {
            null
        }
        _editorValidation.value = EditorValidationState(
            nameError = nameError,
            portForwardError = portError,
            ramWarning = ramWarning
        )
    }

    fun saveEditorDraft(openRuntimeAfter: Boolean = false) {
        val draft = _editorDraft.value ?: return
        validateDraft(draft)
        if (!_editorValidation.value.isValid) {
            _snackbarMessage.value = "Fix highlighted configuration fields before saving."
            return
        }
        viewModelScope.launch {
            val savedId = repository.saveProfile(draft.copy(name = draft.name.trim()))
            _editorDraft.value = null
            _selectedRuntimeProfileId.value = savedId
            _runtimeResult.value = RuntimeExecutionResult.Idle
            if (openRuntimeAfter) {
                _selectedTab.value = ArmVirtTab.RUNTIME
            }
            _snackbarMessage.value = "Saved VM profile \"${draft.name.trim()}\""
        }
    }

    fun duplicateProfile(profile: VmProfileEntity) {
        viewModelScope.launch {
            repository.duplicateProfile(profile)
            _snackbarMessage.value = "Duplicated \"${profile.name}\""
        }
    }

    fun deleteProfile(profile: VmProfileEntity) {
        viewModelScope.launch {
            repository.deleteProfile(profile.id)
            if (_editorDraft.value?.id == profile.id) {
                _editorDraft.value = null
            }
            if (_selectedRuntimeProfileId.value == profile.id) {
                _selectedRuntimeProfileId.value = null
            }
            _snackbarMessage.value = "Deleted \"${profile.name}\""
        }
    }

    fun openProfileInRuntime(profileId: Long) {
        _selectedRuntimeProfileId.value = profileId
        _runtimeResult.value = RuntimeExecutionResult.Idle
        _selectedTab.value = ArmVirtTab.RUNTIME
    }

    fun selectRuntimeProfile(profileId: Long) {
        _selectedRuntimeProfileId.value = profileId
        _runtimeResult.value = RuntimeExecutionResult.Idle
    }

    fun importImage(uri: Uri, role: ImageRole) {
        viewModelScope.launch {
            val finalized = repository.importAndInspectImage(
                uri = uri,
                role = role,
                onInserted = { id ->
                    _inspectionProgress.update { it + (id to 0f) }
                },
                onProgress = { id, progress ->
                    _inspectionProgress.update { it + (id to progress) }
                }
            )
            _inspectionProgress.update { it - finalized.id }
            _snackbarMessage.value = "${finalized.displayName}: ${finalized.detectedFormat.label}"
        }
    }

    fun changeImageRole(image: DiskImageEntity, newRole: ImageRole) {
        viewModelScope.launch {
            _inspectionProgress.update { it + (image.id to 0f) }
            repository.updateImageRoleAndReinspect(image, newRole) { id, progress ->
                _inspectionProgress.update { it + (id to progress) }
            }
            _inspectionProgress.update { it - image.id }
        }
    }

    fun checkImageHealth(image: DiskImageEntity) {
        viewModelScope.launch {
            val ok = repository.verifyUriHealth(image)
            _snackbarMessage.value = if (ok) {
                "Verified SAF read access for ${image.displayName}"
            } else {
                "URI permission expired for ${image.displayName}"
            }
        }
    }

    fun assignImageToProfile(image: DiskImageEntity, profile: VmProfileEntity) {
        viewModelScope.launch {
            val updated = when (image.role) {
                ImageRole.KERNEL, ImageRole.FIRMWARE -> profile.copy(kernelImageId = image.id)
                ImageRole.INITRD -> profile.copy(initrdImageId = image.id)
                ImageRole.ROOTFS -> profile.copy(rootfsImageId = image.id)
            }
            repository.saveProfile(updated)
            _snackbarMessage.value = "Assigned ${image.displayName} (${image.role.shortLabel}) to ${profile.name}"
        }
    }

    fun deleteImage(image: DiskImageEntity) {
        viewModelScope.launch {
            repository.deleteImage(image.id)
            _snackbarMessage.value = "Removed ${image.displayName}"
        }
    }

    fun invokeRuntimeAdapter(profile: VmProfileEntity) {
        val currentImages = images.value.associateBy { it.id }
        viewModelScope.launch {
            _runtimeResult.value = RuntimeExecutionResult.Running
            val result = runtimeAdapter.attemptLaunch(
                profile = profile,
                probe = _probeState.value,
                kernel = profile.kernelImageId?.let { currentImages[it] },
                initrd = profile.initrdImageId?.let { currentImages[it] },
                rootfs = profile.rootfsImageId?.let { currentImages[it] }
            )
            _runtimeResult.value = result
        }
    }

    fun sendConsoleCommand(command: String) {
        if (command.isBlank()) return
        viewModelScope.launch {
            val sent = runtimeAdapter.sendConsoleInput(command)
            if (!sent) {
                _snackbarMessage.value = "No active QEMU process connected to serial stdin."
            }
        }
    }

    fun stopRunningVm() {
        runtimeAdapter.stopActiveProcess()
        _snackbarMessage.value = "Stopped active QEMU process."
    }

    override fun onCleared() {
        super.onCleared()
        runtimeAdapter.stopActiveProcess()
    }

    fun notifyUser(message: String) {
        _snackbarMessage.value = message
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    class Factory(
        private val probeEngine: HostProbeEngine,
        private val repository: ArmVirtRepository,
        private val runtimeAdapter: HybridRuntimeAdapter
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ArmVirtViewModel(probeEngine, repository, runtimeAdapter) as T
        }
    }
}
