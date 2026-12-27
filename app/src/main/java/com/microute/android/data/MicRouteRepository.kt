package com.microute.android.data

import android.os.Build
import com.microute.android.diagnostics.DumpsysExcerpts
import com.microute.android.model.ActiveRecordingInfo
import com.microute.android.model.CapturePresets
import com.microute.android.model.DiagnosticsSnapshot
import com.microute.android.model.InputMicDevice
import com.microute.android.model.MicDeviceKey
import com.microute.android.model.PresetRoute
import com.microute.android.model.RouteStatus
import com.microute.android.model.ShizukuState
import com.microute.android.routing.ActiveRecordingParser
import com.microute.android.routing.InputDeviceCatalog
import com.microute.android.service.MicRouteUserService
import com.microute.android.shizuku.ShizukuClient
import com.microute.android.shizuku.ShizukuProcessClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant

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
    suspend fun verifyActiveRoute(
        deviceLabel: String,
        targetKey: MicDeviceKey,
        presets: List<PresetRoute>,
    ): RouteStatus
    suspend fun captureDiagnostics(
        requestedRoute: String,
        currentStatus: RouteStatus,
        cachedPresets: List<PresetRoute>,
        recordAudioGranted: Boolean,
        extraErrors: List<String>,
    ): DiagnosticsSnapshot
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
                verifyActiveRoute(
                    deviceLabel = device.label,
                    targetKey = device.key,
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
            verifyActiveRoute(
                deviceLabel = device.label,
                targetKey = device.key,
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

    override suspend fun verifyActiveRoute(
        deviceLabel: String,
        targetKey: MicDeviceKey,
        presets: List<PresetRoute>,
    ): RouteStatus {
        val audioRes = processClient.captureDumpsys("audio")
        val policyRes = processClient.captureDumpsys("media.audio_policy")
        val audioText = audioRes.getOrNull().orEmpty()
        val policyText = policyRes.getOrNull().orEmpty()

        val recordings = if (audioText.isNotBlank() && policyText.isNotBlank()) {
            ActiveRecordingParser.parseActiveRecordings(audioText, policyText)
        } else {
            emptyList()
        }
        val matched = ActiveRecordingParser.findMatchingRecording(recordings, targetKey)
        if (matched != null) {
            return RouteStatus.Verified(
                deviceLabel = deviceLabel,
                key = targetKey,
                checkedApp = matched.packageName,
                source = matched.source,
                presets = presets,
            )
        }

        val detail = when {
            audioRes.isFailure || policyRes.isFailure ->
                "Preset readback matched; could not inspect active recordings via dumpsys."
            recordings.isEmpty() ->
                "Preset readback matched; no active recording running to verify."
            else -> {
                val other = recordings.first()
                "Active recording (${other.packageName}) reported ${other.deviceTypeName} @:${other.deviceAddress}."
            }
        }
        return RouteStatus.RequestedUnverified(
            deviceLabel = deviceLabel,
            key = targetKey,
            presets = presets,
            detail = detail,
        )
    }

    override suspend fun captureDiagnostics(
        requestedRoute: String,
        currentStatus: RouteStatus,
        cachedPresets: List<PresetRoute>,
        recordAudioGranted: Boolean,
        extraErrors: List<String>,
    ): DiagnosticsSnapshot {
        val shizukuNow = shizukuClient.refreshState()
        val sysState = inputDeviceSource.readSystemAudioState()
        val endpoints = inputDeviceSource.readAllEndpoints()
        val errors = extraErrors.toMutableList()

        var presets = cachedPresets
        var recordings: List<ActiveRecordingInfo> = emptyList()
        var audioExcerpt = ""
        var policyExcerpt = ""
        var flingerExcerpt = ""

        if (shizukuNow == ShizukuState.Ready) {
            readPreferredPresets().fold(
                onSuccess = { presets = it },
                onFailure = { errors.add("Preset readback failed: ${it.message}") },
            )
            val audioDump = processClient.captureDumpsys("audio")
            val policyDump = processClient.captureDumpsys("media.audio_policy")
            val flingerDump = processClient.captureDumpsys("media.audio_flinger")

            val rawAudio = audioDump.getOrElse {
                errors.add("dumpsys audio failed: ${it.message}")
                ""
            }
            val rawPolicy = policyDump.getOrElse {
                errors.add("dumpsys media.audio_policy failed: ${it.message}")
                ""
            }
            val rawFlinger = flingerDump.getOrElse {
                errors.add("dumpsys media.audio_flinger failed: ${it.message}")
                ""
            }

            if (rawAudio.isNotBlank() && rawPolicy.isNotBlank()) {
                recordings = ActiveRecordingParser.parseActiveRecordings(rawAudio, rawPolicy)
            }
            audioExcerpt = DumpsysExcerpts.extractAudio(rawAudio)
            policyExcerpt = DumpsysExcerpts.extractAudioPolicy(rawPolicy)
            flingerExcerpt = DumpsysExcerpts.extractAudioFlinger(rawFlinger)
        }

        val actualRoute = when {
            recordings.isNotEmpty() -> {
                val primary = recordings.firstOrNull { it.packageName == "com.pubg.imobile" }
                    ?: recordings.first()
                val addr = primary.deviceAddress.ifBlank { "default" }
                "${primary.deviceTypeName} @:$addr (${primary.packageName}, ${primary.source})"
            }
            currentStatus is RouteStatus.Verified ->
                "${currentStatus.deviceLabel} (${currentStatus.checkedApp}, ${currentStatus.source})"
            else -> "No active recording detected"
        }

        val shizukuStatusLabel = when (shizukuNow) {
            ShizukuState.NotInstalled -> "Not installed"
            ShizukuState.NotRunning -> "Not running"
            is ShizukuState.Unsupported -> "Unsupported (${shizukuNow.reason})"
            is ShizukuState.PermissionDenied -> "Permission denied"
            ShizukuState.Ready -> "Ready"
        }

        return DiagnosticsSnapshot(
            capturedAtIso = Instant.now().toString(),
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            device = Build.DEVICE,
            androidRelease = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            buildDisplay = Build.DISPLAY,
            shizukuStatus = shizukuStatusLabel,
            shizukuVersion = shizukuClient.getShizukuVersionLabel(),
            recordAudioGranted = recordAudioGranted,
            audioMode = sysState.audioMode,
            micMuted = sysState.micMuted,
            communicationDevice = sysState.communicationDevice,
            requestedRoute = requestedRoute,
            actualRoute = actualRoute,
            activeRecordings = recordings,
            devices = endpoints,
            preferredPresets = presets,
            errors = errors,
            dumpsysAudioExcerpt = audioExcerpt,
            dumpsysAudioPolicyExcerpt = policyExcerpt,
            dumpsysAudioFlingerExcerpt = flingerExcerpt,
        )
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
