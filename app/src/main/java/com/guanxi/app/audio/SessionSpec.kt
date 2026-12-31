package com.guanxi.app.audio

import com.guanxi.app.data.Course
import com.guanxi.app.data.CourseSession
import com.guanxi.app.data.Settings
import com.guanxi.app.data.SoundLevel
import com.guanxi.app.data.TimerPlan
import kotlinx.serialization.Serializable

@Serializable
data class BellEvent(val atMs: Long, val bell: String)

/**
 * 一次播放所需的全部信息：课程、计时器、纯环境音三种场景统一成一条时间轴。
 * [voiceFile] 为空时，主轨是一段等长的静默，用来承载进度与锁屏控制。
 */
@Serializable
data class SessionSpec(
    val kind: Kind,
    val title: String,
    val subtitle: String,
    val courseId: String? = null,
    val sessionId: String? = null,
    val voiceId: String? = null,
    val voiceFile: String? = null,
    val cover: String? = null,
    val totalMs: Long,
    val prepMs: Long = 0,
    /** 结束音之后留给余韵的时间，不计入练习时长。 */
    val tailMs: Long = 0,
    val endless: Boolean = false,
    val bells: List<BellEvent> = emptyList(),
    val mix: List<SoundLevel> = emptyList(),
    val fadeOutMs: Long = 6_000,
    val extendMs: Long = 0,
) {
    enum class Kind { COURSE, TIMER, SOUNDSCAPE }

    val practiceMs get() = totalMs - prepMs - tailMs

    companion object {
        const val ENDLESS_MS = 12 * 3600_000L
        private const val BELL_TAIL = 9_000L

        fun course(course: Course, session: CourseSession, s: Settings, startBell: String = "bowl_mid", endBell: String = "bowl_mid"): SessionSpec {
            val (voice, track) = session.trackFor(s.voice)
            val sleep = course.part == "sleep"
            return SessionSpec(
                kind = Kind.COURSE, title = course.title, subtitle = course.sub, courseId = course.id, sessionId = session.id,
                voiceId = voice, voiceFile = track.file, cover = course.cover, totalMs = track.durationMs,
                bells = buildList {
                    if (session.bellStart) add(BellEvent(400, startBell))
                    if (session.bellEnd) add(BellEvent(track.durationMs - BELL_TAIL, endBell))
                },
                mix = s.courseMix[course.id] ?: course.ambience,
                fadeOutMs = if (sleep) 90_000 else 7_000,
                extendMs = if (sleep) s.sleepExtendMin * 60_000L else 0,
            )
        }

        fun timer(p: TimerPlan): SessionSpec {
            val prep = p.prepSec * 1000L
            val main = if (p.endless) ENDLESS_MS else p.minutes * 60_000L
            val tail = if (p.endless || p.silent || p.endBell == NONE) 0 else BELL_TAIL
            val bells = buildList {
                if (p.silent) return@buildList
                if (p.startBell != NONE) add(BellEvent(prep, p.startBell))
                if (p.intervalMin > 0) {
                    var t = p.intervalMin * 60_000L
                    // 离结束不足 30 秒的间隔提醒省略，避免与结束音重叠
                    while (t < main - 30_000) { add(BellEvent(prep + t, p.intervalBell)); t += p.intervalMin * 60_000L }
                }
                if (!p.endless && p.endBell != NONE) add(BellEvent(prep + main, p.endBell))
            }
            return SessionSpec(
                kind = Kind.TIMER, title = "自由静坐", subtitle = if (p.endless) "不限时" else "${p.minutes} 分钟",
                totalMs = prep + main + tail, prepMs = prep, tailMs = tail, endless = p.endless, bells = bells,
                mix = if (p.silent) emptyList() else p.mix, fadeOutMs = 8_000,
            )
        }

        /** 纯环境音。[minutes] 为 0 时一直播放，否则到时间后用一分钟慢慢淡出。 */
        fun soundscape(mix: List<SoundLevel>, minutes: Int = 0) = SessionSpec(
            kind = Kind.SOUNDSCAPE, title = "自然声音", subtitle = if (minutes > 0) "$minutes 分钟后渐渐安静" else "正在陪伴你",
            totalMs = if (minutes > 0) minutes * 60_000L else ENDLESS_MS, endless = minutes <= 0, mix = mix, fadeOutMs = 60_000,
        )

        const val NONE = "none"
    }
}
