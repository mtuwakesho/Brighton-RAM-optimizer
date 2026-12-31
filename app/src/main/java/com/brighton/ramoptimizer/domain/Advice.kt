package com.brighton.ramoptimizer.domain

fun percentUsed(total: Long, free: Long): Int =
    if (total <= 0) 0 else ((total - free) * 100 / total).toInt()

fun advice(lowMemory: Boolean, storagePercent: Int, online: Boolean, rssi: Int?): List<String> {
    val tips = mutableListOf<String>()
    if (lowMemory) tips += "Memory is low. Review heavy apps."
    if (storagePercent >= 90) tips += "Storage is almost full. Review large files and unused apps."
    if (!online) tips += "No verified internet access. Check your connection."
    if (rssi != null && rssi < -70) tips += "Weak Wi-Fi. Try moving closer to the router."
    if (tips.isEmpty()) tips += "No problems detected in the available readings."
    return tips
}
