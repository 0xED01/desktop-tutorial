package com.guanxi.app

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import com.guanxi.app.audio.Finished
import com.guanxi.app.audio.PlayerState
import com.guanxi.app.audio.SessionSpec
import com.guanxi.app.data.Mood
import com.guanxi.app.data.Practice
import com.guanxi.app.data.Progress
import com.guanxi.app.data.Settings
import com.guanxi.app.data.SoundLevel
import com.guanxi.app.data.TimerPlan
import com.guanxi.app.ui.AppViewModel
import com.guanxi.app.ui.screens.AfterScreen
import com.guanxi.app.ui.screens.CourseScreen
import com.guanxi.app.ui.screens.GrowthScreen
import com.guanxi.app.ui.screens.HomeScreen
import com.guanxi.app.ui.screens.JournalScreen
import com.guanxi.app.ui.screens.LibraryScreen
import com.guanxi.app.ui.screens.LicenseScreen
import com.guanxi.app.ui.screens.MixSheet
import com.guanxi.app.ui.screens.MoodSheet
import com.guanxi.app.ui.screens.OnboardingScreen
import com.guanxi.app.ui.screens.PlanScreen
import com.guanxi.app.ui.screens.PlayerScreen
import com.guanxi.app.ui.screens.SettingsScreen
import com.guanxi.app.ui.screens.SoundScreen
import com.guanxi.app.ui.screens.TimerScreen
import com.guanxi.app.ui.theme.GxTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** 用真实界面代码与真实素材渲染截图，输出到 build/shots，供人工检查。 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h914dp-xhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = rule.activity.application as GuanXiApp
    private val vm by lazy { ViewModelProvider(rule.activity)[AppViewModel::class.java] }
    private val full = Settings(onboarded = true, nickname = "小林", freeMix = listOf(SoundLevel("rainforest", .6f), SoundLevel("music", .4f)))

    private fun shot(name: String, theme: String = "light", content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { GxTheme(theme) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(com.guanxi.app.ui.theme.Gx.colors.bg)) { content() } } }
        settle()
        save(name)
    }

    private fun settle() = repeat(20) { rule.mainClock.advanceTimeBy(250); Thread.sleep(50); org.robolectric.shadows.ShadowLooper.idleMainLooper() }

    /** 动画时钟由测试手动推进，因此不走 captureToImage（它会等待空闲），直接对最上层窗口做 PixelCopy。 */
    private fun save(name: String) {
        val top = WindowInspector.getGlobalWindowViews().last { it.isShown && it.width > 0 }
        val window = if (top === rule.activity.window.decorView) rule.activity.window else checkNotNull(dialogWindow(top))
        val b = Bitmap.createBitmap(top.width, top.height, Bitmap.Config.ARGB_8888)
        var result = -1
        PixelCopy.request(window, b, { result = it }, Handler(Looper.getMainLooper()))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        check(result == PixelCopy.SUCCESS) { "截图失败 $result" }
        val f = File("build/shots/$name.png").apply { parentFile!!.mkdirs() }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun dialogWindow(v: View): android.view.Window? = (v as? DialogWindowProvider)?.window
        ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { dialogWindow(g.getChildAt(it)) } }

    private fun seed() = runBlocking {
        val now = System.currentTimeMillis(); val day = 86_400_000L
        val ids = listOf("intro_01", "intro_02", "breath_natural", "plan_01", "plan_02", "emo_anxiety", "sleep_scan", "plan_03", "day_release")
        for (i in 0 until 60) if (i % 3 != 1) app.dao.addPractice(Practice(startedAt = now - i * day * 2 - 3_600_000, seconds = 300 + (i * 137) % 1500, plannedSeconds = 600, courseId = ids[i % ids.size], sessionId = ids[i % ids.size],
            title = vm.repo.course(ids[i % ids.size])!!.title, ambience = "rainforest,music", completed = true))
        app.dao.saveMood(Mood(at = now - 7200_000, phase = "before", pairKey = 1, moods = "疲惫,焦虑", score = 4, courseId = "emo_anxiety"))
        app.dao.saveMood(Mood(at = now - 3600_000, phase = "after", pairKey = 1, moods = "平静", score = 7, note = "雨声很好听。走神了很多次，但好像没那么介意了。", courseId = "emo_anxiety"))
        app.dao.saveProgress(Progress("body_20", "body_20", 500_000, 1_200_000, now))
        listOf("breath_belly", "adv_metta").forEach { vm.toggleFavorite(it) }
    }

    private fun home(name: String, hour: Int, theme: String) { seed(); shot(name, theme) { HomeScreen(vm, full, {}, { _, _, _ -> }, {}, {}, { LocalDateTime.of(2026, 3, 12, hour, 20) }) } }
    @Test fun home1_dawn() = home("home_dawn", 7, "light")
    @Test fun home2_day() = home("home_day", 14, "light")
    @Test fun home3_dusk() = home("home_dusk", 18, "light")
    @Test fun home4_night() = home("home_night", 22, "dark")
    @Test fun home5_dayDark() = home("home_day_dark", 14, "dark")

    @Test fun library() = shot("library") { LibraryScreen(vm, {}, {}) }
    @Test fun course() = shot("course") { CourseScreen(vm, full, vm.repo.course("breath_natural")!!, {}, { _, _, _ -> }) }
    @Test fun courseDark() = shot("course_dark", "dark") { CourseScreen(vm, full, vm.repo.course("sleep_scan")!!, {}, { _, _, _ -> }) }
    @Test fun plan() { seed(); shot("plan") { PlanScreen(vm, full, {}, {}) } }
    @Test fun timer() = shot("timer") { TimerScreen(vm, full.copy(timer = TimerPlan(minutes = 75, intervalMin = 15))) {} }
    @Test fun timerDark() = shot("timer_dark", "dark") { TimerScreen(vm, full) {} }
    @Test fun sound() { vm.saveSoundPreset("雨夜", full.freeMix); shot("sound") { SoundScreen(vm, full) {} } }
    @Test fun soundDark() = shot("sound_dark", "dark") { SoundScreen(vm, full) {} }
    @Test fun growth() { seed(); shot("growth") { GrowthScreen(vm, {}) } }
    @Test fun growthYear() { seed(); shot("growth_week", "dark") { GrowthScreen(vm, {}) }; rule.onAllNodesWithText("这一年").onFirst().performClick(); settle(); save("growth_year") }
    @Test fun journal() { seed(); shot("journal") { JournalScreen(vm) {} } }
    @Test fun settings() = shot("settings") { SettingsScreen(vm, full, {}, {}) }
    @Test fun license() = shot("license") { LicenseScreen(vm) {} }
    @Test fun onboarding() {
        shot("onboarding_1") { OnboardingScreen(vm, Settings()) {} }
        rule.onAllNodesWithText("走进来").onFirst().performClick(); settle(); save("onboarding_2")
        rule.onAllNodesWithText("我知道了").onFirst().performClick(); settle(); save("onboarding_3")
    }
    @Test fun moodSheet() = shot("mood_sheet") { MoodSheet("开始之前", "此刻的你，大概是什么样子？", "开始练习", {}, skip = "跳过，直接开始") { _, _, _ -> } }
    @Test fun mixSheet() = shot("mix_sheet", "dark") { MixSheet(vm, full, full.freeMix, {}, true) {} }

    private fun player(name: String, id: String, pos: Long, line: Int, anim: Boolean = true) {
        val c = vm.repo.course(id)!!
        val s = c.sessions.last()
        shot(name) { PlayerScreen(vm, full.copy(animations = anim), PlayerState(SessionSpec.course(c, s, full), true, pos, line, c.ambience)) {} }
    }
    @Test fun player1() = player("player_dawn", "intro_01", 125_000, 5)
    @Test fun player2() = player("player_night", "sleep_scan", 425_000, 12)
    @Test fun player3() = player("player_release", "day_release", 325_000, 9)
    @Test fun player4() = player("player_static", "emo_overthink", 325_000, 7, anim = false)
    @Test fun playerTimer() = shot("player_timer") { PlayerScreen(vm, full, PlayerState(SessionSpec.timer(TimerPlan(20)), true, 300_000)) {} }
    @Config(sdk = [31]) @Test fun playerOldAndroid() = player("player_android12", "body_20", 125_000, 5)
    @Test fun after() = shot("after") { AfterScreen(vm, full, Finished(SessionSpec.course(vm.repo.course("plan_08")!!, vm.repo.course("plan_08")!!.sessions[0], full), 720, true, 0)) {} }
    @Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 1.3f) @Test fun smallScreenLargeFont() = home("home_small_bigfont", 14, "light")
}
