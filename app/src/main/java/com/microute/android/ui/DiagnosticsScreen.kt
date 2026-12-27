package com.microute.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.microute.android.model.DiagnosticsSnapshot

@Composable
fun DiagnosticsScreen(
    snapshot: DiagnosticsSnapshot,
    isCapturing: Boolean,
    onRefresh: () -> Unit,
    onExportTxt: () -> Unit,
    onExportJson: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Diagnostics",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = if (snapshot.capturedAtIso.isBlank()) {
                        "Tap Capture to read device state and audio dumpsys"
                    } else {
                        "Captured: ${snapshot.capturedAtIso}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (isCapturing) {
            item {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        item {
            val canExport = snapshot.capturedAtIso.isNotBlank() && !isCapturing
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRefresh,
                    enabled = !isCapturing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Capture", fontWeight = FontWeight.SemiBold)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onExportTxt,
                        enabled = canExport,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = if (canExport) 1f else 0.4f),
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        ),
                    ) {
                        Text("Export TXT", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onExportJson,
                        enabled = canExport,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = if (canExport) 1f else 0.4f),
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        ),
                    ) {
                        Text("Export JSON", maxLines = 1)
                    }
                }
            }
        }

        item {
            DarkRoundedCard {
                Text(
                    text = "Device & audio state",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
                DiagRow("Model", "${snapshot.manufacturer} ${snapshot.model} (${snapshot.device})".trim())
                DiagRow("Android", "${snapshot.androidRelease} (SDK ${snapshot.sdkInt}) · ${snapshot.buildDisplay}")
                DiagRow("Shizuku", "${snapshot.shizukuStatus} ${snapshot.shizukuVersion}".trim())
                DiagRow("RECORD_AUDIO", if (snapshot.recordAudioGranted) "Granted" else "Not granted")
                DiagRow("Audio mode", snapshot.audioMode.ifBlank { "—" })
                DiagRow("Mic mute", if (snapshot.micMuted) "Muted" else "Not muted")
                DiagRow("Comm device", snapshot.communicationDevice)
                DiagRow("Requested", snapshot.requestedRoute)
                DiagRow("Actual", snapshot.actualRoute)
            }
        }

        item {
            DarkRoundedCard {
                Text(
                    text = "Active recordings (${snapshot.activeRecordings.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (snapshot.activeRecordings.isEmpty()) {
                    Text(
                        text = "None detected (requires Shizuku ready and an active recording).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    snapshot.activeRecordings.forEach { rec ->
                        Text(
                            text = "${rec.packageName} · src=${rec.source} · ${rec.deviceTypeName} @:${rec.deviceAddress.ifBlank { "default" }} (silenced=${rec.silenced})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        item {
            DarkRoundedCard {
                Text(
                    text = "Connected devices (${snapshot.devices.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                snapshot.devices.forEach { dev ->
                    Text(
                        text = "[${dev.direction}] id=${dev.id} · type=${dev.type} (${dev.typeLabel}) · addr=${dev.address.ifBlank { "default" }} · ${dev.productName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (snapshot.errors.isNotEmpty()) {
            item {
                DarkRoundedCard(
                    containerColor = MicRoutePalette.AccentRedDim,
                    borderColor = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = "Errors (${snapshot.errors.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    snapshot.errors.forEach { err ->
                        Text(
                            text = "• $err",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item {
            DumpCard("dumpsys audio (excerpt)", snapshot.dumpsysAudioExcerpt)
        }
        item {
            DumpCard("dumpsys media.audio_policy (excerpt)", snapshot.dumpsysAudioPolicyExcerpt)
        }
        item {
            DumpCard("dumpsys media.audio_flinger (excerpt)", snapshot.dumpsysAudioFlingerExcerpt)
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.36f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.64f),
        )
    }
}

@Composable
private fun DumpCard(title: String, content: String) {
    DarkRoundedCard {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = content.ifBlank { "(empty — capture with Shizuku ready)" },
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        )
    }
}
