package com.sudokupro.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sudokupro.app.game.GameViewModel
import com.sudokupro.app.game.InputResult
import com.sudokupro.app.game.MAX_MISTAKES
import com.sudokupro.app.game.Screen
import com.sudokupro.app.game.WinInfo
import kotlin.random.Random

@Composable
fun GameScreen(vm: GameViewModel, onOpen: (Screen) -> Unit) {
    val g = vm.game ?: return
    val s = vm.settings
    val haptic = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    var confirmRestart by remember { mutableStateOf(false) }

    fun buzz(type: HapticFeedbackType) { if (s.haptics) haptic.performHapticFeedback(type) }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        // ---------- 顶栏 ----------
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.leaveGame() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (g.dailyKey != null) "每日挑战" else "${g.difficulty.zh}",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
                )
                Row {
                    repeat(5) {
                        Icon(
                            Icons.Filled.Star, null, Modifier.size(11.dp),
                            tint = if (it < g.difficulty.stars) Color(0xFFFFB020) else MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "更多") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("重新开始本局") }, onClick = { menu = false; confirmRestart = true })
                    DropdownMenuItem(text = { Text("清除所有笔记") }, onClick = { menu = false; vm.clearNotes() })
                    DropdownMenuItem(text = { Text("设置") }, onClick = { menu = false; onOpen(Screen.SETTINGS) })
                }
            }
        }

        // ---------- 信息栏 ----------
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (s.mistakeCheck) {
                Text(
                    if (s.mistakeLimit) "错误 ${g.mistakes}/$MAX_MISTAKES" else "错误 ${g.mistakes}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (g.mistakes > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.weight(1f))
            if (g.hints > 0) {
                Text("提示 ${g.hints}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(14.dp))
            }
            if (s.showTimer) {
                Text(
                    formatTime(vm.elapsed),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Surface(
                onClick = { vm.togglePause() }, shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.padding(start = 8.dp).size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (vm.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, "暂停", Modifier.size(18.dp))
                }
            }
        }

        // ---------- 棋盘 ----------
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.TopCenter) {
          Box(Modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
            BoardView(
                g = g, selected = vm.selected, settings = s, hint = vm.hint, flash = vm.flash,
                hidden = vm.paused,
                onTap = { vm.select(it); buzz(HapticFeedbackType.TextHandleMove) },
            )
            if (vm.paused) {
                Surface(
                    onClick = { vm.togglePause() }, shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primary, shadowElevation = 6.dp
                ) {
                    Row(Modifier.padding(horizontal = 28.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("已暂停 · 点击继续", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
          }
        }

        Spacer(Modifier.height(10.dp))

        // ---------- 提示卡片 / 操作区 ----------
        AnimatedContent(
            targetState = vm.hint,
            transitionSpec = { (fadeIn() + slideInVertically { it / 4 }) togetherWith fadeOut() },
            label = "hint"
        ) { h ->
            if (h != null) {
                HintCard(h.title, h.lines, h.isError, onApply = { vm.applyHint() }, onClose = { vm.dismissHint() })
            } else {
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Tool(Icons.AutoMirrored.Outlined.Undo, "撤销", enabled = vm.canUndo) { vm.undo() }
                        Tool(Icons.AutoMirrored.Outlined.Redo, "重做", enabled = vm.canRedo) { vm.redo() }
                        Tool(Icons.Outlined.Backspace, "擦除") { vm.erase() }
                        Tool(Icons.Outlined.Edit, "笔记", active = vm.notesMode, badge = if (vm.notesMode) "开" else "关") {
                            vm.notesMode = !vm.notesMode
                        }
                        Tool(Icons.Outlined.AutoFixHigh, "候选") { vm.autoNotes() }
                        Tool(Icons.Outlined.Lightbulb, "提示") { vm.requestHint() }
                    }
                    Spacer(Modifier.height(10.dp))
                    NumberPad(
                        counts = IntArray(10) { if (it == 0) 0 else g.countOf(it) },
                        notesMode = vm.notesMode,
                        hideCompleted = s.hideCompleted,
                        onDigit = { d ->
                            when (vm.input(d)) {
                                InputResult.ERROR -> buzz(HapticFeedbackType.LongPress)
                                InputResult.OK -> buzz(HapticFeedbackType.TextHandleMove)
                                InputResult.NONE -> {}
                            }
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }

    if (confirmRestart) {
        AlertDialog(
            onDismissRequest = { confirmRestart = false },
            title = { Text("重新开始？") },
            text = { Text("将清空本局所有填写和笔记，计时归零。") },
            confirmButton = { TextButton(onClick = { confirmRestart = false; vm.restart() }) { Text("重新开始") } },
            dismissButton = { TextButton(onClick = { confirmRestart = false }) { Text("取消") } },
        )
    }

    if (vm.failed) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("错误次数已达上限") },
            text = { Text("本局已经出现 $MAX_MISTAKES 次错误。可以获得一次额外机会继续挑战，或放弃本局。") },
            confirmButton = { Button(onClick = { vm.secondChance() }) { Text("再给一次机会") } },
            dismissButton = { TextButton(onClick = { vm.giveUp() }) { Text("放弃本局") } },
        )
    }

    vm.win?.let { w ->
        WinDialog(w, onNew = { vm.newGame(w.difficulty) }, onHome = { vm.leaveGame() })
    }
}

@Composable
private fun Tool(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    active: Boolean = false,
    badge: String? = null,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .alpha(if (enabled) 1f else 0.38f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            Box(
                Modifier.size(44.dp).clip(CircleShape)
                    .background(if (active) cs.primary else cs.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, label, tint = if (active) cs.onPrimary else cs.onSurface, modifier = Modifier.size(22.dp))
            }
            if (badge != null) {
                Box(
                    Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(6.dp))
                        .background(if (active) cs.secondary else cs.outline)
                        .padding(horizontal = 4.dp, vertical = 0.dp)
                ) { Text(badge, fontSize = 9.sp, color = Color.White, fontWeight = FontWeight.Bold) }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun NumberPad(counts: IntArray, notesMode: Boolean, hideCompleted: Boolean, onDigit: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        for (d in 1..9) {
            val done = counts[d] >= 9
            val invisible = done && hideCompleted
            Surface(
                onClick = { if (!invisible) onDigit(d) },
                enabled = !invisible,
                shape = RoundedCornerShape(12.dp),
                color = cs.surfaceContainer,
                shadowElevation = if (invisible) 0.dp else 1.dp,
                modifier = Modifier.weight(1f).height(66.dp).alpha(if (invisible) 0f else 1f)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(
                        d.toString(),
                        fontSize = if (notesMode) 22.sp else 28.sp,
                        fontWeight = if (notesMode) FontWeight.Normal else FontWeight.Medium,
                        color = when {
                            done -> cs.outline
                            notesMode -> cs.onSurfaceVariant
                            else -> cs.primary
                        }
                    )
                    Text(
                        if (done) "✓" else "${9 - counts[d]}",
                        fontSize = 10.sp, color = cs.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun HintCard(title: String, lines: List<String>, isError: Boolean, onApply: () -> Unit, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp), color = cs.surfaceContainer, shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(32.dp).clip(CircleShape).background(if (isError) cs.error else Color(0xFFFFB020)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Outlined.Lightbulb, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("提示", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
                lines.forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text("我自己来") }
                Button(onClick = onApply, modifier = Modifier.weight(1f)) { Text(if (isError) "清除错误" else "填入答案") }
            }
        }
    }
}

// ---------------- 胜利弹窗 ----------------

private class Particle(val x: Float, val speed: Float, val drift: Float, val size: Float, val rot: Float, val color: Color, val delay: Float)

@Composable
private fun WinDialog(w: WinInfo, onNew: () -> Unit, onHome: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val particles = remember {
        val palette = listOf(Color(0xFF2F5BEA), Color(0xFFFFB020), Color(0xFFE5484D), Color(0xFF30A46C), Color(0xFF8E4EC6), Color(0xFF12A594))
        List(90) {
            Particle(
                Random.nextFloat(), 0.6f + Random.nextFloat() * 0.8f, (Random.nextFloat() - 0.5f) * 0.3f,
                6f + Random.nextFloat() * 10f, Random.nextFloat() * 360f, palette.random(), Random.nextFloat() * 0.35f
            )
        }
    }
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val t by animateFloatAsState(if (started) 1f else 0f, tween(3200, easing = LinearEasing), label = "confetti")

    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                for (p in particles) {
                    val lt = ((t - p.delay) / (1f - p.delay)).coerceIn(0f, 1f)
                    if (lt <= 0f || lt >= 1f) continue
                    val y = -0.05f + lt * p.speed * 1.2f
                    val x = p.x + p.drift * lt
                    rotate(p.rot + lt * 540f, Offset(x * size.width, y * size.height)) {
                        drawRect(
                            p.color.copy(alpha = 1f - lt * 0.6f),
                            Offset(x * size.width - p.size / 2, y * size.height - p.size / 4),
                            Size(p.size.dp.toPx() / 2, p.size.dp.toPx() / 4)
                        )
                    }
                }
            }
            Surface(shape = RoundedCornerShape(28.dp), color = cs.surfaceContainerHigh, modifier = Modifier.padding(28.dp).fillMaxWidth()) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(72.dp).clip(CircleShape).background(Color(0xFFFFB020).copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.EmojiEvents, null, tint = Color(0xFFFFB020), modifier = Modifier.size(40.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(if (w.mistakes == 0 && w.hints == 0) "完美通关！" else "恭喜完成！", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        if (w.daily) "每日挑战 · ${w.difficulty.zh}" else w.difficulty.zh,
                        color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
                    )
                    if (w.newRecord) {
                        Spacer(Modifier.height(8.dp))
                        Surface(shape = RoundedCornerShape(50), color = Color(0xFFFFB020)) {
                            Text("新纪录", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp))
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        StatCell("用时", formatTime(w.ms))
                        StatCell("错误", "${w.mistakes}")
                        StatCell("提示", "${w.hints}")
                    }
                    Spacer(Modifier.height(22.dp))
                    if (!w.daily) {
                        Button(onClick = onNew, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("再来一局") }
                        Spacer(Modifier.height(8.dp))
                    }
                    FilledTonalButton(onClick = onHome, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("返回首页") }
                }
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
