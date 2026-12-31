package com.guanxi.app

import androidx.test.core.app.ApplicationProvider
import com.guanxi.app.data.AppDb
import com.guanxi.app.data.Backup
import com.guanxi.app.data.Favorite
import com.guanxi.app.data.Mood
import com.guanxi.app.data.Practice
import com.guanxi.app.data.Preset
import com.guanxi.app.data.Progress
import com.guanxi.app.data.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DataTest {
    private val app = ApplicationProvider.getApplicationContext<GuanXiApp>()
    private val dao = AppDb.open(app).dao()

    private suspend fun fill() {
        dao.addPractice(Practice(startedAt = 1000, seconds = 600, plannedSeconds = 600, courseId = "intro_01", sessionId = "intro_01", title = "第一次正念冥想", completed = true))
        dao.saveMood(Mood(at = 1, phase = "before", pairKey = 9, moods = "焦虑", score = 3))
        dao.saveMood(Mood(at = 2, phase = "after", pairKey = 9, moods = "平静,放松", score = 7, note = "包含\"引号\"、换行\n和 emoji 🌙"))
        dao.addFavorite(Favorite("adv_metta", 5)); dao.saveProgress(Progress("body_20", "body_20", 1, 2, 3))
        dao.savePreset(Preset(kind = "sound", name = "雨夜", json = "[]", at = 1))
    }

    /** 写入后能立刻从流里读到 */
    @Test fun flowsEmitAfterWrite() = runBlocking {
        fill()
        assertEquals(1, dao.practices().first().size); assertEquals(2, dao.moods().first().size); assertEquals("body_20", dao.progress().first().single().sessionId)
    }

    /** 备份与恢复一字不差 */
    @Test fun backupRoundTrip() = runBlocking {
        val store = SettingsStore(app)
        fill(); store.update { it.copy(nickname = "小林", duckDb = 10f, voice = "M") }
        val b = Backup(dao, store)
        val before = b.snapshot()
        val text = b.encode(before)
        dao.practicesNow().forEach { dao.deletePractice(it.id) }; dao.moodsNow().forEach { dao.deleteMood(it.id) }; dao.savePreset(Preset(kind = "timer", name = "多余", json = "", at = 2)); store.update { it.copy(nickname = "别人") }
        b.restore(b.decode(text))
        assertEquals(before.copy(exportedAt = 0), b.snapshot().copy(exportedAt = 0))
    }

    /** 拒绝不相关或损坏的文件，且不动现有数据 */
    @Test fun rejectsForeignOrBrokenFile() = runBlocking {
        fill()
        val b = Backup(dao, SettingsStore(app))
        assertThrows(Exception::class.java) { b.decode("{}") }
        assertThrows(Exception::class.java) { b.decode("不是 json") }
        assertThrows(Exception::class.java) { b.decode(b.encode(runBlocking { b.snapshot() }).replace("\"guanxi\"", "\"other\"")) }
        assertEquals(1, dao.practicesNow().size)
    }

    /** 进度可保存、更新与清除 */
    @Test fun progressSaveUpdateClear() = runBlocking {
        dao.saveProgress(Progress("a", "a", 100, 1000, 1)); dao.saveProgress(Progress("a", "a", 500, 1000, 2)); dao.saveProgress(Progress("b", "b", 5, 10, 3))
        assertEquals(500, dao.progressOf("a")!!.positionMs); assertEquals("b", dao.progressNow().first().sessionId)
        dao.clearProgress("a"); assertNull(dao.progressOf("a"))
    }

    /** 只申请播放所需的权限 */
    @Test fun onlyPlaybackPermissions() {
        val p = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
        val allowed = setOf("android.permission.FOREGROUND_SERVICE", "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK", "android.permission.WAKE_LOCK")
        assertTrue("多余权限 $p", p.all { it in allowed || it.startsWith(app.packageName) || it.contains("REORDER_TASKS") })
        assertTrue(p.none { "INTERNET" in it || "RECORD_AUDIO" in it || "LOCATION" in it || "STORAGE" in it })
    }
}
