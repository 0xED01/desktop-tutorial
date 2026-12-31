package com.guanxi.app.ui.screens

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import com.guanxi.app.audio.Finished
import com.guanxi.app.audio.PlayerState
import com.guanxi.app.audio.SessionSpec
import com.guanxi.app.data.Settings
import com.guanxi.app.ui.AppViewModel
import com.guanxi.app.ui.components.GxIcons
import com.guanxi.app.ui.components.GxSlider
import com.guanxi.app.ui.components.GxSwitch
import com.guanxi.app.ui.components.IconBtn
import com.guanxi.app.ui.components.Orb
import com.guanxi.app.ui.components.PrimaryButton
import com.guanxi.app.ui.components.QuietButton
import com.guanxi.app.ui.components.Ripples
import com.guanxi.app.ui.components.Scenery
import com.guanxi.app.ui.components.clock
import com.guanxi.app.ui.components.clockLeft
import com.guanxi.app.ui.components.left
import com.guanxi.app.ui.components.rememberClock
import com.guanxi.app.ui.components.sceneMood
import com.guanxi.app.ui.sceneOf
import com.guanxi.app.ui.theme.Gx
import kotlinx.coroutines.delay

private val Paper = Color(0xFFF7F2E7)

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(vm: AppViewModel, settings: Settings, s: PlayerState, onMinimize: () -> Unit) {
    val spec = s.spec ?: return
    val scene = sceneOf(spec)
    val m = remember(scene) { sceneMood(scene) }
    var controls by rememberSaveable { mutableStateOf(true) }
    var touch by remember { mutableIntStateOf(0) }
    var black by rememberSaveable { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    var mixing by remember { mutableStateOf(false) }
    var ending by remember { mutableStateOf(false) }
    val time = rememberClock(settings.animations && !black)

    // 读屏用户需要按钮一直在
    val reader = LocalContext.current.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
    LaunchedEffect(controls, touch, s.playing) { if (controls && s.playing && !reader) { delay(6000); controls = false } }
    LaunchedEffect(s.playing) { if (!s.playing) controls = true }
    ImmersiveWindow(hideBars = black || !controls, dimScreen = black)

    Box(
        Modifier.fillMaxSize().background(Color(0xFF18243A)).pointerInput(Unit) { detectTapGestures { controls = !controls; touch++ } }
            .semantics { contentDescription = "播放页，轻点可显示或隐藏控制按钮" }
    ) {
        Scenery(scene, time, settings.animations, Modifier.fillMaxSize(), dim = if (m.night) 0.12f else 0.28f)
        // 上下各压一层极淡的夜色，保证文字在任何画面上都读得清
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x4D101826), 0.3f to Color(0x14101826), 0.6f to Color(0x26101826), 1f to Color(0xA6101826))))

        Box(Modifier.fillMaxSize().offset(y = (-56).dp), contentAlignment = Alignment.Center) {
            if (settings.animations) Ripples(m, time, Modifier.fillMaxSize())
            Orb(m, time, settings.animations, Modifier.fillMaxWidth(0.94f).aspectRatio(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val prep = spec.prepMs - s.positionMs
                val label = when { s.extending -> "环境音延续中"; prep > 0 -> "准备"; spec.endless -> "已经过"; !s.playing -> "已暂停"; else -> "还剩" }
                val ms = when { s.extending -> left(spec.extendMs, s.positionMs); prep > 0 -> left(spec.prepMs, s.positionMs); spec.endless -> s.positionMs - spec.prepMs; else -> left(spec.totalMs - spec.tailMs, s.positionMs) }
                Text(label, style = Gx.small, color = Paper.copy(alpha = 0.85f))
                Text(clock(ms), Modifier.clearAndSetSemantics { contentDescription = "$label ${ms / 60000} 分 ${ms / 1000 % 60} 秒" }, style = Gx.digits, color = Paper)
            }
        }

        if (settings.subtitles && spec.sessionId != null) Subtitle(vm, spec, s.lineIndex, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 222.dp))

        AnimatedVisibility(controls, Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(400)), exit = fadeOut(tween(900))) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(GxIcons.Down, "收起，继续播放", tint = Paper, onClick = onMinimize)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(spec.title, style = Gx.card, color = Paper, maxLines = 1)
                    val voice = vm.repo.library.voices.firstOrNull { it.id == spec.voiceId }?.name
                    Text(if (voice != null) "${voice}引导" else spec.subtitle, style = Gx.small, color = Paper.copy(alpha = 0.75f), maxLines = 1)
                }
                IconBtn(GxIcons.Settings, "播放选项", tint = Paper) { options = true }
            }
        }
        AnimatedVisibility(controls, Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(400)), exit = fadeOut(tween(900))) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val seekable = !spec.endless && !s.extending
                if (seekable) Seek(s, spec) { vm.engine.seekTo(it); touch++ }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(GxIcons.Mixer, "调整声音", tint = Paper, size = 52.dp) { mixing = true }
                    if (seekable) IconBtn(GxIcons.Back15, "后退 15 秒", tint = Paper, size = 52.dp, iconSize = 28.dp) { vm.engine.seekTo(s.positionMs - 15_000); touch++ }
                    IconBtn(if (s.playing) GxIcons.Pause else GxIcons.Play, if (s.playing) "暂停" else "继续", tint = Color(0xFF26313C), size = 72.dp, iconSize = 30.dp, bg = Color(0xFFF3EBDA)) { vm.engine.toggle(); touch++ }
                    if (seekable) IconBtn(GxIcons.Fwd15, "前进 15 秒", tint = Paper, size = 52.dp, iconSize = 28.dp) { vm.engine.seekTo(s.positionMs + 15_000); touch++ }
                    IconBtn(GxIcons.Moon, "黑屏聆听", tint = Paper, size = 52.dp) { black = true }
                }
                QuietButton(if (spec.kind == SessionSpec.Kind.SOUNDSCAPE || s.extending) "停止播放" else "结束这次练习", color = Paper.copy(alpha = 0.85f)) {
                    if (spec.kind == SessionSpec.Kind.SOUNDSCAPE || s.extending) vm.engine.stop() else ending = true
                }
            }
        }
        AnimatedVisibility(black, enter = fadeIn(tween(1200)), exit = fadeOut(tween(700))) { BlackScreen(s, spec) { black = false } }
    }

    if (options) GxSheet({ options = false }) {
        Text("播放选项", Modifier.padding(bottom = 8.dp), style = Gx.title, color = Gx.colors.ink)
        Toggle("引导字幕", "跟随语音淡入淡出", settings.subtitles) { v -> vm.set { it.copy(subtitles = v) } }
        Toggle("画面动画", "关闭后，画面完全静止", settings.animations) { v -> vm.set { it.copy(animations = v) } }
        if (spec.sessionId != null) {
            Text("引导者", Modifier.padding(top = 14.dp), style = Gx.label, color = Gx.colors.ink2)
            VoiceList(vm, settings, only = vm.repo.courseOfSession(spec.sessionId)?.session(spec.sessionId)?.tracks?.keys) { vm.setVoice(it); vm.engine.switchVoice(it) }
        }
    }
    if (mixing) MixSheet(vm, settings, s.mix, onDismiss = { mixing = false }, voice = spec.sessionId != null) { mix ->
        vm.engine.setMix(mix)
        when (spec.kind) {
            SessionSpec.Kind.COURSE -> spec.courseId?.let { vm.setCourseMix(it, mix) }
            SessionSpec.Kind.TIMER -> vm.set { it.copy(timer = it.timer.copy(mix = mix)) }
            SessionSpec.Kind.SOUNDSCAPE -> vm.set { it.copy(freeMix = mix) }
        }
    }
    if (ending) ConfirmSheet("现在结束吗？", "随时停下来都可以。已经安静坐过的时间，一分钟也不会白费。", "结束练习", { ending = false }, "再坐一会儿") { ending = false; vm.engine.stop() }
}

@Composable
fun Toggle(title: String, desc: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(title, style = Gx.body, color = Gx.colors.ink)
        Text(desc, style = Gx.small, color = Gx.colors.ink3)
    }
    GxSwitch(on, title, onChange)
}

@Composable
private fun Subtitle(vm: AppViewModel, spec: SessionSpec, index: Int, modifier: Modifier) {
    val lines = remember(spec.sessionId) { vm.repo.courseOfSession(spec.sessionId)?.session(spec.sessionId)?.lines.orEmpty() }
    AnimatedContent(index, modifier.fillMaxWidth().padding(horizontal = 36.dp), transitionSpec = { fadeIn(tween(700, 100)) togetherWith fadeOut(tween(600)) }, contentAlignment = Alignment.BottomCenter, label = "subtitle") { i ->
        Text(lines.getOrNull(i)?.text.orEmpty(), Modifier.fillMaxWidth(), style = Gx.quote, color = Paper, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Seek(s: PlayerState, spec: SessionSpec, onSeek: (Long) -> Unit) {
    var drag by remember { mutableFloatStateOf(-1f) }
    val length = spec.practiceMs          // 只显示练习本身，不含准备与尾音
    val f = if (drag >= 0) drag else (s.positionMs / spec.totalMs.toFloat()).coerceIn(0f, 1f)
    Column {
        GxSlider(f, { drag = it }, "播放进度", active = Paper, track = Paper.copy(alpha = 0.3f)) { if (drag >= 0) onSeek((drag * spec.totalMs).toLong()); drag = -1f }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).offset(y = (-8).dp)) {
            Text(clock(((f * spec.totalMs).toLong() - spec.prepMs).coerceIn(0, length)), Modifier.weight(1f), style = Gx.small, color = Paper.copy(alpha = 0.8f))
            Text(clock(length), style = Gx.small, color = Paper.copy(alpha = 0.8f))
        }
    }
}

/** 纯黑界面：OLED 屏幕上等同于熄屏。轻点短暂显示剩余时间，双击返回。 */
@Composable
private fun BlackScreen(s: PlayerState, spec: SessionSpec, onExit: () -> Unit) {
    var peek by remember { mutableIntStateOf(1) }
    var shown by remember { mutableStateOf(true) }
    LaunchedEffect(peek) { shown = true; delay(4000); shown = false }
    val a by animateFloatAsState(if (shown) 0.45f else 0f, tween(1200), label = "peek")
    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures(onDoubleTap = { onExit() }, onTap = { peek++ }) }.semantics { contentDescription = "黑屏聆听，双击返回"; onClick("返回") { onExit(); true } },
        contentAlignment = Alignment.Center,
    ) {
        // 每次出现换一个位置，避免烧屏
        Column(Modifier.offset(y = ((peek * 53) % 160 - 80).dp).graphicsLayer { alpha = a }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (spec.endless) clock(s.positionMs) else clockLeft(spec.totalMs - spec.tailMs, s.positionMs), style = Gx.digits.copy(fontSize = 34.sp), color = Paper)
            Text("双击屏幕返回", style = Gx.small, color = Paper)
        }
    }
}

@Composable
private fun ImmersiveWindow(hideBars: Boolean, dimScreen: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(hideBars) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hideBars) c.hide(WindowInsetsCompat.Type.systemBars()) else c.show(WindowInsetsCompat.Type.systemBars())
        onDispose { c.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(Unit) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        val was = c.isAppearanceLightStatusBars
        c.isAppearanceLightStatusBars = false
        onDispose { c.isAppearanceLightStatusBars = was }
    }
    DisposableEffect(dimScreen) {
        if (dimScreen) window.attributes = window.attributes.apply { screenBrightness = 0.01f }
        onDispose { window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
    }
}

/** 练习结束后的停留页：先道谢，再问感受，全部可跳过。 */
@OptIn(UnstableApi::class)
@Composable
fun AfterScreen(vm: AppViewModel, settings: Settings, f: Finished, onClose: () -> Unit) {
    val course = vm.repo.course(f.spec.courseId)
    var sel by remember { mutableStateOf(emptyList<String>()) }
    var score by remember { mutableFloatStateOf(6f) }
    var note by rememberSaveable { mutableStateOf("") }
    val col = Gx.colors
    androidx.activity.compose.BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(col.bg).pointerInput(Unit) { detectTapGestures { } }.verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(290.dp)) {
            Scenery(sceneOf(f.spec), rememberClock(settings.animations), settings.animations, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to col.bg)))
        }
        Column(Modifier.padding(horizontal = 24.dp)) {
            val min = ((f.seconds + 30) / 60).coerceAtLeast(1)
            Text(if (f.completed) "谢谢你，陪了自己 $min 分钟" else "坐了 $min 分钟，也很好", style = Gx.title, color = col.ink)
            Text(if (course != null) "${course.title} · 已经记下来了" else "自由静坐 · 已经记下来了", Modifier.padding(top = 4.dp), style = Gx.small, color = col.ink3)
            if (course != null && course.reflect.isNotEmpty() && f.completed) Text(course.reflect, Modifier.padding(top = 20.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).background(col.soft).padding(20.dp), style = Gx.quote, color = col.ink)
            Text("现在的你，感觉怎么样？", Modifier.padding(top = 26.dp, bottom = 14.dp), style = Gx.heading, color = col.ink)
            MoodPicker(sel, { sel = it }, score) { score = it }
            NoteField(note, { note = it }, "想写点什么吗？只保存在这部手机里。", Modifier.padding(top = 20.dp))
            Spacer(Modifier.height(22.dp))
            PrimaryButton("保存", Modifier.fillMaxWidth()) { vm.saveAfter(sel, score.toInt(), note, f.spec.courseId); onClose() }
            QuietButton("不记录，直接返回", Modifier.fillMaxWidth()) { vm.skipBefore(); onClose() }
            Spacer(Modifier.navigationBarsPadding().height(16.dp))
        }
    }
}
