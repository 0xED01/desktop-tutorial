package com.trailrec.app.gps

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackFilterTest {
    private val base = GeoPoint(30.0, 103.0, 1000.0, 5f, 1_000_000L)
    private fun moved(dNorthM: Double, dtSec: Int, acc: Float = 5f) =
        base.copy(lat = base.lat + dNorthM / 111_195.0, time = base.time + dtSec * 1000L, acc = acc)

    @Test fun poorAccuracyRejected() =
        assertEquals(FilterResult.POOR_ACCURACY, TrackFilter.check(moved(10.0, 3, acc = 31f), base, false))

    @Test fun firstPointAccepted() = assertEquals(FilterResult.ACCEPT, TrackFilter.check(base, null, true))

    @Test fun jitterRejected() = assertEquals(FilterResult.JITTER, TrackFilter.check(moved(1.5, 3), base, false))

    @Test fun jitterAllowedForFirstPointOfSegment() =
        assertEquals(FilterResult.ACCEPT, TrackFilter.check(moved(1.5, 3), base, true))

    @Test fun walkingAccepted() = assertEquals(FilterResult.ACCEPT, TrackFilter.check(moved(4.0, 3), base, false))

    @Test fun jumpRejected() = // 200 米 / 3 秒 = 240 km/h
        assertEquals(FilterResult.JUMP, TrackFilter.check(moved(200.0, 3), base, false))

    @Test fun fastButWithinAccuracyAccepted() = // 速度 > 50 但距离 < 精度之和
        assertEquals(FilterResult.ACCEPT, TrackFilter.check(moved(45.0, 3, acc = 25f), base.copy(acc = 25f), false))

    @Test fun ascentDenoise() {
        val a = AscentCounter(null, 0.0)
        listOf(100.0, 102.0, 99.0, 103.0, 101.0, 104.5, 110.0, 105.0, 108.0).forEach(a::add)
        // 参考 100 → 104.5(+4.5) → 110(+5.5)；105 时下降 5 参考下移到 105；108 只升 3 不计
        assertEquals(10.0, a.total, 1e-9)
    }
}
