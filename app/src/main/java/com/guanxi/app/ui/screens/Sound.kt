package com.guanxi.app.ui.screens

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.guanxi.app.audio.PlayerEngine
import com.guanxi.app.audio.SessionSpec
import com.guanxi.app.data.Settings
import com.guanxi.app.data.Sound
import com.guanxi.app.data.SoundLevel
import com.guanxi.app.ui.AppViewModel
import com.guanxi.app.ui.components.Gutter
import com.guanxi.app.ui.components.GxIcons
import com.guanxi.app.ui.components.GxSlider
import com.guanxi.app.ui.components.IconBtn
import com.guanxi.app.ui.components.Pill
import com.guanxi.app.ui.components.PrimaryButton
import com.guanxi.app.ui.components.QuietButton
import com.guanxi.app.ui.components.SectionTitle
import com.guanxi.app.ui.components.gentle
import com.guanxi.app.ui.theme.Gx

val SOUND_GROUPS = listOf("nature" to "自然", "music" to "音乐", "noise" to "噪声")

private fun mixOf(vararg p: Pair<String, Float>) = p.map { SoundLevel(it.first, it.second) }

/** 开箱即用的搭配，点一下就换上，之后可以随意改。 */
val SUGGESTED = listOf(
    "檐下听雨" to mixOf("roof" to 0.6f, "thunder" to 0.25f, "music_night" to 0.3f),
    "林间清晨" to mixOf("birds" to 0.45f, "stream" to 0.4f, "bamboo" to 0.3f),
    "雪夜炉火" to mixOf("fire" to 0.6f, "snow" to 0.35f),
    "海边入睡" to mixOf("waves" to 0.6f, "brown" to 0.2f, "music_night" to 0.25f),
    "夏夜" to mixOf("crickets" to 0.45f, "stream" to 0.3f),
    "安静做事" to mixOf("rainforest" to 0.4f, "pink" to 0.25f),
    "云上" to mixOf("music" to 0.55f, "bowl" to 0.25f),
)

private fun List<SoundLevel>.toggled(id: String) = if (any { it.id == id }) filterNot { it.id == id } else this + SoundLevel(id, 0.55f)
private fun List<SoundLevel>.with(id: String, v: Float) = map { if (it.id == id) it.copy(volume = v) else it }

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun SoundScreen(vm: AppViewModel, settings: Settings, onOpenPlayer: () -> Unit) {
    val state by vm.engine.state.collectAsStateWithLifecycle()
    val presets by vm.soundPresets.collectAsStateWithLifecycle()
    val live = state.spec?.kind == SessionSpec.Kind.SOUNDSCAPE
    var minutes by rememberSaveable { mutableStateOf(0) }
    var naming by remember { mutableStateOf(false) }
    val mix = settings.freeMix
    val col = Gx.colors
    fun apply(m: List<SoundLevel>) {
        if (m.size > PlayerEngine.MAX_LAYERS) return
        vm.set { it.copy(freeMix = m) }
        if (live) if (m.isEmpty()) vm.engine.stop() else vm.engine.setMix(m)
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text("声音", Modifier.padding(start = Gutter, top = 18.dp), style = Gx.display, color = col.ink)
            Text("把几种声音叠在一起，调成你喜欢的样子", Modifier.padding(start = Gutter, end = Gutter, bottom = 16.dp), style = Gx.small, color = col.ink3)
            if (presets.isNotEmpty()) {
                SectionTitle("我的组合")
                FlowRow(Modifier.padding(horizontal = Gutter, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    presets.forEach { p -> PresetChip(p.name, vm.mixOf(p) == mix, { apply(vm.mixOf(p)) }) { vm.deletePreset(p) } }
                }
                Spacer(Modifier.height(10.dp))
            }
            SectionTitle("推荐搭配")
            LazyRow(contentPadding = PaddingValues(horizontal = Gutter, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(SUGGESTED) { (n, m) -> Pill(n, m == mix) { apply(m) } }
            }
            Spacer(Modifier.height(10.dp))
            if (mix.size >= PlayerEngine.MAX_LAYERS) FullHint(Modifier.padding(horizontal = Gutter, vertical = 6.dp))
            SOUND_GROUPS.forEach { (g, name) ->
                SectionTitle(name)
                MixList(vm.repo.sounds.ambience.filter { it.group == g }, mix, ::apply, Modifier.padding(horizontal = Gutter, vertical = 6.dp))
                Spacer(Modifier.height(14.dp))
            }
            SectionTitle("播放多久")
            FlowRow(Modifier.padding(horizontal = Gutter, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0, 15, 30, 60, 90).forEach { m -> Pill(if (m == 0) "一直播放" else "$m 分钟", minutes == m) { minutes = m; if (live) vm.startSound(mix, m) } }
            }
            Spacer(Modifier.height(24.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton(if (live) "停止" else "播放", Modifier.weight(1f), enabled = mix.isNotEmpty(), icon = if (live) GxIcons.Pause else GxIcons.Play) {
                if (live) vm.engine.stop() else { vm.startSound(mix, minutes); onOpenPlayer() }
            }
            Spacer(Modifier.width(10.dp))
            IconBtn(GxIcons.Save, "保存这个组合", bg = col.raised, tint = col.ink2, size = 52.dp, enabled = mix.isNotEmpty()) { naming = true }
        }
    }
    if (naming) NameSheet("保存组合", { naming = false }, initial = mix.take(3).mapNotNull { vm.repo.sound(it.id)?.name }.joinToString("·").take(16)) { naming = false; vm.saveSoundPreset(it, mix) }
}

@Composable
private fun FullHint(modifier: Modifier) = Text("已经叠了 ${PlayerEngine.MAX_LAYERS} 种声音，想加新的，请先关掉一种。", modifier, style = Gx.small, color = Gx.colors.sunset)

@Composable
fun PresetChip(name: String, selected: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
    val c = Gx.colors
    Row(Modifier.clip(CircleShape).background(if (selected) c.soft else c.raised), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.gentle(onClick = onClick).heightIn(min = 44.dp).padding(start = 18.dp, top = 12.dp, bottom = 12.dp), style = Gx.label, color = c.ink)
        IconBtn(GxIcons.Close, "删除组合$name", tint = c.ink3, size = 44.dp, iconSize = 14.dp, onClick = onDelete)
    }
}

@Composable
fun MixList(sounds: List<Sound>, mix: List<SoundLevel>, onChange: (List<SoundLevel>) -> Unit, modifier: Modifier = Modifier) {
    val c = Gx.colors
    val latest by rememberUpdatedState(mix)
    Column(modifier) {
        sounds.forEach { s ->
            val on = mix.firstOrNull { it.id == s.id }
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.width(120.dp).gentle(label = if (on != null) "关闭${s.name}" else "打开${s.name}") { onChange(latest.toggled(s.id)) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(if (on != null) c.primary else Color.Transparent).border(1.4.dp, if (on != null) c.primary else c.ink3.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
                        if (on != null) Icon(GxIcons.Check, null, Modifier.size(13.dp), tint = c.onPrimary)
                    }
                    Text(s.name, Modifier.padding(start = 12.dp), style = Gx.body, color = if (on != null) c.ink else if (mix.size >= PlayerEngine.MAX_LAYERS) c.ink3.copy(alpha = 0.5f) else c.ink2)
                }
                if (on != null) GxSlider(on.volume, { onChange(latest.with(s.id, it)) }, "${s.name}音量", Modifier.weight(1f))
            }
        }
    }
}

/** 播放页与课程页共用的调音台：四路总音量 + 环境音组合。 */
@OptIn(UnstableApi::class)
@Composable
fun MixSheet(vm: AppViewModel, settings: Settings, mix: List<SoundLevel>, onDismiss: () -> Unit, voice: Boolean, onReset: (() -> Unit)? = null, onChange: (List<SoundLevel>) -> Unit) = GxSheet(onDismiss) {
    val c = Gx.colors
    val presets by vm.soundPresets.collectAsStateWithLifecycle()
    Text("声音", style = Gx.title, color = c.ink)
    Spacer(Modifier.height(8.dp))
    if (voice) Level("人声", settings.voiceVolume) { v -> vm.set { it.copy(voiceVolume = v) } }
    Level("音乐", settings.musicVolume) { v -> vm.set { it.copy(musicVolume = v) } }
    Level("自然与噪声", settings.natureVolume) { v -> vm.set { it.copy(natureVolume = v) } }
    Level("提示音", settings.bellVolume) { v -> vm.set { it.copy(bellVolume = v) } }
    Text("环境声音组合", Modifier.padding(top = 16.dp, bottom = 4.dp), style = Gx.heading, color = c.ink)
    if (presets.isNotEmpty()) @kotlin.OptIn(ExperimentalLayoutApi::class) FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        presets.forEach { p -> Pill(p.name, vm.mixOf(p) == mix) { onChange(vm.mixOf(p)) } }
    }
    if (mix.size >= PlayerEngine.MAX_LAYERS) FullHint(Modifier.padding(vertical = 6.dp))
    MixList(vm.repo.sounds.ambience, mix, { if (it.size <= PlayerEngine.MAX_LAYERS) onChange(it) })
    if (onReset != null) QuietButton("恢复这节课的默认搭配", Modifier.fillMaxWidth(), onClick = onReset)
}

@Composable
fun Level(name: String, v: Float, onChange: (Float) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(name, Modifier.width(96.dp), style = Gx.body, color = Gx.colors.ink)
    GxSlider(v, onChange, "${name}音量", Modifier.weight(1f))
}

// ---------- 引导者 ----------

@OptIn(UnstableApi::class)
@Composable
fun VoiceList(vm: AppViewModel, settings: Settings, only: Set<String>? = null, onPick: (String) -> Unit) {
    val c = Gx.colors
    var playing by remember { mutableStateOf<String?>(null) }
    val total = vm.repo.library.courses.sumOf { it.sessions.size }
    DisposableEffect(Unit) { onDispose { vm.engine.stopPreview() } }
    Column {
        vm.repo.library.voices.filter { only == null || it.id in only }.forEach { v ->
            val on = settings.voice == v.id
            val have = remember(v.id) { vm.repo.library.courses.sumOf { x -> x.sessions.count { v.id in it.tracks } } }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(if (on) c.soft else c.surface).border(1.dp, if (on) c.primary.copy(alpha = 0.5f) else c.line, RoundedCornerShape(20.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).gentle(label = "选择${v.name}") { onPick(v.id) }.padding(start = 18.dp, top = 14.dp, bottom = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(v.name, style = Gx.heading, color = c.ink)
                        Text(v.style, Modifier.padding(start = 10.dp), style = Gx.small, color = c.ink2)
                        if (on) Icon(GxIcons.Check, "已选择", Modifier.padding(start = 6.dp).size(16.dp), tint = c.primary)
                    }
                    Text(v.desc, style = Gx.small, color = c.ink3)
                    if (only == null && have < total) Text("目前录制了 $have / $total 节，其余课程由知夏引导", style = Gx.small, color = c.sunset)
                }
                if (only == null) IconBtn(if (playing == v.id) GxIcons.Pause else GxIcons.Play, if (playing == v.id) "停止试听" else "试听${v.name}的声音", Modifier.padding(horizontal = 10.dp), tint = c.primary, iconSize = 22.dp) {
                    if (playing == v.id) { vm.engine.stopPreview(); playing = null } else { playing = v.id; vm.engine.preview(v.audition) { playing = null } }
                }
            }
        }
    }
}

@Composable
fun VoiceSheet(vm: AppViewModel, settings: Settings, onDismiss: () -> Unit) = GxSheet(onDismiss) {
    Text("选择引导者", style = Gx.title, color = Gx.colors.ink)
    Text("同一段约一分钟的文案，四种声音。点右侧试听。", Modifier.padding(bottom = 10.dp), style = Gx.small, color = Gx.colors.ink3)
    VoiceList(vm, settings) { vm.setVoice(it) }
}
