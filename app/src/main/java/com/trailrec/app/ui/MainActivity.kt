package com.trailrec.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailrec.app.service.RecState

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> vm.onVisible(true)
                Lifecycle.Event.ON_PAUSE -> vm.onVisible(false)
                else -> {}
            }
        })
        setContent {
            AppTheme {
                // 记录时屏幕常亮（可选）
                val keep by vm.keepScreenOn.collectAsStateWithLifecycle()
                val rec by vm.rec.collectAsStateWithLifecycle()
                val view = LocalView.current
                DisposableEffect(keep, rec.state) {
                    view.keepScreenOn = keep && rec.state == RecState.RECORDING
                    onDispose { view.keepScreenOn = false }
                }

                var screen by rememberSaveable { mutableStateOf("home") }
                var detailId by rememberSaveable { mutableLongStateOf(0L) }
                Box(Modifier.fillMaxSize().background(C.Bg).safeDrawingPadding()) {
                    when (screen) {
                        "history" -> {
                            BackHandler { screen = "home" }
                            HistoryScreen(vm, onBack = { screen = "home" }) { detailId = it; screen = "detail" }
                        }
                        "detail" -> {
                            BackHandler { screen = "history" }
                            DetailScreen(vm, detailId) { screen = "history" }
                        }
                        else -> HomeScreen(vm) { screen = "history" }
                    }
                }
            }
        }
    }
}
