package com.osraworm.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.osraworm.OsraWormApp
import com.osraworm.domain.model.PipelineState
import com.osraworm.domain.model.TranscriptEntry
import com.osraworm.service.VoiceService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * UI state holder. Reads the orchestrator's flows; the only thing it owns
 * itself is the setup checklist (permissions, accessibility, models).
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as OsraWormApp).container

    val state: StateFlow<PipelineState> = container.orchestrator.state
    val transcript: StateFlow<List<TranscriptEntry>> = container.orchestrator.transcript

    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    /** One-tap model download progress, shown on the setup card. */
    val setupState = container.modelSetup.state

    val llmModelReady: Boolean get() = container.hasLlmModel()
    val modelPathHint: String get() = container.llmModelPath.absolutePath

    /** Starts the in-app model download (resumable, no adb needed). */
    fun startModelSetup() = container.modelSetup.runAll()

    fun startVoiceService() {
        VoiceService.start(getApplication())
        _serviceRunning.value = true
    }

    fun stopVoiceService() {
        VoiceService.stop(getApplication())
        _serviceRunning.value = false
    }

    /** Typed text goes through the same pipeline: handy for testing without a mic. */
    fun sendText(text: String) {
        container.orchestrator.handleUtterance(text)
    }

    fun onServiceStopped() { _serviceRunning.value = false }
}
