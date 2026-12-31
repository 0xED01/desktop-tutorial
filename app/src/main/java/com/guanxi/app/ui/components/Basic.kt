package com.guanxi.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.guanxi.app.ui.theme.Gx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------- 图片 ----------

private object Bitmaps : LruCache<String, Bitmap>(48 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

/** 从 assets 异步加载图片，按目标宽度采样以节省内存。 */
@Composable
fun rememberAsset(path: String, widthPx: Int): ImageBitmap? {
    val assets = LocalContext.current.applicationContext.assets
    val key = "$path@$widthPx"
    return produceState(Bitmaps.get(key)?.asImageBitmap(), key) {
        if (value == null || Bitmaps.get(key) == null) value = withContext(Dispatchers.IO) {
            runCatching {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                assets.open(path).use { BitmapFactory.decodeStream(it, null, o) }
                var s = 1
                while (o.outWidth / (s * 2) >= widthPx) s *= 2
                assets.open(path).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
            }.getOrNull()?.also { Bitmaps.put(key, it) }?.asImageBitmap()
        }
    }.value
}

@Composable
fun AssetImage(path: String, modifier: Modifier = Modifier, widthPx: Int = 500, alignment: Alignment = Alignment.Center) {
    val img = rememberAsset(path, widthPx)
    val a by animateFloatAsState(if (img != null) 1f else 0f, tween(450), label = "img")
    Box(modifier.background(Gx.colors.raised)) {
        if (img != null) Image(img, null, Modifier.fillMaxSize().alpha(a), alignment = alignment, contentScale = ContentScale.Crop)
    }
}

// ---------- 触感 ----------

/** 按下时轻轻下沉，代替水波纹。 */
fun Modifier.gentle(enabled: Boolean = true, label: String? = null, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.97f else 1f, tween(if (down) 120 else 320), label = "press")
    graphicsLayer { scaleX = s; scaleY = s; alpha = if (enabled) 1f - (1f - s) * 5f else 0.45f }
        .clickable(interactionSource = source, indication = null, enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick)
}

// ---------- 按钮 ----------

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, container: Color = Gx.colors.primary, content: Color = Gx.colors.onPrimary, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.gentle(enabled, onClick = onClick).clip(CircleShape).background(container).heightIn(min = 52.dp).padding(horizontal = 28.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = content); Spacer(Modifier.width(8.dp)) }
        Text(text, color = content, style = Gx.label.copy(fontSize = Gx.body.fontSize), maxLines = 1)
    }
}

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, color: Color = Gx.colors.ink2, onClick: () -> Unit) {
    Box(modifier.gentle(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { Text(text, color = color, style = Gx.label) }
}

@Composable
fun IconBtn(icon: ImageVector, desc: String, modifier: Modifier = Modifier, tint: Color = Gx.colors.ink, size: Dp = 48.dp, iconSize: Dp = 24.dp, bg: Color = Color.Transparent, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.size(size).gentle(enabled, desc, onClick).clip(CircleShape).background(bg).semantics { contentDescription = desc }, contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(iconSize), tint = tint)
    }
}

@Composable
fun Pill(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Gx.colors
    val bg by animateColorAsState(if (selected) c.primary else c.raised, tween(260), label = "pill")
    val fg by animateColorAsState(if (selected) c.onPrimary else c.ink2, tween(260), label = "pillText")
    Box(
        modifier.gentle(onClick = onClick).clip(CircleShape).background(bg).heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 9.dp)
            .semantics { this.contentDescription = if (selected) "$text，已选" else text },
        contentAlignment = Alignment.Center,
    ) { Text(text, color = fg, style = Gx.label, maxLines = 1) }
}

// ---------- 结构 ----------

val Gutter = 24.dp

@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, hint: String = "", action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(horizontal = Gutter), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Gx.heading, color = Gx.colors.ink)
            if (hint.isNotEmpty()) Text(hint, style = Gx.small, color = Gx.colors.ink3)
        }
        if (action != null) Row(Modifier.gentle(onClick = onAction).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(action, style = Gx.small, color = Gx.colors.ink2)
            Icon(GxIcons.Right, null, Modifier.size(16.dp), tint = Gx.colors.ink3)
        }
    }
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconBtn(GxIcons.Left, "返回", onClick = onBack) else Spacer(Modifier.width(12.dp))
        Text(title, Modifier.weight(1f).padding(horizontal = 4.dp), style = Gx.heading, color = Gx.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
fun SettingRow(title: String, modifier: Modifier = Modifier, desc: String = "", onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.gentle(onClick = onClick) else Modifier).heightIn(min = 60.dp).padding(horizontal = Gutter, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = Gx.body, color = Gx.colors.ink)
            if (desc.isNotEmpty()) Text(desc, style = Gx.small, color = Gx.colors.ink3)
        }
        trailing()
    }
}

/** 整行都可以点的开关。 */
@Composable
fun SwitchRow(title: String, on: Boolean, desc: String = "", onChange: (Boolean) -> Unit) =
    SettingRow(title, desc = desc, onClick = { onChange(!on) }) { GxSwitch(on, title, onChange) }

@Composable
fun GxSwitch(on: Boolean, desc: String, onChange: (Boolean) -> Unit) {
    val c = Gx.colors
    val x by animateFloatAsState(if (on) 1f else 0f, tween(260), label = "switch")
    Canvas(
        Modifier.size(50.dp, 48.dp).clickable(remember { MutableInteractionSource() }, null, role = Role.Switch) { onChange(!on) }
            .semantics { contentDescription = "$desc，${if (on) "已开启" else "已关闭"}" }
    ) {
        val h = 28.dp.toPx()
        val top = (size.height - h) / 2
        drawRoundRect(androidx.compose.ui.graphics.lerp(c.raised, c.primary, x), Offset(0f, top), Size(size.width, h), CornerRadius(h / 2))
        if (x < 1f) drawRoundRect(c.ink3.copy(alpha = 0.35f * (1 - x)), Offset(0f, top), Size(size.width, h), CornerRadius(h / 2), androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        val r = 10.dp.toPx()
        drawCircle(androidx.compose.ui.graphics.lerp(c.ink3, c.onPrimary, x), r, Offset(h / 2 + (size.width - h) * x, size.height / 2))
    }
}

/** 细线滑杆。[steps] 为 0 时连续。 */
@Composable
fun GxSlider(
    value: Float, onChange: (Float) -> Unit, desc: String, modifier: Modifier = Modifier, range: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0,
    active: Color = Gx.colors.primary, track: Color = Gx.colors.ink3.copy(alpha = 0.25f), onDone: () -> Unit = {},
) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val span = range.endInclusive - range.start
    fun snap(f: Float): Float {
        val x = f.coerceIn(0f, 1f)
        return range.start + span * if (steps > 0) Math.round(x * steps) / steps.toFloat() else x
    }
    val f = ((value - range.start) / span).coerceIn(0f, 1f)
    Canvas(
        modifier.fillMaxWidth().height(48.dp)
            .semantics {
                contentDescription = desc
                progressBarRangeInfo = ProgressBarRangeInfo(value, range, if (steps > 0) steps - 1 else 0)
                setProgress { change(it.coerceIn(range)); done(); true }
            }
            .pointerInput(range, steps) {
                val pad = 10.dp.toPx()
                detectTapGestures { change(snap((it.x - pad) / (size.width - 2 * pad))); done() }
            }
            .pointerInput(range, steps) {
                val pad = 10.dp.toPx()
                detectHorizontalDragGestures(onDragEnd = { done() }, onDragCancel = { done() }) { p, _ -> p.consume(); change(snap((p.position.x - pad) / (size.width - 2 * pad))) }
            }
    ) {
        val pad = 10.dp.toPx()
        val w = size.width - 2 * pad
        val y = size.height / 2
        val sw = 3.dp.toPx()
        drawLine(track, Offset(pad, y), Offset(pad + w, y), sw, androidx.compose.ui.graphics.StrokeCap.Round)
        if (f > 0) drawLine(active, Offset(pad, y), Offset(pad + w * f, y), sw, androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(active, 8.dp.toPx(), Offset(pad + w * f, y))
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().padding(horizontal = Gutter).height(1.dp).background(Gx.colors.line))

@Composable
fun Paper(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(22.dp), padding: PaddingValues = PaddingValues(20.dp), onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val c = Gx.colors
    Box(modifier.then(if (onClick != null) Modifier.gentle(onClick = onClick) else Modifier).clip(shape).background(c.surface).border(1.dp, c.line, shape).padding(padding)) { content() }
}

/** 已过的时间向下取整；50 ms 的余量用来吸收编码器在音轨末尾补的几毫秒。 */
fun seconds(ms: Long) = (ms + 50) / 1000

/** 剩余时间由两个已取整的值相减得到，这样「已过 + 剩余」始终等于总时长。 */
fun left(totalMs: Long, positionMs: Long) = (seconds(totalMs) - seconds(positionMs)).coerceAtLeast(0) * 1000

fun clockLeft(totalMs: Long, positionMs: Long) = clock(left(totalMs, positionMs))

fun clock(ms: Long): String {
    val s = seconds(ms)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}
