package com.guanxi.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.guanxi.app.data.Course
import com.guanxi.app.data.CourseSession
import com.guanxi.app.data.Settings
import com.guanxi.app.domain.DayPart
import com.guanxi.app.domain.Plan
import com.guanxi.app.domain.Recommend
import com.guanxi.app.ui.AppViewModel
import com.guanxi.app.ui.components.AssetImage
import com.guanxi.app.ui.components.Gutter
import com.guanxi.app.ui.components.GxIcons
import com.guanxi.app.ui.components.IconBtn
import com.guanxi.app.ui.components.PrimaryButton
import com.guanxi.app.ui.components.Scenery
import com.guanxi.app.ui.components.SectionTitle
import com.guanxi.app.ui.components.gentle
import com.guanxi.app.ui.components.rememberClock
import com.guanxi.app.ui.components.sceneMood
import com.guanxi.app.ui.theme.Gx
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(vm: AppViewModel, settings: Settings, onCourse: (String) -> Unit, onStart: (Course, CourseSession, Long) -> Unit, onPlan: () -> Unit, onSettings: () -> Unit, clockNow: () -> LocalDateTime = LocalDateTime::now) {
    var now by remember { mutableStateOf(clockNow()) }
    LifecycleResumeEffect(Unit) { now = clockNow(); onPauseOrDispose { } }
    val done by vm.done.collectAsStateWithLifecycle()
    val today by vm.moodToday.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val practices by vm.practices.collectAsStateWithLifecycle()
    var askMood by remember { mutableStateOf(false) }

    val part = DayPart.of(now.hour)
    val mood = sceneMood(part.scene)
    val dark = Gx.colors.dark
    // 夜景与深色模式用浅字，白天场景用墨色
    val lightText = mood.night || dark
    val fg = if (lightText) Color(0xFFF5F0E5) else Color(0xFF26313C)
    val fg2 = fg.copy(alpha = if (lightText) 0.82f else 0.78f)
    val list = rememberLazyListState()
    val screenH = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val headH = (screenH * 0.70f).coerceIn(440.dp, 760.dp)
    val headVisible by remember { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex == 0 } }
    val time = rememberClock(settings.animations && headVisible)

    val pick = remember(now.hour, today, done) { Recommend.pick(now.hour, today?.moods?.split(",").orEmpty(), done) }
    val course = vm.repo.course(pick.courseId) ?: vm.repo.library.courses.first()

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(headH + 40.dp).graphicsLayer {
            translationY = if (list.firstVisibleItemIndex == 0) -list.firstVisibleItemScrollOffset * 0.45f else -size.height
        }) {
            Scenery(part.scene, time, settings.animations, Modifier.fillMaxSize(), dim = if (dark && !mood.night) 0.42f else 0f, particles = 0.8f)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to (if (lightText) Color(0x33101826) else Color(0x40FFFFFF)), 0.35f to Color.Transparent, 0.55f to Color.Transparent, 1f to (if (lightText) Color(0x99101826) else Color(0x8CF8F4EA)))))
        }

        LazyColumn(Modifier.fillMaxSize(), state = list) {
            item {
                Column(
                    Modifier.fillMaxWidth().height(headH).statusBarsPadding().padding(horizontal = Gutter),
                ) {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f).padding(top = 10.dp)) {
                            Text(now.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)), style = Gx.small, color = fg2)
                            Text(greeting(part, now.hour) + if (settings.nickname.isNotBlank()) "，${settings.nickname}" else "", style = Gx.display, color = fg)
                        }
                        IconBtn(GxIcons.Settings, "设置", tint = fg, onClick = onSettings)
                    }
                    Row(
                        Modifier.padding(top = 10.dp).gentle(label = "记录此刻心情") { askMood = true }.clip(CircleShape)
                            .background(if (lightText) Color(0x33FFFFFF) else Color(0x73FFFFFF)).heightIn(min = 44.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(today?.moods?.replace(",", "、")?.ifEmpty { null }?.let { "今天：$it" } ?: "今天感觉怎么样？", style = Gx.label, color = fg)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(pick.reason, style = Gx.small, color = fg2)
                    Text(course.title, Modifier.gentle(label = "查看课程") { onCourse(course.id) }.padding(vertical = 2.dp), style = Gx.display, color = fg)
                    val session = defaultSession(course, now.hour)
                    Text("${session.minutes} 分钟 · ${course.sub}", style = Gx.small, color = fg2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.padding(top = 18.dp, bottom = 34.dp), verticalAlignment = Alignment.CenterVertically) {
                        PrimaryButton(
                            "开始练习", icon = GxIcons.Play,
                            container = if (lightText) Color(0xFFF3EBDA) else Color(0xFF3E5A49), content = if (lightText) Color(0xFF26313C) else Color(0xFFFBF8F1),
                        ) { onStart(course, session, 0) }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Gx.colors.bg).padding(top = 30.dp)) {
                    progress.firstOrNull()?.let { p ->
                        val c = vm.repo.course(p.courseId)
                        val s = c?.session(p.sessionId)
                        if (c != null && s != null) {
                            SectionTitle("继续上次")
                            ContinueRow(c, p.positionMs, p.durationMs, onDrop = { vm.dropProgress(p) }) { onStart(c, s, p.positionMs) }
                            Spacer(Modifier.height(30.dp))
                        }
                    }
                    PlanStrip(vm, done, onPlan)
                    val fav = favorites.mapNotNull { vm.repo.course(it) }
                    if (fav.isNotEmpty()) Shelf("收藏", fav, onCourse)
                    val recent = practices.mapNotNull { it.courseId }.distinct().take(10).mapNotNull { vm.repo.course(it) }
                    if (recent.isNotEmpty()) Shelf("最近听过", recent, onCourse)
                    if (fav.isEmpty() && recent.isEmpty()) Shelf("也许会喜欢", FLAGSHIPS.mapNotNull { vm.repo.course(it) }, onCourse)
                    Text(
                        QUOTES[now.dayOfYear % QUOTES.size], Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp),
                        style = Gx.quote, color = Gx.colors.ink2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }

    if (askMood) MoodSheet("此刻的你", "不用想太久，凭感觉就好", "记下来", onDismiss = { askMood = false }, note = true) { m, s, n -> askMood = false; vm.saveFree(m, s, n) }
}

val FLAGSHIPS = listOf("intro_01", "day_release", "emo_anxiety", "sleep_scan", "emo_overthink")

private val QUOTES = listOf(
    "念头像云，\n你是云经过的那片天空。", "不必赶路，\n此刻也是目的地。", "走神了，再回来。\n练习就是这样发生的。", "今天的呼吸，\n和昨天的并不一样。",
    "什么都不做，\n也是一件值得做的事。", "雨落下来的时候，\n只是落下来。", "允许自己，\n有慢下来的时候。",
)

private fun greeting(p: DayPart, h: Int) = when {
    p == DayPart.DAY && h < 12 -> "上午好"
    p == DayPart.DAY -> "下午好"
    p == DayPart.NIGHT && h in 20..22 -> "晚上好"
    else -> p.greeting
}

/** 多时长课程默认给适中的一版；深夜给较长的一版陪着入睡。 */
fun defaultSession(c: Course, hour: Int = 12): CourseSession = when {
    c.sessions.size == 1 -> c.sessions[0]
    c.part == "sleep" -> c.sessions.last()
    else -> c.sessions.minBy { kotlin.math.abs(it.minutes - 10) }
}

@Composable
private fun ContinueRow(c: Course, pos: Long, dur: Long, onDrop: () -> Unit, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).gentle(label = "继续播放", onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
            AssetImage("covers/${c.id}.webp", Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)), 250)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(c.title, style = Gx.card, color = Gx.colors.ink)
                Text("还剩 ${((dur - pos) / 60000).toInt() + 1} 分钟", style = Gx.small, color = Gx.colors.ink3)
                val col = Gx.colors
                Canvas(Modifier.fillMaxWidth().padding(top = 8.dp).height(3.dp)) {
                    drawLine(col.raised, Offset(0f, center.y), Offset(size.width, center.y), size.height)
                    drawLine(col.primary, Offset(0f, center.y), Offset(size.width * pos / dur, center.y), size.height)
                }
            }
        }
        IconBtn(GxIcons.Close, "不再继续", tint = Gx.colors.ink3, iconSize = 18.dp, onClick = onDrop)
    }
}

@Composable
private fun PlanStrip(vm: AppViewModel, done: Set<String>, onPlan: () -> Unit) {
    val n = Plan.count(done)
    val next = Plan.next(done)
    SectionTitle("三十天计划", action = if (n == 0) "了解一下" else "查看", onAction = onPlan)
    Column(Modifier.fillMaxWidth().gentle(label = "打开三十天计划", onClick = onPlan).padding(horizontal = Gutter, vertical = 10.dp)) {
        val c = Gx.colors
        Canvas(Modifier.fillMaxWidth().height(12.dp)) {
            val step = size.width / 30
            for (i in 1..30) {
                val p = Offset(step * (i - 0.5f), center.y)
                val on = Plan.id(i) in done
                drawCircle(if (on) c.primary else if (i == next) c.sunset else c.ink3.copy(alpha = 0.28f), if (on || i == next) 3.6.dp.toPx() else 2.2.dp.toPx(), p)
            }
        }
        val text = when {
            next == null -> "三十天都走完了。想重温哪一天，都可以。"
            n == 0 -> "每天十分钟左右，从一次呼吸开始。中间停多久都没关系。"
            else -> "下一步，第 $next 天 · ${vm.repo.course(Plan.id(next))?.title.orEmpty()}"
        }
        Text(text, Modifier.padding(top = 8.dp), style = Gx.small, color = c.ink2)
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
fun Shelf(title: String, courses: List<Course>, onCourse: (String) -> Unit, hint: String = "") {
    SectionTitle(title, hint = hint)
    LazyRow(contentPadding = PaddingValues(horizontal = Gutter, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(courses, key = { it.id }) { CourseCard(it) { onCourse(it.id) } }
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
fun CourseCard(c: Course, modifier: Modifier = Modifier.width(148.dp), onClick: () -> Unit) {
    Column(modifier.gentle(label = "查看课程", onClick = onClick)) {
        AssetImage("covers/${c.id}.webp", Modifier.fillMaxWidth().height(178.dp).clip(RoundedCornerShape(20.dp)), 500)
        Text(c.title, Modifier.padding(top = 10.dp), style = Gx.card, color = Gx.colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(minutesLabel(c), style = Gx.small, color = Gx.colors.ink3)
    }
}

fun minutesLabel(c: Course) = c.sessions.joinToString(" / ") { "${it.minutes}" } + " 分钟"
