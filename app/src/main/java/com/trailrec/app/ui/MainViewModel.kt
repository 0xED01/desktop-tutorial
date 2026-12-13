package com.trailrec.app.ui

import android.app.Application
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trailrec.app.data.AppDatabase
import com.trailrec.app.data.AppSettings
import com.trailrec.app.data.PointEntity
import com.trailrec.app.data.TrackEntity
import com.trailrec.app.export.Gpx
import com.trailrec.app.gps.GpsSource
import com.trailrec.app.service.RecState
import com.trailrec.app.service.Tracker
import com.trailrec.app.service.TrackingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app
    private val dao get() = AppDatabase.dao

    val rec = Tracker.rec
    val gps = Tracker.gps
    val interval = AppSettings.interval
    val keepScreenOn = AppSettings.keepScreenOn

    private val _perms = MutableStateFlow(Perms.status(app))
    val perms: StateFlow<PermStatus> = _perms

    val finished: StateFlow<List<TrackEntity>> =
        dao.observeFinished().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val livePoints: StateFlow<List<PointEntity>> = rec.map { it.trackId }.distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else dao.observePoints(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 未开始记录时，界面可见期间也打开 GPS 显示信号，方便等信号好了再出发 */
    private val monitor = GpsSource(app) { _, _ -> }
    private var visible = false

    init {
        viewModelScope.launch {
            rec.collectLatest {
                updateMonitor()
                // 结束记录后服务需要一点时间退出，稍后再检查一次，恢复待机时的 GPS 信号显示
                if (it.state == RecState.IDLE) {
                    delay(1500)
                    updateMonitor()
                }
            }
        }
    }

    fun refreshPerms() {
        _perms.value = Perms.status(ctx)
        updateMonitor()
    }

    fun onVisible(v: Boolean) {
        visible = v
        if (v) {
            refreshPerms()
            recoverIfNeeded()
        }
        updateMonitor()
    }

    private fun updateMonitor() {
        val want = visible && rec.value.state == RecState.IDLE && !TrackingService.running &&
            Perms.fine(ctx) && Perms.locationOn(ctx)
        if (want && !monitor.isRunning) monitor.start(1000)
        if (!want && monitor.isRunning) monitor.stop()
    }

    /** App 被杀后重新打开：从数据库恢复进行中的轨迹 */
    private fun recoverIfNeeded() {
        viewModelScope.launch {
            val active = withContext(Dispatchers.IO) { dao.findActive() }
            if (active != null && !TrackingService.running) {
                monitor.stop()
                runCatching { TrackingService.send(ctx, TrackingService.ACTION_RECOVER) }
            }
        }
    }

    fun start() {
        monitor.stop()
        TrackingService.send(ctx, TrackingService.ACTION_START)
    }

    fun pause() = TrackingService.send(ctx, TrackingService.ACTION_PAUSE)
    fun resume() = TrackingService.send(ctx, TrackingService.ACTION_RESUME)
    fun stop() = TrackingService.send(ctx, TrackingService.ACTION_STOP)

    fun setInterval(v: Long) = AppSettings.setInterval(v)
    fun setKeepScreenOn(v: Boolean) = AppSettings.setKeepScreenOn(v)

    fun observeTrack(id: Long) = dao.observeTrack(id)
    suspend fun points(id: Long) = withContext(Dispatchers.IO) { dao.getPoints(id) }

    fun delete(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { dao.deleteTrack(id) }
    }

    /** 保存到用户用系统文件选择器选定的位置 */
    suspend fun exportTo(uri: Uri, id: Long): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val t = dao.getTrack(id) ?: return@runCatching false
            val pts = dao.getPoints(id)
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { Gpx.write(t, pts, it) }
            true
        }.getOrDefault(false)
    }

    /** 生成用于分享的临时文件，返回 FileProvider 的 Uri */
    suspend fun shareUri(id: Long): Uri? = withContext(Dispatchers.IO) {
        runCatching {
            val t = dao.getTrack(id) ?: return@runCatching null
            val pts = dao.getPoints(id)
            val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val f = File(dir, Gpx.fileName(t))
            f.outputStream().use { Gpx.write(t, pts, it) }
            FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
        }.getOrNull()
    }

    override fun onCleared() {
        monitor.stop()
    }
}
