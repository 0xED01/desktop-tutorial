package com.guanxi.app

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.guanxi.app.audio.PlaybackService
import com.guanxi.app.ui.GuanXiRoot
import com.guanxi.app.ui.theme.GxTheme

@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {
    private var controller: ListenableFuture<MediaController>? = null
    private val openPlayer = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as GuanXiApp
        splash.setKeepOnScreenCondition { app.settings.value == null }
        if (savedInstanceState == null) handle(intent)
        // 有些旗舰机默认把第三方应用锁在 60Hz；这里主动请求当前分辨率下的最高刷新率
        preferHighRefresh()
        setContent {
            val s by app.settings.collectAsStateWithLifecycle()
            s?.let { settings ->
                GxTheme(settings.theme) { GuanXiRoot(settings, openPlayer.intValue) }
            }
            LaunchedEffect(Unit) { reportFullyDrawn() }
        }
    }

    private fun preferHighRefresh() {
        val d = if (android.os.Build.VERSION.SDK_INT >= 30) display else null ?: return
        val cur = d?.mode ?: return
        val best = d.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }.maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) { if (i?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true) openPlayer.intValue++ }

    override fun onStart() {
        super.onStart()
        // 连接会拉起媒体服务；开始播放后服务转为前台，之后界面离开也不受影响
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
    }

    override fun onStop() {
        controller?.let(MediaController::releaseFuture)
        controller = null
        super.onStop()
    }

    companion object { const val EXTRA_OPEN_PLAYER = "open_player" }
}
