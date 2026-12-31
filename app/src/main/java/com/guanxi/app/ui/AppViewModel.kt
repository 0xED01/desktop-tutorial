package com.guanxi.app.ui

import android.app.Application
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.guanxi.app.GuanXiApp
import com.guanxi.app.audio.SessionSpec
import com.guanxi.app.data.Course
import com.guanxi.app.data.CourseSession
import com.guanxi.app.data.Favorite
import com.guanxi.app.data.Mood
import com.guanxi.app.data.Practice
import com.guanxi.app.data.Preset
import com.guanxi.app.data.Progress
import com.guanxi.app.data.Settings
import com.guanxi.app.data.SettingsStore
import com.guanxi.app.data.SoundLevel
import com.guanxi.app.data.TimerPlan
import com.guanxi.app.domain.Recommend
import com.guanxi.app.domain.Stats
import com.guanxi.app.domain.StatsCalculator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import java.time.LocalDate
import java.time.ZoneId

@OptIn(UnstableApi::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val gx = app as GuanXiApp
    private val dao = gx.dao
    val repo = gx.repo
    val engine = gx.engine

    private fun <T> Flow<T>.state(init: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), init)

    val settings: StateFlow<Settings> = gx.settings.filterNotNull().stateIn(viewModelScope, SharingStarted.Eagerly, gx.settings.value ?: Settings())
    val favorites = dao.favorites().map { l -> l.map { it.courseId } }.state(emptyList())
    val progress = dao.progress().state(emptyList())
    val practices = dao.practices().state(emptyList())
    val done = dao.practices().map { Recommend.doneCourses(it) }.state(emptySet())
    val moods = dao.moods().state(emptyList())
    val timerPresets = dao.presets("timer").state(emptyList())
    val soundPresets = dao.presets("sound").state(emptyList())
    val stats: StateFlow<Stats?> = combine(dao.practices(), dao.moods()) { p, m -> StatsCalculator.compute(p, m, LocalDate.now()) }.flowOn(Dispatchers.Default).state<Stats?>(null)
    val moodToday = dao.moods().map { l -> l.firstOrNull { StatsCalculator.dateOf(it.at, ZoneId.systemDefault()) == LocalDate.now() } }.state(null)

    fun set(f: (Settings) -> Settings) { viewModelScope.launch { gx.store.update(f) } }

    // ---------- 播放 ----------

    /** 把练习前后的情绪记录配成一对。 */
    private var pair: Long? = null

    fun startCourse(c: Course, s: CourseSession, resumeAt: Long = 0) {
        engine.start(SessionSpec.course(c, s, settings.value), resumeAt)
    }

    fun startTimer(p: TimerPlan) { pair = null; engine.start(SessionSpec.timer(p)) }

    fun startSound(mix: List<SoundLevel>, minutes: Int) { pair = null; engine.start(SessionSpec.soundscape(mix, minutes)) }

    fun setCourseMix(courseId: String, mix: List<SoundLevel>) = set { it.copy(courseMix = it.courseMix + (courseId to mix)) }
    fun resetCourseMix(courseId: String) = set { it.copy(courseMix = it.courseMix - courseId) }

    /** 切换引导者：正在播放的课程会用新的声音从相同进度继续。 */
    fun setVoice(id: String) = set { it.copy(voice = id) }

    // ---------- 记录 ----------

    fun saveBefore(moods: List<String>, score: Int, courseId: String?) {
        val key = System.currentTimeMillis()
        pair = key
        viewModelScope.launch { dao.saveMood(Mood(at = key, phase = "before", pairKey = key, moods = moods.joinToString(","), score = score, courseId = courseId)) }
    }

    fun skipBefore() { pair = null }

    fun saveAfter(moods: List<String>, score: Int, note: String, courseId: String?) {
        val key = pair
        pair = null
        viewModelScope.launch { dao.saveMood(Mood(at = System.currentTimeMillis(), phase = "after", pairKey = key, moods = moods.joinToString(","), score = score, note = note.trim(), courseId = courseId)) }
    }

    fun saveFree(moods: List<String>, score: Int, note: String) {
        viewModelScope.launch { dao.saveMood(Mood(at = System.currentTimeMillis(), phase = "free", moods = moods.joinToString(","), score = score, note = note.trim())) }
    }

    fun updateMood(m: Mood) { viewModelScope.launch { dao.saveMood(m) } }
    fun deleteMood(m: Mood) { viewModelScope.launch { dao.deleteMood(m.id) } }
    fun deletePractice(p: Practice) { viewModelScope.launch { dao.deletePractice(p.id) } }
    fun dropProgress(p: Progress) { viewModelScope.launch { dao.clearProgress(p.sessionId) } }

    fun toggleFavorite(id: String) {
        viewModelScope.launch { if (id in favorites.value) dao.removeFavorite(id) else dao.addFavorite(Favorite(id, System.currentTimeMillis())) }
    }

    // ---------- 预设 ----------

    fun saveSoundPreset(name: String, mix: List<SoundLevel>) = savePreset("sound", name, SettingsStore.json.encodeToString(ListSerializer(SoundLevel.serializer()), mix))
    fun saveTimerPreset(name: String, p: TimerPlan) = savePreset("timer", name, SettingsStore.json.encodeToString(TimerPlan.serializer(), p))
    private fun savePreset(kind: String, name: String, json: String) {
        viewModelScope.launch { dao.savePreset(Preset(kind = kind, name = name.trim().ifEmpty { "未命名" }, json = json, at = System.currentTimeMillis())) }
    }
    fun deletePreset(p: Preset) { viewModelScope.launch { dao.deletePreset(p.id) } }
    fun mixOf(p: Preset): List<SoundLevel> = runCatching { SettingsStore.json.decodeFromString(ListSerializer(SoundLevel.serializer()), p.json) }.getOrDefault(emptyList())
    fun timerOf(p: Preset): TimerPlan? = runCatching { SettingsStore.json.decodeFromString(TimerPlan.serializer(), p.json) }.getOrNull()

    // ---------- 备份 ----------

    fun export(uri: Uri, done: (String) -> Unit) = io(done) { gx.backup.export(gx, uri); "备份已保存" }
    fun import(uri: Uri, done: (String) -> Unit) = io(done) { val b = gx.backup.import(gx, uri); "已恢复 ${b.practices.size} 次练习、${b.moods.size} 条情绪记录" }
    private fun io(done: (String) -> Unit, f: suspend () -> String) {
        viewModelScope.launch {
            done(try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { "没有成功：${e.message ?: "文件无法读写"}" })
        }
    }
}
