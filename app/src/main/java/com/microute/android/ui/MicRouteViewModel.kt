package com.microute.android.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.microute.android.audio.MicTestEngine
import com.microute.android.data.MicRouteRepository
import com.microute.android.diagnostics.DiagnosticsFormatter
import com.microute.android.model.AppTab
import com.microute.android.model.DiagnosticsSnapshot
import com.microute.android.model.InputMicDevice
import com.microute.android.model.MicDeviceKey
import com.microute.android.model.MicTestPhase
import com.microute.android.model.MicTestUiState
import com.microute.android.model.PresetRoute
import com.microute.android.model.RouteStatus
import com.microute.android.model.ShizukuState
import com.microute.android.routing.InputDeviceCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MicRouteUiState(
    val activeTab: AppTab = AppTab.HOME,
    val shizukuState: ShizukuState = ShizukuState.NotInstalled,
    val connectedInputs: List<InputMicDevice> = emptyList(),
    val selectedKey: MicDeviceKey? = null,
    val routeStatus: RouteStatus = RouteStatus.Idle,
    val preferredPresets: List<PresetRoute> = emptyList(),
    val lastReadError: String? = null,
    val isBusy: Boolean = false,
    val isCapturingDiagnostics: Boolean = false,
    val diagnostics: DiagnosticsSnapshot = DiagnosticsSnapshot(),
    val micTest: MicTestUiState = MicTestUiState(),
    val launchMessage: String? = null,
) {
    val selectedDevice: InputMicDevice?
        get() = connectedInputs.firstOrNull { it.key == selectedKey }

    val canApply: Boolean
        get() = shizukuState == ShizukuState.Ready && selectedDevice != null && !isBusy

    val canReset: Boolean
        get() = shizukuState == ShizukuState.Ready && !isBusy
}

class MicRouteViewModel(
    private val repository: MicRouteRepository,
    private val micTestEngine: MicTestEngine? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MicRouteUiState(shizukuState = repository.shizukuState.value),
    )
    val uiState: StateFlow<MicRouteUiState> = _uiState.asStateFlow()

    init {
        repository.start()

        viewModelScope.launch {
            repository.shizukuState.collect { shizuku ->
                _uiState.update { it.copy(shizukuState = shizuku) }
            }
        }

        viewModelScope.launch {
            repository.connectedInputs.collect { devices ->
                _uiState.update { current ->
                    current.copy(
                        connectedInputs = devices,
                        selectedKey = InputDeviceCatalog.pickDefaultSelection(
                            devices = devices,
                            previousKey = current.selectedKey,
                        ),
                    )
                }
            }
        }

        if (micTestEngine != null) {
            viewModelScope.launch {
                micTestEngine.state.collect { micState ->
                    _uiState.update { current ->
                        val updatedStatus = maybePromoteFromMicTest(
                            currentStatus = current.routeStatus,
                            micState = micState,
                        )
                        current.copy(
                            micTest = micState,
                            routeStatus = updatedStatus,
                        )
                    }
                }
            }
        }
    }

    override fun onCleared() {
        micTestEngine?.dispose()
        repository.stop()
        super.onCleared()
    }

    fun onResume(recordAudioGranted: Boolean) {
        repository.refreshShizukuState()
        micTestEngine?.setPermissionState(recordAudioGranted)
    }

    fun onPause() {
        micTestEngine?.stop()
    }

    fun selectTab(tab: AppTab) {
        val prev = _uiState.value.activeTab
        if (prev == AppTab.MIC_TEST && tab != AppTab.MIC_TEST) {
            // Spec rule: release the mic when leaving the Mic Test screen.
            micTestEngine?.stopAndClear(resetConsent = false)
        }
        _uiState.update { it.copy(activeTab = tab, launchMessage = null) }
        if (tab == AppTab.DIAGNOSTICS && _uiState.value.diagnostics.capturedAtIso.isEmpty()) {
            captureDiagnostics()
        }
    }

    fun selectDevice(device: InputMicDevice) {
        _uiState.update { it.copy(selectedKey = device.key, launchMessage = null) }
    }

    fun requestShizukuPermission() {
        repository.requestShizukuPermission()
    }

    fun refreshStatus() {
        val state = repository.refreshShizukuState()
        if (state != ShizukuState.Ready || _uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, lastReadError = null, launchMessage = null) }
            val result = repository.readPreferredPresets()
            val nextPresets = result.getOrNull()
            val currentStatus = _uiState.value.routeStatus
            val refreshedStatus = if (nextPresets != null && currentStatus is RouteStatus.RequestedUnverified) {
                repository.verifyActiveRoute(
                    deviceLabel = currentStatus.deviceLabel,
                    targetKey = currentStatus.key,
                    presets = nextPresets,
                )
            } else {
                currentStatus
            }
            _uiState.update { current ->
                result.fold(
                    onSuccess = { presets ->
                        current.copy(
                            isBusy = false,
                            preferredPresets = presets,
                            routeStatus = refreshedStatus,
                            lastReadError = null,
                        )
                    },
                    onFailure = { error ->
                        current.copy(
                            isBusy = false,
                            lastReadError = error.message ?: "Failed to read preferred presets.",
                        )
                    },
                )
            }
        }
    }

    fun applySelected() {
        val device = _uiState.value.selectedDevice ?: run {
            _uiState.update {
                it.copy(routeStatus = RouteStatus.Failed("No connected input selected."))
            }
            return
        }
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    routeStatus = RouteStatus.Applying,
                    lastReadError = null,
                    launchMessage = null,
                )
            }
            val result = repository.applyPreferredInput(device)
            _uiState.update { current ->
                val presets = when (result) {
                    is RouteStatus.Verified -> result.presets
                    is RouteStatus.RequestedUnverified -> result.presets
                    else -> current.preferredPresets
                }
                current.copy(
                    isBusy = false,
                    routeStatus = result,
                    preferredPresets = presets,
                )
            }
        }
    }

    fun resetRoute() {
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    routeStatus = RouteStatus.Resetting,
                    lastReadError = null,
                    launchMessage = null,
                )
            }
            val result = repository.resetPreferredInputs()
            _uiState.update { current ->
                val presets = (result as? RouteStatus.ResetComplete)?.presets
                    ?: current.preferredPresets
                current.copy(
                    isBusy = false,
                    routeStatus = result,
                    preferredPresets = presets,
                )
            }
        }
    }

    fun setLaunchMessage(message: String?) {
        _uiState.update { it.copy(launchMessage = message) }
    }

    // Mic test controls
    fun onRecordPermissionResult(granted: Boolean) {
        micTestEngine?.setPermissionState(granted)
    }

    fun setMicTestConsent(accepted: Boolean) {
        micTestEngine?.setConsentAccepted(accepted)
    }

    fun startMicMonitor() {
        micTestEngine?.startMonitoring()
    }

    fun startMicRecord() {
        micTestEngine?.startRecording()
    }

    fun playMicRecording() {
        micTestEngine?.playRecording()
    }

    fun stopMicTest() {
        micTestEngine?.stop()
    }

    fun clearMicRecording() {
        micTestEngine?.stopAndClear(resetConsent = false)
    }

    fun releaseMic() {
        micTestEngine?.stopAndClear(resetConsent = false)
    }

    // Diagnostics
    fun captureDiagnostics() {
        if (_uiState.value.isCapturingDiagnostics) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCapturingDiagnostics = true) }
            val current = _uiState.value
            val requested = current.selectedDevice?.let {
                "${it.label} (type=${it.type}, addr=${it.address.ifBlank { "default" }})"
            } ?: "None"
            val errors = buildList {
                current.lastReadError?.takeIf { it.isNotBlank() }?.let(::add)
                val statusErr = when (val s = current.routeStatus) {
                    is RouteStatus.Failed -> s.message
                    is RouteStatus.PermissionDenied -> s.message
                    is RouteStatus.Unsupported -> s.message
                    else -> null
                }
                if (statusErr != null) add(statusErr)
                current.micTest.errorMessage?.takeIf { it.isNotBlank() }?.let(::add)
            }
            val snap = repository.captureDiagnostics(
                requestedRoute = requested,
                currentStatus = current.routeStatus,
                cachedPresets = current.preferredPresets,
                recordAudioGranted = current.micTest.hasRecordPermission,
                extraErrors = errors,
            )
            _uiState.update {
                it.copy(
                    isCapturingDiagnostics = false,
                    diagnostics = snap,
                    preferredPresets = snap.preferredPresets.ifEmpty { it.preferredPresets },
                )
            }
        }
    }

    fun formatDiagnosticsText(): String = DiagnosticsFormatter.toPlainText(_uiState.value.diagnostics)

    fun formatDiagnosticsJson(): String = DiagnosticsFormatter.toJson(_uiState.value.diagnostics)

    private fun maybePromoteFromMicTest(
        currentStatus: RouteStatus,
        micState: MicTestUiState,
    ): RouteStatus {
        val isCapturing = micState.phase == MicTestPhase.MONITORING ||
            micState.phase == MicTestPhase.RECORDING
        if (!isCapturing) return currentStatus
        val routedKey = micState.routedDeviceKey ?: return currentStatus
        if (currentStatus is RouteStatus.RequestedUnverified && routedKey == currentStatus.key) {
            return RouteStatus.Verified(
                deviceLabel = currentStatus.deviceLabel,
                key = currentStatus.key,
                checkedApp = "com.microute.android (Mic Test)",
                source = "MIC",
                presets = currentStatus.presets,
            )
        }
        return currentStatus
    }

    class Factory(
        private val repository: MicRouteRepository,
        private val micTestEngine: MicTestEngine,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(MicRouteViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return MicRouteViewModel(repository, micTestEngine) as T
        }
    }
}
