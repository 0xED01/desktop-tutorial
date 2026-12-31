package com.guanxi.app.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** 场景名对应的气质：是否为夜景、飘浮物种类、光的颜色。 */
data class Mood3(val night: Boolean, val drift: Drift, val light: Color)
enum class Drift { DUST, FIREFLY, RAIN, SNOW, EMBER, NONE }

fun sceneMood(scene: String): Mood3 = when (scene) {
    "night", "moon", "night_cloud", "sea_night" -> Mood3(true, Drift.FIREFLY, Color(0xFFCFDAF0))
    "night_rain" -> Mood3(true, Drift.RAIN, Color(0xFFB8CAD8))
    "lantern" -> Mood3(true, Drift.FIREFLY, Color(0xFFF2C48F))
    "fire" -> Mood3(true, Drift.EMBER, Color(0xFFF2B071))
    "snow" -> Mood3(true, Drift.SNOW, Color(0xFFE6ECF2))
    "dusk", "sunset", "city" -> Mood3(true, Drift.DUST, Color(0xFFF7D2AC))
    else -> Mood3(false, Drift.DUST, Color(0xFFFFF7E2))
}

/**
 * 共享的动画时钟（秒）。只在绘制阶段读取，不会引起重组；
 * 应用退到后台时自动停下，不消耗电量。
 */
@Composable
fun rememberClock(running: Boolean): State<Float> {
    val t = remember { mutableFloatStateOf(0f) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(running, owner) {
        if (running) owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = withFrameNanos { it }
            while (true) withFrameNanos { n -> t.floatValue += ((n - last) / 1e9f).coerceAtMost(0.1f); last = n }
        }
    }
    return t
}

/** 全屏场景：静态画作 + 缓慢流动的光影 + 飘浮物。 */
@Composable
fun Scenery(scene: String, time: State<Float>, animate: Boolean, modifier: Modifier = Modifier, dim: Float = 0f, particles: Float = 1f) {
    val m = remember(scene) { sceneMood(scene) }
    Box(modifier.clipToBounds().background(if (m.night) Color(0xFF18243A) else Color(0xFFC9D3D0))) {
        Crossfade(scene, animationSpec = tween(1200), label = "scene") { s ->
            val img = rememberAsset("scenes/$s.webp", 1000)
            if (img != null) Image(
                img, null,
                Modifier.fillMaxSize().graphicsLayer {
                    // 极缓慢的推移，像风景在呼吸
                    val t = if (animate) time.value else 0f
                    scaleX = 1.05f; scaleY = 1.05f
                    translationX = sin(t * 2 * PI.toFloat() / 90f) * size.width * 0.018f
                    translationY = cos(t * 2 * PI.toFloat() / 120f) * size.height * 0.008f
                },
                alignment = Alignment.Center, contentScale = ContentScale.Crop,
            )
        }
        if (animate) {
            FlowingLight(m, time)
            if (particles > 0f && m.drift != Drift.NONE) Particles(m, time, particles)
        }
        if (dim > 0f) Box(Modifier.fillMaxSize().background(Color(0xFF0B111C).copy(alpha = dim)))
    }
}

// ---------- 流动的光 ----------

private const val LIGHT_SRC = """
uniform float2 size; uniform float t; uniform half4 tint; uniform float k;
float hash(float2 p){ p=fract(p*float2(123.34,345.45)); p+=dot(p,p+34.345); return fract(p.x*p.y); }
float noise(float2 p){ float2 i=floor(p), f=fract(p); f=f*f*(3.0-2.0*f);
  return mix(mix(hash(i),hash(i+float2(1,0)),f.x),mix(hash(i+float2(0,1)),hash(i+float2(1,1)),f.x),f.y); }
half4 main(float2 xy){
  float2 u=xy/size.x; float s=t*0.018;
  float2 q=float2(noise(u*1.3+float2(s,-s*0.6)), noise(u*1.3+float2(4.2-s*0.7,s)));
  float n=noise(u*1.6+q*1.7+float2(0.0,s*0.9));
  float a=smoothstep(0.45,0.95,n)*k*(1.0-0.55*xy.y/size.y);
  return half4(tint.rgb*a, a);
}"""

@RequiresApi(33)
private class LightShader {
    val shader = RuntimeShader(LIGHT_SRC)
    val brush = ShaderBrush(shader)
}

@Composable
private fun FlowingLight(m: Mood3, time: State<Float>) {
    val strength = if (m.night) 0.10f else 0.20f
    if (Build.VERSION.SDK_INT >= 33) {
        val s = remember { LightShader() }
        Canvas(Modifier.fillMaxSize()) {
            s.shader.setFloatUniform("size", size.width, size.height)
            s.shader.setFloatUniform("t", time.value)
            s.shader.setFloatUniform("tint", m.light.red, m.light.green, m.light.blue, 1f)
            s.shader.setFloatUniform("k", strength)
            drawRect(s.brush)
        }
    } else Canvas(Modifier.fillMaxSize()) {
        // Android 13 以下没有 AGSL，用三团游走的柔光近似
        for (i in 0..2) {
            val a = time.value * (0.021f + i * 0.007f) + i * 2.1f
            val c = Offset(size.width * (0.5f + 0.42f * sin(a)), size.height * (0.28f + 0.2f * cos(a * 0.8f + i)))
            val r = size.width * (0.75f + 0.12f * i)
            drawCircle(Brush.radialGradient(listOf(m.light.copy(alpha = strength * 0.8f), Color.Transparent), c, r), r, c)
        }
    }
}

// ---------- 飘浮物 ----------

private class P(r: Random) {
    val x = r.nextFloat(); val y = r.nextFloat(); val z = r.nextFloat(); val ph = r.nextFloat() * 6.28f; val sp = 0.6f + r.nextFloat() * 0.8f
}

@Composable
private fun Particles(m: Mood3, time: State<Float>, amount: Float) {
    val n = when (m.drift) { Drift.RAIN -> 70; Drift.SNOW -> 60; Drift.FIREFLY -> 22; Drift.EMBER -> 26; else -> 30 }
    val ps = remember(m) { val r = Random(7); List(n) { P(r) } }
    Canvas(Modifier.fillMaxSize()) {
        val t = time.value
        val u = size.width / 400f
        ps.forEach { p ->
            when (m.drift) {
                Drift.RAIN -> {
                    val y = (p.y + t * (0.32f + p.z * 0.22f)) % 1.1f - 0.05f
                    val len = (10 + p.z * 16) * u
                    drawLine(Color.White.copy(alpha = (0.05f + p.z * 0.10f) * amount), Offset(p.x * size.width, y * size.height), Offset(p.x * size.width - len * 0.05f, y * size.height + len), (0.6f + p.z * 0.5f) * u, StrokeCap.Round)
                }
                Drift.SNOW -> {
                    val y = (p.y + t * (0.012f + p.z * 0.018f)) % 1.06f - 0.03f
                    val x = p.x + 0.03f * sin(t * 0.25f * p.sp + p.ph)
                    drawCircle(Color.White.copy(alpha = (0.18f + p.z * 0.4f) * amount), (0.9f + p.z * 1.9f) * u, Offset(x * size.width, y * size.height))
                }
                Drift.EMBER -> {
                    val y = 1f - (p.y + t * (0.02f + p.z * 0.03f)) % 1f
                    val x = p.x + 0.05f * sin(t * 0.4f * p.sp + p.ph)
                    glow(Offset(x * size.width, (0.25f + y * 0.6f) * size.height), (0.8f + p.z) * u, m.light, (0.5f * y * (0.6f + 0.4f * sin(t * 1.1f + p.ph))) * amount)
                }
                Drift.FIREFLY -> {
                    val x = p.x + 0.05f * sin(t * 0.09f * p.sp + p.ph)
                    val y = 0.35f + p.y * 0.6f + 0.02f * cos(t * 0.13f * p.sp + p.ph * 2)
                    val a = sin(t * 0.35f * p.sp + p.ph).coerceAtLeast(0f)
                    glow(Offset(x * size.width, y * size.height), (0.7f + p.z * 0.8f) * u, m.light, a * a * 0.55f * amount)
                }
                else -> {
                    val x = (p.x + t * 0.0035f * p.sp) % 1f
                    val y = (p.y - t * (0.003f + p.z * 0.004f)).mod(1f)
                    val a = 0.5f + 0.5f * sin(t * 0.3f * p.sp + p.ph)
                    glow(Offset((x + 0.015f * sin(t * 0.2f + p.ph)) * size.width, y * size.height), (0.7f + p.z * 1.1f) * u, m.light, a * (0.14f + p.z * 0.3f) * amount)
                }
            }
        }
    }
}

private fun DrawScope.glow(c: Offset, r: Float, color: Color, a: Float) {
    if (a <= 0.01f) return
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = (a * 0.35f).coerceAtMost(1f)), Color.Transparent), c, r * 5), r * 5, c)
    drawCircle(color.copy(alpha = a.coerceAtMost(1f)), r, c)
}

// ---------- 光球与涟漪 ----------

private const val ORB_SRC = """
uniform float2 size; uniform float t; uniform float b; uniform half4 tint; uniform float night;
float hash(float2 p){ p=fract(p*float2(123.34,345.45)); p+=dot(p,p+34.345); return fract(p.x*p.y); }
float noise(float2 p){ float2 i=floor(p), f=fract(p); f=f*f*(3.0-2.0*f);
  return mix(mix(hash(i),hash(i+float2(1,0)),f.x),mix(hash(i+float2(0,1)),hash(i+float2(1,1)),f.x),f.y); }
half4 main(float2 xy){
  float2 u=(xy-size*0.5)/(size.x*0.5); float r=length(u); float R=0.50+0.055*b;
  float w=0.012*(noise(u*2.2+t*0.12)-0.5); r+=w;
  float2 f=float2(noise(u*1.7+float2(t*0.05,-t*0.04)), noise(u*1.7+float2(-t*0.045,t*0.05)+7.3));
  float n=noise(u*1.9+f*2.1+t*0.03);
  float body=1.0-smoothstep(R-0.07,R+0.015,r);
  float rim=smoothstep(R-0.30,R,r)*body;
  float top=clamp(0.55-u.y*0.75-u.x*0.25,0.0,1.0);
  float halo=exp(-max(r-R,0.0)*(5.2-1.0*b))*(1.0-body)*smoothstep(1.0,0.72,length(u));
  float core=smoothstep(0.0,0.42,r);
  float a=body*(0.05+0.11*core+(0.08+0.12*core)*n+0.10*top*core+0.24*rim)+halo*(0.24+0.10*b);
  float3 c=mix(tint.rgb,float3(1.0),0.35*top+0.25*rim);
  a*=mix(1.12,0.92,night);
  return half4(half3(c*a),a);
}"""

@RequiresApi(33)
private class OrbShader {
    val shader = RuntimeShader(ORB_SRC)
    val brush = ShaderBrush(shader)
}

/**
 * 呼吸光球。节奏由三个互不成倍数的正弦叠加而成，周期约 9–13 秒且每次都略有不同，
 * 只作陪伴，不构成"跟着我吸气"的指令。
 */
fun breath(t: Float): Float {
    val a = sin(t * 0.571f) * 0.72f + sin(t * 0.417f + 1.3f) * 0.2f + sin(t * 0.233f + 0.4f) * 0.08f
    return a.coerceIn(-1f, 1f)
}

@Composable
fun Orb(m: Mood3, time: State<Float>, animate: Boolean, modifier: Modifier = Modifier) {
    val still = 0f
    if (Build.VERSION.SDK_INT >= 33) {
        val s = remember { OrbShader() }
        Canvas(modifier) {
            val t = if (animate) time.value else still
            s.shader.setFloatUniform("size", size.width, size.height)
            s.shader.setFloatUniform("t", t)
            s.shader.setFloatUniform("b", if (animate) breath(t) else 0f)
            s.shader.setFloatUniform("tint", m.light.red, m.light.green, m.light.blue, 1f)
            s.shader.setFloatUniform("night", if (m.night) 1f else 0f)
            drawRect(s.brush)
        }
    } else Canvas(modifier) {
        val b = if (animate) breath(time.value) else 0f
        val r = size.minDimension / 2 * (0.50f + 0.055f * b)
        val halo = size.minDimension / 2
        drawCircle(Brush.radialGradient(0f to m.light.copy(alpha = 0.30f), 0.55f to m.light.copy(alpha = 0.20f), 1f to Color.Transparent, center = center, radius = halo), halo)
        drawCircle(Brush.radialGradient(listOf(m.light.copy(alpha = 0.06f), m.light.copy(alpha = 0.16f), Color.White.copy(alpha = 0.34f)), center, r), r)
    }
}

/** 从光球向外漫开的水波纹。 */
@Composable
fun Ripples(m: Mood3, time: State<Float>, modifier: Modifier = Modifier) = Canvas(modifier) {
    val t = time.value
    val r0 = size.minDimension * 0.17f
    val r1 = size.maxDimension * 0.44f
    for (i in 0 until 4) {
        val p = ((t / 22f) + i / 4f) % 1f
        val a = sin(p * PI.toFloat()) * (1 - p) * 0.24f
        val r = r0 + (r1 - r0) * p
        // 略扁的椭圆，像俯看水面
        drawOval(m.light.copy(alpha = a), Offset(center.x - r, center.y - r * 0.94f), Size(r * 2, r * 1.88f), style = Stroke((1.6f - p) * density))
    }
}
