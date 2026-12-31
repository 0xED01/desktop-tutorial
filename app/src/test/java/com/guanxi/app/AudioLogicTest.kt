package com.guanxi.app

import com.guanxi.app.audio.DuckEnvelope
import com.guanxi.app.audio.SessionSpec
import com.guanxi.app.audio.Smoother
import com.guanxi.app.data.Course
import com.guanxi.app.data.CourseSession
import com.guanxi.app.data.Line
import com.guanxi.app.data.Settings
import com.guanxi.app.data.SoundLevel
import com.guanxi.app.data.TimerPlan
import com.guanxi.app.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioLogicTest {
    private val env = DuckEnvelope(listOf(10_000L..12_000L, 13_000L..15_000L, 40_000L..42_000L), 6f)

    @Test fun `说话前提前压低，说完后延迟恢复`() {
        assertEquals(1f, env.target(5_000), 0f)
        assertEquals(0.501f, env.target(9_200), 0.01f)
        assertEquals(0.501f, env.target(11_000), 0.01f)
        assertEquals("两句之间只隔一秒，背景声不应抬起来", 0.501f, env.target(12_600), 0.01f)
        assertEquals(1f, env.target(16_000), 0f)
        assertEquals(1f, env.target(60_000), 0f)
    }

    @Test fun `下一次变化的时间不会错过`() {
        assertEquals(4_100L, env.untilChange(5_000))
        assertEquals(701L, env.untilChange(15_000))
        assertNull(env.untilChange(60_000))
    }

    @Test fun `字幕对应当前句子`() {
        assertEquals(-1, env.speaking(5_000)); assertEquals(0, env.speaking(11_000)); assertEquals(1, env.speaking(14_000)); assertEquals(-1, env.speaking(30_000)); assertEquals(2, env.speaking(41_000))
    }

    @Test fun `恢复比压低慢，且最终到位`() {
        val down = Smoother(1f, 380f, 1500f).step(0.5f, 400)
        val up = Smoother(0.5f, 380f, 1500f).step(1f, 400)
        assertTrue(1f - down > up - 0.5f)
        val s = Smoother(0.5f, 380f, 1500f)
        repeat(400) { s.step(1f, 40) }
        assertTrue(s.settled(1f))
    }

    @Test fun `计时器时间轴`() {
        val s = SessionSpec.timer(TimerPlan(minutes = 20, prepSec = 10, intervalMin = 5))
        assertEquals(10_000 + 20 * 60_000 + 9_000L, s.totalMs)
        assertEquals(20 * 60_000L, s.practiceMs)
        assertEquals(listOf(10_000L, 310_000L, 610_000L, 910_000L, 1_210_000L), s.bells.map { it.atMs })
        assertEquals("bowl_high", s.bells[1].bell)
    }

    @Test fun `计时器边界：1 分钟、180 分钟、不限时、完全静音`() {
        assertEquals(60_000L, SessionSpec.timer(TimerPlan(minutes = 1)).practiceMs)
        assertEquals(180 * 60_000L, SessionSpec.timer(TimerPlan(minutes = 180)).practiceMs)
        val endless = SessionSpec.timer(TimerPlan(endless = true, intervalMin = 30))
        assertTrue(endless.endless && endless.bells.none { it.atMs == endless.totalMs })
        val silent = SessionSpec.timer(TimerPlan(silent = true, intervalMin = 5, mix = listOf(SoundLevel("waves", 1f))))
        assertTrue(silent.bells.isEmpty() && silent.mix.isEmpty())
    }

    private fun course(part: String, bellEnd: Boolean = true) = Course("c", part, 1, "t", "s", "", "", "", "", "dawn", ambience = listOf(SoundLevel("stream", .4f)),
        sessions = listOf(CourseSession("c", 10, true, bellEnd, listOf(Line("一", "plain")), mapOf("A" to Track("a.opus", 600_000, listOf(listOf(8000L, 9000L)))))))

    @Test fun `课程时间轴：提示音位置、睡眠淡出与延续`() {
        val c = course("intro")
        val s = SessionSpec.course(c, c.sessions[0], Settings())
        assertEquals(listOf(400L, 591_000L), s.bells.map { it.atMs })
        assertEquals(0, s.extendMs)
        val z = course("sleep", bellEnd = false)
        val n = SessionSpec.course(z, z.sessions[0], Settings(sleepExtendMin = 30))
        assertTrue("睡眠课程不应有结束提示音", n.bells.none { it.atMs > 1000 })
        assertEquals(30 * 60_000L, n.extendMs)
        assertTrue(n.fadeOutMs >= 60_000)
    }

    @Test fun `所选引导者未录制时回退`() {
        val c = course("intro")
        assertEquals("A", SessionSpec.course(c, c.sessions[0], Settings(voice = "C")).voiceId)
    }

    @Test fun `用户自定义的环境音优先`() {
        val c = course("intro")
        val mine = listOf(SoundLevel("fire", .8f))
        assertEquals(mine, SessionSpec.course(c, c.sessions[0], Settings(courseMix = mapOf("c" to mine))).mix)
    }

    @Test fun `环境音定时`() {
        assertTrue(SessionSpec.soundscape(emptyList()).endless)
        val s = SessionSpec.soundscape(emptyList(), 30)
        assertEquals(30 * 60_000L, s.totalMs); assertEquals(60_000L, s.fadeOutMs)
    }
}
