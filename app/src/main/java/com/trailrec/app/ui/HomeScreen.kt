package com.trailrec.app.ui

import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailrec.app.data.AppSettings
import com.trailrec.app.service.GpsInfo
import com.trailrec.app.service.RecInfo
import com.trailrec.app.service.RecState
import kotlinx.coroutines.delay
import java.util.Locale

private enum class Guide { LOCATION_OFF, BACKGROUND }

@Composable
fun HomeScreen(vm: MainViewModel, onHistory: () -> Unit) {
    val ctx = LocalContext.current
    val rec by vm.rec.collectAsStateWithLifecycle()
    val gps by vm.gps.collectAsStateWithLifecycle()
    val perms by vm.perms.collectAsStateWithLifecycle()
    val interval by vm.interval.collectAsStateWithLifecycle()
    val keep by vm.keepScreenOn.collectAsStateWithLifecycle()
    val points by vm.livePoints.collectAsStateWithLifecycle()

    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000); now = SystemClock.elapsedRealtime()
        }
    }

    var showStop by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf<Guide?>(null) }
    var startAfter by remember { mutableStateOf(false) }
    var askedBg by rememberSaveable { mutableStateOf(false) }
    var askedNotif by rememberSaveable { mutableStateOf(false) }
    var askedBattery by rememberSaveable { mutableStateOf(false) }
    var continueChain by remember { mutableStateOf(false) }
    var bgLaunchedAt by remember { mutableLongStateOf(0L) }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()

    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.refreshPerms(); continueChain = true
    }
    val fineLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.refreshPerms()
        if (Perms.fine(ctx)) continueChain = true
        else {
            startAfter = false
            toast("需要「精确位置」权限才能记录轨迹。若弹窗里有「大概位置/精确位置」选项，请选「精确」。")
        }
    }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        vm.refreshPerms()
        if (!ok && SystemClock.elapsedRealtime() - bgLaunchedAt < 600) {
            // 系统没有弹出界面（之前拒绝过），直接打开应用详情页
            toast("请依次点击：权限 → 位置信息 → 始终允许")
            settingsLauncher.launch(Perms.appDetails(ctx))
        } else continueChain = true
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.refreshPerms(); continueChain = true
    }

    fun requestBackground() {
        askedBg = true
        if (Build.VERSION.SDK_INT >= 29) {
            if (Build.VERSION.SDK_INT >= 30) toast("在接下来的页面里选择「始终允许」")
            bgLaunchedAt = SystemClock.elapsedRealtime()
            bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    fun requestNotif() {
        askedNotif = true
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else settingsLauncher.launch(Perms.notificationSettings(ctx))
    }

    fun requestBattery() {
        askedBattery = true
        try {
            settingsLauncher.launch(Perms.batteryRequest(ctx))
        } catch (_: Exception) {
            try { settingsLauncher.launch(Perms.batteryList()) } catch (_: Exception) { continueChain = true }
        }
    }

    /** 依次引导：定位开关 → 精确定位 → 始终允许 → 通知 → 电池优化 → （开始记录） */
    fun proceed() {
        val s = Perms.status(ctx)
        vm.refreshPerms()
        when {
            !s.locationOn -> guide = Guide.LOCATION_OFF
            !s.fine -> fineLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
            !s.background && !askedBg -> guide = Guide.BACKGROUND
            !s.notification && !askedNotif -> requestNotif()
            !s.batteryIgnored && !askedBattery -> requestBattery()
            startAfter -> {
                startAfter = false
                vm.start()
            }
            else -> if (s.allGood) toast("全部设置完成 ✓")
        }
    }

    LaunchedEffect(continueChain) {
        if (continueChain) {
            continueChain = false
            proceed()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("山野轨迹", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = C.Text, modifier = Modifier.weight(1f))
            MidButton("历史记录", onClick = onHistory)
        }

        GpsCard(gps, rec, perms, interval, now)

        StatsCard(rec, gps)

        if (rec.state != RecState.IDLE) {
            TrackCanvas(points, Modifier.fillMaxWidth().height(280.dp))
        }

        // ------ 控制按钮 ------
        when (rec.state) {
            RecState.IDLE -> BigButton("开始记录", C.Green, Modifier.fillMaxWidth()) {
                startAfter = true
                proceed()
            }
            RecState.RECORDING -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("暂停", C.Orange, Modifier.weight(1f)) { vm.pause() }
                BigButton("结束", C.Red, Modifier.weight(1f)) { showStop = true }
            }
            RecState.PAUSED -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("继续", C.Green, Modifier.weight(1f)) { vm.resume() }
                BigButton("结束", C.Red, Modifier.weight(1f)) { showStop = true }
            }
        }

        // ------ 设置 ------
        Section("记录设置") {
            Text("记录间隔", color = C.Sub, fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceButton("标准\n约3秒一个点", interval == AppSettings.INTERVAL_STANDARD, Modifier.weight(1f)) {
                    vm.setInterval(AppSettings.INTERVAL_STANDARD)
                }
                ChoiceButton("省电\n约10秒一个点", interval == AppSettings.INTERVAL_SAVER, Modifier.weight(1f)) {
                    vm.setInterval(AppSettings.INTERVAL_SAVER)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("记录时屏幕常亮", color = C.Text, fontSize = 18.sp)
                    Text("开启后更耗电，默认关闭", color = C.Sub, fontSize = 14.sp)
                }
                Switch(
                    checked = keep, onCheckedChange = { vm.setKeepScreenOn(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = C.Green),
                    modifier = Modifier.size(width = 64.dp, height = 40.dp),
                )
            }
        }

        // ------ 检查区 ------
        Section("出发前检查") {
            CheckRow("定位开关已打开", perms.locationOn) { Perms.open(ctx, Perms.locationSettings()) }
            CheckRow("精确定位权限", perms.fine) {
                if (!perms.fine) fineLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                ) else Perms.open(ctx, Perms.appDetails(ctx))
            }
            CheckRow("后台定位「始终允许」", perms.background) {
                if (!perms.fine) toast("请先授予精确定位权限")
                else if (!perms.background) guide = Guide.BACKGROUND
                else Perms.open(ctx, Perms.appDetails(ctx))
            }
            CheckRow("通知权限（显示记录状态）", perms.notification) { requestNotif() }
            CheckRow("电池优化已关闭", perms.batteryIgnored) {
                if (!perms.batteryIgnored) requestBattery() else Perms.open(ctx, Perms.batteryList())
            }
            if (!perms.allGood) {
                BigButton("一键依次设置", C.Blue, Modifier.fillMaxWidth()) {
                    askedBg = false; askedNotif = false; askedBattery = false
                    startAfter = false
                    proceed()
                }
            }
        }

        // ------ 国产手机后台设置 ------
        Section("防止被系统杀后台（重要）") {
            Text(
                "国产手机会在锁屏后清理后台应用，导致轨迹中断。进山前请完成以下设置：",
                color = C.Sub, fontSize = 16.sp,
            )
            Text(Perms.brandTips(Perms.brand()), color = C.Text, fontSize = 16.sp, lineHeight = 24.sp)
            if (Perms.brand() != Perms.Brand.OTHER) {
                Text("其他品牌：开启「自启动」「允许后台活动」，并在最近任务里锁定本 App。", color = C.Sub, fontSize = 14.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MidButton("自启动设置", Modifier.weight(1f)) {
                    Perms.open(ctx, *Perms.autoStartIntents(ctx).toTypedArray())
                }
                MidButton("应用详情", Modifier.weight(1f)) { Perms.open(ctx, Perms.appDetails(ctx)) }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    // ------ 弹窗 ------
    if (showStop) {
        AlertDialog(
            onDismissRequest = { showStop = false },
            title = { Text("结束本次记录？", fontSize = 22.sp) },
            text = {
                Text(
                    "时长 ${Fmt.duration(rec.durationMs)}\n距离 ${Fmt.distance(rec.distanceM)}\n\n结束后轨迹会保存到「历史记录」，不能再继续记录。",
                    fontSize = 18.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { showStop = false; vm.stop() }) {
                    Text("结束并保存", fontSize = 20.sp, color = C.Red, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStop = false }) { Text("继续记录", fontSize = 20.sp) }
            },
        )
    }

    when (guide) {
        Guide.LOCATION_OFF -> AlertDialog(
            onDismissRequest = { guide = null; startAfter = false },
            title = { Text("请打开定位（GPS）", fontSize = 22.sp) },
            text = { Text("手机的「位置信息/定位服务」开关没有打开，无法使用 GPS。", fontSize = 18.sp) },
            confirmButton = {
                TextButton(onClick = { guide = null; settingsLauncher.launch(Perms.locationSettings()) }) {
                    Text("去打开", fontSize = 20.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { guide = null; startAfter = false }) { Text("取消", fontSize = 20.sp) }
            },
        )
        Guide.BACKGROUND -> AlertDialog(
            onDismissRequest = { guide = null; askedBg = true; continueChain = true },
            title = { Text("允许「始终」使用位置", fontSize = 22.sp) },
            text = {
                Text(
                    "锁屏或切到别的 App 时也要继续记录，需要把位置权限设为「始终允许」。\n\n" +
                        "在接下来的页面中选择「始终允许」（有的手机叫「允许所有时间」）。" +
                        "\n如果直接打开了应用详情，请点：权限 → 位置信息 → 始终允许。",
                    fontSize = 17.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { guide = null; requestBackground() }) { Text("去设置", fontSize = 20.sp) }
            },
            dismissButton = {
                TextButton(onClick = { guide = null; askedBg = true; continueChain = true }) {
                    Text("暂不", fontSize = 20.sp)
                }
            },
        )
        null -> {}
    }
}

@Composable
private fun ChoiceButton(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    if (selected) {
        androidx.compose.material3.Button(
            onClick = onClick, modifier = modifier.height(72.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = C.Green),
        ) { Text("✓ $text", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White) }
    } else {
        MidButton(text, modifier.height(72.dp), color = C.Sub, onClick = onClick)
    }
}

@Composable
private fun CheckRow(label: String, ok: Boolean, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            if (ok) "✓" else "✗",
            color = if (ok) C.GreenLight else C.Red,
            fontSize = 26.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.width(36.dp),
        )
        Text(label, color = C.Text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        MidButton(if (ok) "查看" else "去开启", color = if (ok) C.Sub else C.Blue, onClick = onFix)
    }
}

@Composable
private fun GpsCard(gps: GpsInfo, rec: RecInfo, perms: PermStatus, interval: Long, now: Long) {
    val window = if (rec.state == RecState.RECORDING) maxOf(interval * 3, 15_000L) else 15_000L
    val fresh = gps.hasFix && now - gps.fixAt < window
    val acc = gps.accuracy
    val (color, text) = when {
        rec.state == RecState.PAUSED -> C.Grey to "已暂停 · GPS 已关闭（省电）"
        !perms.locationOn -> C.Red to "定位开关未打开"
        !perms.fine -> C.Red to "没有定位权限"
        !gps.active -> C.Grey to "GPS 未启动"
        !fresh -> C.Orange to "搜星中…"
        acc == null -> C.Orange to "已定位（精度未知）"
        acc <= 10f -> C.Green to "已定位 ±${acc.toInt()} 米 · 信号好"
        acc <= 20f -> C.Yellow to "已定位 ±${acc.toInt()} 米 · 信号一般"
        acc <= 30f -> C.Orange to "已定位 ±${acc.toInt()} 米 · 信号较差"
        else -> C.Red to "±${acc.toInt()} 米 · 太差，此类点会被丢弃"
    }
    Section {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).background(color, CircleShape))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(text, color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                if (gps.active) {
                    Text(
                        "卫星：已用 ${gps.satUsed} 颗 / 可见 ${gps.satVisible} 颗",
                        color = C.Sub, fontSize = 15.sp,
                    )
                }
                if (rec.state == RecState.IDLE && gps.active && !fresh) {
                    Text("首次定位请到开阔处等待 1～3 分钟", color = C.Sub, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun StatsCard(rec: RecInfo, gps: GpsInfo) {
    Section {
        Text("时长", color = C.Sub, fontSize = 16.sp)
        Text(Fmt.duration(rec.durationMs), color = C.Text, fontSize = 52.sp, fontWeight = FontWeight.Bold)
        Row {
            Stat("距离", Fmt.distance(rec.distanceM), Modifier.weight(1f))
            Stat("平均速度", Fmt.speed(rec.distanceM, rec.durationMs), Modifier.weight(1f))
        }
        Row {
            Stat("当前海拔", Fmt.alt(gps.altitude), Modifier.weight(1f))
            Stat("累计爬升", String.format(Locale.US, "%.0f 米", rec.ascentM), Modifier.weight(1f))
        }
        Row {
            Stat("轨迹点数", rec.pointCount.toString(), Modifier.weight(1f))
            Stat(
                "状态",
                when (rec.state) {
                    RecState.IDLE -> "未开始"
                    RecState.RECORDING -> "记录中"
                    RecState.PAUSED -> "已暂停"
                },
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 4.dp)) {
        Text(label, color = C.Sub, fontSize = 15.sp)
        Text(value, color = C.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}
