package com.trailrec.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.trailrec.app.App
import com.trailrec.app.R
import com.trailrec.app.data.AppDatabase
import com.trailrec.app.data.AppSettings
import com.trailrec.app.data.PointEntity
import com.trailrec.app.data.TrackEntity
import com.trailrec.app.data.TrackStatus
import com.trailrec.app.gps.AscentCounter
import com.trailrec.app.gps.FilterResult
import com.trailrec.app.gps.GeoPoint
import com.trailrec.app.gps.Geo
import com.trailrec.app.gps.GpsSource
import com.trailrec.app.gps.TrackFilter
import com.trailrec.app.ui.Fmt
import com.trailrec.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 前台定位服务。所有状态只在 serial 这一个“单线程”调度器上修改，避免并发问题。
 * 每个有效点立即写入数据库；被系统杀掉后可从数据库恢复并新开一段继续记录。
 */
class TrackingService : Service() {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val serial = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + serial)
    private val dao get() = AppDatabase.dao

    private lateinit var gps: GpsSource
    private var wakeLock: PowerManager.WakeLock? = null
    private var wakeLockAt = 0L

    // ---- 以下状态只在 serial 上访问 ----
    private var state = RecState.IDLE
    private var track: TrackEntity? = null
    private var lastPoint: PointEntity? = null
    private var segmentHasPoints = false
    private var ascent = AscentCounter(null, 0.0)
    private var baseDuration = 0L
    private var periodStart = 0L
    private var tickJob: Job? = null
    private var lastPersistAt = 0L
    private var lastNotifyAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        gps = GpsSource(this) { loc, alt -> scope.launch { onLocation(loc, alt) } }
        // 记录过程中切换“标准/省电”间隔
        scope.launch {
            AppSettings.interval.drop(1).collect { if (state == RecState.RECORDING) gps.start(it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 必须尽快进入前台
        if (!enterForeground(buildNotification())) {
            Log.w(TAG, "无法进入前台，等待用户打开 App 后恢复")
            stopSelf()
            return START_NOT_STICKY
        }
        val action = intent?.action ?: ACTION_RECOVER
        scope.launch { handle(action) }
        return START_STICKY
    }

    private fun enterForeground(n: Notification): Boolean = try {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFY_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFY_ID, n)
        }
        true
    } catch (e: Exception) {
        Log.e(TAG, "startForeground failed", e)
        false
    }

    private suspend fun handle(action: String) {
        try {
            when (action) {
                ACTION_START -> start()
                ACTION_PAUSE -> pause()
                ACTION_RESUME -> resume()
                ACTION_STOP -> stop()
                ACTION_RECOVER -> recover()
            }
        } catch (e: Exception) {
            Log.e(TAG, "handle $action", e)
        }
    }

    private suspend fun start() {
        if (state != RecState.IDLE) return
        // 如果有遗留的未结束轨迹，先把它结束掉
        dao.findActive()?.let { old ->
            dao.updateTrack(old.copy(status = TrackStatus.FINISHED, endTime = old.endTime ?: System.currentTimeMillis()))
        }
        val now = System.currentTimeMillis()
        val name = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(now)) + " 徒步"
        val t = TrackEntity(name = name, startTime = now, status = TrackStatus.RECORDING)
        val id = dao.insertTrack(t)
        track = t.copy(id = id)
        lastPoint = null
        ascent = AscentCounter(null, 0.0)
        baseDuration = 0
        beginPeriod()
    }

    private suspend fun pause() {
        if (state != RecState.RECORDING) return
        endPeriod()
        state = RecState.PAUSED
        val t = track!!.copy(status = TrackStatus.PAUSED, durationMs = baseDuration)
        track = t
        dao.updateTrack(t)
        publish()
        notifyNow()
    }

    private suspend fun resume() {
        if (state != RecState.PAUSED) return
        val t = track!!
        // 暂停后继续 = 新开一段
        track = t.copy(status = TrackStatus.RECORDING, segment = if (segmentHasPoints) t.segment + 1 else t.segment)
        dao.updateTrack(track!!)
        beginPeriod()
    }

    private suspend fun stop() {
        if (state == RecState.RECORDING) endPeriod()
        if (track == null) {
            // 服务刚被重新拉起、内存里还没有轨迹：直接结束数据库里那条
            track = dao.findActive()
            baseDuration = track?.durationMs ?: 0
        }
        val t = track
        if (t != null) {
            if (t.pointCount == 0) {
                dao.deleteTrack(t.id)
            } else {
                dao.updateTrack(
                    t.copy(status = TrackStatus.FINISHED, durationMs = baseDuration, endTime = System.currentTimeMillis())
                )
            }
        }
        state = RecState.IDLE
        track = null
        Tracker.rec.value = RecInfo()
        withContext(Dispatchers.Main) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /** 服务被系统重启，或 App 重新打开时发现有未结束的轨迹 */
    private suspend fun recover() {
        if (state != RecState.IDLE) {
            publish(); notifyNow(); return
        }
        val t = dao.findActive()
        if (t == null) {
            Tracker.rec.value = RecInfo()
            withContext(Dispatchers.Main) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return
        }
        lastPoint = dao.lastPoint(t.id)
        ascent = AscentCounter(t.ascentRef, t.ascentM)
        baseDuration = t.durationMs // 中断期间不计入运动时长
        if (t.status == TrackStatus.RECORDING) {
            // 中断前后分成两段，不用直线连起来
            track = t.copy(segment = t.segment + 1)
            dao.updateTrack(track!!)
            beginPeriod()
        } else {
            track = t
            segmentHasPoints = lastPoint?.segment == t.segment
            state = RecState.PAUSED
            publish()
            notifyNow()
        }
    }

    private fun beginPeriod() {
        state = RecState.RECORDING
        segmentHasPoints = false
        periodStart = SystemClock.elapsedRealtime()
        lastPersistAt = periodStart
        acquireWakeLock()
        if (!gps.start(AppSettings.interval.value)) Log.e(TAG, "GPS 启动失败（权限或 GPS 不可用）")
        tickJob?.cancel()
        tickJob = scope.launch { tickLoop() }
        publish()
        notifyNow()
    }

    private suspend fun endPeriod() {
        baseDuration += SystemClock.elapsedRealtime() - periodStart
        tickJob?.cancel()
        tickJob = null
        gps.stop()
        releaseWakeLock()
        track?.let { dao.updateDuration(it.id, baseDuration) }
    }

    private fun duration(): Long =
        baseDuration + if (state == RecState.RECORDING) SystemClock.elapsedRealtime() - periodStart else 0

    private suspend fun tickLoop() {
        val pm = getSystemService(PowerManager::class.java)
        while (scope.isActive && state == RecState.RECORDING) {
            delay(1000)
            if (state != RecState.RECORDING) break
            publish()
            val now = SystemClock.elapsedRealtime()
            if (now - lastPersistAt >= 10_000) {
                lastPersistAt = now
                track?.let { dao.updateDuration(it.id, duration()) }
            }
            // 亮屏时每秒刷新通知；锁屏时 30 秒一次，省电
            val gap = if (pm.isInteractive) 1_000 else 30_000
            if (now - lastNotifyAt >= gap) notifyNow()
            if (now - wakeLockAt > 3_600_000) acquireWakeLock()
        }
    }

    private suspend fun onLocation(loc: Location, alt: Double?) {
        if (state != RecState.RECORDING) return
        val t = track ?: return
        val p = GeoPoint(loc.latitude, loc.longitude, alt, if (loc.hasAccuracy()) loc.accuracy else 999f, loc.time)
        val prev = lastPoint?.let { GeoPoint(it.lat, it.lon, it.alt, it.acc, it.time) }
        val r = TrackFilter.check(p, prev, firstOfSegment = !segmentHasPoints)
        if (r != FilterResult.ACCEPT) return

        var dist = t.distanceM
        val lp = lastPoint
        if (segmentHasPoints && lp != null && lp.segment == t.segment) {
            dist += Geo.distance(lp.lat, lp.lon, p.lat, p.lon)
        }
        if (alt != null) ascent.add(alt)
        val point = PointEntity(
            trackId = t.id, segment = t.segment, lat = p.lat, lon = p.lon, alt = alt, acc = p.acc, time = p.time
        )
        val nt = t.copy(
            distanceM = dist,
            ascentM = ascent.total,
            ascentRef = ascent.ref,
            pointCount = t.pointCount + 1,
            durationMs = duration(),
            maxAlt = if (alt == null) t.maxAlt else maxOf(alt, t.maxAlt ?: alt),
            minAlt = if (alt == null) t.minAlt else minOf(alt, t.minAlt ?: alt),
        )
        val id = dao.addPoint(point, nt)
        track = nt
        lastPoint = point.copy(id = id)
        segmentHasPoints = true
        lastPersistAt = SystemClock.elapsedRealtime()
        publish()
    }

    private fun publish() {
        val t = track
        Tracker.rec.value = RecInfo(
            state = state,
            trackId = t?.id,
            durationMs = duration(),
            distanceM = t?.distanceM ?: 0.0,
            ascentM = t?.ascentM ?: 0.0,
            pointCount = t?.pointCount ?: 0,
        )
    }

    private fun notifyNow() {
        lastNotifyAt = SystemClock.elapsedRealtime()
        try {
            NotificationManagerCompat.from(this).notify(NOTIFY_ID, buildNotification())
        } catch (e: SecurityException) {
            // 没有通知权限时忽略，服务仍以前台方式运行
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = when (state) {
            RecState.RECORDING -> "正在记录轨迹"
            RecState.PAUSED -> "已暂停（GPS 已关闭）"
            RecState.IDLE -> "山野轨迹"
        }
        val text = "时长 ${Fmt.duration(duration())} · 距离 ${Fmt.distance(track?.distanceM ?: 0.0)}"
        val b = NotificationCompat.Builder(this, App.CHANNEL_TRACKING)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
        if (state == RecState.RECORDING) {
            b.addAction(0, "暂停", servicePending(ACTION_PAUSE, 1))
        } else if (state == RecState.PAUSED) {
            b.addAction(0, "继续", servicePending(ACTION_RESUME, 2))
        }
        return b.build()
    }

    private fun servicePending(action: String, code: Int): PendingIntent =
        PendingIntent.getForegroundService(
            this, code,
            Intent(this, TrackingService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun acquireWakeLock() {
        val wl = wakeLock ?: getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TrailRec:tracking")
            .also { it.setReferenceCounted(false); wakeLock = it }
        wl.acquire(6 * 3_600_000L) // 每小时续期一次
        wakeLockAt = SystemClock.elapsedRealtime()
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
    }

    override fun onDestroy() {
        // 非正常结束（例如被系统停止）：尽量把时长存下来，下次打开 App 时恢复
        runBlocking {
            withTimeoutOrNull(1500) {
                withContext(serial) {
                    val t = track
                    if (t != null && state != RecState.IDLE) dao.updateDuration(t.id, duration())
                    tickJob?.cancel()
                }
            }
        }
        gps.stop()
        releaseWakeLock()
        scope.cancel()
        running = false
        if (Tracker.rec.value.state != RecState.IDLE) Tracker.rec.value = RecInfo()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TrackingService"
        private const val NOTIFY_ID = 1001
        const val ACTION_START = "com.trailrec.app.START"
        const val ACTION_PAUSE = "com.trailrec.app.PAUSE"
        const val ACTION_RESUME = "com.trailrec.app.RESUME"
        const val ACTION_STOP = "com.trailrec.app.STOP"
        const val ACTION_RECOVER = "com.trailrec.app.RECOVER"

        @Volatile
        var running = false
            private set

        /** 只能在 App 处于前台时调用 */
        fun send(ctx: Context, action: String) {
            ctx.startForegroundService(Intent(ctx, TrackingService::class.java).setAction(action))
        }
    }
}
