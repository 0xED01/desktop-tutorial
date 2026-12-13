package com.trailrec.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

object TrackStatus {
    const val RECORDING = 0
    const val PAUSED = 1
    const val FINISHED = 2
}

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** 开始时间（UTC 毫秒） */
    val startTime: Long,
    val endTime: Long? = null,
    val status: Int,
    /** 当前段序号，暂停后继续、异常中断后恢复都会 +1 */
    val segment: Int = 0,
    /** 运动时长（不含暂停和中断） */
    val durationMs: Long = 0,
    val distanceM: Double = 0.0,
    val ascentM: Double = 0.0,
    /** 累计爬升去噪用的参考海拔 */
    val ascentRef: Double? = null,
    val pointCount: Int = 0,
    val maxAlt: Double? = null,
    val minAlt: Double? = null,
)

@Entity(
    tableName = "points",
    foreignKeys = [ForeignKey(
        entity = TrackEntity::class,
        parentColumns = ["id"],
        childColumns = ["trackId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("trackId")],
)
data class PointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val segment: Int,
    /** WGS-84 原始坐标 */
    val lat: Double,
    val lon: Double,
    /** 海拔（米，尽量为海平面高度） */
    val alt: Double?,
    val acc: Float,
    /** GPS 时间（UTC 毫秒） */
    val time: Long,
)

@Dao
interface TrackDao {
    @Insert
    suspend fun insertTrack(t: TrackEntity): Long

    @Update
    suspend fun updateTrack(t: TrackEntity)

    @Insert
    suspend fun insertPoint(p: PointEntity): Long

    @Transaction
    suspend fun addPoint(p: PointEntity, t: TrackEntity): Long {
        val id = insertPoint(p)
        updateTrack(t)
        return id
    }

    @Query("UPDATE tracks SET durationMs = :d WHERE id = :id")
    suspend fun updateDuration(id: Long, d: Long)

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun getTrack(id: Long): TrackEntity?

    @Query("SELECT * FROM tracks WHERE id = :id")
    fun observeTrack(id: Long): Flow<TrackEntity?>

    @Query("SELECT * FROM tracks WHERE status != 2 ORDER BY id DESC LIMIT 1")
    suspend fun findActive(): TrackEntity?

    @Query("SELECT * FROM tracks WHERE status = 2 ORDER BY startTime DESC")
    fun observeFinished(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM points WHERE trackId = :trackId ORDER BY id")
    suspend fun getPoints(trackId: Long): List<PointEntity>

    @Query("SELECT * FROM points WHERE trackId = :trackId ORDER BY id")
    fun observePoints(trackId: Long): Flow<List<PointEntity>>

    @Query("SELECT * FROM points WHERE trackId = :trackId ORDER BY id DESC LIMIT 1")
    suspend fun lastPoint(trackId: Long): PointEntity?

    @Query("DELETE FROM points WHERE trackId = :id")
    suspend fun deletePoints(id: Long)

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteTrackRow(id: Long)

    @Transaction
    suspend fun deleteTrack(id: Long) {
        deletePoints(id)
        deleteTrackRow(id)
    }
}

@Database(entities = [TrackEntity::class, PointEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): TrackDao

    companion object {
        @Volatile
        private var inst: AppDatabase? = null

        fun init(ctx: Context) {
            if (inst == null) {
                synchronized(this) {
                    if (inst == null) {
                        inst = Room.databaseBuilder(ctx.applicationContext, AppDatabase::class.java, "tracks.db")
                            .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                            .build()
                    }
                }
            }
        }

        val dao: TrackDao get() = inst!!.dao()
    }
}
