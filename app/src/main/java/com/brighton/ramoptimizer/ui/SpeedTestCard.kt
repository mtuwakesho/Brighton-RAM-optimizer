package com.brighton.ramoptimizer.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.brighton.ramoptimizer.InfoCard
import com.brighton.ramoptimizer.network.runSpeedTest
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

class SpeedViewModel : ViewModel() {
    var text by mutableStateOf("Not tested yet")
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var running by mutableStateOf(false)
        private set
    private var job: Job? = null

    fun start() {
        running = true
        job = viewModelScope.launch {
            try {
                runSpeedTest { t, p -> text = t; progress = p }
            } catch (e: IOException) {
                ensureActive()
                text = "Test failed. Check your internet and try again."
            }
            running = false
        }
    }

    fun cancel() {
        job?.cancel()
        running = false
        text = "Test cancelled"
    }
}

@Composable
fun SpeedTestCard(model: SpeedViewModel = viewModel()) {
    var ask by remember { mutableStateOf(false) }

    InfoCard("Speed test") {
        Text(model.text)
        if (model.running) {
            LinearProgressIndicator(
                progress = { model.progress }, modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton({ model.cancel() }, Modifier.fillMaxWidth()) { Text("CANCEL") }
        } else {
            Button({ ask = true }, Modifier.fillMaxWidth()) { Text("START SPEED TEST") }
        }
    }

    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text("Use data?") },
            text = { Text("This test uses about 7 MB. On mobile data, this may cost money.") },
            confirmButton = {
                TextButton({ ask = false; model.start() }) { Text("Start") }
            },
            dismissButton = { TextButton({ ask = false }) { Text("Cancel") } }
        )
    }
}
