package com.guanxi.app.domain

import com.guanxi.app.data.Practice

enum class DayPart(val greeting: String, val scene: String) {
    DAWN("清晨好", "dawn"), DAY("你好", "mountain"), DUSK("傍晚好", "sunset"), NIGHT("夜深了", "night");

    companion object {
        fun of(hour: Int) = when (hour) { in 5..8 -> DAWN; in 9..16 -> DAY; in 17..19 -> DUSK; else -> NIGHT }
    }
}

object Moods {
    val all = listOf("平静", "放松", "快乐", "疲惫", "压力", "焦虑", "烦躁", "悲伤", "孤独")
}

data class Suggestion(val courseId: String, val reason: String)

/** 本地规则推荐：先看此刻心情，再看时间，最后看练习到了哪一步。规则透明，不做任何画像。 */
object Recommend {
    private val byMood = mapOf(
        "焦虑" to Suggestion("emo_anxiety", "心里不安的时候，先回到一次呼吸"),
        "压力" to Suggestion("day_release", "把肩上的东西，暂时放一放"),
        "烦躁" to Suggestion("emo_irritated", "烦躁也可以被好好看见"),
        "悲伤" to Suggestion("emo_sad", "难过的时候，不用急着好起来"),
        "孤独" to Suggestion("emo_lonely", "陪自己坐一会儿"),
        "疲惫" to Suggestion("body_10", "让身体先歇一歇"),
        "快乐" to Suggestion("emo_kindness", "把这份暖意，也分一点给自己和别人"),
        "放松" to Suggestion("breath_free", "趁着松弛，自由地呼吸一会儿"),
    )

    fun pick(hour: Int, moods: List<String>, done: Set<String>): Suggestion {
        val late = hour >= 21 || hour < 5
        val mood = moods.firstNotNullOfOrNull { byMood[it] }
        if (late) return when {
            mood != null && moods.any { it == "焦虑" || it == "压力" } -> Suggestion("sleep_letgo", "睡前，把今天轻轻放下")
            hour in 1..4 -> Suggestion("sleep_midnight", "醒来了也没关系，不用急着睡回去")
            else -> Suggestion("sleep_scan", "让身体，一处一处地睡下")
        }
        if (mood != null) return mood
        // 入门七天，按顺序来
        (1..7).map { "intro_0$it" }.firstOrNull { it !in done }?.let { return Suggestion(it, if (it == "intro_01") "从这里开始，不需要任何经验" else "接着走入门的下一步") }
        return when (hour) {
            in 5..8 -> Suggestion("day_morning", "慢一点醒来")
            in 9..11 -> Suggestion("breath_nose", "给上午一点清明")
            in 12..13 -> Suggestion("day_noon", "午后，短短地歇一下")
            in 14..16 -> Suggestion("day_pause", "从屏幕前，抬起头来")
            in 17..18 -> Suggestion("day_release", "一天的事，先到这里")
            else -> Suggestion("body_20", "夜里，慢慢回到身体")
        }
    }

    fun doneCourses(p: List<Practice>) = p.filter { it.completed }.mapNotNull { it.courseId }.toSet()
}
