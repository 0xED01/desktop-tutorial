package com.guanxi.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** 统一线宽、圆头的一套原创图标。 */
object GxIcons {
    private fun icon(name: String, stroke: String = "", fill: String = "", width: Float = 1.5f) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        if (stroke.isNotEmpty()) addPath(addPathNodes(stroke), stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        if (fill.isNotEmpty()) addPath(addPathNodes(fill), fill = SolidColor(Color.Black))
    }.build()

    val Today = icon("today", "M12 13m-4 0a4 4 0 1 1 8 0M3 17h18M7 20.500h10M12 3.500v2.500M4.500 7.500l1.700 1.700M19.500 7.500l-1.700 1.700")
    val Courses = icon("courses", "M12 20c-2-1.700-5-2.300-8-2.200V5.200c3 0 6 .7 8 2.500c2-1.800 5-2.500 8-2.500v12.600c-3-.1-6 .5-8 2.200zM12 7.700V20")
    val Sit = icon("sit", "M12 6m-2.500 0a2.500 2.500 0 1 1 5 0a2.500 2.500 0 1 1-5 0M12 11c-3 0-4.200 2-4.800 5M12 11c3 0 4.200 2 4.800 5M4 19.300c2.500-2.600 5-3 8-3s5.500 .4 8 3c-2.600 1.300-13.400 1.300-16 0z")
    val Sound = icon("sound", "M3 12h1.500M7.500 8.500v7M11 5v14M14.500 9v6M18 7v10M21 12v0")
    val Growth = icon("growth", "M12 20.500v-9M12 13.500c0-4-2.800-6.500-7.500-6.500c0 4.500 3 6.500 7.500 6.500zM12 11c0-4 2.800-6.500 7.500-6.500c0 4.500-3 6.500-7.500 6.500zM8 20.500h8")
    val Play = icon("play", fill = "M8 5.300c0-.9 1-1.500 1.800-1l9.700 6.500c.8 .5 .8 1.700 0 2.300l-9.700 6.600c-.8 .5-1.800-.1-1.800-1z")
    val Pause = icon("pause", "M8.500 5.500v13M15.500 5.500v13", width = 2.600f)
    val Back15 = icon("back15", "M4.500 12a7.500 7.500 0 1 0 2.600-5.700M7.500 2.800L6.800 6.600L10.600 7.300")
    val Fwd15 = icon("fwd15", "M19.500 12a7.500 7.500 0 1 1-2.600-5.700M16.500 2.800L17.200 6.600L13.400 7.300")
    val Heart = icon("heart", "M12 19.800C5.500 15.500 3.500 12.400 3.500 9.300C3.500 6.700 5.500 4.800 7.900 4.800c1.700 0 3.200 .9 4.100 2.400c.9-1.500 2.400-2.400 4.100-2.400c2.400 0 4.400 1.900 4.400 4.500c0 3.100-2 6.200-8.500 10.500z")
    val HeartFull = icon("heart_full", fill = "M12 19.800C5.500 15.500 3.500 12.400 3.500 9.300C3.500 6.700 5.500 4.800 7.900 4.800c1.700 0 3.200 .9 4.100 2.400c.9-1.500 2.400-2.400 4.100-2.400c2.400 0 4.400 1.900 4.400 4.500c0 3.100-2 6.200-8.500 10.500z")
    val Close = icon("close", "M6 6l12 12M18 6L6 18")
    val Down = icon("down", "M6 9.500l6 6l6-6")
    val Left = icon("left", "M14.500 5.500L8 12l6.500 6.500")
    val Right = icon("right", "M9.500 5.500L16 12l-6.500 6.500")
    val Settings = icon("settings", "M4 7.500h9M17.500 7.500H20M4 16.500h2.500M11 16.500h9M15.200 7.500m-2.200 0a2.200 2.200 0 1 0 4.400 0a2.200 2.200 0 1 0-4.400 0M8.700 16.500m-2.200 0a2.200 2.200 0 1 0 4.400 0a2.200 2.200 0 1 0-4.400 0")
    val Moon = icon("moon", "M19.500 14.200A8 8 0 1 1 9.800 4.500a6.400 6.400 0 0 0 9.700 9.700z")
    val Mixer = icon("mixer", "M6 4v7M6 15v5M12 4v3M12 11v9M18 4v9M18 17v3M4 13h4M10 9h4M16 15h4")
    val Text = icon("text", "M4.500 6.500h15v11h-15zM8 14.200h5M15.500 14.200h.5M8 11h8")
    val Sparkle = icon("sparkle", "M12 4c.6 4.800 3.200 7.400 8 8c-4.800 .6-7.400 3.200-8 8c-.6-4.800-3.200-7.400-8-8c4.800-.6 7.400-3.200 8-8z")
    val Check = icon("check", "M5.500 12.500l4.500 4.500l8.500-9.500")
    val Plus = icon("plus", "M12 5.500v13M5.500 12h13")
    val Minus = icon("minus", "M5.500 12h13")
    val Trash = icon("trash", "M5 7h14M9.500 7V5h5v2M7 7l.8 12h8.400L17 7M10.500 10.500v5.500M13.500 10.500v5.500")
    val Voice = icon("voice", "M12 4a2.800 2.800 0 0 1 2.800 2.800v4.400a2.800 2.800 0 0 1-5.600 0V6.800A2.800 2.800 0 0 1 12 4zM6 11.500a6 6 0 0 0 12 0M12 17.500V20.500")
    val Eye = icon("eye", "M3 12c2.500-4 5.500-6 9-6s6.500 2 9 6c-2.500 4-5.500 6-9 6s-6.500-2-9-6zM12 12m-2.600 0a2.600 2.600 0 1 0 5.200 0a2.600 2.600 0 1 0-5.200 0")
    val Clock = icon("clock", "M12 12m-8 0a8 8 0 1 0 16 0a8 8 0 1 0-16 0M12 7.500V12l3 2")
    val Pen = icon("pen", "M5 19l.8-3.800L15.500 5.500l3 3L8.800 18.200zM13.500 7.500l3 3")
    val Save = icon("save", "M7 4.500h10v15l-5-3.600l-5 3.600z")
}
