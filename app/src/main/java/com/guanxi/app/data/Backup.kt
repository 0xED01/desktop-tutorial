package com.guanxi.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class BackupData(
    val app: String = "guanxi",
    val version: Int = 1,
    val exportedAt: Long,
    val settings: Settings,
    val practices: List<Practice>,
    val moods: List<Mood>,
    val favorites: List<Favorite>,
    val progress: List<Progress>,
    val presets: List<Preset>,
)

/** 备份由用户通过系统文件选择器指定位置，应用自身不申请存储权限。 */
class Backup(private val dao: AppDao, private val store: SettingsStore) {
    suspend fun snapshot() = BackupData(
        exportedAt = System.currentTimeMillis(), settings = store.flow.first(), practices = dao.practicesNow(), moods = dao.moodsNow(),
        favorites = dao.favoritesNow(), progress = dao.progressNow(), presets = dao.presetsNow(),
    )

    fun encode(b: BackupData) = SettingsStore.json.encodeToString(BackupData.serializer(), b)

    fun decode(text: String): BackupData {
        val b = SettingsStore.json.decodeFromString(BackupData.serializer(), text)
        require(b.app == "guanxi" && b.version == 1) { "不是观息的备份文件" }
        return b
    }

    suspend fun restore(b: BackupData) {
        dao.replaceAll(b)
        store.update { b.settings }
    }

    suspend fun export(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val text = encode(snapshot())
        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(text.toByteArray()) }
    }

    suspend fun import(context: Context, uri: Uri): BackupData = withContext(Dispatchers.IO) {
        val text = checkNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes().decodeToString() }
        decode(text).also { restore(it) }
    }
}
