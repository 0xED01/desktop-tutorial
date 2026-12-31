package com.guanxi.app

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.guanxi.app.audio.PlayerEngine
import com.guanxi.app.data.AppDb
import com.guanxi.app.data.Backup
import com.guanxi.app.data.CourseRepository
import com.guanxi.app.data.Settings
import com.guanxi.app.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 应用级单例。规模不大，手写依赖比引入注入框架更清楚。 */
@OptIn(UnstableApi::class)
class GuanXiApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val repo by lazy { CourseRepository(this) }
    val dao by lazy { AppDb.open(this).dao() }
    val store by lazy { SettingsStore(this) }
    val backup by lazy { Backup(dao, store) }

    /** 读取完成前为 null，界面据此停留在启动画面。 */
    val settings: StateFlow<Settings?> by lazy { store.flow.stateIn(scope, SharingStarted.Eagerly, null) }

    val engine: PlayerEngine by lazy {
        PlayerEngine(this, repo, dao, scope).also { e -> scope.launch { settings.filterNotNull().collect(e::applySettings) } }
    }
}
