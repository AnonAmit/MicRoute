package com.microute.android.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.microute.android.audio.MicTestEngine
import com.microute.android.data.MicRoutePrefs
import com.microute.android.data.MicRouteRepository
import com.microute.android.diagnostics.DiagnosticsFormatter
import com.microute.android.model.AppTab
import com.microute.android.model.CapturePresets
import com.microute.android.model.DiagnosticsSnapshot
import com.microute.android.model.InputMicDevice
import com.microute.android.model.MicDeviceKey
import com.microute.android.model.MicTestPhase
import com.microute.android.model.MicTestUiState
import com.microute.android.model.PresetRoute
import com.microute.android.model.RouteStatus
import com.microute.android.model.ShizukuState
import com.microute.android.routing.BtAddressMatcher
import com.microute.android.routing.InputDeviceCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MicRouteUiState(
    val activeTab: AppTab = AppTab.HOME,
    val shizukuState: ShizukuState = ShizukuState.NotInstalled,
    val shizukuInstalled: Boolean = false,
    val connectedInputs: List<InputMicDevice> = emptyList(),
    val selectedKey: MicDeviceKey? = null,
    val outputLabel: String = "System default",
    val enabledPresets: Set<Int> = CapturePresets.DEFAULT_ENABLED,
    val routeStatus: RouteStatus = RouteStatus.Idle,
    val preferredPresets: List<PresetRoute> = emptyList(),
    val rebootReminderMicLabel: String? = null,
    val feedbackMessage: String? = null,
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
    private val prefs: MicRoutePrefs? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MicRouteUiState(
            shizukuState = repository.shizukuState.value,
            shizukuInstalled = repository.isShizukuInstalled(),
            selectedKey = prefs?.getLastSelectedKey(),
            outputLabel = repository.getPrimaryOutputLabel(),
            enabledPresets = prefs?.getEnabledPresets() ?: CapturePresets.DEFAULT_ENABLED,
        ),
    )
    val uiState: StateFlow<MicRouteUiState> = _uiState.asStateFlow()

    private var baseConnectedInputs: List<InputMicDevice> = emptyList()
    private var btSplitCandidates: List<InputMicDevice> = emptyList()
    private var didInitialAutoCheck = false

    init {
        repository.start()

        viewModelScope.launch {
            repository.shizukuState.collect { shizuku ->
                _uiState.update {
                    it.copy(
                        shizukuState = shizuku,
                        shizukuInstalled = shizuku != ShizukuState.NotInstalled && repository.isShizukuInstalled(),
                    )
                }
                if (shizuku == ShizukuState.Ready) {
                    refreshBtSplitCandidates()
                    if (!didInitialAutoCheck) {
                        didInitialAutoCheck = true
                        autoCheckPresetsOnOpen()
                    }
                } else {
                    btSplitCandidates = emptyList()
                    publishMergedInputs()
                }
            }
        }

        viewModelScope.launch {
            repository.connectedInputs.collect { devices ->
                baseConnectedInputs = devices
                _uiState.update { it.copy(outputLabel = repository.getPrimaryOutputLabel()) }
                publishMergedInputs()
                if (_uiState.value.shizukuState == ShizukuState.Ready) {
                    refreshBtSplitCandidates()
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
        val state = repository.refreshShizukuState()
        _uiState.update {
            it.copy(
                shizukuInstalled = repository.isShizukuInstalled(),
                outputLabel = repository.getPrimaryOutputLabel(),
            )
        }
        micTestEngine?.setPermissionState(recordAudioGranted)
        if (state == ShizukuState.Ready) {
            refreshBtSplitCandidates()
        }
    }

    fun onPause() {
        micTestEngine?.stop()
    }

    fun selectTab(tab: AppTab) {
        val prev = _uiState.value.activeTab
        if (prev == AppTab.MIC_TEST && tab != AppTab.MIC_TEST) {
            micTestEngine?.stopAndClear(resetConsent = false)
        }
        _uiState.update { it.copy(activeTab = tab, launchMessage = null) }
        if (tab == AppTab.DIAGNOSTICS && _uiState.value.diagnostics.capturedAtIso.isEmpty()) {
            captureDiagnostics()
        }
    }

    fun selectDevice(device: InputMicDevice) {
        val friendly = InputDeviceCatalog.buildFriendlyLabel(device.type, device.address, device.productName)
        prefs?.saveLastSelected(device.key, friendly, device.requiresBtSplit)
        _uiState.update { it.copy(selectedKey = device.key, launchMessage = null) }
    }

    fun togglePreset(presetId: Int) {
        val current = _uiState.value.enabledPresets.toMutableSet()
        if (presetId in current) {
            // Keep at least one preset enabled so Apply always does something meaningful.
            if (current.size <= 1) return
            current.remove(presetId)
        } else {
            current.add(presetId)
        }
        val next = current.toSet()
        prefs?.saveEnabledPresets(next)
        _uiState.update { it.copy(enabledPresets = next) }
    }

    fun requestShizukuPermission() {
        repository.requestShizukuPermission()
    }

    fun consumeFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    fun refreshStatus() {
        val state = repository.refreshShizukuState()
        _uiState.update {
            it.copy(
                shizukuInstalled = repository.isShizukuInstalled(),
                outputLabel = repository.getPrimaryOutputLabel(),
            )
        }
        if (state != ShizukuState.Ready || _uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, lastReadError = null, launchMessage = null) }
            btSplitCandidates = repository.readBtSplitCandidates()
            publishMergedInputs()
            val queryPresets = _uiState.value.enabledPresets.toIntArray()
            val result = repository.readPreferredPresets(queryPresets)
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
                        val allEmpty = presets.isNotEmpty() && presets.none { it.isSet }
                        val reminder = if (allEmpty && prefs?.isRouteExpectedActive() == true) {
                            prefs.getLastSelectedLabel() ?: "your last mic"
                        } else {
                            null
                        }
                        current.copy(
                            isBusy = false,
                            preferredPresets = presets,
                            routeStatus = refreshedStatus,
                            rebootReminderMicLabel = reminder,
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
                it.copy(routeStatus = RouteStatus.Failed("No connected mic selected."))
            }
            return
        }
        if (_uiState.value.isBusy) return

        val presetIds = _uiState.value.enabledPresets.toSortedSet().toIntArray()
        val friendly = InputDeviceCatalog.buildFriendlyLabel(device.type, device.address, device.productName)
        val useBtSplit = device.requiresBtSplit ||
            (device.type == InputDeviceCatalog.TYPE_BLUETOOTH_SCO &&
                _uiState.value.outputLabel.contains("headphones", ignoreCase = true))

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    routeStatus = RouteStatus.Applying,
                    lastReadError = null,
                    launchMessage = null,
                    rebootReminderMicLabel = null,
                )
            }
            val result = repository.applyPreferredInput(device, presetIds)
            val succeeded = result is RouteStatus.Verified || result is RouteStatus.RequestedUnverified
            if (succeeded) {
                prefs?.saveLastSelected(device.key, friendly, useBtSplit)
                prefs?.setRouteExpectedActive(true)
                prefs?.setBtSplitActive(useBtSplit)
            }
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
                    feedbackMessage = if (succeeded) "Switched to $friendly" else null,
                )
            }
        }
    }

    fun resetRoute() {
        if (_uiState.value.isBusy) return

        val stopBt = prefs?.isBtSplitActive() == true
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    routeStatus = RouteStatus.Resetting,
                    lastReadError = null,
                    launchMessage = null,
                    rebootReminderMicLabel = null,
                )
            }
            val result = repository.resetPreferredInputs(
                presetIds = CapturePresets.ALL_ARRAY,
                stopBtSplit = stopBt,
            )
            if (result is RouteStatus.ResetComplete) {
                prefs?.setRouteExpectedActive(false)
                prefs?.setBtSplitActive(false)
            }
            _uiState.update { current ->
                val presets = (result as? RouteStatus.ResetComplete)?.presets
                    ?: current.preferredPresets
                current.copy(
                    isBusy = false,
                    routeStatus = result,
                    preferredPresets = presets,
                    feedbackMessage = if (result is RouteStatus.ResetComplete) "Back to default mic" else null,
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
                val safeAddr = if (it.type == InputDeviceCatalog.TYPE_BLUETOOTH_SCO && !BtAddressMatcher.isRedacted(it.address)) {
                    "XX:XX:XX:XX:" + it.address.takeLast(5)
                } else {
                    it.address.ifBlank { "default" }
                }
                "${InputDeviceCatalog.buildFriendlyLabel(it.type, it.address, it.productName)} (type=${it.type}, addr=$safeAddr)"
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

    private fun refreshBtSplitCandidates() {
        viewModelScope.launch {
            btSplitCandidates = repository.readBtSplitCandidates()
            publishMergedInputs()
        }
    }

    private fun autoCheckPresetsOnOpen() {
        viewModelScope.launch {
            val result = repository.readPreferredPresets(_uiState.value.enabledPresets.toIntArray())
            val presets = result.getOrNull() ?: return@launch
            val allEmpty = presets.isNotEmpty() && presets.none { it.isSet }
            val reminder = if (allEmpty && prefs?.isRouteExpectedActive() == true) {
                prefs.getLastSelectedLabel() ?: "your last mic"
            } else {
                null
            }
            _uiState.update {
                it.copy(
                    preferredPresets = presets,
                    rebootReminderMicLabel = reminder,
                )
            }
        }
    }

    private fun publishMergedInputs() {
        val merged = buildList {
            addAll(baseConnectedInputs)
            for (bt in btSplitCandidates) {
                val alreadyListed = baseConnectedInputs.any { existing ->
                    existing.type == InputDeviceCatalog.TYPE_BLUETOOTH_SCO &&
                        BtAddressMatcher.matches(existing.address, bt.address)
                }
                if (!alreadyListed) add(bt)
            }
        }
        _uiState.update { current ->
            current.copy(
                connectedInputs = merged,
                selectedKey = InputDeviceCatalog.pickDefaultSelection(
                    devices = merged,
                    previousKey = current.selectedKey,
                ),
            )
        }
    }

    private fun maybePromoteFromMicTest(
        currentStatus: RouteStatus,
        micState: MicTestUiState,
    ): RouteStatus {
        val isCapturing = micState.phase == MicTestPhase.MONITORING ||
            micState.phase == MicTestPhase.RECORDING
        if (!isCapturing) return currentStatus
        val routedKey = micState.routedDeviceKey ?: return currentStatus
        if (currentStatus is RouteStatus.RequestedUnverified) {
            val keyMatches = routedKey == currentStatus.key ||
                ((routedKey.type == InputDeviceCatalog.TYPE_BLUETOOTH_SCO ||
                    routedKey.type == InputDeviceCatalog.TYPE_BLE_HEADSET) &&
                    routedKey.type == currentStatus.key.type &&
                    BtAddressMatcher.matches(currentStatus.key.address, routedKey.address))
            if (keyMatches) {
                return RouteStatus.Verified(
                    deviceLabel = currentStatus.deviceLabel,
                    key = currentStatus.key,
                    checkedApp = "com.microute.android (Mic Test)",
                    source = "MIC",
                    presets = currentStatus.presets,
                )
            }
        }
        return currentStatus
    }

    class Factory(
        private val repository: MicRouteRepository,
        private val micTestEngine: MicTestEngine,
        private val prefs: MicRoutePrefs,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(MicRouteViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return MicRouteViewModel(repository, micTestEngine, prefs) as T
        }
    }
}
