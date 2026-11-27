package com.sudokupro.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.sudokupro.app.data.Settings
import com.sudokupro.app.engine.Sudoku
import com.sudokupro.app.game.Flash
import com.sudokupro.app.game.GameState
import com.sudokupro.app.game.Hint

private val BoardShape = RoundedCornerShape(14.dp)

@Composable
fun BoardView(
    g: GameState,
    selected: Int,
    settings: Settings,
    hint: Hint?,
    flash: Flash,
    hidden: Boolean,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalBoardColors.current
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val tap by rememberUpdatedState(onTap)
    val flashAnim = remember { Animatable(0f) }
    val flashCells = flash.cells
    LaunchedEffect(flash.id) {
        if (flash.id > 0) {
            flashAnim.snapTo(1f)
            flashAnim.animateTo(0f, tween(900, easing = FastOutSlowInEasing))
        }
    }

    Box(
        modifier
            .aspectRatio(1f)
            .clip(BoardShape)
            .border(2.dp, colors.thickLine, BoardShape)
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    val cs = size.width / 9f
                    val c = (o.x / cs).toInt().coerceIn(0, 8)
                    val r = (o.y / cs).toInt().coerceIn(0, 8)
                    tap(r * 9 + c)
                }
            }
            .drawWithCache {
                val cs = size.width / 9f
                val trim = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
                val big = TextStyle(
                    fontSize = (cs * 0.56f).toSp(), fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeightStyle = trim
                )
                val small = TextStyle(
                    fontSize = (cs * 0.22f).toSp(), fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeightStyle = trim
                )
                fun lay(style: TextStyle, color: Color, bold: Boolean = false): Array<TextLayoutResult> =
                    Array(10) { d ->
                        measurer.measure(
                            if (d == 0) " " else d.toString(),
                            style.copy(color = color, fontWeight = if (bold) FontWeight.Bold else style.fontWeight)
                        )
                    }
                val givenL = lay(big, colors.given, bold = false)
                val userL = lay(big, colors.user)
                val errL = lay(big, colors.error)
                val noteL = lay(small, colors.note)
                val noteHiL = lay(small, colors.noteHighlight, bold = true)
                val thin = 1.dp.toPx()
                val thick = 2.dp.toPx()

                onDrawBehind {
                    drawRect(colors.boardBg)
                    if (hidden) {
                        for (k in 1..8) {
                            val w = if (k % 3 == 0) thick else thin
                            val col = if (k % 3 == 0) colors.thickLine else colors.thinLine
                            drawLine(col, Offset(k * cs, 0f), Offset(k * cs, size.height), w)
                            drawLine(col, Offset(0f, k * cs), Offset(size.width, k * cs), w)
                        }
                        return@onDrawBehind
                    }
                    val selDigit = if (selected >= 0) g.values[selected] else 0
                    val focus = hint?.focus ?: emptySet()
                    val area = hint?.area ?: emptySet()

                    // 冲突检测：同行/列/宫有重复数字（规则层面的冲突，始终提示）
                    val conflict = BooleanArray(81)
                    for (i in 0 until 81) {
                        val v = g.values[i]
                        if (v == 0 || g.givens[i] != 0) continue
                        for (p in Sudoku.PEERS[i]) if (g.values[p] == v) { conflict[i] = true; break }
                    }
                    val wrong = BooleanArray(81) {
                        g.givens[it] == 0 && g.values[it] != 0 &&
                            ((settings.mistakeCheck && g.values[it] != g.solution[it]) || conflict[it])
                    }

                    // 背景
                    for (i in 0 until 81) {
                        val r = i / 9; val c = i % 9
                        val bg: Color? = when {
                            i == selected -> colors.selected
                            i in focus -> colors.hintFocus
                            wrong[i] -> colors.errorBg
                            settings.highlightSame && selDigit != 0 && g.values[i] == selDigit -> colors.sameDigit
                            i in area -> colors.hintArea
                            settings.highlightRegion && selected >= 0 && Sudoku.sees(i, selected) -> colors.related
                            else -> null
                        }
                        if (bg != null) drawRect(bg, Offset(c * cs, r * cs), Size(cs, cs))
                        val fa = flashAnim.value
                        if (fa > 0f && i in flashCells) {
                            drawRect(colors.flash.copy(alpha = 0.55f * fa), Offset(c * cs, r * cs), Size(cs, cs))
                        }
                    }

                    // 网格线
                    for (k in 1..8) {
                        if (k % 3 == 0) continue
                        drawLine(colors.thinLine, Offset(k * cs, 0f), Offset(k * cs, size.height), thin)
                        drawLine(colors.thinLine, Offset(0f, k * cs), Offset(size.width, k * cs), thin)
                    }
                    for (k in listOf(3, 6)) {
                        drawLine(colors.thickLine, Offset(k * cs, 0f), Offset(k * cs, size.height), thick)
                        drawLine(colors.thickLine, Offset(0f, k * cs), Offset(size.width, k * cs), thick)
                    }

                    // 数字与笔记
                    for (i in 0 until 81) {
                        val r = i / 9; val c = i % 9
                        val v = g.values[i]
                        if (v != 0) {
                            val l = when {
                                g.givens[i] != 0 -> givenL[v]
                                wrong[i] -> errL[v]
                                else -> userL[v]
                            }
                            drawText(
                                l,
                                topLeft = Offset(
                                    c * cs + (cs - l.size.width) / 2f,
                                    r * cs + (cs - l.size.height) / 2f
                                )
                            )
                        } else if (g.notes[i] != 0) {
                            val pad = cs * 0.06f
                            val sub = (cs - 2 * pad) / 3f
                            for (d in 1..9) {
                                if (g.notes[i] and Sudoku.bit(d) == 0) continue
                                val l = if (d == selDigit && settings.highlightSame) noteHiL[d] else noteL[d]
                                val nx = c * cs + pad + ((d - 1) % 3) * sub
                                val ny = r * cs + pad + ((d - 1) / 3) * sub
                                drawText(l, topLeft = Offset(nx + (sub - l.size.width) / 2f, ny + (sub - l.size.height) / 2f))
                            }
                        }
                    }
                }
            }
    ) {
        Box(Modifier.fillMaxSize())
    }
}
