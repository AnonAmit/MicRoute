package com.microute.android.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.microute.android.MainActivity
import com.microute.android.data.AndroidInputDeviceSource
import com.microute.android.data.DefaultMicRouteRepository
import com.microute.android.data.MicRoutePrefs
import com.microute.android.model.CapturePresets
import com.microute.android.model.InputMicDevice
import com.microute.android.model.RouteStatus
import com.microute.android.model.ShizukuState
import com.microute.android.routing.InputDeviceCatalog
import com.microute.android.shizuku.ShizukuClient
import com.microute.android.shizuku.ShizukuProcessClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * One-tap Quick Settings tile for toggling the user's saved mic route or resetting
 * back to system default — no persistent background service runs during gameplay.
 */
class MicRouteTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val appContext = applicationContext
        val shizuku = ShizukuClient(appContext)
        val state = shizuku.refreshState()
        if (state != ShizukuState.Ready) {
            updateTile(
                state = Tile.STATE_UNAVAILABLE,
                subtitle = when (state) {
                    ShizukuState.NotInstalled -> "Install Shizuku"
                    ShizukuState.NotRunning -> "Start Shizuku"
                    is ShizukuState.PermissionDenied -> "Grant access"
                    is ShizukuState.Unsupported -> "Unsupported"
                    ShizukuState.Ready -> "Ready"
                },
            )
            openMainActivity()
            return
        }

        val prefs = MicRoutePrefs(appContext)
        val inputSource = AndroidInputDeviceSource(appContext)
        val repo = DefaultMicRouteRepository(
            shizukuClient = shizuku,
            inputDeviceSource = inputSource,
            processClient = ShizukuProcessClient(appContext),
        )
        val enabledPresets = prefs.getEnabledPresets().toIntArray()
        val isActive = prefs.isRouteExpectedActive()

        updateTile(state = Tile.STATE_UNAVAILABLE, subtitle = if (isActive) "Resetting…" else "Applying…")

        scope.launch {
            if (isActive) {
                val res = repo.resetPreferredInputs(
                    presetIds = CapturePresets.ALL_ARRAY,
                    stopBtSplit = prefs.isBtSplitActive(),
                )
                if (res is RouteStatus.ResetComplete) {
                    prefs.setRouteExpectedActive(false)
                    prefs.setBtSplitActive(false)
                    updateTile(state = Tile.STATE_INACTIVE, subtitle = "Default mic")
                } else {
                    updateTile(state = Tile.STATE_ACTIVE, subtitle = "Reset failed")
                }
            } else {
                val savedKey = prefs.getLastSelectedKey()
                val targetDevice = if (savedKey != null && prefs.isLastBtSplit()) {
                    InputMicDevice(
                        id = 0,
                        type = savedKey.type,
                        address = savedKey.address,
                        productName = "",
                        label = prefs.getLastSelectedLabel() ?: "Earbuds mic",
                        typeLabel = InputDeviceCatalog.typeLabel(savedKey.type),
                        requiresBtSplit = true,
                    )
                } else {
                    val connected = inputSource.readConnectedInputs()
                    connected.firstOrNull { it.key == savedKey }
                        ?: connected.firstOrNull {
                            it.type == InputDeviceCatalog.TYPE_BUILTIN_MIC && it.address == "bottom"
                        }
                        ?: connected.firstOrNull()
                }
                if (targetDevice == null) {
                    updateTile(state = Tile.STATE_INACTIVE, subtitle = "No mic found")
                    return@launch
                }
                val res = repo.applyPreferredInput(targetDevice, enabledPresets)
                when (res) {
                    is RouteStatus.Verified,
                    is RouteStatus.RequestedUnverified,
                    -> {
                        val friendly = InputDeviceCatalog.buildFriendlyLabel(
                            targetDevice.type,
                            targetDevice.address,
                            targetDevice.productName,
                        )
                        prefs.saveLastSelected(targetDevice.key, friendly, targetDevice.requiresBtSplit)
                        prefs.setRouteExpectedActive(true)
                        prefs.setBtSplitActive(targetDevice.requiresBtSplit)
                        updateTile(state = Tile.STATE_ACTIVE, subtitle = shortLabel(friendly))
                    }
                    else -> {
                        updateTile(state = Tile.STATE_INACTIVE, subtitle = "Tap to retry")
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun refreshTile() {
        val prefs = MicRoutePrefs(applicationContext)
        val shizukuState = ShizukuClient(applicationContext).refreshState()
        when {
            shizukuState == ShizukuState.NotInstalled ->
                updateTile(Tile.STATE_UNAVAILABLE, "Install Shizuku")
            shizukuState == ShizukuState.NotRunning ->
                updateTile(Tile.STATE_UNAVAILABLE, "Start Shizuku")
            shizukuState is ShizukuState.PermissionDenied ->
                updateTile(Tile.STATE_UNAVAILABLE, "Grant access")
            prefs.isRouteExpectedActive() -> {
                val label = prefs.getLastSelectedLabel() ?: "Custom mic"
                updateTile(Tile.STATE_ACTIVE, shortLabel(label))
            }
            else -> updateTile(Tile.STATE_INACTIVE, "Default mic")
        }
    }

    private fun updateTile(state: Int, subtitle: String) {
        val tile = qsTile ?: return
        tile.label = "MicRoute"
        tile.subtitle = subtitle
        tile.state = state
        tile.updateTile()
    }

    private fun shortLabel(label: String): String =
        if (label.length <= 18) label else label.take(17) + "…"

    // API 34+ uses PendingIntent; Intent overload is kept strictly for minSdk 31-33.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
