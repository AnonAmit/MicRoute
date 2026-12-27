package com.microute.android.ui

import com.microute.android.data.MicRouteRepository
import com.microute.android.model.AppTab
import com.microute.android.model.CapturePresets
import com.microute.android.model.DiagnosticsSnapshot
import com.microute.android.model.InputMicDevice
import com.microute.android.model.MicDeviceKey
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    fun applyAndReset_updateStatusPresetsAndFeedback() = runTest {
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
        assertNotNull(vm.uiState.value.feedbackMessage)
        vm.consumeFeedback()
        assertNull(vm.uiState.value.feedbackMessage)

        vm.resetRoute()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.routeStatus is RouteStatus.ResetComplete)
        assertEquals(clearedPresets, vm.uiState.value.preferredPresets)
        assertEquals("Back to default mic", vm.uiState.value.feedbackMessage)
    }

    @Test
    fun applyVerified_preservesCheckedAppNameAndPresets() = runTest {
        val repo = FakeRepository(initialShizuku = ShizukuState.Ready)
        repo.inputsFlow.value = listOf(bottomMic)
        val expectedPresets = listOf(
            PresetRoute(CapturePresets.MIC, 15, "bottom", "A001"),
            PresetRoute(CapturePresets.VOICE_COMMUNICATION, 15, "bottom", "A001"),
            PresetRoute(CapturePresets.VOICE_RECOGNITION, 15, "bottom", "A001"),
        )
        repo.nextApplyResult = RouteStatus.Verified(
            deviceLabel = bottomMic.label,
            key = bottomMic.key,
            checkedApp = "com.pubg.imobile",
            source = "MIC",
            presets = expectedPresets,
        )

        val vm = MicRouteViewModel(repo)
        advanceUntilIdle()
        vm.applySelected()
        advanceUntilIdle()

        val status = vm.uiState.value.routeStatus as RouteStatus.Verified
        assertEquals("com.pubg.imobile", status.checkedApp)
        assertEquals("MIC", status.source)
    }

    @Test
    fun togglePreset_keepsAtLeastOnePresetAndPassesSelectedIdsToApply() = runTest {
        val repo = FakeRepository(initialShizuku = ShizukuState.Ready)
        repo.inputsFlow.value = listOf(bottomMic)
        repo.nextApplyResult = RouteStatus.ResetComplete(emptyList())
        val vm = MicRouteViewModel(repo)
        advanceUntilIdle()

        vm.togglePreset(CapturePresets.CAMCORDER)
        assertTrue(CapturePresets.CAMCORDER in vm.uiState.value.enabledPresets)

        vm.togglePreset(CapturePresets.VOICE_RECOGNITION)
        vm.togglePreset(CapturePresets.VOICE_COMMUNICATION)
        vm.togglePreset(CapturePresets.CAMCORDER)
        assertEquals(setOf(CapturePresets.MIC), vm.uiState.value.enabledPresets)

        // Removing the last remaining preset must be ignored.
        vm.togglePreset(CapturePresets.MIC)
        assertEquals(setOf(CapturePresets.MIC), vm.uiState.value.enabledPresets)

        vm.applySelected()
        advanceUntilIdle()
        assertEquals(listOf(CapturePresets.MIC), repo.lastAppliedPresets?.toList())
    }

    @Test
    fun btSplitCandidates_mergeAndDeduplicateRedactedBtAddress() = runTest {
        val repo = FakeRepository(initialShizuku = ShizukuState.Ready)
        val btRedacted = InputMicDevice(
            id = 40,
            type = 7,
            address = "XX:XX:XX:XX:C5:89",
            productName = "CMF Buds 2a",
            label = "Bluetooth SCO mic · CMF Buds 2a",
            typeLabel = "Bluetooth SCO mic",
        )
        val btSplit = InputMicDevice(
            id = 0,
            type = 7,
            address = "AA:BB:CC:DD:C5:89",
            productName = "CMF Buds 2a",
            label = "Earbuds mic · CMF Buds 2a",
            typeLabel = "Bluetooth SCO mic",
            requiresBtSplit = true,
        )
        repo.btSplitCandidates = listOf(btSplit)
        repo.inputsFlow.value = listOf(bottomMic, usbMic)

        val vm = MicRouteViewModel(repo)
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.connectedInputs.size)
        assertTrue(vm.uiState.value.connectedInputs.any { it.requiresBtSplit })

        // Once the same earbuds appear natively (with redacted MAC), avoid duplicate rows.
        repo.inputsFlow.value = listOf(bottomMic, usbMic, btRedacted)
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.connectedInputs.size)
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
    fun selectDiagnosticsTab_triggersInitialCaptureAndExportWorks() = runTest {
        val repo = FakeRepository(initialShizuku = ShizukuState.Ready)
        repo.nextDiagnostics = DiagnosticsSnapshot(
            capturedAtIso = "2026-12-28T01:00:00Z",
            manufacturer = "Nothing",
            model = "A001",
            sdkInt = 36,
        )
        val vm = MicRouteViewModel(repo)
        advanceUntilIdle()

        vm.selectTab(AppTab.DIAGNOSTICS)
        advanceUntilIdle()

        assertEquals(AppTab.DIAGNOSTICS, vm.uiState.value.activeTab)
        assertEquals("A001", vm.uiState.value.diagnostics.model)
        assertTrue(vm.formatDiagnosticsText().contains("Nothing A001"))
        assertTrue(vm.formatDiagnosticsJson().contains("\"sdkInt\": 36"))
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
        assertNull(vm.uiState.value.feedbackMessage)
    }

    private class FakeRepository(
        initialShizuku: ShizukuState = ShizukuState.NotInstalled,
    ) : MicRouteRepository {
        val shizukuFlow = MutableStateFlow(initialShizuku)
        val inputsFlow = MutableStateFlow<List<InputMicDevice>>(emptyList())

        var installed: Boolean = initialShizuku != ShizukuState.NotInstalled
        var outputLabel: String = "USB headphones"
        var btSplitCandidates: List<InputMicDevice> = emptyList()
        var lastAppliedDevice: InputMicDevice? = null
        var lastAppliedPresets: IntArray? = null
        var nextApplyResult: RouteStatus = RouteStatus.Failed("not configured")
        var nextResetResult: RouteStatus = RouteStatus.Failed("not configured")
        var nextReadResult: Result<List<PresetRoute>> = Result.success(emptyList())
        var nextDiagnostics: DiagnosticsSnapshot = DiagnosticsSnapshot()

        override val shizukuState: StateFlow<ShizukuState> = shizukuFlow
        override val connectedInputs: Flow<List<InputMicDevice>> = inputsFlow

        override fun start() {}
        override fun stop() {}
        override fun refreshShizukuState(): ShizukuState = shizukuFlow.value
        override fun requestShizukuPermission() {}
        override fun isShizukuInstalled(): Boolean = installed
        override fun getPrimaryOutputLabel(): String = outputLabel
        override suspend fun readBtSplitCandidates(): List<InputMicDevice> = btSplitCandidates

        override suspend fun applyPreferredInput(
            device: InputMicDevice,
            presetIds: IntArray,
        ): RouteStatus {
            lastAppliedDevice = device
            lastAppliedPresets = presetIds
            return nextApplyResult
        }

        override suspend fun resetPreferredInputs(
            presetIds: IntArray,
            stopBtSplit: Boolean,
        ): RouteStatus = nextResetResult

        override suspend fun readPreferredPresets(presetIds: IntArray): Result<List<PresetRoute>> = nextReadResult

        override suspend fun verifyActiveRoute(
            deviceLabel: String,
            targetKey: MicDeviceKey,
            presets: List<PresetRoute>,
        ): RouteStatus = RouteStatus.RequestedUnverified(deviceLabel, targetKey, presets)

        override suspend fun captureDiagnostics(
            requestedRoute: String,
            currentStatus: RouteStatus,
            cachedPresets: List<PresetRoute>,
            recordAudioGranted: Boolean,
            extraErrors: List<String>,
        ): DiagnosticsSnapshot = nextDiagnostics
    }
}
