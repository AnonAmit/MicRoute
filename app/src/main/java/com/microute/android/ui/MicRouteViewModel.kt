package com.microute.android.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.microute.android.data.MicRouteRepository
import com.microute.android.model.InputMicDevice
import com.microute.android.model.MicDeviceKey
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
    val shizukuState: ShizukuState = ShizukuState.NotInstalled,
    val connectedInputs: List<InputMicDevice> = emptyList(),
    val selectedKey: MicDeviceKey? = null,
    val routeStatus: RouteStatus = RouteStatus.Idle,
    val preferredPresets: List<PresetRoute> = emptyList(),
    val lastReadError: String? = null,
    val isBusy: Boolean = false,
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
    }

    override fun onCleared() {
        repository.stop()
        super.onCleared()
    }

    fun onResume() {
        repository.refreshShizukuState()
    }

    fun selectDevice(device: InputMicDevice) {
        _uiState.update { it.copy(selectedKey = device.key) }
    }

    fun requestShizukuPermission() {
        repository.requestShizukuPermission()
    }

    fun refreshStatus() {
        val state = repository.refreshShizukuState()
        if (state != ShizukuState.Ready || _uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, lastReadError = null) }
            val result = repository.readPreferredPresets()
            _uiState.update { current ->
                result.fold(
                    onSuccess = { presets ->
                        current.copy(
                            isBusy = false,
                            preferredPresets = presets,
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
                )
            }
            val result = repository.applyPreferredInput(device)
            _uiState.update { current ->
                val presets = (result as? RouteStatus.RequestedUnverified)?.presets
                    ?: current.preferredPresets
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

    class Factory(
        private val repository: MicRouteRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(MicRouteViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return MicRouteViewModel(repository) as T
        }
    }
}
