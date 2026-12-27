package com.microute.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import com.microute.android.R
import com.microute.android.model.AppTab
import com.microute.android.model.InputMicDevice

@Composable
fun MicRouteApp(
    state: MicRouteUiState,
    onSelectTab: (AppTab) -> Unit,
    onSelectDevice: (InputMicDevice) -> Unit,
    onTogglePreset: (Int) -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit,
    onLaunchBgmi: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenShizukuDownload: () -> Unit,
    onRefreshHome: () -> Unit,
    onConsumeFeedback: () -> Unit,
    onRequestRecordPermission: () -> Unit,
    onMicConsentChange: (Boolean) -> Unit,
    onStartMonitor: () -> Unit,
    onStartRecord: () -> Unit,
    onPlayRecording: () -> Unit,
    onStopMicTest: () -> Unit,
    onClearRecording: () -> Unit,
    onLeaveMicTest: () -> Unit,
    onCaptureDiagnostics: () -> Unit,
    onExportTxt: () -> Unit,
    onExportJson: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(state.feedbackMessage) {
        val message = state.feedbackMessage ?: return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        snackbarHostState.showSnackbar(
            message = message,
            duration = SnackbarDuration.Short,
        )
        onConsumeFeedback()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                AppTab.entries.forEach { tab ->
                    val iconRes = when (tab) {
                        AppTab.HOME -> R.drawable.ic_nav_home
                        AppTab.MIC_TEST -> R.drawable.ic_nav_mic
                        AppTab.DIAGNOSTICS -> R.drawable.ic_nav_diag
                    }
                    NavigationBarItem(
                        selected = state.activeTab == tab,
                        onClick = { onSelectTab(tab) },
                        icon = {
                            Icon(
                                painter = painterResource(id = iconRes),
                                contentDescription = tab.label,
                            )
                        },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = MicRoutePalette.AccentRedDim,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (state.activeTab) {
                AppTab.HOME -> HomeScreen(
                    state = state,
                    onSelectDevice = onSelectDevice,
                    onTogglePreset = onTogglePreset,
                    onApply = onApply,
                    onReset = onReset,
                    onLaunchBgmi = onLaunchBgmi,
                    onRequestPermission = onRequestShizukuPermission,
                    onOpenShizuku = onOpenShizuku,
                    onOpenDeveloperOptions = onOpenDeveloperOptions,
                    onOpenShizukuDownload = onOpenShizukuDownload,
                    onRefresh = onRefreshHome,
                )
                AppTab.MIC_TEST -> MicTestScreen(
                    micState = state.micTest,
                    selectedDevice = state.selectedDevice,
                    onRequestRecordPermission = onRequestRecordPermission,
                    onConsentChange = onMicConsentChange,
                    onStartMonitor = onStartMonitor,
                    onStartRecord = onStartRecord,
                    onPlay = onPlayRecording,
                    onStop = onStopMicTest,
                    onClear = onClearRecording,
                    onLeaveScreen = onLeaveMicTest,
                )
                AppTab.DIAGNOSTICS -> DiagnosticsScreen(
                    snapshot = state.diagnostics,
                    isCapturing = state.isCapturingDiagnostics,
                    onRefresh = onCaptureDiagnostics,
                    onExportTxt = onExportTxt,
                    onExportJson = onExportJson,
                )
            }
        }
    }
}
