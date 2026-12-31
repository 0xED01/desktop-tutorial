package com.guanxi.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import com.guanxi.app.BuildConfig
import com.guanxi.app.data.Settings
import com.guanxi.app.ui.AppViewModel
import com.guanxi.app.ui.components.Gutter
import com.guanxi.app.ui.components.GxSwitch
import com.guanxi.app.ui.components.Hairline
import com.guanxi.app.ui.components.Orb
import com.guanxi.app.ui.components.Pill
import com.guanxi.app.ui.components.PrimaryButton
import com.guanxi.app.ui.components.QuietButton
import com.guanxi.app.ui.components.Scenery
import com.guanxi.app.ui.components.SectionTitle
import com.guanxi.app.ui.components.SettingRow
import com.guanxi.app.ui.components.TopBar
import com.guanxi.app.ui.components.rememberClock
import com.guanxi.app.ui.components.sceneMood
import com.guanxi.app.ui.theme.Gx
import java.time.LocalDate

@Composable
fun SettingsScreen(vm: AppViewModel, s: Settings, onBack: () -> Unit, onLicense: () -> Unit) {
    val col = Gx.colors
    var voice by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(false) }
    var confirmImport by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u -> if (u != null) vm.export(u) { message = it } }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) vm.import(u) { message = it } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopBar("设置", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 48.dp)) {
            SettingRow("怎么称呼你", desc = "只用于首页的问候", onClick = { name = true }) { Value(s.nickname.ifBlank { "未填写" }) }
            SettingRow("引导者", desc = vm.repo.library.voices.firstOrNull { it.id == s.voice }?.style.orEmpty(), onClick = { voice = true }) { Value(vm.repo.library.voices.firstOrNull { it.id == s.voice }?.name.orEmpty()) }
            Head("外观")
            Row(Modifier.padding(horizontal = Gutter, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (k, t) -> Pill(t, s.theme == k) { vm.set { it.copy(theme = k) } } }
            }
            SettingRow("画面动画", desc = "关闭后，所有画面保持静止") { GxSwitch(s.animations, "画面动画") { v -> vm.set { it.copy(animations = v) } } }
            SettingRow("引导字幕", desc = "播放时显示正在说的那句话") { GxSwitch(s.subtitles, "引导字幕") { v -> vm.set { it.copy(subtitles = v) } } }
            Head("声音")
            Column(Modifier.padding(horizontal = Gutter)) {
                Level("人声", s.voiceVolume) { v -> vm.set { it.copy(voiceVolume = v) } }
                Level("音乐", s.musicVolume) { v -> vm.set { it.copy(musicVolume = v) } }
                Level("自然与噪声", s.natureVolume) { v -> vm.set { it.copy(natureVolume = v) } }
                Level("提示音", s.bellVolume) { v -> vm.set { it.copy(bellVolume = v) } }
            }
            Choice("说话时，背景声降低多少", listOf(0f to "不降低", 4f to "一点点", 6f to "适中", 10f to "明显"), s.duckDb) { v -> vm.set { it.copy(duckDb = v) } }
            Choice("睡眠课程结束后，环境音再陪你", listOf(0 to "不延长", 15 to "15 分钟", 30 to "30 分钟", 60 to "60 分钟"), s.sleepExtendMin) { v -> vm.set { it.copy(sleepExtendMin = v) } }
            Head("练习")
            SettingRow("练习前询问心情", desc = "随时可以跳过；睡眠和睁眼练习不会询问") { GxSwitch(s.askMood, "练习前询问心情") { v -> vm.set { it.copy(askMood = v) } } }
            Head("数据")
            SettingRow("备份到文件", desc = "练习记录、心情、日记、收藏与预设，保存到你选的位置", onClick = { export.launch("观息备份-${LocalDate.now()}.json") }) { Value("") }
            SettingRow("从备份恢复", desc = "会替换这部手机上现有的记录", onClick = { confirmImport = true }) { Value("") }
            Head("关于")
            Text(SAFETY, Modifier.padding(horizontal = Gutter, vertical = 6.dp), style = Gx.body, color = col.ink2)
            Text("观息不需要注册，也不连接网络。你的记录只在这部手机里；卸载应用会一并删除，换机前请先备份。", Modifier.padding(horizontal = Gutter, vertical = 6.dp), style = Gx.body, color = col.ink2)
            Text("引导语音由神经网络语音模型逐句合成，音色为原创设计，没有克隆任何真人的声音。", Modifier.padding(horizontal = Gutter, vertical = 6.dp), style = Gx.body, color = col.ink2)
            SettingRow("声音素材与开源许可", onClick = onLicense) { Value("") }
            SettingRow("版本") { Text(BuildConfig.VERSION_NAME, style = Gx.label, color = col.ink3) }
        }
    }
    if (voice) VoiceSheet(vm, s) { voice = false }
    if (name) NameSheet("怎么称呼你", { name = false }, s.nickname, "昵称，可以留空") { n -> name = false; vm.set { it.copy(nickname = n) } }
    if (confirmImport) ConfirmSheet("从备份恢复？", "现有的练习记录、心情、日记和预设会被备份里的内容替换。", "选择备份文件", { confirmImport = false }, "取消") { confirmImport = false; import.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
    message?.let { m -> GxSheet({ message = null }) { Text(m, Modifier.padding(bottom = 20.dp), style = Gx.heading, color = col.ink); PrimaryButton("好", Modifier.fillMaxWidth()) { message = null } } }
}

const val SAFETY = "观息陪你做日常的正念练习，不能替代医疗或心理治疗。练习中如果感到非常不安、胸闷或难以承受，请睁开眼睛、停下来，看看四周，做点熟悉的事。如果这样的感觉常常出现，或有伤害自己的念头，请联系医生、心理咨询师或当地的心理援助热线。"

@Composable
private fun Head(t: String) { Hairline(Modifier.padding(top = 14.dp, bottom = 18.dp)); SectionTitle(t) }

@kotlin.OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit) = Column(Modifier.padding(horizontal = Gutter, vertical = 10.dp)) {
    Text(title, Modifier.padding(bottom = 10.dp), style = Gx.body, color = Gx.colors.ink)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { (k, t) -> Pill(t, k == value) { onPick(k) } } }
}

@Composable
fun LicenseScreen(vm: AppViewModel, onBack: () -> Unit) {
    val col = Gx.colors
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopBar("素材与许可", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 48.dp)) {
            Text("实地录音", Modifier.padding(top = 8.dp, bottom = 6.dp), style = Gx.heading, color = col.ink)
            (vm.repo.sounds.ambience + vm.repo.sounds.bells).filter { it.credit.contains("http") }.forEach {
                Text(it.name, Modifier.padding(top = 10.dp), style = Gx.label, color = col.ink)
                Text("${it.credit}\n${it.license}", style = Gx.small, color = col.ink3)
            }
            Text("原创合成", Modifier.padding(top = 26.dp, bottom = 6.dp), style = Gx.heading, color = col.ink)
            Text((vm.repo.sounds.ambience + vm.repo.sounds.bells).filterNot { it.credit.contains("http") }.joinToString("、") { it.name } + "，以及全部画面，均由本项目的程序生成。", style = Gx.body, color = col.ink2)
            Text("语音", Modifier.padding(top = 26.dp, bottom = 6.dp), style = Gx.heading, color = col.ink)
            Text("使用 VoxCPM2（OpenBMB，Apache License 2.0）离线合成。引导者音色按文字描述设计生成。", style = Gx.body, color = col.ink2)
            Text("开源组件", Modifier.padding(top = 26.dp, bottom = 6.dp), style = Gx.heading, color = col.ink)
            Text("Kotlin、AndroidX（Compose、Media3、Room、DataStore、Navigation、Lifecycle）、kotlinx.coroutines、kotlinx.serialization，均为 Apache License 2.0。\n思源宋体（Noto Serif SC），SIL Open Font License 1.1。", style = Gx.body, color = col.ink2)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun OnboardingScreen(vm: AppViewModel, s: Settings, onDone: (startFirst: Boolean) -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val col = Gx.colors
    val time = rememberClock(s.animations)
    androidx.activity.compose.BackHandler(page > 0) { page-- }
    androidx.compose.animation.Crossfade(page, animationSpec = androidx.compose.animation.core.tween(700), label = "onboarding") { p ->
        if (p == 0) Box(Modifier.fillMaxSize()) {
            Scenery("dawn", time, s.animations, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xCC1C2C2C))))
            Orb(sceneMood("dawn"), time, s.animations, Modifier.fillMaxWidth().height(420.dp).padding(top = 60.dp))
            Column(Modifier.align(androidx.compose.ui.Alignment.BottomStart).navigationBarsPadding().padding(28.dp)) {
                Text("观息", style = Gx.display.copy(fontSize = androidx.compose.ui.unit.TextUnit(44f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit(58f, androidx.compose.ui.unit.TextUnitType.Sp)), color = Color(0xFFFBF7EC))
                Text("看见呼吸，也看见自己。", Modifier.padding(top = 6.dp, bottom = 28.dp), style = Gx.quote, color = Color(0xFFF1ECDD))
                PrimaryButton("走进来", Modifier.fillMaxWidth(), container = Color(0xFFF3EBDA), content = Color(0xFF26313C)) { page = 1 }
            }
        } else Column(Modifier.fillMaxSize().background(col.bg).statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 36.dp)) {
                if (p == 1) {
                    Text("开始之前", style = Gx.display, color = col.ink)
                    listOf(
                        "这里没有做对做错。走神、犯困、坐不住，都是练习的一部分。", "不用强迫自己放空，也不用刻意深呼吸。想睁着眼睛，就睁着。",
                        "任何时候都可以停下来。已经坐过的时间，不会白费。",
                    ).forEach { Text(it, Modifier.padding(top = 18.dp), style = Gx.quote, color = col.ink) }
                    Text(SAFETY, Modifier.padding(top = 30.dp), style = Gx.small, color = col.ink3)
                } else {
                    Text("谁来陪你", style = Gx.display, color = col.ink)
                    Text("听一听，选一个让你安心的声音。以后随时可以换。", Modifier.padding(top = 6.dp, bottom = 16.dp), style = Gx.body, color = col.ink2)
                    VoiceList(vm, s) { vm.setVoice(it) }
                }
                Spacer(Modifier.height(24.dp))
            }
            if (p == 1) PrimaryButton("我知道了", Modifier.fillMaxWidth().padding(bottom = 16.dp)) { page = 2 }
            else {
                PrimaryButton("开始第一次练习 · 10 分钟", Modifier.fillMaxWidth()) { vm.engine.stopPreview(); onDone(true) }
                QuietButton("先随便看看", Modifier.fillMaxWidth().padding(bottom = 6.dp)) { vm.engine.stopPreview(); onDone(false) }
            }
        }
    }
}
