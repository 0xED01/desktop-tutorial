package com.guanxi.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.guanxi.app.data.Mood
import com.guanxi.app.domain.DayMinutes
import com.guanxi.app.domain.StatsCalculator
import com.guanxi.app.ui.AppViewModel
import com.guanxi.app.ui.components.Gutter
import com.guanxi.app.ui.components.GxIcons
import com.guanxi.app.ui.components.Hairline
import com.guanxi.app.ui.components.IconBtn
import com.guanxi.app.ui.components.Pill
import com.guanxi.app.ui.components.SectionTitle
import com.guanxi.app.ui.components.SettingRow
import com.guanxi.app.ui.components.TopBar
import com.guanxi.app.ui.components.gentle
import com.guanxi.app.ui.theme.Gx
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

@Composable
fun GrowthScreen(vm: AppViewModel, onJournal: () -> Unit, today: LocalDate = LocalDate.now()) {
    val stats by vm.stats.collectAsStateWithLifecycle()
    val moods by vm.moods.collectAsStateWithLifecycle()
    val practices by vm.practices.collectAsStateWithLifecycle()
    var range by rememberSaveable { mutableStateOf("week") }
    var writing by remember { mutableStateOf(false) }
    val col = Gx.colors
    val s = stats ?: return
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        Text("成长", Modifier.padding(start = Gutter, top = 18.dp), style = Gx.display, color = col.ink)
        Text(StatsCalculator.companion(s, today), Modifier.padding(horizontal = Gutter, vertical = 6.dp), style = Gx.body, color = col.ink2)
        Row(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 18.dp)) {
            Big("${s.totalMinutes}", "分钟", Modifier.weight(1f)); Big("${s.count}", "次练习", Modifier.weight(1f)); Big("${s.days}", "个日子", Modifier.weight(1f))
        }
        Row(Modifier.padding(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("week" to "本周", "month" to "本月", "year" to "这一年").forEach { (k, t) -> Pill(t, range == k) { range = k } }
        }
        Spacer(Modifier.height(18.dp))
        when (range) {
            "week" -> Bars(s.week, today, week = true)
            "month" -> Bars(s.month, today, week = false)
            else -> Heatmap(s.year, today)
        }
        Spacer(Modifier.height(26.dp))
        SectionTitle("练习前后")
        val ch = s.moodChange
        Text(
            when {
                ch == null -> "练习前后各记一次心情，这里会显示它们之间的变化。"
                ch > 0.05f -> "有 ${s.moodPairs} 次练习前后都记录了心情，之后的分数平均高了 %.1f 分。".format(ch)
                ch < -0.05f -> "有 ${s.moodPairs} 次练习前后都记录了心情，之后的分数平均低了 %.1f 分。有时候，静下来会让人更清楚地感到难受，这很常见。如果它一直很强烈，可以先停一停，和信任的人或专业人士聊聊。".format(-ch)
                else -> "有 ${s.moodPairs} 次练习前后都记录了心情，前后差不多。练习本来也不为了改变心情。"
            }, Modifier.padding(horizontal = Gutter, vertical = 8.dp), style = Gx.body, color = col.ink2,
        )
        if (s.topCourse != null || s.topAmbience != null) {
            Hairline(Modifier.padding(vertical = 10.dp))
            s.topCourse?.let { SettingRow("听得最多") { Text(vm.repo.course(it)?.title.orEmpty(), style = Gx.label, color = col.ink2) } }
            s.topAmbience?.let { SettingRow("最常陪伴你的声音") { Text(vm.repo.sound(it)?.name.orEmpty(), style = Gx.label, color = col.ink2) } }
        }
        Hairline(Modifier.padding(vertical = 14.dp))
        SectionTitle("日记", action = if (moods.isNotEmpty()) "全部" else null, onAction = onJournal)
        SettingRow("写下此刻", desc = "只保存在这部手机里，没有人能看到", onClick = { writing = true }) { Value("") }
        moods.filter { it.note.isNotBlank() || it.moods.isNotBlank() }.take(3).forEach { MoodEntry(it, vm.repo.course(it.courseId)?.title) }
        if (practices.isNotEmpty()) {
            SectionTitle("最近的练习", Modifier.padding(top = 22.dp, bottom = 6.dp))
            practices.take(8).forEach { p ->
                SettingRow(p.title, desc = stamp(p.startedAt) + if (p.completed) "" else " · 中途结束") { Text("${(p.seconds + 30) / 60} 分钟", style = Gx.label, color = col.ink2) }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
    if (writing) MoodSheet("写下此刻", "怎么想，就怎么写", "保存", { writing = false }, note = true) { m, sc, n -> writing = false; vm.saveFree(m, sc, n) }
}

@Composable
private fun Big(v: String, k: String, modifier: Modifier) = Column(modifier) {
    Text(v, style = Gx.display, color = Gx.colors.ink)
    Text(k, style = Gx.small, color = Gx.colors.ink3)
}

private val WEEK = listOf("一", "二", "三", "四", "五", "六", "日")

/** 每日分钟数。点按某一天可看到具体数值。 */
@Composable
private fun Bars(days: List<DayMinutes>, today: LocalDate, week: Boolean) {
    val c = Gx.colors
    val tm = rememberTextMeasurer()
    var pick by remember(days) { mutableStateOf<Int?>(null) }
    val max = (days.maxOf { it.minutes }).coerceAtLeast(10)
    val total = days.sumOf { it.minutes }
    val label = pick?.let { days[it] }?.let { "${it.date.monthValue}月${it.date.dayOfMonth}日 · ${it.minutes} 分钟" } ?: "共 $total 分钟"
    Text(label, Modifier.padding(horizontal = Gutter), style = Gx.label, color = c.ink2)
    Canvas(
        Modifier.fillMaxWidth().height(170.dp).padding(horizontal = Gutter, vertical = 8.dp).semantics { contentDescription = (if (week) "本周" else "本月") + "每日练习分钟，$label" }
            .pointerInput(days) { detectTapGestures { o -> val i = (o.x / (size.width / days.size)).toInt().coerceIn(days.indices); pick = if (pick == i) null else i } }
    ) {
        val foot = 24.dp.toPx()
        val h = size.height - foot
        val step = size.width / days.size
        val w = if (week) 18.dp.toPx() else step * 0.58f
        drawLine(c.line, Offset(0f, h), Offset(size.width, h), 1.dp.toPx())
        days.forEachIndexed { i, d ->
            val x = step * (i + 0.5f)
            if (d.minutes > 0) {
                val bh = (h - 4.dp.toPx()) * d.minutes / max
                val r = CornerRadius(minOf(w / 2, 4.dp.toPx()))
                drawRoundRect(if (pick == i) c.sunset else c.primary.copy(alpha = if (d.date == today || pick == null) 1f else 0.55f), Offset(x - w / 2, h - bh), Size(w, bh), r)
                drawRect(if (pick == i) c.sunset else c.primary.copy(alpha = if (d.date == today || pick == null) 1f else 0.55f), Offset(x - w / 2, h - minOf(bh, r.x)), Size(w, minOf(bh, r.x)))
            }
            val t = if (week) WEEK[i] else if (i == 0 || (i + 1) % 5 == 0) "${i + 1}" else ""
            if (t.isNotEmpty()) {
                val l = tm.measure(t, Gx.small.copy(color = if (d.date == today) c.ink else c.ink3))
                drawText(l, topLeft = Offset(x - l.size.width / 2, h + 5.dp.toPx()))
            }
        }
    }
}

@Composable
private fun Heatmap(year: Map<LocalDate, Int>, today: LocalDate) {
    val c = Gx.colors
    val tm = rememberTextMeasurer()
    val start = remember(today) { today.minusDays(364).let { it.minusDays((it.dayOfWeek.value - 1).toLong()) } }
    val weeks = (ChronoUnit.DAYS.between(start, today) / 7).toInt() + 1
    var pick by remember { mutableStateOf<LocalDate?>(null) }
    val scroll = rememberScrollState()
    LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Text(pick?.let { "${it.monthValue}月${it.dayOfMonth}日 · ${year[it] ?: 0} 分钟" } ?: "过去一年，有 ${year.count { it.value > 0 }} 天坐下来过", Modifier.padding(horizontal = Gutter), style = Gx.label, color = c.ink2)
    Box(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = Gutter, vertical = 12.dp)) {
        Canvas(Modifier.size((weeks * 16).dp, (7 * 16 + 22).dp).semantics { contentDescription = "过去一年的练习热力图" }.pointerInput(start) {
            detectTapGestures { o ->
                val d = start.plusDays(((o.x / 16.dp.toPx()).toInt() * 7 + ((o.y - 20.dp.toPx()) / 16.dp.toPx()).toInt().coerceIn(0, 6)).toLong())
                pick = if (d == pick || d > today) null else d
            }
        }) {
            val cell = 16.dp.toPx()
            val s = 12.5.dp.toPx()
            var month = -1
            for (w in 0 until weeks) {
                val first = start.plusDays(w * 7L)
                if (first.monthValue != month) {
                    if (w < weeks - 2 && (month != -1 || first.dayOfMonth <= 15)) drawText(tm.measure("${first.monthValue}月", Gx.small.copy(color = c.ink3, fontSize = androidx.compose.ui.unit.TextUnit(10.5f, androidx.compose.ui.unit.TextUnitType.Sp))), topLeft = Offset(w * cell, 0f))
                    month = first.monthValue
                }
                for (d in 0..6) {
                    val date = first.plusDays(d.toLong())
                    if (date > today) continue
                    val m = year[date] ?: 0
                    val k = when { m <= 0 -> 0f; m < 6 -> 0.32f; m < 13 -> 0.55f; m < 25 -> 0.78f; else -> 1f }
                    drawRoundRect(if (date == pick) c.sunset else if (k == 0f) c.raised else lerp(c.raised, c.primary, k), Offset(w * cell, 20.dp.toPx() + d * cell), Size(s, s), CornerRadius(3.5.dp.toPx()))
                }
            }
        }
    }
}

fun stamp(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA))

@Composable
private fun MoodEntry(m: Mood, course: String?, trailing: @Composable () -> Unit = {}, onClick: (() -> Unit)? = null) {
    val c = Gx.colors
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.gentle(label = "编辑", onClick = onClick) else Modifier).padding(horizontal = Gutter, vertical = 12.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            val phase = when (m.phase) { "before" -> "练习前"; "after" -> "练习后"; else -> null }
            Text(listOfNotNull(stamp(m.at), course, phase).joinToString(" · "), style = Gx.small, color = c.ink3)
            Text(listOf(m.moods.replace(",", "、"), "心情 ${m.score}").filter { it.isNotBlank() }.joinToString(" · "), Modifier.padding(top = 2.dp), style = Gx.label, color = c.ink)
            if (m.note.isNotBlank()) Text(m.note, Modifier.padding(top = 4.dp), style = Gx.body, color = c.ink2)
        }
        trailing()
    }
}

@Composable
fun JournalScreen(vm: AppViewModel, onBack: () -> Unit) {
    val moods by vm.moods.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Mood?>(null) }
    var removing by remember { mutableStateOf<Mood?>(null) }
    var writing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopBar("日记", onBack) { IconBtn(GxIcons.Pen, "写日记", tint = Gx.colors.primary) { writing = true } }
        if (moods.isEmpty()) Text("还没有内容。想写的时候，再来就好。", Modifier.padding(Gutter), style = Gx.body, color = Gx.colors.ink3)
        LazyColumn(contentPadding = PaddingValues(bottom = 40.dp)) {
            items(moods, key = { it.id }) { m ->
                MoodEntry(m, vm.repo.course(m.courseId)?.title, { IconBtn(GxIcons.Trash, "删除", tint = Gx.colors.ink3, iconSize = 18.dp) { removing = m } }) { editing = m }
                Hairline()
            }
        }
    }
    if (writing) MoodSheet("写下此刻", "怎么想，就怎么写", "保存", { writing = false }, note = true) { m, s, n -> writing = false; vm.saveFree(m, s, n) }
    editing?.let { e ->
        MoodSheet("修改", stamp(e.at), "保存", { editing = null }, note = true, initial = e.moods.split(",").filter { it.isNotBlank() }, initialScore = e.score, initialNote = e.note) { m, s, n -> editing = null; vm.updateMood(e.copy(moods = m.joinToString(","), score = s, note = n.trim())) }
    }
    removing?.let { r -> ConfirmSheet("删除这条记录？", "删除后无法找回。", "删除", { removing = null }, "留着") { removing = null; vm.deleteMood(r) } }
}
