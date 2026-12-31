package com.guanxi.app.audio

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.SilenceMediaSource
import com.guanxi.app.data.AppDao
import com.guanxi.app.data.CourseRepository
import com.guanxi.app.data.Practice
import com.guanxi.app.data.Progress
import com.guanxi.app.data.Settings
import com.guanxi.app.data.SettingsStore
import com.guanxi.app.data.SoundLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.min

data class PlayerState(
    val spec: SessionSpec? = null,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val lineIndex: Int = -1,
    val mix: List<SoundLevel> = emptyList(),
    /** 主课程结束、环境音仍在延续。 */
    val extending: Boolean = false,
)

/** 一次练习自然结束或被用户结束后发出，供界面跳转到练习后记录。 */
data class Finished(val spec: SessionSpec, val seconds: Int, val completed: Boolean, val startedAt: Long)

/**
 * 播放引擎。主轨（人声或静默）决定时间轴；环境音、提示音跟随主轨。
 * 音频焦点、来电、拔出耳机都作用在主轨上，其余声道随之柔和淡出。
 */
@UnstableApi
class PlayerEngine(
    private val context: Context,
    private val repo: CourseRepository,
    private val dao: AppDao,
    private val scope: CoroutineScope,
) {
    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .setSeekBackIncrementMs(15_000).setSeekForwardIncrementMs(15_000)
        .build()

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state
    private val _finished = MutableStateFlow<Finished?>(null)
    val finished: StateFlow<Finished?> = _finished

    private val _notice = MutableStateFlow<String?>(null)
    /** 需要告诉用户的播放问题，读完后调用 [consumeNotice]。 */
    val notice: StateFlow<String?> = _notice

    private val layers = LinkedHashMap<String, LoopLayer>()
    private val bell = BellPlayer(context) { repo.bell(it)?.file }
    private val duck = Smoother(1f, downMs = 380f, upMs = 1500f)
    private val master = Smoother(0f, downMs = 350f, upMs = 1300f)
    private var envelope = DuckEnvelope(emptyList(), 6f)
    private var settings = Settings()
    private var loop: Job? = null

    private var startedAt = 0L
    private var listenedMs = 0L
    private var wasPlaying = false
    private var lastTick = 0L
    private var lastPos = 0L
    private var lastSave = 0L
    private var closed = true
    private var previewJob: Job? = null
    private var preview: ExoPlayer? = null

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.value = _state.value.copy(playing = isPlaying)
                if (isPlaying) { lastTick = SystemClock.elapsedRealtime(); bell.resume(); startLoop() } else { saveProgress(); bell.pause() }
            }

            override fun onPlaybackStateChanged(s: Int) {
                if (s == Player.STATE_ENDED) finish(completed = true)
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e("GuanXi", "播放失败 ${_state.value.spec?.sessionId}", error)
                if (!closed) record(completed = false)
                player.stop()
                clear()
                _notice.value = "这段声音没能播放。已经听过的部分保存好了，可以再试一次。"
            }

            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && player.currentMediaItemIndex == 1) {
                    record(completed = true)
                    _state.value = _state.value.copy(extending = true, lineIndex = -1)
                }
            }

            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    lastPos = player.currentPosition
                    bell.stop()
                    publish()
                }
            }
        })
    }

    fun applySettings(s: Settings) {
        val duckChanged = s.duckDb != settings.duckDb
        settings = s
        player.volume = if (_state.value.spec?.voiceFile != null) s.voiceVolume else 1f
        if (duckChanged) _state.value.spec?.let { buildEnvelope(it) }
        kick()
    }

    /** 装载并播放。[resumeAt] 用于恢复上次进度。 */
    fun start(spec: SessionSpec, resumeAt: Long = 0, play: Boolean = true) {
        stopPreview()
        if (!closed) record(completed = false)
        bell.stop()
        _finished.value = null
        closed = false
        startedAt = System.currentTimeMillis()
        listenedMs = 0
        wasPlaying = false
        lastPos = resumeAt
        lastSave = 0
        buildEnvelope(spec)
        duck.value = 1f
        master.value = 0f
        _state.value = PlayerState(spec = spec, positionMs = resumeAt, mix = spec.mix)
        syncLayers(spec.mix)
        player.volume = if (spec.voiceFile != null) settings.voiceVolume else 1f
        player.setMediaSources(sources(spec), 0, resumeAt)
        player.prepare()
        player.playWhenReady = play
    }

    private fun sources(spec: SessionSpec): List<MediaSource> {
        val meta = MediaMetadata.Builder().setTitle(spec.title).setArtist(spec.subtitle.ifBlank { "观息" }).setAlbumTitle("观息")
            .setArtworkUri(Uri.parse("asset:///covers/${spec.courseId ?: "default"}.webp"))
            .setDurationMs(if (spec.endless) null else spec.totalMs).build()
        fun silence(ms: Long, id: String) = SilenceMediaSource.Factory().setDurationUs(ms * 1000).createMediaSource().also {
            it.updateMediaItem(MediaItem.Builder().setMediaId(id).setUri("silence://$id").setMediaMetadata(meta).build())
        }
        val main: MediaSource = spec.voiceFile?.let {
            ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context)).createMediaSource(
                MediaItem.Builder().setMediaId(spec.sessionId ?: spec.title).setUri("asset:///$it").setMediaMetadata(meta).build()
            )
        } ?: silence(spec.totalMs, "timer")
        return if (spec.extendMs > 0) listOf(main, silence(spec.extendMs, "extend")) else listOf(main)
    }

    private fun buildEnvelope(spec: SessionSpec) {
        val cues = repo.courseOfSession(spec.sessionId)?.session(spec.sessionId)?.tracks?.get(spec.voiceId)?.cues.orEmpty()
        envelope = DuckEnvelope(cues.map { it[0]..it[1] }, settings.duckDb)
    }

    /** 播放途中更换引导者：对齐到同一句话，再用新的声音继续，不重新计时。 */
    fun switchVoice(voice: String) {
        val old = _state.value.spec ?: return
        val session = repo.courseOfSession(old.sessionId)?.session(old.sessionId) ?: return
        val (id, track) = session.trackFor(voice)
        if (id == old.voiceId || _state.value.extending) return
        val pos = player.currentPosition
        val from = old.voiceId?.let { session.tracks[it] }?.cues.orEmpty()
        val i = from.indexOfFirst { it[1] > pos }
        // 正在说话就从这一句重来；处在停顿中则保持与下一句的距离
        val at = if (i < 0) pos else track.cues[i][0] - (from[i][0] - pos).coerceIn(300, track.cues[i][0])
        val spec = old.copy(voiceId = id, voiceFile = track.file, totalMs = track.durationMs)
        val play = player.playWhenReady
        buildEnvelope(spec)
        _state.value = _state.value.copy(spec = spec)
        lastPos = at
        player.setMediaSources(sources(spec), 0, at.coerceIn(0, spec.totalMs - 1000))
        player.prepare()
        player.playWhenReady = play
    }

    fun toggle() = if (player.isPlaying) player.pause() else player.play()
    fun pause() = player.pause()
    fun seekTo(ms: Long) = player.seekTo(ms.coerceIn(0, _state.value.spec?.totalMs ?: 0))

    /** 实时调整环境音组合，不打断播放。 */
    fun setMix(mix: List<SoundLevel>) {
        if (_state.value.spec == null) return
        _state.value = _state.value.copy(mix = mix)
        syncLayers(mix)
        kick()
    }

    /** 用户主动结束。练习满一分钟才记录，避免误触产生假数据。 */
    fun stop() {
        if (_state.value.extending) { player.stop(); clear(); return }
        finish(completed = false)
    }

    fun consumeNotice() { _notice.value = null }

    fun consumeFinished() { _finished.value = null }

    private fun finish(completed: Boolean) {
        val spec = _state.value.spec ?: return
        val done = completed || (spec.kind == SessionSpec.Kind.TIMER && spec.endless)
        val secs = record(done)
        player.stop()
        if (spec.kind != SessionSpec.Kind.SOUNDSCAPE && secs >= MIN_RECORD_SEC) _finished.value = Finished(spec, secs, done, startedAt)
        clear()
    }

    private fun clear() {
        loop?.cancel(); loop = null
        layers.values.forEach { it.release() }
        layers.clear()
        player.clearMediaItems()
        _state.value = PlayerState()
    }

    private fun record(completed: Boolean): Int {
        val spec = _state.value.spec ?: return 0
        if (closed) return (listenedMs / 1000).toInt()
        closed = true
        val secs = (listenedMs / 1000).toInt()
        if (completed) spec.sessionId?.let { id -> scope.launch { dao.clearProgress(id) } } else saveProgress(force = true)
        if (spec.kind != SessionSpec.Kind.SOUNDSCAPE && secs >= MIN_RECORD_SEC) {
            val row = Practice(
                startedAt = startedAt, seconds = secs, plannedSeconds = if (spec.endless) secs else (spec.practiceMs / 1000).toInt(),
                courseId = spec.courseId, sessionId = spec.sessionId, title = spec.title,
                ambience = _state.value.mix.joinToString(",") { it.id }, completed = completed,
            )
            scope.launch { dao.addPractice(row) }
        }
        return secs
    }

    private fun saveProgress(force: Boolean = false) {
        val spec = _state.value.spec ?: return
        val sid = spec.sessionId ?: return
        if ((closed && !force) || _state.value.extending) return
        val pos = player.currentPosition
        // 刚开始或临近结束时不留进度
        if (pos < 15_000 || pos > spec.totalMs - 15_000) return
        lastSave = SystemClock.elapsedRealtime()
        scope.launch { dao.saveProgress(Progress(sid, spec.courseId!!, pos, spec.totalMs, System.currentTimeMillis())) }
    }

    private fun syncLayers(mix: List<SoundLevel>) {
        val want = mix.filter { it.volume > 0.01f }.take(MAX_LAYERS).associateBy { it.id }
        layers.forEach { (id, l) -> l.target = want[id]?.volume ?: 0f }
        want.forEach { (id, v) ->
            if (id !in layers) repo.sound(id)?.let { layers[id] = LoopLayer(context, it).apply { target = v.volume } }
        }
    }

    private fun groupVolume(id: String) = if (repo.sound(id)?.group == "music") settings.musicVolume else settings.natureVolume

    private fun kick() { if (_state.value.spec != null) startLoop(restart = true) }

    private fun startLoop(restart: Boolean = false) {
        if (loop?.isActive == true && !restart) return
        loop?.cancel()
        loop = scope.launch(Dispatchers.Main.immediate) {
            while (isActive) { delay(tick()) }
        }
    }

    /** 推进一帧混音，返回到下一帧的等待时间。声音稳定时会拉长间隔以省电。 */
    private fun tick(): Long {
        val spec = _state.value.spec ?: return 500
        val now = SystemClock.elapsedRealtime()
        val real = (now - lastTick).coerceIn(1, 15_000)
        val dt = real.coerceAtMost(1000)            // 音量平滑按最多一秒推进，避免卡顿后突变
        lastTick = now
        val playing = player.isPlaying
        val pos = player.currentPosition
        val extending = _state.value.extending
        if (playing && !extending) listenedMs += if (wasPlaying) real else dt      // 主线程偶尔卡住时，听过的时间也不少记
        wasPlaying = playing

        // 提示音：上一帧与这一帧之间跨过的事件
        if (playing && !extending) {
            spec.bells.forEach { if (it.atMs in (lastPos + 1)..pos || (lastPos == 0L && it.atMs == 0L && pos < 500)) bell.strike(it.bell, settings.bellVolume) }
            lastPos = pos
            if (now - lastSave > 10_000) saveProgress()
        }

        val total = if (extending) spec.extendMs else spec.totalMs
        val fade = when {
            spec.endless || (spec.extendMs > 0 && !extending) -> 1f
            else -> ((total - pos) / (if (extending) 60_000f else spec.fadeOutMs.toFloat())).coerceIn(0f, 1f)
        }
        val duckTarget = if (extending) 1f else envelope.target(pos)
        val d = duck.step(duckTarget, dt)
        val mTarget = if (playing) 1f else 0f
        val m = master.step(mTarget, dt)
        var busy = !duck.settled(duckTarget) || !master.settled(mTarget) || fade < 1f
        var nextCross = Long.MAX_VALUE
        val it = layers.entries.iterator()
        while (it.hasNext()) {
            val (id, l) = it.next()
            val t = l.target * groupVolume(id)
            val v = l.volume.step(t, dt)
            l.setRunning(playing || m > 0.01f)
            l.tick(v * d * m * fade)
            if (!l.volume.settled(t)) busy = true
            if (l.target == 0f && v == 0f) { l.release(); it.remove() } else nextCross = min(nextCross, l.untilBusy())
        }
        publish()
        if (!playing && m <= 0.01f) { loop?.cancel(); return 1000 }
        if (busy || nextCross < 60) return 40
        val nextBell = spec.bells.firstOrNull { b -> b.atMs > pos }?.let { b -> b.atMs - pos } ?: Long.MAX_VALUE
        return minOf(500L, nextCross, envelope.untilChange(pos) ?: 500L, nextBell).coerceAtLeast(20)
    }

    private fun publish() {
        val s = _state.value
        val spec = s.spec ?: return
        val pos = player.currentPosition.coerceIn(0, if (s.extending) spec.extendMs else spec.totalMs)
        _state.value = s.copy(positionMs = pos, lineIndex = if (s.extending) -1 else envelope.speaking(pos))
    }

    /** 试听引导者声音。占用独立播放器，不影响练习记录。 */
    fun preview(file: String, onEnd: () -> Unit = {}) {
        stopPreview()
        player.pause()
        val p = ExoPlayer.Builder(context).setAudioAttributes(LoopLayer.ATTRS, true).setHandleAudioBecomingNoisy(true).build()
        preview = p
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(s: Int) { if (s == Player.STATE_ENDED) { stopPreview(); onEnd() } }
        })
        p.setMediaItem(MediaItem.fromUri("asset:///$file"))
        p.volume = settings.voiceVolume
        p.prepare(); p.play()
    }

    fun stopPreview() { preview?.release(); preview = null; previewJob?.cancel() }

    /** 供系统"继续播放"入口与首页恢复使用。 */
    suspend fun lastSpec(s: Settings): Pair<SessionSpec, Long>? {
        val p = dao.progressNow().firstOrNull() ?: return null
        val c = repo.course(p.courseId) ?: return null
        val session = c.session(p.sessionId) ?: return null
        return SessionSpec.course(c, session, s) to p.positionMs
    }

    companion object {
        const val MIN_RECORD_SEC = 60
        const val MAX_LAYERS = 6
    }
}
