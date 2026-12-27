package com.microute.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.microute.android.audio.MicTestEngine
import com.microute.android.data.AndroidInputDeviceSource
import com.microute.android.data.DefaultMicRouteRepository
import com.microute.android.shizuku.ShizukuClient
import com.microute.android.shizuku.ShizukuProcessClient
import com.microute.android.ui.MicRouteApp
import com.microute.android.ui.MicRouteTheme
import com.microute.android.ui.MicRouteViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MicRouteViewModel by viewModels {
        val appContext = applicationContext
        val repository = DefaultMicRouteRepository(
            shizukuClient = ShizukuClient(appContext),
            inputDeviceSource = AndroidInputDeviceSource(appContext),
            processClient = ShizukuProcessClient(appContext),
        )
        MicRouteViewModel.Factory(repository, MicTestEngine())
    }

    private val recordPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onRecordPermissionResult(granted)
    }

    private val exportTxtLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            writeExport(uri, viewModel.formatDiagnosticsText(), "TXT")
        }
    }

    private val exportJsonLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            writeExport(uri, viewModel.formatDiagnosticsJson(), "JSON")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MicRouteTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                MicRouteApp(
                    state = state,
                    onSelectTab = viewModel::selectTab,
                    onSelectDevice = viewModel::selectDevice,
                    onApply = viewModel::applySelected,
                    onReset = viewModel::resetRoute,
                    onLaunchBgmi = ::launchBgmi,
                    onRequestShizukuPermission = viewModel::requestShizukuPermission,
                    onRefreshHome = viewModel::refreshStatus,
                    onRequestRecordPermission = {
                        recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onMicConsentChange = viewModel::setMicTestConsent,
                    onStartMonitor = viewModel::startMicMonitor,
                    onStartRecord = viewModel::startMicRecord,
                    onPlayRecording = viewModel::playMicRecording,
                    onStopMicTest = viewModel::stopMicTest,
                    onClearRecording = viewModel::clearMicRecording,
                    onLeaveMicTest = viewModel::releaseMic,
                    onCaptureDiagnostics = viewModel::captureDiagnostics,
                    onExportTxt = {
                        exportTxtLauncher.launch("microute-diagnostics.txt")
                    },
                    onExportJson = {
                        exportJsonLauncher.launch("microute-diagnostics.json")
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onResume(granted)
    }

    override fun onPause() {
        viewModel.onPause()
        super.onPause()
    }

    private fun launchBgmi() {
        // Spec rule: the only interaction with BGMI is the standard launch intent.
        val intent = packageManager.getLaunchIntentForPackage(BGMI_PACKAGE)
        if (intent == null) {
            viewModel.setLaunchMessage("BGMI ($BGMI_PACKAGE) is not installed.")
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
            viewModel.setLaunchMessage(null)
        } catch (t: Throwable) {
            viewModel.setLaunchMessage("Could not launch BGMI: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun writeExport(uri: Uri, content: String, label: String) {
        try {
            contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
                stream.flush()
            } ?: throw IllegalStateException("Could not open output stream.")
            Toast.makeText(this, "Exported $label diagnostics.", Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            Toast.makeText(
                this,
                "Export failed: ${t.message ?: t.javaClass.simpleName}",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    companion object {
        private const val BGMI_PACKAGE = "com.pubg.imobile"
    }
}
