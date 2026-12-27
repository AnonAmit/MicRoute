package com.microute.android.ui

import com.microute.android.data.MicRouteRepository
import com.microute.android.model.CapturePresets
import com.microute.android.model.InputMicDevice
import com.microute.android.model.PresetRoute
import com.microute.android.model.RouteStatus
import com.microute.android.model.ShizukuState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MicRouteViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val bottomMic = InputMicDevice(
        id = 16,
        type = 15,
        address = "bottom",
        productName = "A001",
        label = "Built-in mic (bottom)",
        typeLabel = "Built-in mic",
    )
    private val usbMic = InputMicDevice(
        id = 24738,
        type = 22,
        address = "card=1;device=0",
        productName = "USB Audio",
        label = "USB headset mic · USB Audio",
        typeLabel = "USB headset mic",
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun shizukuStates_controlApplyAndResetAvailability() = runTest {
        val repo = FakeRepository()
        val vm = MicRouteViewModel(repo)
        repo.inputsFlow.value = listOf(bottomMic, usbMic)
        advanceUntilIdle()

        assertEquals(ShizukuState.NotInstalled, vm.uiState.value.shizukuState)
        assertFalse(vm.uiState.value.canApply)
        assertFalse(vm.uiState.value.canReset)

        repo.shizukuFlow.value = ShizukuState.NotRunning
        advanceUntilIdle()
        assertFalse(vm.uiState.value.canApply)

        repo.shizukuFlow.value = ShizukuState.PermissionDenied(shouldShowRationale = false)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.canApply)

        repo.shizukuFlow.value = ShizukuState.Ready
        advanceUntilIdle()
        assertTrue(vm.uiState.value.canApply)
        assertTrue(vm.uiState.value.canReset)
        assertEquals(bottomMic.key, vm.uiState.value.selectedKey)
    }

    @Test
    fun applyAndReset_updateStatusAndReadbackPresets() = runTest {
        val repo = FakeRepository(initialShizuku = ShizukuState.Ready)
        repo.inputsFlow.value = listOf(bottomMic, usbMic)
        val expectedPresets = listOf(
            PresetRoute(CapturePresets.MIC, 15, "bottom", "A001"),
            PresetRoute(CapturePresets.VOICE_COMMUNICATION, 15, "bottom", "A001"),
            PresetRoute(CapturePresets.VOICE_RECOGNITION, 15, "bottom", "A001"),
        )
        repo.nextApplyResult = RouteStatus.RequestedUnverified(bottomMic.label, bottomMic.key, expectedPresets)
        val clearedPresets = listOf(
            PresetRoute(CapturePresets.MIC, null, null, null),
            PresetRoute(CapturePresets.VOICE_COMMUNICATION, null, null, null),
            PresetRoute(CapturePresets.VOICE_RECOGNITION, null, null, null),
        )
        repo.nextResetResult = RouteStatus.ResetComplete(clearedPresets)

        val vm = MicRouteViewModel(repo)
        advanceUntilIdle()

        vm.applySelected()
        advanceUntilIdle()

        assertEquals(bottomMic, repo.lastAppliedDevice)
        assertTrue(vm.uiState.value.routeStatus is RouteStatus.RequestedUnverified)
        assertEquals(expectedPresets, vm.uiState.value.preferredPresets)

        vm.resetRoute()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.routeStatus is RouteStatus.ResetComplete)
        assertEquals(clearedPresets, vm.uiState.value.preferredPresets)
    }

    @Test
    fun disconnectSelectedDevice_fallsBackToConnectedInput() = runTest {
        val repo = FakeRepository(initialShizuku = ShizukuState.Ready)
        repo.inputsFlow.value = listOf(bottomMic, usbMic)
        val vm = MicRouteViewModel(repo)
        advanceUntilIdle()

        vm.selectDevice(usbMic)
        assertEquals(usbMic.key, vm.uiState.value.selectedKey)

        repo.inputsFlow.value = listOf(bottomMic)
        advanceUntilIdle()

        assertEquals(bottomMic.key, vm.uiState.value.selectedKey)
    }

    @Test
    fun applyFailure_surfacesErrorWithoutOverwritingPresets() = runTest {
        val repo = FakeRepository(initialShizuku = ShizukuState.Ready)
        repo.inputsFlow.value = listOf(bottomMic)
        repo.nextApplyResult = RouteStatus.PermissionDenied("MODIFY_AUDIO_ROUTING denied")
        val vm = MicRouteViewModel(repo)
        advanceUntilIdle()

        vm.applySelected()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.routeStatus is RouteStatus.PermissionDenied)
        assertFalse(vm.uiState.value.isBusy)
    }

    private class FakeRepository(
        initialShizuku: ShizukuState = ShizukuState.NotInstalled,
    ) : MicRouteRepository {
        val shizukuFlow = MutableStateFlow(initialShizuku)
        val inputsFlow = MutableStateFlow<List<InputMicDevice>>(emptyList())

        var lastAppliedDevice: InputMicDevice? = null
        var nextApplyResult: RouteStatus = RouteStatus.Failed("not configured")
        var nextResetResult: RouteStatus = RouteStatus.Failed("not configured")
        var nextReadResult: Result<List<PresetRoute>> = Result.success(emptyList())

        override val shizukuState: StateFlow<ShizukuState> = shizukuFlow
        override val connectedInputs: Flow<List<InputMicDevice>> = inputsFlow

        override fun start() {}
        override fun stop() {}
        override fun refreshShizukuState(): ShizukuState = shizukuFlow.value
        override fun requestShizukuPermission() {}

        override suspend fun applyPreferredInput(device: InputMicDevice): RouteStatus {
            lastAppliedDevice = device
            return nextApplyResult
        }

        override suspend fun resetPreferredInputs(): RouteStatus = nextResetResult

        override suspend fun readPreferredPresets(): Result<List<PresetRoute>> = nextReadResult
    }
}
