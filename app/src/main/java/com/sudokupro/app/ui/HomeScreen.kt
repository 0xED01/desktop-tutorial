package com.sudokupro.app.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudokupro.app.engine.Difficulty
import com.sudokupro.app.game.GameViewModel
import com.sudokupro.app.game.Screen

private val diffColors = mapOf(
    Difficulty.EASY to Color(0xFF30A46C),
    Difficulty.MEDIUM to Color(0xFF12A594),
    Difficulty.HARD to Color(0xFF2F5BEA),
    Difficulty.EXPERT to Color(0xFF8E4EC6),
    Difficulty.MASTER to Color(0xFFE5484D),
)

private val diffDesc = mapOf(
    Difficulty.EASY to "热身放松，只需基础排除",
    Difficulty.MEDIUM to "更少提示数，考验观察力",
    Difficulty.HARD to "需要区块排除与数对",
    Difficulty.EXPERT to "X-Wing、XY-Wing、剑鱼等高级技巧",
    Difficulty.MASTER to "超越常规技巧的极限挑战",
)

@Composable
fun HomeScreen(vm: GameViewModel, onOpen: (Screen) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val today = vm.todayKey()
    val dailyDone = remember(vm.statsVersion) { vm.dailyDone() }
    val todayMs = dailyDone[today]
    val saved = vm.saved

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("数独大师", fontSize = 30.sp, fontWeight = FontWeight.Black)
                Text("专注 · 逻辑 · 心流", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = { onOpen(Screen.STATS) }) { Icon(Icons.Outlined.BarChart, "统计") }
            IconButton(onClick = { onOpen(Screen.SETTINGS) }) { Icon(Icons.Outlined.Settings, "设置") }
        }

        Spacer(Modifier.height(20.dp))

        // ---------- 每日挑战 ----------
        Surface(
            onClick = { if (todayMs == null) vm.startDaily() },
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                Modifier.background(Brush.linearGradient(listOf(Color(0xFF3B6CF6), Color(0xFF6A3DE8))))
                    .padding(20.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CalendarMonth, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("每日挑战", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text(today, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "今日难度：${vm.dailyDifficulty().zh}",
                        color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold
                    )
                    Text(
                        "全球同一道题，每天零点刷新",
                        color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(16.dp))
                    if (todayMs != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, null, tint = Color.White)
                            Spacer(Modifier.width(6.dp))
                            Text("今日已完成 · 用时 ${formatTime(todayMs)}", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Surface(shape = RoundedCornerShape(50), color = Color.White) {
                            Row(Modifier.padding(horizontal = 18.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (vm.loading != null && vm.loading == vm.dailyDifficulty() && saved?.dailyKey != today) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF3B6CF6))
                                } else {
                                    Icon(Icons.Filled.PlayArrow, null, tint = Color(0xFF3B6CF6), modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (saved?.dailyKey == today) "继续挑战" else "开始挑战",
                                    color = Color(0xFF3B6CF6), fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---------- 继续游戏 ----------
        if (saved != null) {
            Spacer(Modifier.height(14.dp))
            Surface(
                onClick = { vm.resume() }, shape = RoundedCornerShape(20.dp),
                color = cs.surfaceContainer, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(cs.primary),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.PlayArrow, null, tint = cs.onPrimary) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("继续游戏", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                        val filled = saved.values.count { it != 0 }
                        Text(
                            "${if (saved.dailyKey != null) "每日挑战 · " else ""}${saved.difficulty.zh} · ${formatTime(saved.elapsedMs)} · 完成 ${filled * 100 / 81}%",
                            color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Text("新游戏", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))

        val statsVer = vm.statsVersion
        for (d in Difficulty.values()) {
            val st = remember(statsVer, d) { vm.stats(d) }
            val color = diffColors.getValue(d)
            Surface(
                onClick = { vm.newGame(d) }, shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainer, shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) { Text("${d.stars}", color = color, fontWeight = FontWeight.Black, fontSize = 18.sp) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.zh, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(6.dp))
                            repeat(d.stars) {
                                Icon(Icons.Filled.Star, null, tint = color, modifier = Modifier.size(12.dp))
                            }
                        }
                        Text(diffDesc.getValue(d), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    if (vm.loading == d) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else if (st.bestMs > 0) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text("最佳", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                            Text(formatTime(st.bestMs), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Text(
                "每道题均保证唯一解，并由 12 种人类解题技巧精确评级",
                style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
