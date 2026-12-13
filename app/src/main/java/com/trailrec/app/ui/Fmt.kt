package com.trailrec.app.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Fmt {
    fun duration(ms: Long): String {
        val s = ms / 1000
        return String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
    }

    fun distance(m: Double): String =
        if (m < 1000) String.format(Locale.US, "%.0f 米", m)
        else String.format(Locale.US, "%.2f 公里", m / 1000)

    fun distanceShort(m: Double): String =
        if (m < 1000) String.format(Locale.US, "%.0f m", m) else String.format(Locale.US, "%.2f km", m / 1000)

    fun speed(distanceM: Double, durationMs: Long): String {
        if (durationMs < 1000) return "0.0 km/h"
        return String.format(Locale.US, "%.1f km/h", distanceM / (durationMs / 1000.0) * 3.6)
    }

    fun alt(a: Double?): String = if (a == null) "--" else String.format(Locale.US, "%.0f 米", a)

    fun dateTime(ms: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(ms))
    fun time(ms: Long): String = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(ms))
}
