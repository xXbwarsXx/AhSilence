package com.bted.ahsilence

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import com.bted.ahsilence.core.constants.AudioConstants
import com.bted.ahsilence.data.service.ActiveHumService
import com.bted.ahsilence.presentation.ControlViewModel
import com.bted.ahsilence.ui.screen.DashboardScreen
import com.bted.ahsilence.ui.theme.AhSilenceTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ControlViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasMicrophonePermission()) {
            // Do not open AudioRecord until Android has actually granted permission.
            viewModel.analyzeEnvironment()
        } else {
            Toast.makeText(
                this,
                "Microphone permission is required for acoustic analysis.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestRequiredPermissions()

        setContent {
            AhSilenceTheme {
                val uiState by viewModel.state.collectAsState()

                DashboardScreen(
                    state = uiState,
                    onPhaseChanged = { newPhase -> viewModel.updatePhase(newPhase) },
                    onAmplitudeChanged = { newAmp -> viewModel.updateAmplitude(newAmp) },
                    onTogglePower = {
                        if (uiState.isEmitting) {
                            viewModel.togglePowerStatus()
                            stopAcousticService()
                        } else if (!hasMicrophonePermission()) {
                            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                        } else if (uiState.detectedFrequencyHz <= 0f) {
                            Toast.makeText(
                                this,
                                "No stable low-frequency tone was detected. Scanning again…",
                                Toast.LENGTH_SHORT
                            ).show()
                            viewModel.analyzeEnvironment()
                        } else {
                            viewModel.togglePowerStatus()
                            startAcousticService()
                        }
                    }
                )
            }
        }
    }

    private fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    private fun requestRequiredPermissions() {
        val missing = mutableListOf<String>()

        if (!hasMicrophonePermission()) {
            missing += Manifest.permission.RECORD_AUDIO
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            missing += Manifest.permission.POST_NOTIFICATIONS
        }

        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            viewModel.analyzeEnvironment()
        }
    }

    private fun startAcousticService() {
        val intent = Intent(this, ActiveHumService::class.java).apply {
            action = AudioConstants.ACTION_START
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun stopAcousticService() {
        val intent = Intent(this, ActiveHumService::class.java).apply {
            action = AudioConstants.ACTION_STOP
        }
        startService(intent)
    }
}
