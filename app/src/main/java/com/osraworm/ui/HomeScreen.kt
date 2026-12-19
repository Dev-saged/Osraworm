package com.osraworm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.osraworm.domain.model.PipelineState
import com.osraworm.domain.model.Speaker

/**
 * Setup card with the one-tap model downloader: shows live progress and
 * resumes automatically if the network drops mid-download.
 */
@Composable
private fun SetupCard(viewModel: MainViewModel) {
    val setup by viewModel.setupState.collectAsState()
    Card {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("No models installed yet", style = MaterialTheme.typography.titleSmall)
            when (val s = setup) {
                is com.osraworm.data.setup.ModelSetup.SetupState.Idle -> {
                    Text(
                        "Downloads the voice model (~40MB) and the AI model (~2.4GB) over Wi-Fi. " +
                            "Resumes automatically if the connection drops.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = { viewModel.startModelSetup() }) { Text("Download models") }
                }
                is com.osraworm.data.setup.ModelSetup.SetupState.DownloadingLlm -> {
                    Text("Downloading AI model… ${s.downloadedBytes / 1_000_000} MB" +
                        (if (s.totalBytes > 0) " / ${s.totalBytes / 1_000_000} MB" else ""))
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { if (s.totalBytes > 0) (s.downloadedBytes.toFloat() / s.totalBytes) else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is com.osraworm.data.setup.ModelSetup.SetupState.DownloadingVosk -> {
                    Text("Downloading voice model… ${s.downloadedBytes / 1_000_000} MB")
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { if (s.totalBytes > 0) (s.downloadedBytes.toFloat() / s.totalBytes) else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                com.osraworm.data.setup.ModelSetup.SetupState.ExtractingVosk ->
                    Text("Installing voice model…")
                com.osraworm.data.setup.ModelSetup.SetupState.Done ->
                    Text("Setup complete. Start listening and say \"Hey Osra\".")
                is com.osraworm.data.setup.ModelSetup.SetupState.Failed -> {
                    Text("Failed: ${s.message}", color = MaterialTheme.colorScheme.error)
                    Button(onClick = { viewModel.startModelSetup() }) { Text("Retry") }
                }
            }
        }
    }
}

/**
 * Home screen: setup checklist, start/stop for the listening service, the
 * live transcript, and a text box that feeds the pipeline directly (useful
 * before the STT models are in place).
 */
@Composable
fun HomeScreen(viewModel: MainViewModel, onEnableScreenContext: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val transcript by viewModel.transcript.collectAsState()
    val running by viewModel.serviceRunning.collectAsState()
    var draft by remember { mutableStateOf("") }

    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("OsraWorm", style = MaterialTheme.typography.headlineMedium)
            Text(
                when (state) {
                    PipelineState.IDLE -> "Listening for \"Hey Osra\""
                    PipelineState.LISTENING -> "Listening…"
                    PipelineState.TRANSCRIBING -> "Transcribing…"
                    PipelineState.THINKING -> "Thinking…"
                    PipelineState.EXECUTING -> "Executing…"
                    PipelineState.SPEAKING -> "Speaking…"
                    PipelineState.ERROR -> "Error"
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { if (running) viewModel.stopVoiceService() else viewModel.startVoiceService() }) {
                    Icon(if (running) Icons.Filled.Stop else Icons.Filled.Mic, null)
                    Text(if (running) "  Stop" else "  Start listening")
                }
                OutlinedButton(onClick = onEnableScreenContext) { Text("Screen context") }
            }

            if (!viewModel.llmModelReady) {
                SetupCard(viewModel)
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(transcript) { entry ->
                    val label = when (entry.speaker) {
                        Speaker.USER -> "You"
                        Speaker.OSRA -> "Osra"
                        Speaker.SYSTEM -> "System"
                    }
                    Text(
                        "$label: ${entry.text}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (entry.speaker == Speaker.SYSTEM) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.weight(1f).widthIn(max = 320.dp),
                    placeholder = { Text("Type a command…") },
                    singleLine = true,
                )
                OutlinedButton(onClick = {
                    viewModel.sendText(draft)
                    draft = ""
                }) { Text("Send") }
            }
        }
    }
}
