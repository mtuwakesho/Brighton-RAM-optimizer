package com.brighton.ramoptimizer.monitoring

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.text.DateFormat
import java.util.Date

data class Stats(
    val totalRam: Long, val freeRam: Long, val lowMemory: Boolean,
    val totalStorage: Long, val freeStorage: Long,
    val cores: Int, val cpuModel: String, val cpuMhz: Int?,
    val network: String, val online: Boolean,
    val rssi: Int?, val linkMbps: Int?, val time: String
)

@Suppress("DEPRECATION")
fun readStats(context: Context): Stats {
    val memory = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
    val disk = StatFs(Environment.getDataDirectory().path)

    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
    val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val type = when {
        caps == null -> "Not connected"
        wifi -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
        else -> "Other"
    }
    val info = if (wifi) context.applicationContext
        .getSystemService(WifiManager::class.java).connectionInfo else null

    val cores = Runtime.getRuntime().availableProcessors()
    val speeds = (0 until cores).mapNotNull { i ->
        runCatching {
            File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
                .readText().trim().toInt() / 1000
        }.getOrNull()
    }
    val model = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE

    return Stats(
        memory.totalMem, memory.availMem, memory.lowMemory,
        disk.totalBytes, disk.availableBytes,
        cores, model, speeds.takeIf { it.isNotEmpty() }?.average()?.toInt(),
        type,
        caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
        info?.rssi?.takeIf { it > -127 },
        info?.linkSpeed?.takeIf { it > 0 },
        DateFormat.getTimeInstance().format(Date())
    )
}
