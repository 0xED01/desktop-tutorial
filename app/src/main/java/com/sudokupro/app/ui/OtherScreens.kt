package com.sudokupro.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sudokupro.app.data.Settings
import com.sudokupro.app.data.ThemeMode
import com.sudokupro.app.engine.Difficulty
import com.sudokupro.app.game.GameViewModel

@Composable
private fun TopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

// ======================= 统计 =======================

@Composable
fun StatsScreen(vm: GameViewModel, onBack: () -> Unit) {
    var diff by remember { mutableStateOf(Difficulty.EASY) }
    var confirm by remember { mutableStateOf(false) }
    val st = remember(diff, vm.statsVersion) { vm.stats(diff) }
    val dailyCount = remember(vm.statsVersion) { vm.dailyDone().size }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        TopBar("统计", onBack)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (d in Difficulty.values()) {
                FilterChip(selected = d == diff, onClick = { diff = d }, label = { Text(d.zh) })
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
            val tiles = listOf(
                "已玩局数" to "${st.played}",
                "胜利局数" to "${st.won}",
                "胜率" to "${st.winRate}%",
                "无错无提示" to "${st.perfect}",
                "最佳用时" to if (st.bestMs > 0) formatTime(st.bestMs) else "--",
                "平均用时" to if (st.avgMs > 0) formatTime(st.avgMs) else "--",
                "当前连胜" to "${st.streak}",
                "最佳连胜" to "${st.bestStreak}",
            )
            tiles.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (k, v) -> StatTile(k, v, Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(10.dp))
            }
            StatTile("累计完成每日挑战", "$dailyCount 天", Modifier.fillMaxWidth())
            Spacer(Modifier.height(20.dp))
            TextButton(onClick = { confirm = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("重置全部统计", color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("重置统计？") },
            text = { Text("所有难度的统计数据和每日挑战记录都会被清除，且无法恢复。") },
            confirmButton = { TextButton(onClick = { confirm = false; vm.resetStats() }) { Text("重置", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 1.dp, modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
    }
}

// ======================= 设置 =======================

@Composable
fun SettingsScreen(vm: GameViewModel, onBack: () -> Unit) {
    val s = vm.settings
    fun set(n: Settings) = vm.updateSettings(n)
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        TopBar("设置", onBack)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Section("外观")
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("主题", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ThemeMode.values().forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = s.theme == m,
                            onClick = { set(s.copy(theme = m)) },
                            shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.values().size)
                        ) { Text(m.zh) }
                    }
                }
            }
            Toggle("显示计时器", null, s.showTimer) { set(s.copy(showTimer = it)) }
            Toggle("触感反馈", "填数、出错时轻微振动", s.haptics) { set(s.copy(haptics = it)) }

            Section("辅助")
            Toggle("实时错误检查", "填错立即标红并计入错误次数", s.mistakeCheck) { set(s.copy(mistakeCheck = it)) }
            Toggle("错误次数限制", "累计 3 次错误本局失败", s.mistakeLimit && s.mistakeCheck, enabled = s.mistakeCheck) {
                set(s.copy(mistakeLimit = it))
            }
            Toggle("高亮相同数字", "选中格子时高亮所有相同数字和笔记", s.highlightSame) { set(s.copy(highlightSame = it)) }
            Toggle("高亮行列宫", "高亮选中格所在的行、列和宫", s.highlightRegion) { set(s.copy(highlightRegion = it)) }
            Toggle("自动移除笔记", "填入数字后自动删除同行列宫中的该笔记", s.autoRemoveNotes) { set(s.copy(autoRemoveNotes = it)) }
            Toggle("隐藏已完成数字", "某个数字填满 9 个后从键盘隐藏", s.hideCompleted) { set(s.copy(hideCompleted = it)) }

            Section("关于")
            Column(Modifier.padding(16.dp)) {
                Text("数独大师 1.0.0", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "· 每道题目保证唯一解，中心对称布局\n" +
                        "· 难度由 12 种人类解题技巧（唯一数、区块、数对/三数组、X-Wing、XY-Wing、剑鱼）求解评级\n" +
                        "· 讲解式提示：告诉你“为什么”，而不只是答案\n" +
                        "· 自动存档，随时继续；完全离线，无广告",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp)
    )
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
}

@Composable
private fun Toggle(title: String, sub: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
            )
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
