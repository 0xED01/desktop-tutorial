package com.trailrec.app.gps

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.OnNmeaMessageListener
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import com.trailrec.app.service.GpsInfo
import com.trailrec.app.service.Tracker
import kotlinx.coroutines.flow.update

/**
 * 只使用原生 LocationManager.GPS_PROVIDER（不依赖 Google Play 服务），完全离线。
 * 回调在独立线程上执行。
 */
class GpsSource(
    context: Context,
    private val onFix: (Location, Double?) -> Unit,
) {
    private val ctx = context.applicationContext
    private val lm = ctx.getSystemService(LocationManager::class.java)
    private var thread: HandlerThread? = null

    @Volatile private var ggaAlt: Double? = null
    @Volatile private var ggaAt = 0L
    private var converter: Any? = null

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = handle(location)
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {
            if (Tracker.gpsOwner === this@GpsSource) Tracker.gps.update { it.copy(hasFix = false) }
        }
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
            if (Tracker.gpsOwner === this@GpsSource) {
                Tracker.gps.update { it.copy(satUsed = used, satVisible = status.satelliteCount) }
            }
        }
    }

    private val nmeaListener = OnNmeaMessageListener { message, _ -> parseNmea(message) }

    val isRunning get() = thread != null

    @SuppressLint("MissingPermission")
    @Synchronized
    fun start(intervalMs: Long): Boolean {
        stop()
        val t = HandlerThread("gps").apply { start() }
        thread = t
        Tracker.gpsOwner = this
        Tracker.gps.value = GpsInfo(active = true)
        val h = Handler(t.looper)
        return try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalMs, 0f, listener, t.looper)
            try {
                lm.registerGnssStatusCallback(gnssCallback, h)
            } catch (e: Exception) {
                Log.w(TAG, "gnss status", e)
            }
            try {
                lm.addNmeaListener(nmeaListener, h)
            } catch (e: Exception) {
                Log.w(TAG, "nmea", e)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "start gps failed", e)
            stop()
            false
        }
    }

    @Synchronized
    fun stop() {
        val t = thread ?: return
        try {
            lm.removeUpdates(listener)
            lm.unregisterGnssStatusCallback(gnssCallback)
            lm.removeNmeaListener(nmeaListener)
        } catch (e: Exception) {
            Log.w(TAG, "stop", e)
        }
        t.quitSafely()
        thread = null
        if (Tracker.gpsOwner === this) {
            Tracker.gpsOwner = null
            Tracker.gps.value = GpsInfo(active = false)
        }
    }

    private fun handle(l: Location) {
        // 丢弃缓存的旧定位
        val ageMs = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000
        if (ageMs > 10_000) return
        val alt = mslAltitude(l)
        if (Tracker.gpsOwner === this) {
            Tracker.gps.update {
                it.copy(
                    active = true,
                    hasFix = true,
                    accuracy = if (l.hasAccuracy()) l.accuracy else null,
                    altitude = alt ?: it.altitude, // 偶尔没有海拔时继续显示上一次的
                    fixAt = SystemClock.elapsedRealtime(),
                )
            }
        }
        onFix(l, alt)
    }

    /**
     * GPS 原始海拔是“椭球高”，在国内比海拔高度偏差可达几十米。
     * 优先用系统离线大地水准面模型（Android 14+）换算，其次用 NMEA GGA 中的海拔，最后才用原始值。
     */
    private fun mslAltitude(l: Location): Double? {
        if (Build.VERSION.SDK_INT >= 34 && l.hasAltitude()) {
            try {
                if (!l.hasMslAltitude()) {
                    val c = (converter ?: android.location.altitude.AltitudeConverter().also { converter = it })
                        as android.location.altitude.AltitudeConverter
                    c.addMslAltitudeToLocation(ctx, l)
                }
                if (l.hasMslAltitude()) return l.mslAltitudeMeters
            } catch (e: Exception) {
                Log.w(TAG, "msl", e)
            }
        }
        val g = ggaAlt
        if (g != null && SystemClock.elapsedRealtime() - ggaAt < 3_000) return g
        return if (l.hasAltitude()) l.altitude else null
    }

    private fun parseNmea(msg: String) {
        // $GPGGA,时间,纬度,N,经度,E,定位质量,卫星数,HDOP,海拔,M,...
        if (msg.length < 6 || !msg.startsWith("$") || msg.substring(3, 6) != "GGA") return
        val f = msg.split(',')
        if (f.size < 10) return
        val quality = f[6].toIntOrNull() ?: return
        if (quality == 0) return
        val alt = f[9].toDoubleOrNull() ?: return
        ggaAlt = alt
        ggaAt = SystemClock.elapsedRealtime()
    }

    companion object {
        private const val TAG = "GpsSource"
    }
}
