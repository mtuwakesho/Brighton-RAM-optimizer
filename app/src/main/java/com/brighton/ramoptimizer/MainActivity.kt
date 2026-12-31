package com.brighton.ramoptimizer

import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.brighton.ramoptimizer.domain.advice
import com.brighton.ramoptimizer.domain.percentUsed
import com.brighton.ramoptimizer.monitoring.readStats
import com.brighton.ramoptimizer.ui.SpeedTestCard
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val trigger = MutableStateFlow(0)
    val stats = trigger.flatMapLatest {
        flow {
            while (true) {
                emit(readStats(getApplication<Application>()))
                delay(3000)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    fun refresh() { trigger.value++ }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF22D3EE),
                    background = Color(0xFF0A1128),
                    surfaceVariant = Color(0xFF142042)
                )
            ) {
                Surface(Modifier.fillMaxSize()) { Dashboard() }
            }
        }
    }
}

@Composable
fun Dashboard(model: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val state by model.stats.collectAsStateWithLifecycle()
    val s = state ?: return
    fun size(bytes: Long) = Formatter.formatFileSize(context, bytes)
    fun open(action: String) { runCatching { context.startActivity(Intent(action)) } }
    val storage = percentUsed(s.totalStorage, s.freeStorage)

    Column(
        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Brighton RAM Optimizer", fontSize = 24.sp, fontWeight = FontWeight.Bold)

        InfoCard("RAM") {
            Gauge(percentUsed(s.totalRam, s.freeRam))
            Text("Total: ${size(s.totalRam)}")
            Text("Used: ${size(s.totalRam - s.freeRam)}")
            Text("Available: ${size(s.freeRam)}")
            Text("Memory pressure: ${if (s.lowMemory) "Low memory" else "Normal"}")
        }
        InfoCard("Storage") {
            Gauge(storage)
            Text("Used ${size(s.totalStorage - s.freeStorage)} of ${size(s.totalStorage)}")
            Text("Available: ${size(s.freeStorage)}")
        }
        InfoCard("CPU") {
            Text("Model: ${s.cpuModel}")
            Text("Cores: ${s.cores}")
            Text("Average frequency: ${s.cpuMhz?.let { "$it MHz" } ?: "Unavailable"}")
            Text("CPU load: Unavailable (Android restricts it)")
        }
        InfoCard("Network") {
            Text("Type: ${s.network}")
            Text("Internet: ${if (s.online) "Verified" else "Not verified"}")
            Text("Wi-Fi signal: ${s.rssi?.let { "$it dBm" } ?: "Unavailable"}")
            Text("Link speed: ${s.linkMbps?.let { "$it Mbps" } ?: "Unavailable"}")
        }
        SpeedTestCard()
        InfoCard("Recommendations") {
            advice(s.lowMemory, storage, s.online, s.rssi).forEach { Text("• $it") }
        }

        Button({ model.refresh() }, Modifier.fillMaxWidth()) { Text("REFRESH") }
        OutlinedButton(
            { open(Settings.ACTION_APPLICATION_SETTINGS) }, Modifier.fillMaxWidth()
        ) { Text("Manage apps") }
        OutlinedButton(
            { open(Settings.ACTION_WIRELESS_SETTINGS) }, Modifier.fillMaxWidth()
        ) { Text("Network settings") }
        Text("Last update: ${s.time}")
    }
}

@Composable
fun InfoCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
fun ColumnScope.Gauge(percent: Int) {
    val progress by animateFloatAsState(percent / 100f, label = "gauge")
    Box(Modifier.align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { progress }, modifier = Modifier.size(100.dp), strokeWidth = 9.dp
        )
        Text("$percent%", fontSize = 20.sp)
    }
}
