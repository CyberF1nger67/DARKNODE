package dev.vlad.pvecontrol.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 Б"
    val units = arrayOf("Б", "КБ", "МБ", "ГБ", "ТБ", "ПБ")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (value >= 100 || unit == 0) {
        String.format(Locale.getDefault(), "%.0f %s", value, units[unit])
    } else {
        String.format(Locale.getDefault(), "%.1f %s", value, units[unit])
    }
}

fun formatUptime(seconds: Long): String {
    if (seconds <= 0L) return "—"
    val days = TimeUnit.SECONDS.toDays(seconds)
    val hours = TimeUnit.SECONDS.toHours(seconds) % 24
    val minutes = TimeUnit.SECONDS.toMinutes(seconds) % 60
    return buildString {
        if (days > 0) append("${days}д ")
        if (days > 0 || hours > 0) append("${hours}ч ")
        append("${minutes}м")
    }.trim()
}

fun formatPercent(fraction: Double): String {
    val value = (fraction.coerceIn(0.0, 1.0)) * 100
    return if (value >= 10) {
        String.format(Locale.getDefault(), "%.0f%%", value)
    } else {
        String.format(Locale.getDefault(), "%.1f%%", value)
    }
}

fun ratio(used: Long, total: Long): Float {
    if (total <= 0) return 0f
    return (used.toDouble() / total.toDouble()).coerceIn(0.0, 1.0).toFloat()
}

fun formatDate(timestamp: Long?): String {
    if (timestamp == null || timestamp <= 0L) return "—"
    val millis = if (timestamp < 10_000_000_000L) timestamp * 1000 else timestamp
    return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(millis))
}

fun formatDuration(start: Long, end: Long?): String {
    if (start <= 0L) return "—"
    val finish = if (end != null && end > 0L) end else System.currentTimeMillis() / 1000
    val seconds = (finish - start).coerceAtLeast(0)
    return when {
        seconds < 60 -> "${seconds}с"
        seconds < 3600 -> "${seconds / 60}м ${seconds % 60}с"
        else -> "${seconds / 3600}ч ${(seconds % 3600) / 60}м"
    }
}
