package com.wtube.app.ui

import com.wtube.app.data.Video
import java.util.Locale

fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.ROOT, "%d:%02d", m, s)
}

fun formatCount(count: Long): String = when {
    count < 0 -> ""
    count < 1_000 -> "$count"
    count < 1_000_000 -> short(count / 1_000.0) + " K"
    count < 1_000_000_000 -> short(count / 1_000_000.0) + " M"
    else -> short(count / 1_000_000_000.0) + " MM"
}

private fun short(value: Double): String =
    if (value >= 10) "${value.toInt()}" else String.format(Locale.getDefault(), "%.1f", value).removeSuffix(",0").removeSuffix(".0")

/**
 * "hace 3 días". YouTube's own texts arrive in English here, so they are rebuilt from the date.
 */
fun ago(atMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val minute = 60L
    val hour = 60 * minute
    val day = 24 * hour
    val seconds = (nowMs - atMs) / 1000
    fun say(count: Long, one: String, many: String) = "hace $count ${if (count == 1L) one else many}"
    return when {
        seconds < minute -> "hace un momento"
        seconds < hour -> "hace ${seconds / minute} min"
        seconds < day -> "hace ${seconds / hour} h"
        seconds < 7 * day -> say(seconds / day, "día", "días")
        seconds < 28 * day -> say(seconds / (7 * day), "semana", "semanas")
        seconds < 365 * day -> say((seconds / (30 * day)).coerceAtLeast(1), "mes", "meses")
        else -> say(seconds / (365 * day), "año", "años")
    }
}

/** "quedan 14 min": what is still to be seen of a video left half way. */
fun timeLeft(durationSec: Long, positionMs: Long): String {
    val minutes = ((durationSec - positionMs / 1000).coerceAtLeast(0) + 59) / 60
    return when {
        minutes <= 1 -> "queda 1 min"
        minutes < 60 -> "quedan $minutes min"
        minutes % 60 == 0L -> "quedan ${minutes / 60} h"
        else -> "quedan ${minutes / 60} h ${minutes % 60} min"
    }
}

/** Views and age, the second line under a title. */
fun Video.facts(): String = listOf(
    if (views >= 0) formatCount(views) + if (live) " viendo" else " vistas" else "",
    when {
        live -> ""
        uploadedAtMs > 0 -> ago(uploadedAtMs)
        else -> uploaded
    }
).filter { it.isNotBlank() }.joinToString("  ·  ")

fun Video.byline(): String = listOf(channel, facts()).filter { it.isNotBlank() }.joinToString("  ·  ")
