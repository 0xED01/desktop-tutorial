package com.guanxi.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Settings(
    val onboarded: Boolean = false,
    val nickname: String = "",
    /** system / light / dark */
    val theme: String = "system",
    val voice: String = "A",
    val voiceVolume: Float = 1f,
    val musicVolume: Float = 0.8f,
    val natureVolume: Float = 0.8f,
    val bellVolume: Float = 0.7f,
    /** 人声出现时背景音压低的幅度（分贝）。 */
    val duckDb: Float = 6f,
    val animations: Boolean = true,
    val subtitles: Boolean = true,
    val askMood: Boolean = true,
    /** 睡眠课程结束后，环境音继续播放的分钟数。 */
    val sleepExtendMin: Int = 0,
    val planStartedAt: Long = 0,
    val timer: TimerPlan = TimerPlan(),
    /** 用户为某节课自定义过的环境音，优先于课程默认配置。 */
    val courseMix: Map<String, List<SoundLevel>> = emptyMap(),
    val freeMix: List<SoundLevel> = listOf(SoundLevel("rainforest", 0.6f)),
)

@Serializable
data class TimerPlan(
    val minutes: Int = 15,
    val endless: Boolean = false,
    val prepSec: Int = 10,
    val startBell: String = "bowl_mid",
    val endBell: String = "bowl_mid",
    val intervalMin: Int = 0,
    val intervalBell: String = "bowl_high",
    val mix: List<SoundLevel> = emptyList(),
    /** 完全静音：不播放任何提示音与环境音。 */
    val silent: Boolean = false,
)

private val Context.store: DataStore<Preferences> by preferencesDataStore("settings")

class SettingsStore(context: Context) {
    private val store = context.applicationContext.store
    private val key = stringPreferencesKey("settings_json")

    val flow: Flow<Settings> = store.data.map { decode(it[key]) }.distinctUntilChanged()

    suspend fun update(f: (Settings) -> Settings) {
        store.edit { it[key] = json.encodeToString(Settings.serializer(), f(decode(it[key]))) }
    }

    private fun decode(s: String?): Settings =
        s?.let { runCatching { json.decodeFromString(Settings.serializer(), it) }.getOrNull() } ?: Settings()

    companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
