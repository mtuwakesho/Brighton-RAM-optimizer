package com.brighton.ramoptimizer

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.brighton.ramoptimizer.domain.advice
import com.brighton.ramoptimizer.domain.percentUsed
import com.brighton.ramoptimizer.monitoring.readStats
import com.brighton.ramoptimizer.ui.SpeedTestCard
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

private suspend fun latency(): Long? = withContext(Dispatchers.IO) {
    runCatching {
        val start = System.nanoTime()
        val c = URL("https://speed.cloudflare.com/__down?bytes=0")
            .openConnection() as HttpURLConnection
        c.connectTimeout = 5000
        c.readTimeout = 5000
        c.useCaches = false
        check(c.responseCode == 200)
        c.inputStream.use { it.readBytes() }
        (System.nanoTime() - start) / 1_000_000
    }.getOrNull()
}

class GamingViewModel : ViewModel() {
    var running by mutableStateOf(false)
        private set
    var seconds by mutableLongStateOf(0L)
        private set
    var ping by mutableStateOf<Long?>(null)
        private set
    private var job: Job? = null

    fun start() {
        running = true
        seconds = 0
        ping = null
        val began = SystemClock.elapsedRealtime()
        job = viewModelScope.launch {
            launch {
                while (true) {
                    ping = latency()
                    delay(5000)
                }
            }
            while (true) {
                seconds = (SystemClock.elapsedRealtime() - began) / 1000
                delay(1000)
            }
        }
    }

    fun stop() {
        job?.cancel()
        running = false
    }
}

private fun findLargeFiles(context: Context, tree: Uri): List<Pair<String, Long>> {
    val found = mutableListOf<Pair<String, Long>>()
    val folders = ArrayDeque<String>()
    folders.add(DocumentsContract.getTreeDocumentId(tree))
    val columns = arrayOf(
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE
    )
    while (folders.isNotEmpty()) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folders.removeFirst())
        context.contentResolver.query(children, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(2) == Document.MIME_TYPE_DIR) {
                    folders.add(c.getString(0))
                } else if (c.getLong(3) >= 50_000_000) {
                    found.add((c.getString(1) ?: "Unknown") to c.getLong(3))
                }
            }
        }
    }
    return found.sortedByDescending { it.second }.take(10)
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

    val history = remember { mutableStateListOf<Int>() }
    LaunchedEffect(s) {
        s.cpuMhz?.let { history.add(it) }
        if (history.size > 30) history.removeAt(0)
    }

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
        LargeFilesCard()
        InfoCard("CPU") {
            Text("Model: ${s.cpuModel}")
            Text("Cores: ${s.cores}")
            Text("Average frequency: ${s.cpuMhz?.let { "$it MHz" } ?: "Unavailable"}")
            Text("CPU load: Unavailable (Android restricts it)")
            FrequencyGraph(history)
        }
        InfoCard("Network") {
            Text("Type: ${s.network}")
            Text("Internet: ${if (s.online) "Verified" else "Not verified"}")
            Text("Wi-Fi signal: ${s.rssi?.let { "$it dBm" } ?: "Unavailable"}")
            Text("Link speed: ${s.linkMbps?.let { "$it Mbps" } ?: "Unavailable"}")
        }
        SpeedTestCard()
        GamingCard()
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
fun LargeFilesCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("Choose a folder to find files over 50 MB.") }
    var busy by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            busy = true
            message = "Scanning..."
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { findLargeFiles(context, uri) }.getOrNull()
                }
                message = when {
                    result == null -> "Could not scan that folder."
                    result.isEmpty() -> "No files over 50 MB found."
                    else -> result.joinToString("\n\n") { (name, bytes) ->
                        "$name: ${Formatter.formatFileSize(context, bytes)}"
                    }
                }
                busy = false
            }
        }
    }

    InfoCard("Large files") {
        Text(message)
        Button({ picker.launch(null) }, Modifier.fillMaxWidth(), enabled = !busy) {
            Text("CHOOSE FOLDER")
        }
    }
}

@Composable
fun FrequencyGraph(values: List<Int>) {
    if (values.size < 2) {
        Text("Graph: collecting data...")
        return
    }
    val color = MaterialTheme.colorScheme.primary
    val top = values.maxOf { it }.coerceAtLeast(1)
    Text("Frequency history (top: $top MHz)")
    Canvas(Modifier.fillMaxWidth().height(100.dp)) {
        val step = size.width / (values.size - 1)
        for (i in 1 until values.size) {
            drawLine(
                color = color,
                start = Offset((i - 1) * step, size.height * (1 - values[i - 1].toFloat() / top)),
                end = Offset(i * step, size.height * (1 - values[i].toFloat() / top)),
                strokeWidth = 5f
            )
        }
    }
}

@Composable
fun GamingCard(model: GamingViewModel = viewModel()) {
    InfoCard("Gaming mode") {
        Text("Session: %02d:%02d".format(model.seconds / 60, model.seconds % 60))
        if (model.running) {
            Text("Latency: ${model.ping?.let { "$it ms" } ?: "Unavailable"}")
        }
        Text("Uses a little data while running.")
        Button(
            { if (model.running) model.stop() else model.start() }, Modifier.fillMaxWidth()
        ) { Text(if (model.running) "STOP SESSION" else "START SESSION") }
    }
}

@Composable
fun InfoCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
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
