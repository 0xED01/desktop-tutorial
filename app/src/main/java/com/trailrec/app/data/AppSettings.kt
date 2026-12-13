package com.trailrec.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object AppSettings {
    const val INTERVAL_STANDARD = 3_000L
    const val INTERVAL_SAVER = 10_000L

    private lateinit var prefs: SharedPreferences
    private val _interval = MutableStateFlow(INTERVAL_STANDARD)
    private val _keepScreenOn = MutableStateFlow(false)
    val interval: StateFlow<Long> = _interval
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        _interval.value = prefs.getLong("interval", INTERVAL_STANDARD)
        _keepScreenOn.value = prefs.getBoolean("keepScreenOn", false)
    }

    fun setInterval(v: Long) {
        prefs.edit().putLong("interval", v).apply()
        _interval.value = v
    }

    fun setKeepScreenOn(v: Boolean) {
        prefs.edit().putBoolean("keepScreenOn", v).apply()
        _keepScreenOn.value = v
    }
}
