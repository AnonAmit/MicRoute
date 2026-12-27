package com.microute.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
    onTogglePreset: (Int) -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit,
    onLaunchBgmi: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenShizukuDownload: () -> Unit,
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
                        text = "Pick your mic · Sound output: ${state.outputLabel}",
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
            if (state.shizukuState == ShizukuState.Ready) {
                CompactShizukuReadyCard()
            } else {
                GuidedShizukuSetupCard(
                    shizukuState = state.shizukuState,
                    shizukuInstalled = state.shizukuInstalled,
                    onRequestPermission = onRequestPermission,
                    onOpenShizuku = onOpenShizuku,
                    onOpenDeveloperOptions = onOpenDeveloperOptions,
                    onOpenShizukuDownload = onOpenShizukuDownload,
                    onRefresh = onRefresh,
                )
            }
        }

        if (!state.rebootReminderMicLabel.isNullOrBlank()) {
            item {
                DarkRoundedCard(
                    containerColor = MicRoutePalette.WarnBg,
                    borderColor = MicRoutePalette.WarnBorder,
                ) {
                    Text(
                        text = "Mic route cleared after restart",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MicRoutePalette.WarnText,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Android resets custom mic routing on reboot. Tap Apply to turn on ${state.rebootReminderMicLabel} again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MicRoutePalette.WarnText,
                    )
                }
            }
        }

        item {
            RouteStatusCard(
                status = state.routeStatus,
                presets = state.preferredPresets,
                outputLabel = state.outputLabel,
                enabledPresets = state.enabledPresets,
                lastReadError = state.lastReadError,
            )
        }

        item {
            Text(
                text = "Choose a microphone (${state.connectedInputs.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        if (state.connectedInputs.isEmpty()) {
            item {
                DarkRoundedCard {
                    Text(
                        text = "No microphones detected yet. Plug in a headset or tap Refresh.",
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
                val isSplitMode = device.requiresBtSplit ||
                    (device.type == InputDeviceCatalog.TYPE_BLUETOOTH_SCO &&
                        state.outputLabel.contains("headphones", ignoreCase = true))
                InputDeviceRow(
                    device = device,
                    isSplitMode = isSplitMode,
                    selected = device.key == state.selectedKey,
                    onSelect = { onSelectDevice(device) },
                )
            }
        }

        item {
            PresetSelectionCard(
                enabledPresets = state.enabledPresets,
                onTogglePreset = onTogglePreset,
            )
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
private fun CompactShizukuReadyCard() {
    DarkRoundedCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Shizuku",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Ready · Runs only when you tap Apply, Reset, or Check.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = "Ready",
                containerColor = MicRoutePalette.VerifiedBg,
                textColor = MicRoutePalette.VerifiedText,
                borderColor = MicRoutePalette.VerifiedBorder,
            )
        }
    }
}

@Composable
private fun GuidedShizukuSetupCard(
    shizukuState: ShizukuState,
    shizukuInstalled: Boolean,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenShizukuDownload: () -> Unit,
    onRefresh: () -> Unit,
) {
    val badge = when (shizukuState) {
        ShizukuState.NotInstalled -> "Not installed"
        ShizukuState.NotRunning -> "Not running"
        is ShizukuState.Unsupported -> "Unsupported"
        is ShizukuState.PermissionDenied -> "Permission denied"
        ShizukuState.Ready -> "Ready"
    }

    val isRunning = shizukuState is ShizukuState.PermissionDenied
    val unsupportedReason = (shizukuState as? ShizukuState.Unsupported)?.reason

    DarkRoundedCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Quick setup (no root)",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            StatusPill(
                text = badge,
                containerColor = MicRoutePalette.AccentRedDim,
                textColor = MaterialTheme.colorScheme.error,
                borderColor = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = unsupportedReason
                ?: "Follow these 3 steps once so MicRoute can change your mic without root.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))

        SetupStepRow(
            number = "1",
            title = "Install Shizuku",
            detail = if (shizukuInstalled) "Installed" else "Free helper app needed for no-root mic switching.",
            done = shizukuInstalled,
        ) {
            if (!shizukuInstalled) {
                OutlinedButton(
                    onClick = onOpenShizukuDownload,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Get Shizuku")
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        SetupStepRow(
            number = "2",
            title = "Start Shizuku",
            detail = if (isRunning) {
                "Running"
            } else {
                "Turn on Wireless debugging, then press Start inside Shizuku."
            },
            done = isRunning,
        ) {
            if (shizukuInstalled && !isRunning) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenDeveloperOptions,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Text("Dev options", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenShizuku,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Text("Open Shizuku", maxLines = 1)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        SetupStepRow(
            number = "3",
            title = "Allow MicRoute",
            detail = if (shizukuState is ShizukuState.PermissionDenied && shizukuState.shouldShowRationale) {
                "Used only when you tap Apply or Reset to switch the mic."
            } else {
                "Grant permission once so Apply and Reset work."
            },
            done = false,
        ) {
            if (shizukuState is ShizukuState.PermissionDenied) {
                Button(
                    onClick = onRequestPermission,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Grant permission")
                }
            } else {
                TextButton(onClick = onRefresh) {
                    Text("Recheck")
                }
            }
        }
    }
}

@Composable
private fun SetupStepRow(
    number: String,
    title: String,
    detail: String,
    done: Boolean,
    actions: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (done) MicRoutePalette.VerifiedBg else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                    1.dp,
                    if (done) MicRoutePalette.VerifiedBorder else MaterialTheme.colorScheme.outline,
                ),
            ) {
                Text(
                    text = if (done) "✓" else number,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (done) MicRoutePalette.VerifiedText else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.padding(start = 34.dp)) {
            actions()
        }
    }
}

@Composable
private fun RouteStatusCard(
    status: RouteStatus,
    presets: List<PresetRoute>,
    outputLabel: String,
    enabledPresets: Set<Int>,
    lastReadError: String?,
) {
    var showTechnical by rememberSaveable { mutableStateOf(false) }

    val model = when (status) {
        RouteStatus.Idle -> StatusBadgeModel(
            badge = "Idle",
            body = "Pick a mic below and tap Apply. Your sound keeps playing through $outputLabel.",
            bg = MaterialTheme.colorScheme.surfaceVariant,
            fg = MaterialTheme.colorScheme.onSurfaceVariant,
            border = MaterialTheme.colorScheme.outline,
        )
        RouteStatus.Applying -> StatusBadgeModel(
            badge = "Applying…",
            body = "Switching your preferred mic and checking active recordings.",
            bg = MaterialTheme.colorScheme.surfaceVariant,
            fg = MaterialTheme.colorScheme.onSurface,
            border = MaterialTheme.colorScheme.outline,
        )
        RouteStatus.Resetting -> StatusBadgeModel(
            badge = "Resetting…",
            body = "Returning all mic settings back to Android's default.",
            bg = MaterialTheme.colorScheme.surfaceVariant,
            fg = MaterialTheme.colorScheme.onSurface,
            border = MaterialTheme.colorScheme.outline,
        )
        is RouteStatus.Verified -> StatusBadgeModel(
            badge = "Verified",
            body = "Confirmed ${status.deviceLabel} is actively used by ${status.checkedApp} (${CapturePresets.friendlyLabel(presetIdFromName(status.source))}).",
            bg = MicRoutePalette.VerifiedBg,
            fg = MicRoutePalette.VerifiedText,
            border = MicRoutePalette.VerifiedBorder,
        )
        is RouteStatus.RequestedUnverified -> StatusBadgeModel(
            badge = "Requested (unverified)",
            body = "Switched to ${status.deviceLabel}. ${status.detail}",
            bg = MicRoutePalette.WarnBg,
            fg = MicRoutePalette.WarnText,
            border = MicRoutePalette.WarnBorder,
        )
        is RouteStatus.ResetComplete -> StatusBadgeModel(
            badge = "Reset",
            body = "Back to Android's default microphone for all app groups.",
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
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Sound output: $outputLabel",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (presets.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val activeGroups = enabledPresets
                    .sorted()
                    .joinToString(", ") { CapturePresets.friendlyLabel(it) }
                Text(
                    text = "Applies to: $activeGroups",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { showTechnical = !showTechnical },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(if (showTechnical) "Hide details" else "Details")
                }
            }
            if (showTechnical) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetSelectionCard(
    enabledPresets: Set<Int>,
    onTogglePreset: (Int) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val summary = enabledPresets
        .sorted()
        .joinToString(", ") { CapturePresets.friendlyLabel(it) }

    DarkRoundedCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Which apps?",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = { expanded = !expanded },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(if (expanded) "Done" else "Change")
            }
        }
        if (expanded) {
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CapturePresets.OPTIONS.forEach { option ->
                    val selected = option.id in enabledPresets
                    FilterChip(
                        selected = selected,
                        onClick = { onTogglePreset(option.id) },
                        label = { Text(option.title) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MicRoutePalette.AccentRedDim,
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = CapturePresets.OPTIONS
                    .filter { it.id in enabledPresets }
                    .joinToString(" · ") { "${it.title}: ${it.subtitle}" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Keep at least one selected. Tap Apply after changing.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun InputDeviceRow(
    device: InputMicDevice,
    isSplitMode: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val friendlyTitle = InputDeviceCatalog.buildFriendlyLabel(
        type = device.type,
        address = device.address,
        productName = device.productName,
    )
    val helperText = device.helperNote.ifBlank {
        InputDeviceCatalog.buildHelperNote(
            type = device.type,
            address = device.address,
            requiresBtSplit = isSplitMode,
        )
    }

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
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = friendlyTitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (isSplitMode) {
                        Spacer(modifier = Modifier.width(6.dp))
                        StatusPill(
                            text = "Split mode",
                            containerColor = MicRoutePalette.WarnBg,
                            textColor = MicRoutePalette.WarnText,
                            borderColor = MicRoutePalette.WarnBorder,
                        )
                    }
                }
                Text(
                    text = helperText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun presetIdFromName(source: String): Int = when {
    source.contains("VOICE_COMMUNICATION", ignoreCase = true) -> CapturePresets.VOICE_COMMUNICATION
    source.contains("VOICE_RECOGNITION", ignoreCase = true) -> CapturePresets.VOICE_RECOGNITION
    source.contains("CAMCORDER", ignoreCase = true) -> CapturePresets.CAMCORDER
    source.contains("UNPROCESSED", ignoreCase = true) -> CapturePresets.UNPROCESSED
    source.contains("DEFAULT", ignoreCase = true) -> CapturePresets.DEFAULT
    else -> CapturePresets.MIC
}

private data class StatusBadgeModel(
    val badge: String,
    val body: String,
    val bg: Color,
    val fg: Color,
    val border: Color,
)
