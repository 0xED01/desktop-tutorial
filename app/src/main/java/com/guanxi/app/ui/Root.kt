package com.guanxi.app.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.guanxi.app.audio.PlayerState
import com.guanxi.app.audio.SessionSpec
import com.guanxi.app.data.Course
import com.guanxi.app.data.CourseSession
import com.guanxi.app.data.Settings
import com.guanxi.app.ui.components.AssetImage
import com.guanxi.app.ui.components.GxIcons
import com.guanxi.app.ui.components.IconBtn
import com.guanxi.app.ui.components.clock
import com.guanxi.app.ui.components.clockLeft
import com.guanxi.app.ui.components.gentle
import com.guanxi.app.ui.screens.AfterScreen
import com.guanxi.app.ui.screens.CourseScreen
import com.guanxi.app.ui.screens.GrowthScreen
import com.guanxi.app.ui.screens.HomeScreen
import com.guanxi.app.ui.screens.JournalScreen
import com.guanxi.app.ui.screens.LibraryScreen
import com.guanxi.app.ui.screens.LicenseScreen
import com.guanxi.app.ui.screens.MoodSheet
import com.guanxi.app.ui.screens.OnboardingScreen
import com.guanxi.app.ui.screens.PlanScreen
import com.guanxi.app.ui.screens.PlayerScreen
import com.guanxi.app.ui.screens.SettingsScreen
import com.guanxi.app.ui.screens.SoundScreen
import com.guanxi.app.ui.screens.TimerScreen
import com.guanxi.app.ui.components.PrimaryButton
import com.guanxi.app.ui.screens.GxSheet
import com.guanxi.app.ui.theme.Gx

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    TODAY("today", "今日", GxIcons.Today), COURSES("courses", "课程", GxIcons.Courses), SIT("sit", "静坐", GxIcons.Sit),
    SOUND("sound", "声音", GxIcons.Sound), GROWTH("growth", "成长", GxIcons.Growth)
}

/** 待开始的课程：先问一句心情，再进入播放。 */
private data class Pending(val course: Course, val session: CourseSession, val resumeAt: Long)

@OptIn(UnstableApi::class)
@Composable
fun GuanXiRoot(settings: Settings, openPlayer: Int, vm: AppViewModel = viewModel()) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val player by vm.engine.state.collectAsStateWithLifecycle()
    val finished by vm.engine.finished.collectAsStateWithLifecycle()
    val notice by vm.engine.notice.collectAsStateWithLifecycle()
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pending?>(null) }

    LaunchedEffect(openPlayer) { if (openPlayer > 0) showPlayer = true }
    LaunchedEffect(player.spec == null) { if (player.spec == null) showPlayer = false }

    fun begin(c: Course, s: CourseSession, resumeAt: Long = 0) {
        // 行走、通勤这类睁眼练习通常在路上开始，不拦下来填写；睡前也不打扰
        if (settings.askMood && resumeAt == 0L && !c.eyesOpen && c.part != "sleep") pending = Pending(c, s, resumeAt)
        else { vm.skipBefore(); vm.startCourse(c, s, resumeAt); showPlayer = true }
    }

    if (!settings.onboarded) {
        OnboardingScreen(vm, settings) { startFirst ->
            vm.set { it.copy(onboarded = true) }
            if (startFirst) vm.repo.course("intro_01")?.let { c -> vm.skipBefore(); vm.startCourse(c, c.sessions.first()); showPlayer = true }
        }
        return
    }

    Box(Modifier.fillMaxSize().background(Gx.colors.bg)) {
        Column(Modifier.fillMaxSize()) {
            NavHost(
                nav, Tab.TODAY.route, Modifier.weight(1f),
                enterTransition = { fadeIn(tween(320, 60)) }, exitTransition = { fadeOut(tween(180)) },
                popEnterTransition = { fadeIn(tween(320, 60)) }, popExitTransition = { fadeOut(tween(180)) },
            ) {
                composable(Tab.TODAY.route) {
                    HomeScreen(vm, settings, onCourse = { nav.navigate("course/$it") }, onStart = ::begin, onPlan = { nav.navigate("plan") }, onSettings = { nav.navigate("settings") })
                }
                composable(Tab.COURSES.route) { LibraryScreen(vm, onCourse = { nav.navigate("course/$it") }, onPlan = { nav.navigate("plan") }) }
                composable(Tab.SIT.route) { TimerScreen(vm, settings) { vm.startTimer(it); showPlayer = true } }
                composable(Tab.SOUND.route) { SoundScreen(vm, settings, onOpenPlayer = { showPlayer = true }) }
                composable(Tab.GROWTH.route) { GrowthScreen(vm, onJournal = { nav.navigate("journal") }) }
                composable("course/{id}") { e ->
                    vm.repo.course(e.arguments?.getString("id"))?.let { c -> CourseScreen(vm, settings, c, onBack = { nav.popBackStack() }, onStart = ::begin) }
                }
                composable("plan") { PlanScreen(vm, settings, onBack = { nav.popBackStack() }, onCourse = { nav.navigate("course/$it") }) }
                composable("journal") { JournalScreen(vm, onBack = { nav.popBackStack() }) }
                composable("settings") { SettingsScreen(vm, settings, onBack = { nav.popBackStack() }, onLicense = { nav.navigate("license") }) }
                composable("license") { LicenseScreen(vm, onBack = { nav.popBackStack() }) }
            }
            AnimatedVisibility(player.spec != null && !showPlayer, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                MiniPlayer(player, onOpen = { showPlayer = true }, onToggle = vm.engine::toggle, onStop = vm.engine::stop)
            }
            if (Tab.entries.any { it.route == route } || route == null) BottomBar(route) { t ->
                nav.navigate(t.route) {
                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            } else Box(Modifier.navigationBarsPadding())
        }

        AnimatedVisibility(showPlayer && player.spec != null, enter = fadeIn(tween(600)) + slideInVertically(tween(600)) { it / 12 }, exit = fadeOut(tween(400)) + slideOutVertically(tween(400)) { it / 12 }) {
            // 退场动画期间 spec 可能已清空，沿用最后一次有效的状态
            val held = remember { mutableStateOf(player) }
            if (player.spec != null) held.value = player
            BackHandler { showPlayer = false }
            PlayerScreen(vm, settings, held.value, onMinimize = { showPlayer = false })
        }

        AnimatedVisibility(finished != null, enter = fadeIn(tween(900)), exit = fadeOut(tween(300))) {
            val f = remember { finished }
            if (f != null) AfterScreen(vm, settings, f) { vm.engine.consumeFinished() }
        }
    }

    notice?.let { m ->
        GxSheet({ vm.engine.consumeNotice() }) {
            Text(m, Modifier.padding(bottom = 20.dp), style = Gx.heading, color = Gx.colors.ink)
            PrimaryButton("好", Modifier.fillMaxWidth()) { vm.engine.consumeNotice() }
        }
    }

    pending?.let { p ->
        MoodSheet(
            title = "开始之前", hint = "此刻的你，大概是什么样子？", confirm = "开始练习", skip = "跳过，直接开始",
            onDismiss = { pending = null },
            onSkip = { pending = null; vm.skipBefore(); vm.startCourse(p.course, p.session, p.resumeAt); showPlayer = true },
        ) { m, score, _ -> pending = null; vm.saveBefore(m, score, p.course.id); vm.startCourse(p.course, p.session, p.resumeAt); showPlayer = true }
    }
}

@Composable
private fun BottomBar(route: String?, onTab: (Tab) -> Unit) {
    val c = Gx.colors
    Row(Modifier.fillMaxWidth().background(c.bg).navigationBarsPadding().height(64.dp).padding(horizontal = 8.dp)) {
        Tab.entries.forEach { t ->
            val on = (route ?: Tab.TODAY.route) == t.route
            val tint by animateColorAsState(if (on) c.primary else c.ink3, tween(260), label = "tab")
            Column(
                Modifier.weight(1f).fillMaxSize().clickable(null, null, role = Role.Tab) { onTab(t) }.semantics { selected = on; contentDescription = t.label },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(t.icon, null, Modifier.size(24.dp), tint = tint)
                Text(t.label, Modifier.padding(top = 2.dp), style = Gx.small.copy(fontSize = androidx.compose.ui.unit.TextUnit(11.5f, androidx.compose.ui.unit.TextUnitType.Sp)), color = tint)
            }
        }
    }
}

@Composable
private fun MiniPlayer(s: PlayerState, onOpen: () -> Unit, onToggle: () -> Unit, onStop: () -> Unit) {
    val spec = s.spec ?: return
    val c = Gx.colors
    Box(Modifier.fillMaxWidth().background(c.bg).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(
            Modifier.fillMaxWidth().gentle(label = "打开播放页", onClick = onOpen).clip(RoundedCornerShape(20.dp)).background(c.surface).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssetImage("scenes/${sceneOf(spec)}.webp", Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)), 200)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(spec.title, style = Gx.label, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (s.extending) "环境音延续中" else if (spec.endless) "已陪伴 ${clock(s.positionMs)}" else "还剩 ${clockLeft(spec.totalMs, s.positionMs)}", style = Gx.small, color = c.ink3)
            }
            IconBtn(if (s.playing) GxIcons.Pause else GxIcons.Play, if (s.playing) "暂停" else "继续", onClick = onToggle)
            IconBtn(GxIcons.Close, "结束", tint = c.ink3, iconSize = 20.dp, onClick = onStop)
        }
        if (!spec.endless && !s.extending) Canvas(Modifier.matchParentSize()) {
            val f = (s.positionMs / spec.totalMs.toFloat()).coerceIn(0f, 1f)
            val pad = 20.dp.toPx()
            drawLine(c.primary, Offset(pad, size.height - 1), Offset(pad + (size.width - 2 * pad) * f, size.height - 1), 2.dp.toPx())
        }
    }
}

fun sceneOf(spec: SessionSpec): String = spec.cover ?: when (spec.kind) {
    SessionSpec.Kind.TIMER -> "mist"
    else -> when (spec.mix.maxByOrNull { it.volume }?.id) {
        "waves" -> "sea"; "stream" -> "river"; "fire" -> "fire"; "bamboo" -> "bamboo"; "birds" -> "forest"; "snow" -> "snow"; "crickets", "music_night" -> "night"
        "rainforest", "roof", "thunder" -> "night_rain"; "music" -> "dusk"; "bowl" -> "moon"; else -> "night_cloud"
    }
}
