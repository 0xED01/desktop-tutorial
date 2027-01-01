package com.guanxi.app

import com.guanxi.app.data.CourseLibrary
import com.guanxi.app.data.SoundCatalog
import com.guanxi.app.domain.Plan
import com.guanxi.app.domain.Recommend
import com.guanxi.app.audio.DuckEnvelope
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 直接检查将要打进 APK 的真实素材，而不是样例数据。 */
class ContentTest {
    private val assets = File("src/main/assets")
    private val json = Json { ignoreUnknownKeys = true }
    private val lib = json.decodeFromString<CourseLibrary>(File(assets, "courses.json").readText())
    private val sounds = json.decodeFromString<SoundCatalog>(File(assets, "sounds.json").readText())

    /** 读取 Ogg 最后一页的采样位置，得到文件真实时长（Opus 固定 48kHz，减去 pre-skip）。 */
    private fun opusMs(f: File): Long = RandomAccessFile(f, "r").use { r ->
        val head = ByteArray(200).also { r.readFully(it) }
        val h = String(head, Charsets.ISO_8859_1).indexOf("OpusHead")
        assertTrue("${f.name} 不是 Opus", h > 0)
        val skip = ByteBuffer.wrap(head, h + 10, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
        val n = minOf(r.length(), 70_000L).toInt()
        val tail = ByteArray(n); r.seek(r.length() - n); r.readFully(tail)
        val p = String(tail, Charsets.ISO_8859_1).lastIndexOf("OggS")
        (ByteBuffer.wrap(tail, p + 6, 8).order(ByteOrder.LITTLE_ENDIAN).long - skip) / 48
    }

    @Test fun `八个部分、八十九门课程齐全`() {
        assertEquals(listOf("intro", "breath", "body", "emotion", "sleep", "daily", "advanced", "plan"), lib.parts.map { it.id })
        assertEquals(89, lib.courses.size)
        assertEquals(89, lib.courses.map { it.id }.toSet().size)
        assertEquals(7, lib.courses.count { it.part == "intro" })
        (1..30).forEach { d -> assertNotNull("缺第 $d 天", lib.courses.firstOrNull { it.id == Plan.id(d) }) }
    }

    @Test fun `每门课程的信息完整`() = lib.courses.forEach { c ->
        listOf(c.title, c.sub, c.goal, c.desc, c.scene, c.fit, c.cover).forEach { assertTrue("${c.id} 信息不完整", it.isNotBlank()) }
        assertTrue("${c.id} 缺封面", File(assets, "covers/${c.id}.webp").length() > 1000)
        assertTrue("${c.id} 缺场景", File(assets, "scenes/${c.cover}.webp").length() > 1000)
        assertTrue(c.sessions.isNotEmpty())
        c.ambience.forEach { a -> assertTrue("${c.id} 环境音 ${a.id} 不存在", sounds.ambience.any { it.id == a.id }) }
        if (c.part == "plan") assertTrue("${c.id} 缺结束反思", c.reflect.isNotBlank())
    }

    @Test fun `标称时长等于音频文件的真实时长`() = lib.courses.flatMap { it.sessions }.forEach { s ->
        assertTrue("${s.id} 没有音轨", s.tracks.isNotEmpty())
        s.tracks.forEach { (v, t) ->
            val real = opusMs(File(assets, t.file))
            assertEquals("${s.id}/$v 登记时长", real.toDouble(), t.durationMs.toDouble(), 25.0)
            assertEquals("${s.id}/$v 标称时长", s.minutes * 60_000.0, real.toDouble(), 60.0)
        }
    }

    @Test fun `时间轴有序、不重叠、不越界`() = lib.courses.flatMap { it.sessions }.forEach { s ->
        s.tracks.forEach { (v, t) ->
            assertEquals("${s.id}/$v 句数", s.lines.size, t.cues.size)
            var last = 0L
            t.cues.forEach { (a, b) -> assertTrue("${s.id}/$v 重叠", a >= last && b > a); last = b }
            assertTrue(last <= t.durationMs)
            assertTrue(DuckEnvelope(t.cues.map { it[0]..it[1] }, 6f).target(t.cues[0][0]) < 1f)
        }
    }

    @Test fun `文案里没有混入导演指令`() = lib.courses.flatMap { it.sessions }.flatMap { it.lines }.forEach {
        assertTrue(it.text, it.text.isNotBlank() && Regex("[\\[\\]{}()（）|]|停顿|秒\\]").find(it.text) == null)
    }

    /** 引导语不能替用户下结论：不说“你又走神了”“是不是很烦”，只给出“如果……也可以”的余地。 */
    @Test fun `文案不替用户断言走神或情绪`() {
        val bad = Regex("你又(?!来了)|又走神|又跑|跑到别|跑远了[，。？]|已经发现……|对不对|对吗|对吧|是不是.{0,12}[了吗？]|你一定在|你正在想|思绪")
        lib.courses.flatMap { c -> c.sessions.flatMap { it.lines }.map { c.id to it.text } }.forEach { (id, t) ->
            val hit = bad.find(t)
            assertTrue("$id 替用户下了结论：$t", hit == null || t.startsWith("如果") || "比如" in t || "也许" in t)
        }
    }

    @Test fun `没有换标题重复使用同一份内容`() {
        val texts = lib.courses.associate { c -> c.id to c.sessions.last().lines.map { it.text }.toSet() }
        val ids = texts.keys.toList()
        for (i in ids.indices) for (j in i + 1 until ids.size) {
            val a = texts.getValue(ids[i]); val b = texts.getValue(ids[j])
            val same = a.intersect(b).size.toDouble() / minOf(a.size, b.size)
            assertTrue("${ids[i]} 与 ${ids[j]} 有 ${(same * 100).toInt()}% 相同", same < 0.35)
        }
    }

    @Test fun `睡眠课程没有结束提示音，睁眼课程有安全提醒`() {
        lib.courses.filter { it.part == "sleep" }.flatMap { it.sessions }.forEach { assertTrue(it.id, !it.bellEnd) }
        lib.courses.filter { it.eyesOpen }.also { assertTrue(it.size >= 2) }
        listOf("day_commute", "day_walk").forEach { id ->
            val c = lib.courses.first { it.id == id }
            assertTrue(c.eyesOpen)
            val t = c.sessions[0].lines.joinToString { it.text }
            assertTrue("$id 需要提醒留意环境", listOf("周围", "身边", "路").any { it in t })
        }
    }

    @Test fun `环境音与提示音都是真实可用的文件`() {
        val need = listOf("森林细雨", "屋檐雨声", "夜晚虫鸣", "山间溪流", "海浪", "壁炉燃烧", "竹林微风", "清晨鸟鸣", "远处雷雨", "雪夜风声", "颂钵", "白噪声", "粉红噪声", "棕色噪声")
        assertTrue(sounds.ambience.map { it.name }.containsAll(need))
        assertTrue(sounds.ambience.any { it.group == "music" })
        sounds.ambience.forEach { s ->
            val f = File(assets, s.file)
            assertTrue("${s.name} 太短或为空", opusMs(f) > 50_000 && f.length() > 300_000)
            assertEquals(s.name, opusMs(f).toDouble(), s.durationMs.toDouble(), 30.0)
            assertTrue(s.credit.isNotBlank() && s.license.isNotBlank())
        }
        sounds.bells.forEach { assertTrue(it.name, File(assets, it.file).length() > 5_000) }
    }

    @Test fun `引导者试听存在，且推荐引用的课程都存在`() {
        assertTrue(lib.voices.map { it.id }.containsAll(listOf("A", "B", "C")))
        lib.voices.forEach { assertTrue(it.name, opusMs(File(assets, it.audition)) in 40_000..80_000) }
        val ids = lib.courses.map { it.id }.toSet()
        for (h in 0..23) for (m in listOf(emptyList(), listOf("焦虑"), listOf("压力"), listOf("烦躁"), listOf("悲伤"), listOf("孤独"), listOf("疲惫"), listOf("快乐"), listOf("放松"), listOf("平静")))
            for (d in listOf(emptySet(), (1..7).map { "intro_0$it" }.toSet())) assertTrue(Recommend.pick(h, m, d).courseId in ids)
    }

    @Test fun suggestedMixesUseRealSounds() {
        val ids = sounds.ambience.map { it.id }.toSet()
        com.guanxi.app.ui.screens.SUGGESTED.forEach { (n, m) -> assertTrue(n, m.all { it.id in ids }) }
    }
}
