package dev.rjm.dosething.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")

fun clockTime(at: Long): String =
    Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(clockFormat)

/** "1h 12m ago", "12m ago", "just now". */
fun elapsedText(now: Long, at: Long): String {
    val minutes = ((now - at).coerceAtLeast(0)) / 60_000
    if (minutes < 1) return "just now"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (hours > 0) "${hours}h ${rest}m ago" else "${minutes}m ago"
}

/** "1h 12m", "12m", "now". */
fun untilText(now: Long, at: Long): String {
    val minutes = ((at - now).coerceAtLeast(0)) / 60_000
    if (minutes < 1) return "now"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (hours > 0) "${hours}h ${rest}m" else "${minutes}m"
}

/** "1h35", "12m", "now" — for tight chips. */
fun compactElapsed(minutes: Long): String {
    if (minutes < 1) return "now"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (hours > 0) "${hours}h${rest}" else "${minutes}m"
}

/** "1h35" for a gap in minutes. */
fun durationText(minutes: Long): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return if (hours > 0) "${hours}h${rest}" else "${minutes}m"
}
