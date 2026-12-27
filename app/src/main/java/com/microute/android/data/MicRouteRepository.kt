package com.microute.android.data

import com.microute.android.model.CapturePresets
import com.microute.android.model.InputMicDevice
import com.microute.android.model.PresetRoute
import com.microute.android.model.RouteStatus
import com.microute.android.model.ShizukuState
import com.microute.android.routing.InputDeviceCatalog
import com.microute.android.service.MicRouteUserService
import com.microute.android.shizuku.ShizukuClient
import com.microute.android.shizuku.ShizukuProcessClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface MicRouteRepository {
    val shizukuState: StateFlow<ShizukuState>
    val connectedInputs: Flow<List<InputMicDevice>>

    fun start()
    fun stop()
    fun refreshShizukuState(): ShizukuState
    fun requestShizukuPermission()
    suspend fun applyPreferredInput(device: InputMicDevice): RouteStatus
    suspend fun resetPreferredInputs(): RouteStatus
    suspend fun readPreferredPresets(): Result<List<PresetRoute>>
}

class DefaultMicRouteRepository(
    private val shizukuClient: ShizukuClient,
    private val inputDeviceSource: AndroidInputDeviceSource,
    private val processClient: ShizukuProcessClient,
) : MicRouteRepository {

    override val shizukuState: StateFlow<ShizukuState> = shizukuClient.state
    override val connectedInputs: Flow<List<InputMicDevice>> =
        inputDeviceSource.observeConnectedInputs()

    override fun start() {
        shizukuClient.registerListeners()
    }

    override fun stop() {
        shizukuClient.unregisterListeners()
    }

    override fun refreshShizukuState(): ShizukuState = shizukuClient.refreshState()

    override fun requestShizukuPermission() {
        shizukuClient.requestPermission()
    }

    override suspend fun applyPreferredInput(device: InputMicDevice): RouteStatus {
        val preflightError = checkReadyStatus()
        if (preflightError != null) return preflightError

        // Primary path: Shizuku newProcess + app_process running the Phase 0 MicRouteCli.
        // Avoids Shizuku 13.6.0's ServiceStarter crash (LoadedApk.makeApplicationInner NPE)
        // on Nothing OS 4.1 / Android 16 and ART hiddenapi blocks inside the app process.
        val cli = processClient.applyPreferredInput(device.type, device.address, CapturePresets.TARGET)
        if (cli.code == MicRouteUserService.AUDIO_SYSTEM_SUCCESS) {
            return if (InputDeviceCatalog.allPresetsMatch(cli.presets, device.key, CapturePresets.TARGET)) {
                RouteStatus.RequestedUnverified(
                    deviceLabel = device.label,
                    key = device.key,
                    presets = cli.presets,
                )
            } else {
                RouteStatus.Failed(
                    "Call returned 0, but preset readback did not match ${device.label}.",
                )
            }
        }
        if (cli.code != MicRouteUserService.ERR_UNSUPPORTED) {
            return mapCodeToStatus(cli.code, cli.error)
        }

        val call = shizukuClient.withUserService { service ->
            val rc = service.applyPreferredInput(device.type, device.address, CapturePresets.TARGET)
            val err = service.lastError.orEmpty()
            val rawReadback = if (rc == MicRouteUserService.AUDIO_SYSTEM_SUCCESS) {
                service.getPreferredPresets(CapturePresets.TARGET) ?: emptyArray()
            } else {
                emptyArray()
            }
            val readbackErr = if (rc == MicRouteUserService.AUDIO_SYSTEM_SUCCESS) {
                service.lastError.orEmpty()
            } else {
                ""
            }
            Triple(rc, err.ifBlank { readbackErr }, rawReadback)
        }

        val (rc, errMsg, rawReadback) = call.getOrElse { ex ->
            return mapThrowableToStatus(ex, cli.error)
        }
        if (rc != MicRouteUserService.AUDIO_SYSTEM_SUCCESS) {
            return mapCodeToStatus(rc, errMsg)
        }

        val presets = InputDeviceCatalog.parsePresetEntries(rawReadback)
        return if (InputDeviceCatalog.allPresetsMatch(presets, device.key, CapturePresets.TARGET)) {
            RouteStatus.RequestedUnverified(
                deviceLabel = device.label,
                key = device.key,
                presets = presets,
            )
        } else {
            val detail = if (errMsg.isNotBlank()) " ($errMsg)" else ""
            RouteStatus.Failed(
                "Call returned 0, but preset readback did not match ${device.label}$detail.",
            )
        }
    }

    override suspend fun resetPreferredInputs(): RouteStatus {
        val preflightError = checkReadyStatus()
        if (preflightError != null) return preflightError

        val cli = processClient.clearPreferredInputs(CapturePresets.TARGET)
        if (cli.code == MicRouteUserService.AUDIO_SYSTEM_SUCCESS) {
            return if (InputDeviceCatalog.allPresetsCleared(cli.presets, CapturePresets.TARGET)) {
                RouteStatus.ResetComplete(presets = cli.presets)
            } else {
                RouteStatus.Failed(
                    "Clear returned 0, but preset readback was not empty.",
                )
            }
        }
        if (cli.code != MicRouteUserService.ERR_UNSUPPORTED) {
            return mapCodeToStatus(cli.code, cli.error)
        }

        val call = shizukuClient.withUserService { service ->
            val rc = service.clearPreferredInputs(CapturePresets.TARGET)
            val err = service.lastError.orEmpty()
            val rawReadback = if (rc == MicRouteUserService.AUDIO_SYSTEM_SUCCESS) {
                service.getPreferredPresets(CapturePresets.TARGET) ?: emptyArray()
            } else {
                emptyArray()
            }
            val readbackErr = if (rc == MicRouteUserService.AUDIO_SYSTEM_SUCCESS) {
                service.lastError.orEmpty()
            } else {
                ""
            }
            Triple(rc, err.ifBlank { readbackErr }, rawReadback)
        }

        val (rc, errMsg, rawReadback) = call.getOrElse { ex ->
            return mapThrowableToStatus(ex, cli.error)
        }
        if (rc != MicRouteUserService.AUDIO_SYSTEM_SUCCESS) {
            return mapCodeToStatus(rc, errMsg)
        }

        val presets = InputDeviceCatalog.parsePresetEntries(rawReadback)
        return if (InputDeviceCatalog.allPresetsCleared(presets, CapturePresets.TARGET)) {
            RouteStatus.ResetComplete(presets = presets)
        } else {
            val detail = if (errMsg.isNotBlank()) " ($errMsg)" else ""
            RouteStatus.Failed(
                "Clear returned 0, but preset readback was not empty$detail.",
            )
        }
    }

    override suspend fun readPreferredPresets(): Result<List<PresetRoute>> {
        val cli = processClient.getPreferredPresets(CapturePresets.TARGET)
        if (cli.code == MicRouteUserService.AUDIO_SYSTEM_SUCCESS) {
            return Result.success(cli.presets)
        }
        if (cli.code != MicRouteUserService.ERR_UNSUPPORTED) {
            return Result.failure(IllegalStateException(cli.error))
        }

        val call = shizukuClient.withUserService { service ->
            val raw = service.getPreferredPresets(CapturePresets.TARGET) ?: emptyArray()
            val err = service.lastError.orEmpty()
            raw to err
        }
        return call.mapCatching { (raw, err) ->
            if (raw.isEmpty() && err.isNotBlank()) {
                throw IllegalStateException(err)
            }
            InputDeviceCatalog.parsePresetEntries(raw)
        }
    }

    private fun checkReadyStatus(): RouteStatus? = when (val s = shizukuClient.refreshState()) {
        ShizukuState.Ready -> null
        ShizukuState.NotInstalled -> RouteStatus.Unsupported("Shizuku is not installed.")
        ShizukuState.NotRunning -> RouteStatus.Unsupported("Shizuku is not running.")
        is ShizukuState.Unsupported -> RouteStatus.Unsupported(s.reason)
        is ShizukuState.PermissionDenied ->
            RouteStatus.PermissionDenied("Shizuku permission has not been granted.")
    }

    private fun mapCodeToStatus(code: Int, detail: String): RouteStatus {
        val suffix = if (detail.isNotBlank()) ": $detail" else " (code $code)"
        return when (code) {
            MicRouteUserService.ERR_PERMISSION_DENIED ->
                RouteStatus.PermissionDenied("MODIFY_AUDIO_ROUTING denied$suffix")
            MicRouteUserService.ERR_UNSUPPORTED ->
                RouteStatus.Unsupported("Capture-preset API unsupported$suffix")
            else ->
                RouteStatus.Failed("Routing call failed$suffix")
        }
    }

    private fun mapThrowableToStatus(throwable: Throwable, primaryError: String = ""): RouteStatus {
        val base = throwable.message ?: throwable.javaClass.simpleName
        val combined = if (primaryError.isNotBlank()) "$base (cli: $primaryError)" else base
        return when (throwable) {
            is SecurityException -> RouteStatus.PermissionDenied(combined)
            else -> RouteStatus.Failed(combined)
        }
    }
}
