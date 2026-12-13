package com.trailrec.app.ui

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailrec.app.data.PointEntity
import com.trailrec.app.data.TrackEntity
import com.trailrec.app.export.Gpx
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
private fun TopBar(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        MidButton("← 返回", onClick = onBack)
        Text(
            title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = C.Text,
            modifier = Modifier.padding(start = 14.dp).weight(1f), maxLines = 1,
        )
    }
}

@Composable
fun HistoryScreen(vm: MainViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val list by vm.finished.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
        TopBar("历史记录", onBack)
        Spacer(Modifier.height(12.dp))
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("还没有已完成的轨迹", color = C.Sub, fontSize = 18.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(list, key = { it.id }) { t -> TrackRow(t) { onOpen(t.id) } }
            }
        }
    }
}

@Composable
private fun TrackRow(t: TrackEntity, onClick: () -> Unit) {
    Section(modifier = Modifier.clickable(onClick = onClick)) {
        Text(t.name, color = C.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Row {
            Stat("距离", Fmt.distance(t.distanceM), Modifier.weight(1f))
            Stat("时长", Fmt.duration(t.durationMs), Modifier.weight(1f))
        }
        Text(
            String.format(Locale.US, "累计爬升 %.0f 米 · %d 个点", t.ascentM, t.pointCount),
            color = C.Sub, fontSize = 15.sp,
        )
    }
}

@Composable
fun DetailScreen(vm: MainViewModel, id: Long, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val track by remember(id) { vm.observeTrack(id) }.collectAsStateWithLifecycle(null)
    var points by remember { mutableStateOf<List<PointEntity>>(emptyList()) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(id) { points = vm.points(id) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri ->
        if (uri != null) scope.launch {
            val ok = vm.exportTo(uri, id)
            Toast.makeText(ctx, if (ok) "已保存 GPX 文件" else "保存失败", Toast.LENGTH_LONG).show()
        }
    }

    val t = track
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TopBar("轨迹详情", onBack)
        if (t == null) {
            Text("轨迹不存在", color = C.Sub, fontSize = 18.sp)
            return@Column
        }
        Section {
            Text(t.name, color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                "${Fmt.dateTime(t.startTime)} → ${t.endTime?.let { Fmt.time(it) } ?: "--"}",
                color = C.Sub, fontSize = 15.sp,
            )
            Row {
                Stat("距离", Fmt.distance(t.distanceM), Modifier.weight(1f))
                Stat("运动时长", Fmt.duration(t.durationMs), Modifier.weight(1f))
            }
            Row {
                Stat("累计爬升", String.format(Locale.US, "%.0f 米", t.ascentM), Modifier.weight(1f))
                Stat("平均速度", Fmt.speed(t.distanceM, t.durationMs), Modifier.weight(1f))
            }
            Row {
                Stat("最高海拔", Fmt.alt(t.maxAlt), Modifier.weight(1f))
                Stat("最低海拔", Fmt.alt(t.minAlt), Modifier.weight(1f))
            }
            Row {
                Stat("轨迹点数", t.pointCount.toString(), Modifier.weight(1f))
                Stat("分段数", points.map { it.segment }.distinct().size.toString(), Modifier.weight(1f))
            }
        }
        TrackCanvas(points, Modifier.fillMaxWidth().height(340.dp))

        Text("导出 GPX（可导入两步路、奥维等）", color = C.Sub, fontSize = 16.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("保存到手机", C.Blue, Modifier.weight(1f)) {
                saveLauncher.launch(Gpx.fileName(t))
            }
            BigButton("分享", C.Green, Modifier.weight(1f)) {
                scope.launch {
                    val uri = vm.shareUri(id)
                    if (uri == null) {
                        Toast.makeText(ctx, "生成文件失败", Toast.LENGTH_LONG).show(); return@launch
                    }
                    // 用 */* 让所有能接收文件的 App（微信、两步路、奥维等）都出现在列表里
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("*/*")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .putExtra(Intent.EXTRA_SUBJECT, t.name)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    send.clipData = ClipData.newRawUri(t.name, uri)
                    ctx.startActivity(Intent.createChooser(send, "分享 GPX 轨迹"))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        MidButton("删除这条轨迹", Modifier.fillMaxWidth(), color = C.Red) { confirmDelete = true }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除轨迹？", fontSize = 22.sp) },
            text = { Text("删除后无法恢复。建议先导出 GPX 备份。", fontSize = 18.sp) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete(id); onBack() }) {
                    Text("删除", fontSize = 20.sp, color = C.Red, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消", fontSize = 20.sp) } },
        )
    }
}
