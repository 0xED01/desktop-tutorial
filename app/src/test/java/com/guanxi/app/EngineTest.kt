package com.guanxi.app

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.guanxi.app.audio.SessionSpec
import com.guanxi.app.data.Settings
import com.guanxi.app.data.SoundLevel
import com.guanxi.app.data.TimerPlan
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** 真实 PlayerEngine + 真实 ExoPlayer，时间由测试推进。设备层（AudioTrack、解码器）由 Robolectric 模拟，因此不验证听感。 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class EngineTest {
    private val app = ApplicationProvider.getApplicationContext<GuanXiApp>()
    private val engine get() = app.engine

    private fun run(ms: Long) {
        var left = ms
        while (left > 0) { val d = minOf(left, 100); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(d)); Thread.sleep(1); left -= d }
    }

    private fun waitUntil(what: String, ok: () -> Boolean) {
        repeat(400) { if (ok()) return; run(50); Thread.sleep(5) }
        throw AssertionError("等待超时：$what，状态 ${engine.state.value}，播放器 ${engine.player.playbackState} ${engine.player.playerError}")
    }

    /** 计时：开始、暂停、继续、结束，写入一条真实记录 */
    @Test fun timerRecordsPractice() {
        engine.start(SessionSpec.timer(TimerPlan(minutes = 5, prepSec = 0)))
        waitUntil("开始播放") { engine.state.value.playing }
        run(70_000)
        engine.pause(); run(500)
        assertFalse(engine.state.value.playing)
        val p = engine.state.value.positionMs
        run(20_000)
        assertEquals("暂停时进度不走", p, engine.state.value.positionMs)
        engine.toggle(); waitUntil("继续") { engine.state.value.playing }
        run(3_000)
        engine.stop()
        val f = engine.finished.value
        assertNotNull(f); assertFalse(f!!.completed)
        assertTrue("只累计真正播放的时间：${f.seconds}", f.seconds in 60..90)
        waitUntil("写库") { runBlocking { app.dao.practicesNow().size == 1 } }
        assertNull(engine.state.value.spec)
    }

    /** 不足一分钟不留记录 */
    @Test fun shortSessionIsNotRecorded() {
        engine.start(SessionSpec.timer(TimerPlan(minutes = 5)))
        waitUntil("开始播放") { engine.state.value.playing }
        run(10_000); engine.stop(); run(500)
        assertNull(engine.finished.value)
        assertEquals(0, runBlocking { app.dao.practicesNow().size })
    }

    /** 走到终点自动结束 */
    @Test fun timerCompletes() {
        engine.start(SessionSpec.timer(TimerPlan(minutes = 2, prepSec = 5)))
        waitUntil("开始播放") { engine.state.value.playing }
        run(65_000)
        engine.seekTo(125_000)
        waitUntil("自动结束") { engine.finished.value != null }
        assertTrue(engine.finished.value!!.completed)
        assertNull(engine.state.value.spec)
    }

    /** 实时增减环境音，不影响主轨 */
    @Test fun mixChangesWhilePlaying() {
        engine.start(SessionSpec.soundscape(listOf(SoundLevel("waves", .5f)), 10))
        waitUntil("开始播放") { engine.state.value.playing }
        run(2_000)
        engine.setMix(listOf(SoundLevel("fire", .5f), SoundLevel("music", .3f)))
        run(3_000)
        assertEquals(listOf("fire", "music"), engine.state.value.mix.map { it.id })
        assertTrue(engine.state.value.playing)
        engine.stop(); run(300)
        assertNull("环境音不弹练习后记录", engine.finished.value)
    }

    @Test fun courseSpecMatchesTrack() {
        val c = app.repo.course("sleep_scan")!!
        val s = SessionSpec.course(c, c.sessions.first(), Settings(sleepExtendMin = 30))
        assertEquals(30 * 60_000L, s.extendMs)
        assertTrue(s.bells.all { it.atMs < s.totalMs })
    }
}
