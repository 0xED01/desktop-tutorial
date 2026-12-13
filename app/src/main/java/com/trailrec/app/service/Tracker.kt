package com.trailrec.app.service

import kotlinx.coroutines.flow.MutableStateFlow

enum class RecState { IDLE, RECORDING, PAUSED }

data class RecInfo(
    val state: RecState = RecState.IDLE,
    val trackId: Long? = null,
    val durationMs: Long = 0,
    val distanceM: Double = 0.0,
    val ascentM: Double = 0.0,
    val pointCount: Int = 0,
)

data class GpsInfo(
    /** GPS 是否在工作 */
    val active: Boolean = false,
    val hasFix: Boolean = false,
    val accuracy: Float? = null,
    val altitude: Double? = null,
    /** 最近一次定位的 SystemClock.elapsedRealtime() */
    val fixAt: Long = 0,
    val satUsed: Int = 0,
    val satVisible: Int = 0,
)

/** 服务与界面共享的实时状态 */
object Tracker {
    val rec = MutableStateFlow(RecInfo())
    val gps = MutableStateFlow(GpsInfo())

    /** 当前负责更新 gps 状态的 GPS 来源（待机预览或记录服务），避免互相覆盖 */
    @Volatile
    var gpsOwner: Any? = null
}
