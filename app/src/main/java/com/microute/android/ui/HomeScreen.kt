package com.microute.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.microute.android.model.CapturePresets
import com.microute.android.model.InputMicDevice
import com.microute.android.model.PresetRoute
import com.microute.android.model.RouteStatus
import com.microute.android.model.ShizukuState
import com.microute.android.routing.InputDeviceCatalog

@Composable
fun HomeScreen(
    state: MicRouteUiState,
    onSelectDevice: (InputMicDevice) -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit,
    onLaunchBgmi: () -> Unit,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "MicRoute",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Input mic selector · Output stays on system default",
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Connected inputs (${state.connectedInputs.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        if (state.connectedInputs.isEmpty()) {
            item {
                DarkRoundedCard {
                    Text(
                        text = "No supported input devices detected.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onApply,
                    enabled = state.canApply,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                ) {
                    Text("Apply", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onReset,
                    enabled = state.canReset,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (state.canReset) {
                            MaterialTheme.colorScheme.outline
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        },
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    ),
                    contentPadding = PaddingValues(vertical = 14.dp),
                ) {
                    Text("Reset")
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onLaunchBgmi,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                contentPadding = PaddingValues(vertical = 13.dp),
            ) {
                Text("Launch BGMI", color = MaterialTheme.colorScheme.onSurface)
            }
            if (!state.launchMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = state.launchMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
fun DarkRoundedCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    textColor: Color,
    borderColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ShizukuStatusCard(
    shizukuState: ShizukuState,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
) {
    val (title, badge, detail, actionLabel, onAction) = when (shizukuState) {
        ShizukuState.NotInstalled -> ShizukuCardModel(
            "Shizuku",
            "Not installed",
            "Install Shizuku to run audio-routing calls without root.",
            "Recheck",
            onRefresh,
        )
        ShizukuState.NotRunning -> ShizukuCardModel(
            "Shizuku",
            "Not running",
            "Start Shizuku via Wireless debugging, then return here.",
            "Recheck",
            onRefresh,
        )
        is ShizukuState.Unsupported -> ShizukuCardModel(
            "Shizuku",
            "Unsupported",
            shizukuState.reason,
            "Recheck",
            onRefresh,
        )
        is ShizukuState.PermissionDenied -> ShizukuCardModel(
            "Shizuku",
            "Permission denied",
            if (shizukuState.shouldShowRationale) {
                "Permission is used strictly to set or clear preferred capture devices."
            } else {
                "Grant Shizuku permission to apply or reset the preferred microphone."
            },
            "Grant permission",
            onRequestPermission,
        )
        ShizukuState.Ready -> ShizukuCardModel(
            "Shizuku",
            "Ready",
            "One-shot helper runs only during Apply, Reset, Refresh, or Diagnostics.",
            null,
            null,
        )
    }

    val isReady = shizukuState == ShizukuState.Ready
    DarkRoundedCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            StatusPill(
                text = badge,
                containerColor = if (isReady) MicRoutePalette.VerifiedBg else MicRoutePalette.AccentRedDim,
                textColor = if (isReady) MicRoutePalette.VerifiedText else MaterialTheme.colorScheme.error,
                borderColor = if (isReady) MicRoutePalette.VerifiedBorder else MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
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

@Composable
private fun RouteStatusCard(
    status: RouteStatus,
    presets: List<PresetRoute>,
    lastReadError: String?,
) {
    val model = when (status) {
        RouteStatus.Idle -> StatusBadgeModel(
            badge = "Idle",
            body = "No change applied yet in this session. Tap Refresh to inspect current presets.",
            bg = MaterialTheme.colorScheme.surfaceVariant,
            fg = MaterialTheme.colorScheme.onSurfaceVariant,
            border = MaterialTheme.colorScheme.outline,
        )
        RouteStatus.Applying -> StatusBadgeModel(
            badge = "Applying…",
            body = "Setting preferred capture presets and checking active recordings.",
            bg = MaterialTheme.colorScheme.surfaceVariant,
            fg = MaterialTheme.colorScheme.onSurface,
            border = MaterialTheme.colorScheme.outline,
        )
        RouteStatus.Resetting -> StatusBadgeModel(
            badge = "Resetting…",
            body = "Clearing preferred capture presets back to system default.",
            bg = MaterialTheme.colorScheme.surfaceVariant,
            fg = MaterialTheme.colorScheme.onSurface,
            border = MaterialTheme.colorScheme.outline,
        )
        is RouteStatus.Verified -> StatusBadgeModel(
            badge = "Verified",
            body = "Confirmed ${status.deviceLabel} on active recording: ${status.checkedApp} (${status.source}).",
            bg = MicRoutePalette.VerifiedBg,
            fg = MicRoutePalette.VerifiedText,
            border = MicRoutePalette.VerifiedBorder,
        )
        is RouteStatus.RequestedUnverified -> StatusBadgeModel(
            badge = "Requested (unverified)",
            body = "Requested ${status.deviceLabel}. ${status.detail}",
            bg = MicRoutePalette.WarnBg,
            fg = MicRoutePalette.WarnText,
            border = MicRoutePalette.WarnBorder,
        )
        is RouteStatus.ResetComplete -> StatusBadgeModel(
            badge = "Reset",
            body = "Cleared MIC, VOICE_COMMUNICATION, and VOICE_RECOGNITION back to system default.",
            bg = MaterialTheme.colorScheme.surfaceVariant,
            fg = MaterialTheme.colorScheme.onSurface,
            border = MaterialTheme.colorScheme.outline,
        )
        is RouteStatus.PermissionDenied -> StatusBadgeModel(
            badge = "Permission denied",
            body = status.message,
            bg = MicRoutePalette.AccentRedDim,
            fg = MaterialTheme.colorScheme.error,
            border = MaterialTheme.colorScheme.primary,
        )
        is RouteStatus.Unsupported -> StatusBadgeModel(
            badge = "Unsupported",
            body = status.message,
            bg = MicRoutePalette.AccentRedDim,
            fg = MaterialTheme.colorScheme.error,
            border = MaterialTheme.colorScheme.primary,
        )
        is RouteStatus.Failed -> StatusBadgeModel(
            badge = "Failed",
            body = status.message,
            bg = MicRoutePalette.AccentRedDim,
            fg = MaterialTheme.colorScheme.error,
            border = MaterialTheme.colorScheme.primary,
        )
    }

    DarkRoundedCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Route status",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            StatusPill(
                text = model.badge,
                containerColor = model.bg,
                textColor = model.fg,
                borderColor = model.border,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = model.body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (presets.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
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
            width = if (selected) 1.5.dp else 1.dp,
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
                colors = RadioButtonDefaults.colors(
                    selectedColor = MaterialTheme.colorScheme.primary,
                ),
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

private data class ShizukuCardModel(
    val title: String,
    val badge: String,
    val detail: String,
    val actionLabel: String?,
    val onAction: (() -> Unit)?,
)

private data class StatusBadgeModel(
    val badge: String,
    val body: String,
    val bg: Color,
    val fg: Color,
    val border: Color,
)
