package com.microute.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.microute.android.audio.MicTestEngine
import com.microute.android.model.InputMicDevice
import com.microute.android.model.MicTestPhase
import com.microute.android.model.MicTestUiState
import com.microute.android.routing.BtAddressMatcher
import com.microute.android.routing.InputDeviceCatalog
import java.util.Locale

@Composable
fun MicTestScreen(
    micState: MicTestUiState,
    selectedDevice: InputMicDevice?,
    onRequestRecordPermission: () -> Unit,
    onConsentChange: (Boolean) -> Unit,
    onStartMonitor: () -> Unit,
    onStartRecord: () -> Unit,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onLeaveScreen: () -> Unit,
) {
    DisposableEffect(Unit) {
        onDispose {
            onLeaveScreen()
        }
    }

    val isActive = micState.phase == MicTestPhase.MONITORING ||
        micState.phase == MicTestPhase.RECORDING ||
        micState.phase == MicTestPhase.PLAYING

    val selectedFriendlyLabel = selectedDevice?.let {
        InputDeviceCatalog.buildFriendlyLabel(it.type, it.address, it.productName)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Mic Test",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Tap Monitor, then lightly tap each mic to see which one spikes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (!micState.hasRecordPermission || !micState.consentAccepted) {
            item {
                DarkRoundedCard {
                    Text(
                        text = "Permission & Privacy",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Audio stays strictly in memory for up to 5 seconds so you can test your mic. Nothing is saved or uploaded, and the mic releases when you leave this tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onConsentChange(!micState.consentAccepted) },
                    ) {
                        Checkbox(
                            checked = micState.consentAccepted,
                            onCheckedChange = onConsentChange,
                        )
                        Text(
                            text = "Allow temporary in-memory mic test",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (!micState.hasRecordPermission) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onRequestRecordPermission,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Grant microphone permission")
                        }
                    }
                }
            }
        } else {
            item {
                DarkRoundedCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onConsentChange(false) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Private in-memory test",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Max 5s in RAM · Stops automatically when leaving this tab",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Checkbox(
                            checked = true,
                            onCheckedChange = onConsentChange,
                        )
                    }
                }
            }
        }

        item {
            val routedKey = micState.routedDeviceKey
            val matchesRequested = selectedDevice != null && routedKey != null && (
                routedKey == selectedDevice.key ||
                    ((routedKey.type == InputDeviceCatalog.TYPE_BLUETOOTH_SCO ||
                        routedKey.type == InputDeviceCatalog.TYPE_BLE_HEADSET) &&
                        routedKey.type == selectedDevice.type &&
                        BtAddressMatcher.matches(selectedDevice.address, routedKey.address))
                )
            val hasMismatch = selectedDevice != null && routedKey != null && !matchesRequested

            DarkRoundedCard(
                borderColor = when {
                    matchesRequested -> MicRoutePalette.VerifiedBorder
                    hasMismatch -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outline
                },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Active microphone",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    when {
                        matchesRequested -> StatusPill(
                            text = "Matches",
                            containerColor = MicRoutePalette.VerifiedBg,
                            textColor = MicRoutePalette.VerifiedText,
                            borderColor = MicRoutePalette.VerifiedBorder,
                        )
                        hasMismatch -> StatusPill(
                            text = "Different mic active",
                            containerColor = MicRoutePalette.AccentRedDim,
                            textColor = MaterialTheme.colorScheme.error,
                            borderColor = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = micState.routedDeviceLabel ?: "Tap Monitor or Record 5s to see which mic is listening",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (micState.routedDeviceLabel != null) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (selectedFriendlyLabel != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Selected on Home: $selectedFriendlyLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (micState.silenceWarning) {
            item {
                DarkRoundedCard(
                    containerColor = MicRoutePalette.WarnBg,
                    borderColor = MicRoutePalette.WarnBorder,
                ) {
                    Text(
                        text = "No sound detected",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MicRoutePalette.WarnText,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Silent for over 1.5s. Lightly tap each mic and check mute or your cable/earbuds connection.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MicRoutePalette.WarnText,
                    )
                }
            }
        }

        item {
            DarkRoundedCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Live level",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f dBFS", micState.peakDbfs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { micState.normalizedLevel },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Spacer(modifier = Modifier.height(14.dp))
                WaveformView(
                    samples = micState.waveformSamples,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp),
                )
                if (micState.phase == MicTestPhase.RECORDING) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = String.format(
                            Locale.US,
                            "Recording: %.1f / %.1f s (in memory)",
                            micState.recordingElapsedMs / 1000f,
                            MicTestEngine.MAX_RECORD_MS / 1000f,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else if (micState.phase == MicTestPhase.PLAYING) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { micState.playbackProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "Playing back your 5s clip…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (micState.hasRecording) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = String.format(
                            Locale.US,
                            "Clip ready in memory (%.1f s). Tap Play to listen.",
                            micState.recordedDurationMs / 1000f,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            val canCapture = micState.hasRecordPermission && micState.consentAccepted && !isActive
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onStartMonitor,
                        enabled = canCapture,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 13.dp),
                    ) {
                        Text("Monitor")
                    }
                    OutlinedButton(
                        onClick = onStartRecord,
                        enabled = canCapture,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = if (canCapture) 1f else 0.4f),
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        ),
                        contentPadding = PaddingValues(vertical = 13.dp),
                    ) {
                        Text("Record 5s")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val canPlay = micState.hasRecording && !isActive
                    val canClear = micState.hasRecording || micState.waveformSamples.isNotEmpty()
                    OutlinedButton(
                        onClick = onPlay,
                        enabled = canPlay,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = if (canPlay) 1f else 0.4f),
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        ),
                        contentPadding = PaddingValues(vertical = 13.dp),
                    ) {
                        Text("Play")
                    }
                    OutlinedButton(
                        onClick = onStop,
                        enabled = isActive,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = if (isActive) 1f else 0.4f),
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        ),
                        contentPadding = PaddingValues(vertical = 13.dp),
                    ) {
                        Text("Stop")
                    }
                    OutlinedButton(
                        onClick = onClear,
                        enabled = canClear,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = if (canClear) 1f else 0.4f),
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        ),
                        contentPadding = PaddingValues(vertical = 13.dp),
                    ) {
                        Text("Clear")
                    }
                }
            }
        }

        if (!micState.errorMessage.isNullOrBlank()) {
            item {
                DarkRoundedCard(
                    containerColor = MicRoutePalette.AccentRedDim,
                    borderColor = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = micState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun WaveformView(
    samples: List<Float>,
    modifier: Modifier = Modifier,
) {
    val barColor = MaterialTheme.colorScheme.primary
    val idleColor = MaterialTheme.colorScheme.outline
    Canvas(modifier = modifier) {
        val centerY = size.height / 2f
        val count = 64
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
        val padded = if (samples.size < count) {
            List(count - samples.size) { 0f } + samples
        } else {
            samples.takeLast(count)
        }
        padded.forEachIndexed { index, value ->
            val x = index * (barWidth + gap)
            val barHeight = (value.coerceIn(0f, 1f) * size.height * 0.9f).coerceAtLeast(4.dp.toPx())
            drawRoundRect(
                color = if (value > 0.02f) barColor else idleColor,
                topLeft = Offset(x, centerY - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}
