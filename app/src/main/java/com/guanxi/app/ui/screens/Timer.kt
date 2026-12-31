package com.guanxi.app.ui.screens

import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.guanxi.app.audio.SessionSpec
import com.guanxi.app.data.Settings
import com.guanxi.app.data.TimerPlan
import com.guanxi.app.ui.AppViewModel
import com.guanxi.app.ui.components.Gutter
import com.guanxi.app.ui.components.GxIcons
import com.guanxi.app.ui.components.GxSwitch
import com.guanxi.app.ui.components.IconBtn
import com.guanxi.app.ui.components.Pill
import com.guanxi.app.ui.components.PrimaryButton
import com.guanxi.app.ui.components.SectionTitle
import com.guanxi.app.ui.components.SettingRow
import com.guanxi.app.ui.theme.Gx
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimerScreen(vm: AppViewModel, settings: Settings, onStart: (TimerPlan) -> Unit) {
    val p = settings.timer
    val col = Gx.colors
    val presets by vm.timerPresets.collectAsStateWithLifecycle()
    var naming by remember { mutableStateOf(false) }
    var bellFor by remember { mutableStateOf<String?>(null) }
    var mixing by remember { mutableStateOf(false) }
    fun edit(f: (TimerPlan) -> TimerPlan) = vm.set { it.copy(timer = f(it.timer)) }
    fun bellName(id: String) = vm.repo.bell(id)?.name ?: "无"

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(top = 18.dp)) {
                Text("静坐", style = Gx.display, color = col.ink)
                Text("没有引导，只有你和这段时间", style = Gx.small, color = col.ink3)
            }
            Dial(p.minutes, !p.endless, Modifier.padding(top = 16.dp).size(272.dp)) { m -> edit { it.copy(minutes = m) } }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(GxIcons.Minus, "减少一分钟", bg = col.raised, tint = col.ink2, iconSize = 18.dp, enabled = !p.endless) { edit { it.copy(minutes = (it.minutes - 1).coerceAtLeast(1)) } }
                Pill("不限时", p.endless) { edit { it.copy(endless = !it.endless) } }
                IconBtn(GxIcons.Plus, "增加一分钟", bg = col.raised, tint = col.ink2, iconSize = 18.dp, enabled = !p.endless) { edit { it.copy(minutes = (it.minutes + 1).coerceAtMost(180)) } }
            }
            if (presets.isNotEmpty()) {
                SectionTitle("我的方案", Modifier.padding(top = 26.dp))
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    presets.forEach { x -> val t = vm.timerOf(x); PresetChip(x.name, t == p, { if (t != null) edit { t } }) { vm.deletePreset(x) } }
                }
            }
            Spacer(Modifier.height(22.dp))
            Group("准备时间") { listOf(0, 5, 10, 20, 30, 60).forEach { s -> Pill(if (s == 0) "无" else "$s 秒", p.prepSec == s) { edit { it.copy(prepSec = s) } } } }
            SettingRow("完全静音", desc = "不响铃，也没有环境音") { GxSwitch(p.silent, "完全静音") { v -> edit { it.copy(silent = v) } } }
            if (!p.silent) {
                SettingRow("开始音", onClick = { bellFor = "start" }) { Value(bellName(p.startBell)) }
                if (!p.endless) SettingRow("结束音", onClick = { bellFor = "end" }) { Value(bellName(p.endBell)) }
                Group("间隔提醒") { listOf(0, 1, 3, 5, 10, 15, 30).forEach { m -> Pill(if (m == 0) "无" else "每 $m 分钟", p.intervalMin == m) { edit { it.copy(intervalMin = m) } } } }
                if (p.intervalMin > 0) SettingRow("间隔音", onClick = { bellFor = "interval" }) { Value(bellName(p.intervalBell)) }
                SettingRow("环境声音", desc = p.mix.mapNotNull { vm.repo.sound(it.id)?.name }.joinToString("、").ifEmpty { "只留下安静" }, onClick = { mixing = true }) { Value("调整") }
            }
            Spacer(Modifier.height(16.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton(if (p.endless) "开始静坐" else "开始 · ${p.minutes} 分钟", Modifier.weight(1f), icon = GxIcons.Play) { onStart(p) }
            Spacer(Modifier.width(10.dp))
            IconBtn(GxIcons.Save, "保存为方案", bg = col.raised, tint = col.ink2, size = 52.dp) { naming = true }
        }
    }
    if (naming) NameSheet("保存方案", { naming = false }, initial = if (p.endless) "不限时" else "${p.minutes} 分钟") { naming = false; vm.saveTimerPreset(it, p) }
    if (mixing) MixSheet(vm, settings, p.mix, { mixing = false }, voice = false) { m -> edit { it.copy(mix = m) } }
    bellFor?.let { which ->
        val cur = when (which) { "start" -> p.startBell; "end" -> p.endBell; else -> p.intervalBell }
        BellSheet(vm, cur, { bellFor = null }) { b -> edit { when (which) { "start" -> it.copy(startBell = b); "end" -> it.copy(endBell = b); else -> it.copy(intervalBell = b) } } }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Group(title: String, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 10.dp)) {
    Text(title, Modifier.padding(bottom = 10.dp), style = Gx.body, color = Gx.colors.ink)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@OptIn(UnstableApi::class)
@Composable
private fun BellSheet(vm: AppViewModel, current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) = GxSheet(onDismiss) {
    DisposableEffect(Unit) { onDispose { vm.engine.stopPreview() } }
    Text("选择提示音", Modifier.padding(bottom = 14.dp), style = Gx.title, color = Gx.colors.ink)
    (vm.repo.sounds.bells.map { it.id to it.name } + (SessionSpec.NONE to "无")).forEach { (id, name) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
            Pill(name, id == current, Modifier.fillMaxWidth()) { onPick(id); vm.repo.bell(id)?.let { vm.engine.preview(it.file) } ?: vm.engine.stopPreview() }
        }
    }
}

/** 时长转盘：每转一圈 60 分钟，最多三圈。 */
@Composable
private fun Dial(minutes: Int, enabled: Boolean, modifier: Modifier, onChange: (Int) -> Unit) {
    val c = Gx.colors
    val change by rememberUpdatedState(onChange)
    val now by rememberUpdatedState(minutes)
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.semantics {
            contentDescription = if (enabled) "时长 $minutes 分钟" else "不限时"
            if (enabled) { progressBarRangeInfo = ProgressBarRangeInfo(minutes.toFloat(), 1f..180f, 178); setProgress { change(it.roundToInt().coerceIn(1, 180)); true } }
        }.pointerInput(enabled) {
            if (!enabled) return@pointerInput
            var acc = 0f
            fun ang(o: Offset) = atan2(o.y - size.height / 2f, o.x - size.width / 2f)
            detectDragGestures(onDragStart = { acc = now.toFloat() }) { p, _ ->
                p.consume()
                var d = ang(p.position) - ang(p.previousPosition)
                if (d > PI) d -= 2 * PI.toFloat()
                if (d < -PI) d += 2 * PI.toFloat()
                acc = (acc + d / (2 * PI.toFloat()) * 60f).coerceIn(1f, 180f)
                val m = acc.roundToInt()
                if (m != now) { if (m % 5 == 0) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); change(m) }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2 - 18.dp.toPx()
            for (i in 0 until 60) {
                val a = (i * 6 - 90) * PI.toFloat() / 180
                val major = i % 5 == 0
                val r0 = r - (if (major) 20 else 16).dp.toPx()
                val r1 = r - 11.dp.toPx()
                drawLine(c.ink3.copy(alpha = if (major) 0.55f else 0.25f), center + Offset(cos(a) * r0, sin(a) * r0), center + Offset(cos(a) * r1, sin(a) * r1), 1.2.dp.toPx(), StrokeCap.Round)
            }
            drawCircle(c.ink3.copy(alpha = 0.18f), r, style = Stroke(3.dp.toPx()))
            if (enabled) {
                val turns = (minutes - 1) / 60
                val f = (minutes - turns * 60) / 60f
                // 每多一圈，内侧多一道细环
                for (k in 0 until turns) drawCircle(c.primary.copy(alpha = 0.55f), r + (6 + k * 5).dp.toPx(), style = Stroke(1.4.dp.toPx()))
                drawArc(c.primary, -90f, 360f * f, false, center - Offset(r, r), Size(r * 2, r * 2), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                val a = (360f * f - 90) * PI.toFloat() / 180
                val k = center + Offset(cos(a) * r, sin(a) * r)
                drawCircle(c.bg, 13.dp.toPx(), k)
                drawCircle(c.primary, 10.dp.toPx(), k)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (enabled) "$minutes" else "∞", style = Gx.digits, color = c.ink)
            Text(if (enabled) "分钟" else "坐到想起身为止", style = Gx.small, color = c.ink3)
        }
    }
}
