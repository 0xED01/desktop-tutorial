package com.guanxi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.guanxi.app.data.Course
import com.guanxi.app.data.CourseSession
import com.guanxi.app.data.Settings
import com.guanxi.app.domain.Plan
import com.guanxi.app.ui.AppViewModel
import com.guanxi.app.ui.components.AssetImage
import com.guanxi.app.ui.components.Gutter
import com.guanxi.app.ui.components.GxIcons
import com.guanxi.app.ui.components.Hairline
import com.guanxi.app.ui.components.IconBtn
import com.guanxi.app.ui.components.Pill
import com.guanxi.app.ui.components.PrimaryButton
import com.guanxi.app.ui.components.SettingRow
import com.guanxi.app.ui.components.TopBar
import com.guanxi.app.ui.components.gentle
import com.guanxi.app.ui.theme.Gx
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(vm: AppViewModel, onCourse: (String) -> Unit, onPlan: () -> Unit) {
    val parts = vm.repo.library.parts
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val current by remember { derivedStateOf { list.firstVisibleItemIndex.coerceIn(0, parts.size - 1) } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text("课程", Modifier.padding(start = Gutter, top = 18.dp, bottom = 6.dp), style = Gx.display, color = Gx.colors.ink)
        LazyRow(contentPadding = PaddingValues(horizontal = Gutter, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(parts) { i, p -> Pill(p.title, i == current) { scope.launch { list.animateScrollToItem(i) } } }
        }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = 14.dp, bottom = 320.dp)) {
            items(parts, key = { it.id }) { p ->
                val cs = remember(p.id) { vm.repo.ofPart(p.id) }
                if (p.id == "plan") PlanEntry(cs, onPlan) else Shelf(p.title, cs, onCourse, p.desc)
            }
        }
    }
}

@Composable
private fun PlanEntry(cs: List<Course>, onPlan: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = Gutter).height(210.dp).gentle(label = "打开三十天计划", onClick = onPlan).clip(RoundedCornerShape(24.dp))) {
        AssetImage("scenes/path.webp", Modifier.fillMaxSize(), 900)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color(0xB31D2B26))))
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
            Text("三十天计划", style = Gx.title, color = Color(0xFFFBF7EC))
            Text("${cs.size} 天，每天都有不同的练习与反思", style = Gx.small, color = Color(0xFFE9E6DA))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CourseScreen(vm: AppViewModel, settings: Settings, c: Course, onBack: () -> Unit, onStart: (Course, CourseSession, Long) -> Unit) {
    val col = Gx.colors
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    var sid by rememberSaveable(c.id) { mutableStateOf(defaultSession(c).id) }
    val s = c.session(sid) ?: c.sessions.first()
    var showText by rememberSaveable { mutableStateOf(false) }
    var pickVoice by remember { mutableStateOf(false) }
    var mixing by remember { mutableStateOf(false) }
    val fav = c.id in favorites
    val saved = progress.firstOrNull { it.sessionId == s.id }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(380.dp)) {
                AssetImage("covers/${c.id}.webp", Modifier.fillMaxSize(), 720)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x33101826), 0.3f to Color.Transparent, 0.62f to Color.Transparent, 1f to col.bg)))
            }
            Column(Modifier.padding(horizontal = Gutter)) {
                Text(c.sub, style = Gx.small, color = col.ink3)
                Text(c.title, Modifier.padding(top = 2.dp), style = Gx.display, color = col.ink)
                Text(c.desc, Modifier.padding(top = 10.dp), style = Gx.body, color = col.ink2)
                if (c.sessions.size > 1) FlowRow(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    c.sessions.forEach { v -> Pill("${v.minutes} 分钟", v.id == s.id) { sid = v.id } }
                }
                PrimaryButton(if (saved != null) "从头开始 · ${s.minutes} 分钟" else "开始 · ${s.minutes} 分钟", Modifier.fillMaxWidth().padding(top = 22.dp), icon = GxIcons.Play) { onStart(c, s, 0) }
                if (saved != null) PrimaryButton("从 ${com.guanxi.app.ui.components.clock(saved.positionMs)} 继续", Modifier.fillMaxWidth().padding(top = 10.dp), container = col.soft, content = col.ink) { onStart(c, s, saved.positionMs) }
                if (c.eyesOpen) Text("这是一节睁着眼睛做的练习。请一直留意路面、车辆和身边的人，安全永远排在练习前面。", Modifier.padding(top = 16.dp).clip(RoundedCornerShape(16.dp)).background(col.soft).padding(16.dp), style = Gx.small, color = col.ink)
            }
            Spacer(Modifier.height(18.dp))
            val (voiceId, _) = s.trackFor(settings.voice)
            val voice = vm.repo.library.voices.first { it.id == voiceId }
            SettingRow("引导者", desc = if (voiceId == settings.voice) voice.style else "这一节暂时没有你选的声音，由${voice.name}引导", onClick = { pickVoice = true }) { Value(voice.name) }
            val mix = settings.courseMix[c.id] ?: c.ambience
            SettingRow("环境声音", desc = mix.mapNotNull { vm.repo.sound(it.id)?.name }.joinToString("、").ifEmpty { "安静，没有背景音" }, onClick = { mixing = true }) { Value(if (c.id in settings.courseMix) "已自定" else "默认") }
            Hairline(Modifier.padding(vertical = 10.dp))
            Fact("这节课想陪你做到", c.goal)
            Fact("适合的时候", c.scene)
            Fact("适合的人", c.fit)
            if (c.reflect.isNotEmpty()) Fact("结束后，可以想一想", c.reflect)
            SettingRow("引导文案", desc = if (showText) "" else "先看一看会听到什么", onClick = { showText = !showText }) { Icon(if (showText) GxIcons.Minus else GxIcons.Plus, null, Modifier.size(20.dp), tint = col.ink3) }
            if (showText) Column(Modifier.padding(horizontal = Gutter)) {
                var last = ""
                s.lines.forEach { l ->
                    if (l.emotion != last && last.isNotEmpty()) Spacer(Modifier.height(18.dp))
                    last = l.emotion
                    Text(l.text, Modifier.padding(vertical = 3.dp), style = Gx.quote.copy(fontSize = Gx.body.fontSize, lineHeight = Gx.body.lineHeight), color = col.ink2)
                }
            }
            Spacer(Modifier.height(48.dp))
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp)) {
            val bg = Color(0x40101826)
            IconBtn(GxIcons.Left, "返回", tint = Color.White, bg = bg, size = 44.dp, onClick = onBack)
            Spacer(Modifier.weight(1f))
            IconBtn(if (fav) GxIcons.HeartFull else GxIcons.Heart, if (fav) "取消收藏" else "收藏", tint = if (fav) Color(0xFFF1C3A4) else Color.White, bg = bg, size = 44.dp) { vm.toggleFavorite(c.id) }
        }
    }
    if (pickVoice) VoiceSheet(vm, settings) { pickVoice = false }
    if (mixing) MixSheet(vm, settings, settings.courseMix[c.id] ?: c.ambience, onDismiss = { mixing = false }, voice = true, onReset = if (c.id in settings.courseMix) ({ vm.resetCourseMix(c.id) }) else null) { vm.setCourseMix(c.id, it) }
}

@Composable
fun Value(t: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(t, style = Gx.label, color = Gx.colors.ink2)
    Icon(GxIcons.Right, null, Modifier.padding(start = 4.dp).size(16.dp), tint = Gx.colors.ink3)
}

@Composable
private fun Fact(k: String, v: String) = Column(Modifier.padding(horizontal = Gutter, vertical = 9.dp)) {
    Text(k, style = Gx.small, color = Gx.colors.ink3)
    Text(v, style = Gx.body, color = Gx.colors.ink)
}

@Composable
fun PlanScreen(vm: AppViewModel, settings: Settings, onBack: () -> Unit, onCourse: (String) -> Unit) {
    val done by vm.done.collectAsStateWithLifecycle()
    val next = Plan.next(done)
    val col = Gx.colors
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopBar("三十天计划", onBack)
        LazyColumn(contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                Text(
                    "按天数走，不按日历走。今天没有练习，明天接着就好，进度不会清零，也不会有人催你。",
                    Modifier.padding(horizontal = Gutter, vertical = 8.dp), style = Gx.body, color = col.ink2,
                )
            }
            Plan.stages.forEachIndexed { i, (name, days) ->
                item {
                    Column(Modifier.padding(start = Gutter, end = Gutter, top = 26.dp, bottom = 8.dp)) {
                        Text(name, style = Gx.title, color = col.ink)
                        Text("第 ${days.first}–${days.last} 天 · 已完成 ${days.count { Plan.id(it) in done }} 天", style = Gx.small, color = col.ink3)
                    }
                }
                items(days.toList()) { d ->
                    val c = vm.repo.course(Plan.id(d)) ?: return@items
                    val ok = c.id in done
                    Row(Modifier.fillMaxWidth().gentle(label = "查看第 $d 天") { onCourse(c.id) }.padding(horizontal = Gutter, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(CircleShape).background(if (ok) col.primary else if (d == next) col.sunset.copy(alpha = 0.22f) else col.raised), contentAlignment = Alignment.Center) {
                            if (ok) Icon(GxIcons.Check, "已完成", Modifier.size(20.dp), tint = col.onPrimary) else Text("$d", style = Gx.card, color = if (d == next) col.sunset else col.ink2)
                        }
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            Text(c.title, style = Gx.card, color = col.ink)
                            Text(c.goal, style = Gx.small, color = col.ink3, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        Text("${c.sessions[0].minutes} 分", Modifier.padding(start = 12.dp), style = Gx.small, color = col.ink3)
                    }
                }
            }
        }
    }
}
