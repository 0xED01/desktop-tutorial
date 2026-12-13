package com.trailrec.app.gps

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 一个候选轨迹点（纯数据，方便单元测试） */
data class GeoPoint(
    val lat: Double,
    val lon: Double,
    val alt: Double?,
    val acc: Float,
    val time: Long,
)

object Geo {
    private const val R = 6_371_008.8

    /** 两点间大圆距离（米） */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * R * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    fun distance(a: GeoPoint, b: GeoPoint) = distance(a.lat, a.lon, b.lat, b.lon)
}

enum class FilterResult { ACCEPT, POOR_ACCURACY, JUMP, JITTER, STALE }

object TrackFilter {
    const val MAX_ACCURACY_M = 30f
    const val MAX_SPEED_KMH = 50.0
    const val MIN_MOVE_M = 2.0

    /**
     * @param prev 上一个有效（已记录）的点，可以属于上一段
     * @param firstOfSegment 本段还没有点：此时不做原地抖动过滤，保证每段都有起点
     */
    fun check(p: GeoPoint, prev: GeoPoint?, firstOfSegment: Boolean): FilterResult {
        if (p.acc > MAX_ACCURACY_M) return FilterResult.POOR_ACCURACY
        if (prev == null) return FilterResult.ACCEPT
        if (p.time <= prev.time) return FilterResult.STALE
        val d = Geo.distance(prev, p)
        val dtSec = (p.time - prev.time) / 1000.0
        val kmh = d / dtSec * 3.6
        if (kmh > MAX_SPEED_KMH && d > p.acc + prev.acc) return FilterResult.JUMP
        if (!firstOfSegment && d < MIN_MOVE_M) return FilterResult.JITTER
        return FilterResult.ACCEPT
    }
}

/**
 * 累计爬升去噪：相对参考海拔上升满 4 米才计入；下降满 4 米则把参考点下移。
 * 这样 GPS 海拔的小幅上下抖动不会被累加成虚假的爬升。
 */
class AscentCounter(var ref: Double?, var total: Double) {
    fun add(alt: Double) {
        val r = ref
        if (r == null) {
            ref = alt
            return
        }
        val diff = alt - r
        if (diff >= THRESHOLD) {
            total += diff
            ref = alt
        } else if (diff <= -THRESHOLD) {
            ref = alt
        }
    }

    companion object {
        const val THRESHOLD = 4.0
    }
}
