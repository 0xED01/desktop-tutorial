package com.guanxi.app.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 课程库的数据结构，由 tools/build_timeline.py 生成到 assets/courses.json。 */
@Serializable
data class CourseLibrary(val parts: List<Part>, val courses: List<Course>, val voices: List<Voice>)

@Serializable
data class Part(val id: String, val title: String, val desc: String)

@Serializable
data class Voice(val id: String, val name: String, val style: String, val desc: String, val audition: String)

@Serializable
data class Course(
    val id: String,
    val part: String,
    val order: Int,
    val title: String,
    val sub: String,
    val goal: String,
    val desc: String,
    val scene: String,
    val fit: String,
    val cover: String,
    val eyesOpen: Boolean = false,
    val reflect: String = "",
    val ambience: List<SoundLevel> = emptyList(),
    val sessions: List<CourseSession>,
) {
    fun session(id: String?) = sessions.firstOrNull { it.id == id }
}

@Serializable
data class SoundLevel(val id: String, val volume: Float)

/** 同一课程的一个时长版本。 */
@Serializable
data class CourseSession(
    val id: String,
    val minutes: Int,
    val bellStart: Boolean = true,
    val bellEnd: Boolean = true,
    val lines: List<Line>,
    val tracks: Map<String, Track>,
) {
    /** 选中的声音若尚未录制本节，回退到第一条可用音轨。 */
    fun trackFor(voice: String): Pair<String, Track> =
        tracks[voice]?.let { voice to it } ?: tracks.entries.first().let { it.key to it.value }
}

@Serializable
data class Line(val text: String, val emotion: String)

/** [cues] 与 lines 一一对应，每项为 [开始毫秒, 结束毫秒]。 */
@Serializable
data class Track(val file: String, val durationMs: Long, val cues: List<List<Long>>)

@Serializable
data class SoundCatalog(val ambience: List<Sound>, val bells: List<Sound>)

@Serializable
data class Sound(
    val id: String,
    val name: String,
    val group: String = "",
    val file: String,
    val durationMs: Long = 0,
    val credit: String = "",
    val license: String = "",
)

class CourseRepository(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val assets = context.applicationContext.assets

    val library: CourseLibrary by lazy { json.decodeFromString(read("courses.json")) }
    val sounds: SoundCatalog by lazy { json.decodeFromString(read("sounds.json")) }

    private val byId by lazy { library.courses.associateBy { it.id } }
    private val bySession by lazy { library.courses.flatMap { c -> c.sessions.map { it.id to c } }.toMap() }

    fun course(id: String?): Course? = byId[id]
    fun courseOfSession(sessionId: String?): Course? = bySession[sessionId]
    fun ofPart(part: String) = library.courses.filter { it.part == part }
    fun sound(id: String) = sounds.ambience.firstOrNull { it.id == id }
    fun bell(id: String) = sounds.bells.firstOrNull { it.id == id }

    private fun read(name: String) = assets.open(name).bufferedReader().use { it.readText() }
}
