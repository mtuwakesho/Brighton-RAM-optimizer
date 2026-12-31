package com.brighton.ramoptimizer.network

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val HOST = "https://speed.cloudflare.com"

private fun open(path: String) =
    (URL(HOST + path).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10000
        readTimeout = 10000
        useCaches = false
    }

private fun check(c: HttpURLConnection) {
    if (c.responseCode != 200) throw java.io.IOException("Server error ${c.responseCode}")
}

private fun mbps(bytes: Int, start: Long) =
    bytes * 8 / ((System.nanoTime() - start) / 1e9) / 1e6

suspend fun runSpeedTest(update: (String, Float) -> Unit) = withContext(Dispatchers.IO) {
    fun report(text: String, progress: Float) {
        ensureActive()
        update(text, progress)
    }

    report("Testing latency...", 0f)
    val times = (1..6).map {
        ensureActive()
        val start = System.nanoTime()
        val c = open("/__down?bytes=0")
        check(c)
        c.inputStream.use { it.readBytes() }
        (System.nanoTime() - start) / 1_000_000
    }.drop(1).sorted()
    val ping = "Latency: ${times[2]} ms"

    val buffer = ByteArray(16384)
    val downSize = 5_000_000
    val down = open("/__down?bytes=$downSize")
    check(down)
    var done = 0
    var start = System.nanoTime()
    down.inputStream.use { input ->
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            done += n
            report("$ping\nDownloading...", done.toFloat() / downSize)
        }
    }
    val download = "Download: %.1f Mbps".format(mbps(done, start))

    val upSize = 2_000_000
    val up = open("/__up")
    up.requestMethod = "POST"
    up.doOutput = true
    up.setFixedLengthStreamingMode(upSize)
    var sent = 0
    start = System.nanoTime()
    up.outputStream.use { output ->
        while (sent < upSize) {
            val n = minOf(buffer.size, upSize - sent)
            output.write(buffer, 0, n)
            sent += n
            report("$ping\n$download\nUploading...", sent.toFloat() / upSize)
        }
    }
    check(up)
    val upload = "Upload: %.1f Mbps".format(mbps(sent, start))
    report("$ping\n$download\n$upload", 1f)
}
