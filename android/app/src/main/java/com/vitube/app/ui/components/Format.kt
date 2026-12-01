package com.vitube.app.ui.components

import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

object Fmt {
    fun duration(seconds: Long): String {
        if (seconds <= 0) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun count(n: Long): String = when {
        n < 0 -> ""
        n < 1_000 -> n.toString()
        n < 1_000_000 -> trim(n / 1_000.0) + "K"
        n < 1_000_000_000 -> trim(n / 1_000_000.0) + "M"
        else -> trim(n / 1_000_000_000.0) + "B"
    }

    private fun trim(d: Double) = if (d >= 100 || d % 1.0 < 0.05) d.toLong().toString() else "%.1f".format(d)

    fun views(n: Long) = if (n < 0) "" else "%,d views".format(n)

    fun ago(epochMs: Long?, fallback: String? = null): String {
        if (epochMs == null || epochMs <= 0) return fallback.orEmpty()
        val diff = (System.currentTimeMillis() - epochMs) / 1000
        val (v, unit) = when {
            abs(diff) < 60 -> return "just now"
            diff < 3600 -> diff / 60 to "minute"
            diff < 86400 -> diff / 3600 to "hour"
            diff < 604800 -> diff / 86400 to "day"
            diff < 2629800 -> diff / 604800 to "week"
            diff < 31557600 -> diff / 2629800 to "month"
            else -> diff / 31557600 to "year"
        }
        return "$v $unit${if (v == 1L) "" else "s"} ago"
    }

    fun date(epochMs: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMs))

    fun dayLabel(epochMs: Long): String {
        val days = (System.currentTimeMillis() / 86_400_000) - (epochMs / 86_400_000)
        return when (days) {
            0L -> "Today"
            1L -> "Yesterday"
            else -> date(epochMs)
        }
    }
}
