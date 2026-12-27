package com.microute.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.microute.android.data.AndroidInputDeviceSource
import com.microute.android.data.DefaultMicRouteRepository
import com.microute.android.shizuku.ShizukuClient
import com.microute.android.shizuku.ShizukuProcessClient
import com.microute.android.ui.MicRouteScreen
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
        MicRouteViewModel.Factory(repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MicRouteTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                MicRouteScreen(
                    state = state,
                    onSelectDevice = viewModel::selectDevice,
                    onApply = viewModel::applySelected,
                    onReset = viewModel::resetRoute,
                    onRequestPermission = viewModel::requestShizukuPermission,
                    onRefresh = viewModel::refreshStatus,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }
}
