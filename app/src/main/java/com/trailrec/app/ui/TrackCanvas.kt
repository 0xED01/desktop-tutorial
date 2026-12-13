package com.trailrec.app.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trailrec.app.data.PointEntity
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** 投影后的点：x 向东、y 向北（米） */
private class Proj(val segs: List<List<Pair<Double, Double>>>, val minX: Double, val maxX: Double, val minY: Double, val maxY: Double)

private fun project(points: List<PointEntity>): Proj? {
    if (points.isEmpty()) return null
    val lat0 = points.sumOf { it.lat } / points.size
    val lon0 = points.first().lon
    val k = 111_320.0
    val kx = k * cos(Math.toRadians(lat0))
    // 点太多时抽稀，只影响显示
    val step = max(1, points.size / 4000)
    val segs = ArrayList<MutableList<Pair<Double, Double>>>()
    var cur: MutableList<Pair<Double, Double>>? = null
    var curSeg = Int.MIN_VALUE
    var minX = Double.MAX_VALUE; var maxX = -Double.MAX_VALUE
    var minY = Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
    points.forEachIndexed { i, p ->
        val last = i == points.size - 1
        val segChange = p.segment != curSeg
        val nextSegChange = !last && points[i + 1].segment != p.segment
        if (!segChange && !last && !nextSegChange && i % step != 0) return@forEachIndexed
        if (segChange) {
            cur = ArrayList<Pair<Double, Double>>().also { segs.add(it) }
            curSeg = p.segment
        }
        val x = (p.lon - lon0) * kx
        val y = (p.lat - lat0) * k
        cur!!.add(x to y)
        if (x < minX) minX = x; if (x > maxX) maxX = x
        if (y < minY) minY = y; if (y > maxY) maxY = y
    }
    return Proj(segs, minX, maxX, minY, maxY)
}

private fun niceLength(target: Double): Double {
    if (target <= 0) return 1.0
    val p = 10.0.pow(floor(log10(target)))
    val m = target / p
    val n = when {
        m >= 5 -> 5.0
        m >= 2 -> 2.0
        else -> 1.0
    }
    return n * p
}

/**
 * 无底图的轨迹形状预览：上北下南，起点绿色、终点红色，左下角比例尺。
 */
@Composable
fun TrackCanvas(points: List<PointEntity>, modifier: Modifier = Modifier) {
    val proj = remember(points) { project(points) }
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF0B0F12)),
        contentAlignment = Alignment.Center,
    ) {
        if (proj == null) {
            Text("还没有轨迹点\n（等待有效定位）", color = C.Sub, fontSize = 16.sp)
            return@Box
        }
        val textPaint = remember {
            Paint().apply {
                isAntiAlias = true
                color = C.Text.toArgb()
                typeface = Typeface.DEFAULT_BOLD
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val pad = 28.dp.toPx()
            val bottomPad = 48.dp.toPx()
            val w = size.width - 2 * pad
            val h = size.height - pad - bottomPad
            val spanX = max(proj.maxX - proj.minX, 20.0)
            val spanY = max(proj.maxY - proj.minY, 20.0)
            val scale = minOf(w / spanX, h / spanY) // 像素/米
            val cx = (proj.minX + proj.maxX) / 2
            val cy = (proj.minY + proj.maxY) / 2
            val ox = pad + w / 2
            val oy = pad + h / 2
            fun toPx(p: Pair<Double, Double>) =
                Offset((ox + (p.first - cx) * scale).toFloat(), (oy - (p.second - cy) * scale).toFloat())

            val lineW = 4.dp.toPx()
            proj.segs.forEach { seg ->
                if (seg.size == 1) {
                    drawCircle(C.Yellow, lineW, toPx(seg[0]))
                } else {
                    val path = Path()
                    seg.forEachIndexed { i, p ->
                        val o = toPx(p)
                        if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                    }
                    drawPath(path, C.Yellow, style = Stroke(lineW, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            val r = 8.dp.toPx()
            val start = toPx(proj.segs.first().first())
            val end = toPx(proj.segs.last().last())
            drawCircle(Color.White, r + 2.dp.toPx(), end)
            drawCircle(C.Red, r, end)
            drawCircle(Color.White, r + 2.dp.toPx(), start)
            drawCircle(C.Green, r, start)

            // 北向标记
            drawIntoCanvas { c ->
                textPaint.textSize = 16.sp.toPx()
                textPaint.textAlign = Paint.Align.RIGHT
                c.nativeCanvas.drawText("N ↑", size.width - 12.dp.toPx(), 24.dp.toPx(), textPaint)
            }

            // 比例尺
            val meters = niceLength(size.width * 0.3 / scale)
            val barPx = (meters * scale).toFloat()
            val bx = 16.dp.toPx()
            val by = size.height - 16.dp.toPx()
            val tick = 6.dp.toPx()
            val sw = 2.5f.dp.toPx()
            drawLine(Color.White, Offset(bx, by), Offset(bx + barPx, by), sw)
            drawLine(Color.White, Offset(bx, by), Offset(bx, by - tick), sw)
            drawLine(Color.White, Offset(bx + barPx, by), Offset(bx + barPx, by - tick), sw)
            val label = if (meters >= 1000) "${(meters / 1000).let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }} 公里"
            else "${meters.toInt()} 米"
            drawIntoCanvas { c ->
                textPaint.textSize = 14.sp.toPx()
                textPaint.textAlign = Paint.Align.LEFT
                c.nativeCanvas.drawText(label, bx + barPx + 8.dp.toPx(), by, textPaint)
            }
        }
    }
}

