package com.guanxi.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** 一次真实发生的练习。seconds 为实际播放时长，不含暂停。 */
@Serializable
@Entity(tableName = "practice")
data class Practice(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val seconds: Int,
    val plannedSeconds: Int,
    val courseId: String? = null,
    val sessionId: String? = null,
    val title: String,
    val ambience: String = "",
    val completed: Boolean,
)

/** 情绪记录。phase: before / after / free */
@Serializable
@Entity(tableName = "mood")
data class Mood(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val phase: String,
    val pairKey: Long? = null,
    val moods: String,
    val score: Int,
    val note: String = "",
    val courseId: String? = null,
)

@Serializable
@Entity(tableName = "favorite")
data class Favorite(@PrimaryKey val courseId: String, val at: Long)

/** 课程播放进度，应用重启后据此恢复。 */
@Serializable
@Entity(tableName = "progress")
data class Progress(@PrimaryKey val sessionId: String, val courseId: String, val positionMs: Long, val durationMs: Long, val updatedAt: Long)

/** kind: sound（环境音组合）/ timer（计时方案），内容以 JSON 保存。 */
@Serializable
@Entity(tableName = "preset")
data class Preset(@PrimaryKey(autoGenerate = true) val id: Long = 0, val kind: String, val name: String, val json: String, val at: Long)

@Dao
interface AppDao {
    @Insert suspend fun addPractice(p: Practice): Long
    @Query("SELECT * FROM practice ORDER BY startedAt DESC") fun practices(): Flow<List<Practice>>
    @Query("SELECT * FROM practice ORDER BY startedAt DESC") suspend fun practicesNow(): List<Practice>
    @Query("DELETE FROM practice WHERE id = :id") suspend fun deletePractice(id: Long)

    @Upsert suspend fun saveMood(m: Mood): Long
    @Query("SELECT * FROM mood ORDER BY at DESC") fun moods(): Flow<List<Mood>>
    @Query("SELECT * FROM mood ORDER BY at DESC") suspend fun moodsNow(): List<Mood>
    @Query("DELETE FROM mood WHERE id = :id") suspend fun deleteMood(id: Long)

    @Upsert suspend fun addFavorite(f: Favorite)
    @Query("DELETE FROM favorite WHERE courseId = :id") suspend fun removeFavorite(id: String)
    @Query("SELECT * FROM favorite ORDER BY at DESC") fun favorites(): Flow<List<Favorite>>
    @Query("SELECT * FROM favorite") suspend fun favoritesNow(): List<Favorite>

    @Upsert suspend fun saveProgress(p: Progress)
    @Query("DELETE FROM progress WHERE sessionId = :id") suspend fun clearProgress(id: String)
    @Query("SELECT * FROM progress ORDER BY updatedAt DESC") fun progress(): Flow<List<Progress>>
    @Query("SELECT * FROM progress ORDER BY updatedAt DESC") suspend fun progressNow(): List<Progress>
    @Query("SELECT * FROM progress WHERE sessionId = :id") suspend fun progressOf(id: String): Progress?

    @Upsert suspend fun savePreset(p: Preset): Long
    @Query("DELETE FROM preset WHERE id = :id") suspend fun deletePreset(id: Long)
    @Query("SELECT * FROM preset WHERE kind = :kind ORDER BY at DESC") fun presets(kind: String): Flow<List<Preset>>
    @Query("SELECT * FROM preset") suspend fun presetsNow(): List<Preset>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putPractices(l: List<Practice>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putMoods(l: List<Mood>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putFavorites(l: List<Favorite>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putProgress(l: List<Progress>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putPresets(l: List<Preset>)
    @Query("DELETE FROM practice") suspend fun clearPractices()
    @Query("DELETE FROM mood") suspend fun clearMoods()
    @Query("DELETE FROM favorite") suspend fun clearFavorites()
    @Query("DELETE FROM progress") suspend fun clearAllProgress()
    @Query("DELETE FROM preset") suspend fun clearPresets()

    @Transaction
    suspend fun replaceAll(b: BackupData) {
        clearPractices(); clearMoods(); clearFavorites(); clearAllProgress(); clearPresets()
        putPractices(b.practices); putMoods(b.moods); putFavorites(b.favorites); putProgress(b.progress); putPresets(b.presets)
    }
}

@Database(entities = [Practice::class, Mood::class, Favorite::class, Progress::class, Preset::class], version = 1)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        fun open(context: Context) = Room.databaseBuilder(context.applicationContext, AppDb::class.java, "guanxi.db").build()
    }
}
