package com.guanxi.app.audio

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.guanxi.app.data.Sound
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 单个环境音图层。两个播放器交替播放，首尾用等功率曲线交叉淡化 [XFADE_MS]，
 * 因此素材本身不必是完美循环，也听不出接缝。
 */
@UnstableApi
internal class LoopLayer(context: Context, private val sound: Sound) {
    private val app = context.applicationContext
    private val players = arrayOfNulls<ExoPlayer>(2)
    private var cur = 0
    private var crossing = false
    val volume = Smoother(0f, downMs = 450f, upMs = 1100f)
    var target = 0f
    private var running = false

    private fun player(i: Int) = players[i] ?: ExoPlayer.Builder(app)
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(8_000, 16_000, 500, 1_000).build())
        .setAudioAttributes(ATTRS, false)
        .build().also {
            it.setMediaItem(MediaItem.fromUri("asset:///${sound.file}"))
            it.volume = 0f
            it.prepare()
            players[i] = it
        }

    fun setRunning(run: Boolean) {
        if (run == running) return
        running = run
        if (run) {
            player(cur).play()
            if (crossing) player(1 - cur).play()
        } else players.forEach { it?.pause() }
    }

    fun tick(gain: Float) {
        val p = player(cur)
        val dur = if (p.duration == C.TIME_UNSET) sound.durationMs else p.duration
        val left = dur - p.currentPosition
        if (p.playbackState == Player.STATE_ENDED && !crossing) { p.seekTo(0); p.play() }
        if (!crossing && running && dur > 0 && left in 1..XFADE_MS) {
            crossing = true
            player(1 - cur).run { seekTo(0); play() }
        }
        if (crossing) {
            val x = (1f - left.coerceAtLeast(0) / XFADE_MS.toFloat()).coerceIn(0f, 1f)
            p.volume = gain * cos(x * PI / 2).toFloat()
            player(1 - cur).volume = gain * sin(x * PI / 2).toFloat()
            if (x >= 1f || p.playbackState == Player.STATE_ENDED) {
                p.pause(); p.seekTo(0)
                cur = 1 - cur
                crossing = false
            }
        } else p.volume = gain
    }

    /** 交叉淡化期间需要高频刷新；其余时间返回距离下次交叉的毫秒数。 */
    fun untilBusy(): Long {
        if (crossing) return 0
        val p = players[cur] ?: return 0
        val dur = if (p.duration == C.TIME_UNSET) return 200 else p.duration
        return (dur - p.currentPosition - XFADE_MS).coerceAtLeast(0)
    }

    fun release() = players.indices.forEach { players[it]?.release(); players[it] = null }

    companion object {
        const val XFADE_MS = 7_000L
        val ATTRS: AudioAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
    }
}

/** 柔和提示音。独立播放器，互不打断主轨。 */
@UnstableApi
internal class BellPlayer(context: Context, private val file: (String) -> String?) {
    private val app = context.applicationContext
    private var player: ExoPlayer? = null

    fun strike(bell: String, volume: Float) {
        val f = file(bell) ?: return
        val p = player ?: ExoPlayer.Builder(app).setAudioAttributes(LoopLayer.ATTRS, false).build().also { player = it }
        p.setMediaItem(MediaItem.fromUri("asset:///$f"))
        p.volume = volume
        p.prepare()
        p.play()
    }

    fun pause() { player?.pause() }
    fun resume() { player?.takeIf { it.playbackState == Player.STATE_READY }?.play() }
    fun stop() { player?.stop() }
    fun release() { player?.release(); player = null }
}
