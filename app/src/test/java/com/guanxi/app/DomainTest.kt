package com.guanxi.app

import com.guanxi.app.ui.components.clock
import com.guanxi.app.ui.components.clockLeft
import com.guanxi.app.ui.components.left
import com.guanxi.app.ui.components.seconds
import com.guanxi.app.data.Mood
import com.guanxi.app.data.Practice
import com.guanxi.app.domain.DayPart
import com.guanxi.app.domain.Plan
import com.guanxi.app.domain.Recommend
import com.guanxi.app.domain.StatsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DomainTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 3, 12) // 周四
    private fun at(d: LocalDate, h: Int = 9) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun p(d: LocalDate, min: Int, c: String? = "intro_01", amb: String = "", done: Boolean = true, h: Int = 9) =
        Practice(startedAt = at(d, h), seconds = min * 60, plannedSeconds = min * 60, courseId = c, sessionId = c, title = "x", ambience = amb, completed = done)

    @Test fun `统计：总时长、次数、天数、周月年`() {
        val l = listOf(p(today, 10, amb = "waves,music"), p(today, 5, "emo_sad", "waves", h = 21), p(today.minusDays(3), 20), p(today.minusDays(40), 30), p(today.minusDays(500), 7))
        val s = StatsCalculator.compute(l, emptyList(), today, zone)
        assertEquals(72, s.totalMinutes); assertEquals(5, s.count); assertEquals(4, s.days)
        assertEquals(LocalDate.of(2026, 3, 9), s.week.first().date)
        assertEquals(listOf(20, 0, 0, 15, 0, 0, 0), s.week.map { it.minutes })
        assertEquals(31, s.month.size); assertEquals(15, s.month[11].minutes)
        assertEquals(3, s.year.size)
        assertEquals("intro_01", s.topCourse); assertEquals("waves", s.topAmbience)
    }

    @Test fun `没有数据时不编造`() {
        val s = StatsCalculator.compute(emptyList(), emptyList(), today, zone)
        assertEquals(0, s.totalMinutes); assertNull(s.moodChange); assertNull(s.topCourse); assertNull(s.topAmbience)
    }

    @Test fun `只有成对的前后记录才计算变化`() {
        fun m(ph: String, sc: Int, k: Long?) = Mood(at = at(today), phase = ph, pairKey = k, moods = "", score = sc)
        val s = StatsCalculator.compute(emptyList(), listOf(m("before", 4, 1), m("after", 7, 1), m("before", 5, 2), m("after", 6, 2), m("before", 1, 3), m("free", 10, null), m("after", 9, null)), today, zone)
        assertEquals(2, s.moodPairs); assertEquals(2f, s.moodChange!!, 0.001f)
    }

    @Test fun `跨零点按本地日期归日`() {
        val late = Practice(startedAt = today.atTime(23, 50).atZone(zone).toInstant().toEpochMilli(), seconds = 1200, plannedSeconds = 1200, title = "", completed = true)
        assertEquals(20, StatsCalculator.compute(listOf(late), emptyList(), today, zone).week[3].minutes)
    }

    @Test fun `陪伴语不含催促与内疚`() {
        val bad = listOf("连续", "中断", "断签", "加油", "坚持", "落后", "应该")
        listOf(emptyList(), listOf(p(today, 10)), listOf(p(today.minusDays(2), 10)), listOf(p(today.minusDays(90), 10))).forEach { l ->
            val t = StatsCalculator.companion(StatsCalculator.compute(l, emptyList(), today, zone), today)
            assertTrue(t.isNotBlank()); assertFalse(bad.any { it in t })
        }
    }

    @Test fun `推荐：时段、心情与入门进度`() {
        assertEquals("intro_01", Recommend.pick(10, emptyList(), emptySet()).courseId)
        assertEquals("intro_03", Recommend.pick(10, emptyList(), setOf("intro_01", "intro_02")).courseId)
        assertEquals("emo_anxiety", Recommend.pick(10, listOf("焦虑"), emptySet()).courseId)
        assertEquals("sleep_letgo", Recommend.pick(23, listOf("焦虑"), emptySet()).courseId)
        assertEquals("sleep_scan", Recommend.pick(22, emptyList(), emptySet()).courseId)
        assertEquals("sleep_midnight", Recommend.pick(3, emptyList(), emptySet()).courseId)
    }

    @Test fun `播放时间：标称时长不多一秒，已过加剩余等于总长`() {
        assertEquals("20:00", clock(1_200_006)); assertEquals("20:00", clockLeft(1_200_006, 0)); assertEquals("00:00", clockLeft(1_200_006, 1_200_006))
        assertEquals("1:30:00", clock(5_400_000)); assertEquals("00:10", clockLeft(10_000, 400))
        for (p in 0L..1_200_000L step 777) assertEquals(1200, seconds(p) + left(1_200_006, p) / 1000)
    }

    @Test fun `一天四个时段`() {
        assertEquals(DayPart.DAWN, DayPart.of(6)); assertEquals(DayPart.DAY, DayPart.of(13)); assertEquals(DayPart.DUSK, DayPart.of(18)); assertEquals(DayPart.NIGHT, DayPart.of(2))
    }

    @Test fun `三十天计划按完成推进，允许乱序`() {
        assertEquals(1, Plan.next(emptySet())); assertEquals(2, Plan.next(setOf("plan_01", "plan_05")))
        assertNull(Plan.next((1..30).map(Plan::id).toSet())); assertEquals("观察情绪与念头", Plan.stageOf(15).first)
        assertEquals((1..30).toList(), Plan.stages.flatMap { it.second.toList() })
    }
}
