package com.sudokupro.app.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sudokupro.app.MainActivity
import com.sudokupro.app.data.ThemeMode
import com.sudokupro.app.engine.Difficulty
import com.sudokupro.app.game.GameViewModel
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        var bmp: Bitmap? = null
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
        }
        // 弹窗位于独立窗口，额外抓取最上层的对话框视图
        val roots = rootViews()
        if (roots.size > 1) rule.runOnUiThread {
            val top = roots.last()
            val c = android.graphics.Canvas(bmp!!)
            c.drawColor(0x99000000.toInt())
            c.save()
            c.translate(((bmp!!.width - top.width) / 2f), ((bmp!!.height - top.height) / 2f))
            top.draw(c)
            c.restore()
        }
        val dir = File(System.getProperty("shots.dir") ?: "build/shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun pumpUntil(cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 30_000
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "timeout" }
            Thread.sleep(30)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun rootViews(): List<android.view.View> {
        val wmg = Class.forName("android.view.WindowManagerGlobal")
        val inst = wmg.getMethod("getInstance").invoke(null)
        val f = wmg.getDeclaredField("mViews").apply { isAccessible = true }
        return (f.get(inst) as List<android.view.View>).filter { it.isShown }
    }

    @Test
    fun fullFlow() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        shot("01_home")

        rule.onNodeWithText("困难").performClick()
        pumpUntil { vm.game != null && vm.loading == null }
        val g = vm.game!!
        // 选格、填数、笔记
        val empties = (0 until 81).filter { g.givens[it] == 0 }
        rule.runOnUiThread {
            vm.select(empties[0]); vm.input(g.solution[empties[0]])
            vm.select(empties[1]); vm.input(g.solution[empties[1]])
            vm.select(empties[2]); vm.input((g.solution[empties[2]] % 9) + 1) // 故意填错
            vm.notesMode = true
            vm.select(empties[5]); vm.input(1); vm.input(4); vm.input(7)
            vm.notesMode = false
            vm.select(empties[1])
        }
        shot("02_game")

        rule.runOnUiThread { vm.erase(); vm.select(empties[2]); vm.erase(); vm.autoNotes() }
        rule.runOnUiThread { vm.requestHint() }
        shot("03_hint")
        assertNotNull(vm.hint)

        // 用提示一路解完，验证提示系统和胜利流程
        var guard = 0
        while (vm.win == null && guard++ < 100) {
            rule.runOnUiThread { vm.requestHint(); vm.applyHint() }
        }
        assertNotNull(vm.win)
        shot("04_win")
        rule.runOnUiThread { vm.leaveGame() }

        rule.runOnUiThread { vm.newGame(Difficulty.EXPERT) }
        pumpUntil { vm.game != null && vm.loading == null && vm.win == null }
        rule.runOnUiThread { vm.updateSettings(vm.settings.copy(theme = ThemeMode.DARK)); vm.select(40); vm.autoNotes() }
        shot("05_game_dark")
        rule.runOnUiThread { vm.togglePause() }
        shot("06_paused")
        rule.runOnUiThread { vm.leaveGame() }
        shot("07_home_dark")
        rule.runOnUiThread { vm.screen = com.sudokupro.app.game.Screen.STATS }
        shot("08_stats")
        rule.runOnUiThread { vm.updateSettings(vm.settings.copy(theme = ThemeMode.LIGHT)); vm.screen = com.sudokupro.app.game.Screen.SETTINGS }
        shot("09_settings")
        assertTrue(vm.stats(Difficulty.HARD).won == 1)
    }
}
