package com.bted.ahsilence.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bted.ahsilence.core.constants.AudioConstants
import com.bted.ahsilence.core.di.AudioEngineLocator
import com.bted.ahsilence.core.logging.AppLogger
import com.bted.ahsilence.domain.model.AcousticState
import com.bted.ahsilence.domain.port.AudioEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ControlViewModel : ViewModel() {

    private val engine: AudioEngine = AudioEngineLocator.engine

    private val _state = MutableStateFlow(AcousticState())
    val state: StateFlow<AcousticState> = _state.asStateFlow()

    private var analysisJob: Job? = null

    /**
     * Called only after RECORD_AUDIO has been granted. A single scan is allowed
     * at a time because Android permits only one active capture session per app.
     */
    fun analyzeEnvironment() {
        if (analysisJob?.isActive == true) return

        analysisJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                AppLogger.d(
                    "ViewModel: Starting ${AudioConstants.AMBIENT_SCAN_DURATION_SECONDS}-second room analysis..."
                )
                val frequency = engine.captureAndAnalyzeEnv(
                    durationSeconds = AudioConstants.AMBIENT_SCAN_DURATION_SECONDS
                )

                AppLogger.d("ViewModel: Analysis complete. Hum detected at $frequency Hz")
                _state.update { it.copy(detectedFrequencyHz = frequency) }
            } catch (exception: Exception) {
                AppLogger.e("ViewModel: Ambient scan failed: ${exception.message}")
                _state.update { it.copy(detectedFrequencyHz = 0f) }
            }
        }
    }

    fun updateAmplitude(percentage: Float) {
        _state.update { it.copy(amplitudePercentage = percentage) }
        engine.updateParameters(
            amplitudePercentage = percentage,
            phaseDegrees = _state.value.phaseDegrees
        )
    }

    fun updatePhase(degrees: Float) {
        _state.update { it.copy(phaseDegrees = degrees) }
        engine.updateParameters(
            amplitudePercentage = _state.value.amplitudePercentage,
            phaseDegrees = degrees
        )
    }

    fun togglePowerStatus(): Boolean {
        var isNowOn = false
        _state.update { currentState ->
            isNowOn = !currentState.isEmitting
            AppLogger.d("ViewModel: Emitting state is now: $isNowOn")
            currentState.copy(isEmitting = isNowOn)
        }
        return isNowOn
    }

    override fun onCleared() {
        // The foreground service owns the native engine while ANC is running.
        // Releasing it from an Activity-scoped ViewModel would stop audio when
        // the Activity is recreated or removed from the foreground.
        if (!_state.value.isEmitting) {
            engine.stop()
            engine.release()
        }
        super.onCleared()
    }
}
