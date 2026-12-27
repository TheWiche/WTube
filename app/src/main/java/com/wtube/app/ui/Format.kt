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

fun Video.byline(): String = listOf(
    channel,
    if (views >= 0) formatCount(views) + if (live) " viendo" else " vistas" else "",
    uploaded
).filter { it.isNotBlank() }.joinToString("  ·  ")
