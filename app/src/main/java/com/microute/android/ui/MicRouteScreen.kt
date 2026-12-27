package com.microute.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.microute.android.model.CapturePresets
import com.microute.android.model.InputMicDevice
import com.microute.android.model.PresetRoute
import com.microute.android.model.RouteStatus
import com.microute.android.model.ShizukuState
import com.microute.android.routing.InputDeviceCatalog

@Composable
fun MicRouteScreen(
    state: MicRouteUiState,
    onSelectDevice: (InputMicDevice) -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        color = MaterialTheme.colorScheme.background,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "MicRoute",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Phase 1 core · Output stays on system default",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = onRefresh,
                        enabled = !state.isBusy,
                    ) {
                        Text("Refresh")
                    }
                }
            }

            if (state.isBusy) {
                item {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            item {
                ShizukuStatusCard(
                    shizukuState = state.shizukuState,
                    onRequestPermission = onRequestPermission,
                    onRefresh = onRefresh,
                )
            }

            item {
                RouteStatusCard(
                    status = state.routeStatus,
                    presets = state.preferredPresets,
                    lastReadError = state.lastReadError,
                )
            }

            item {
                Text(
                    text = "Connected inputs (${state.connectedInputs.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            if (state.connectedInputs.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                    ) {
                        Text(
                            text = "No supported input devices detected.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                items(
                    items = state.connectedInputs,
                    key = { "${it.type}:${it.address}:${it.id}" },
                ) { device ->
                    InputDeviceRow(
                        device = device,
                        selected = device.key == state.selectedKey,
                        onSelect = { onSelectDevice(device) },
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = onApply,
                        enabled = state.canApply,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Apply")
                    }
                    OutlinedButton(
                        onClick = onReset,
                        enabled = state.canReset,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Reset")
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun ShizukuStatusCard(
    shizukuState: ShizukuState,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
) {
    val (title, detail, actionLabel, onAction) = when (shizukuState) {
        ShizukuState.NotInstalled -> Quad(
            "Shizuku: Not installed",
            "Install Shizuku to run privileged audio-routing calls without root.",
            "Recheck",
            onRefresh,
        )
        ShizukuState.NotRunning -> Quad(
            "Shizuku: Not running",
            "Start Shizuku via Wireless debugging, then return here.",
            "Recheck",
            onRefresh,
        )
        is ShizukuState.Unsupported -> Quad(
            "Shizuku: Unsupported",
            shizukuState.reason,
            "Recheck",
            onRefresh,
        )
        is ShizukuState.PermissionDenied -> Quad(
            "Shizuku: Permission denied",
            if (shizukuState.shouldShowRationale) {
                "MicRoute needs Shizuku permission solely to set preferred capture devices."
            } else {
                "Grant Shizuku permission to apply or reset the preferred microphone."
            },
            "Grant permission",
            onRequestPermission,
        )
        ShizukuState.Ready -> Quad(
            "Shizuku: Ready",
            "Short-lived routing helper runs only during Apply/Reset/Refresh, then exits.",
            null,
            null,
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (shizukuState == ShizukuState.Ready) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun RouteStatusCard(
    status: RouteStatus,
    presets: List<PresetRoute>,
    lastReadError: String?,
) {
    val (heading, body) = when (status) {
        RouteStatus.Idle -> "Status: Idle" to
            "No routing change requested in this session. Tap Refresh (with Shizuku ready) to inspect current presets."
        RouteStatus.Applying -> "Status: Applying…" to
            "Setting preferred capture preset via Shizuku UserService."
        RouteStatus.Resetting -> "Status: Resetting…" to
            "Clearing preferred capture presets via Shizuku UserService."
        is RouteStatus.RequestedUnverified -> "Status: Requested (unverified)" to
            "Requested ${status.deviceLabel} for MIC, VOICE_COMMUNICATION, and VOICE_RECOGNITION. Preset readback matched; active recording check is added in Phase 2."
        is RouteStatus.ResetComplete -> "Status: Reset complete" to
            "Cleared MIC, VOICE_COMMUNICATION, and VOICE_RECOGNITION preferred capture devices (system default restored)."
        is RouteStatus.PermissionDenied -> "Status: Permission denied" to status.message
        is RouteStatus.Unsupported -> "Status: Unsupported" to status.message
        is RouteStatus.Failed -> "Status: Failed" to status.message
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = heading,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (presets.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                presets.forEach { preset ->
                    val target = if (preset.isSet) {
                        val type = InputDeviceCatalog.typeLabel(preset.deviceType ?: 0)
                        val addr = preset.address?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                        "$type$addr"
                    } else {
                        "System default"
                    }
                    Text(
                        text = "${CapturePresets.label(preset.preset)}: $target",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (!lastReadError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Read error: $lastReadError",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun InputDeviceRow(
    device: InputMicDevice,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.surfaceVariant
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = selected,
                onClick = onSelect,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = device.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val addrDisplay = device.address.ifBlank { "default" }
                Text(
                    text = "${device.typeLabel} · id ${device.id} · addr $addrDisplay",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)
