package com.guanxi.app.domain

import com.guanxi.app.data.Mood
import com.guanxi.app.data.Practice
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class DayMinutes(val date: LocalDate, val minutes: Int)

data class Stats(
    val totalMinutes: Int, val count: Int, val days: Int,
    val week: List<DayMinutes>, val month: List<DayMinutes>, val year: Map<LocalDate, Int>,
    /** 练习前后心情分的平均变化；没有成对记录时为 null，绝不编造。 */
    val moodChange: Float?, val moodPairs: Int, val topCourse: String?, val topAmbience: String?,
)

object StatsCalculator {
    fun dateOf(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun compute(practices: List<Practice>, moods: List<Mood>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Stats {
        val secByDay = practices.groupBy { dateOf(it.startedAt, zone) }.mapValues { (_, l) -> l.sumOf { it.seconds } }
        fun min(d: LocalDate) = ((secByDay[d] ?: 0) + 30) / 60
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val pairs = moods.filter { it.pairKey != null }.groupBy { it.pairKey }.values.mapNotNull { l ->
            val b = l.firstOrNull { it.phase == "before" }
            val a = l.firstOrNull { it.phase == "after" }
            if (a != null && b != null) a.score - b.score else null
        }
        fun <T> top(l: List<T>) = l.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        return Stats(
            totalMinutes = (practices.sumOf { it.seconds.toLong() } / 60).toInt(), count = practices.size, days = secByDay.size,
            week = (0L..6L).map { monday.plusDays(it) }.map { DayMinutes(it, min(it)) },
            month = (1..today.lengthOfMonth()).map { today.withDayOfMonth(it) }.map { DayMinutes(it, min(it)) },
            year = secByDay.filterKeys { it > today.minusDays(371) }.mapValues { (d, _) -> min(d) },
            moodChange = if (pairs.isEmpty()) null else pairs.average().toFloat(), moodPairs = pairs.size,
            topCourse = top(practices.mapNotNull { it.courseId }), topAmbience = top(practices.flatMap { p -> p.ambience.split(",").filter { it.isNotBlank() } }),
        )
    }

    /** 温和的陪伴语。只描述已经发生的事，不催促、不比较、不提"中断"。 */
    fun companion(s: Stats, today: LocalDate): String {
        val todayMin = s.week.firstOrNull { it.date == today }?.minutes ?: 0
        return when {
            s.count == 0 -> "还没有记录。什么时候开始，都刚刚好。"
            todayMin > 0 -> "今天，你为自己留出了 $todayMin 分钟。"
            s.week.sumOf { it.minutes } > 0 -> "这周，你已经陪自己坐过 ${s.week.count { it.minutes > 0 }} 天。"
            else -> "你一共安静地坐过 ${s.totalMinutes} 分钟，它们都还在。"
        }
    }
}

/** 三十天计划。按"完成了几天"推进，而不是按日历，中间停多久都可以接着走。 */
object Plan {
    val stages = listOf("建立呼吸觉察" to 1..7, "培养身体觉察" to 8..14, "观察情绪与念头" to 15..21, "融入日常生活" to 22..30)
    fun id(day: Int) = "plan_%02d".format(day)
    fun next(done: Set<String>): Int? = (1..30).firstOrNull { id(it) !in done }
    fun count(done: Set<String>) = (1..30).count { id(it) in done }
    fun stageOf(day: Int) = stages.first { day in it.second }
}
