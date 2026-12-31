package com.guanxi.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import com.guanxi.app.domain.Moods
import com.guanxi.app.ui.components.GxSlider
import com.guanxi.app.ui.components.Pill
import com.guanxi.app.ui.components.PrimaryButton
import com.guanxi.app.ui.components.QuietButton
import com.guanxi.app.ui.theme.Gx

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GxSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val c = Gx.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.bg, contentColor = c.ink,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), dragHandle = { BottomSheetDefaults.DragHandle(color = c.ink3.copy(alpha = 0.4f)) },
        scrimColor = androidx.compose.ui.graphics.Color(0x660B111C),
    ) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 20.dp).navigationBarsPadding()) { content() }
    }
}

/** 情绪选择。全部选填：不选、不打分也能继续。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoodPicker(selected: List<String>, onSelect: (List<String>) -> Unit, score: Float, onScore: (Float) -> Unit) {
    val c = Gx.colors
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Moods.all.forEach { m -> Pill(m, m in selected) { onSelect(if (m in selected) selected - m else selected + m) } }
    }
    Row(Modifier.fillMaxWidth().padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("心情", Modifier.weight(1f), style = Gx.label, color = c.ink2)
        Text("${score.toInt()}", style = Gx.heading, color = c.primary)
    }
    GxSlider(score, onScore, "心情评分，1 到 10", range = 1f..10f, steps = 9)
    Row(Modifier.fillMaxWidth()) {
        Text("有些沉重", Modifier.weight(1f), style = Gx.small, color = c.ink3)
        Text("很轻快", style = Gx.small, color = c.ink3)
    }
}

@Composable
fun NoteField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, minHeight: Int = 110, singleLine: Boolean = false) {
    val c = Gx.colors
    BasicTextField(
        value, onChange, modifier.fillMaxWidth(), textStyle = Gx.body.copy(color = c.ink), cursorBrush = SolidColor(c.primary), singleLine = singleLine,
        decorationBox = { inner ->
            androidx.compose.foundation.layout.Box(Modifier.clip(RoundedCornerShape(18.dp)).background(c.surface).heightIn(min = minHeight.dp).fillMaxWidth().padding(16.dp)) {
                if (value.isEmpty()) Text(placeholder, style = Gx.body, color = c.ink3)
                inner()
            }
        },
    )
}

@Composable
fun MoodSheet(
    title: String, hint: String, confirm: String, onDismiss: () -> Unit, note: Boolean = false, skip: String? = null, onSkip: () -> Unit = onDismiss,
    initial: List<String> = emptyList(), initialScore: Int = 5, initialNote: String = "", onDone: (List<String>, Int, String) -> Unit,
) = GxSheet(onDismiss) {
    var sel by remember { mutableStateOf(initial) }
    var score by remember { mutableFloatStateOf(initialScore.toFloat()) }
    var text by rememberSaveable { mutableStateOf(initialNote) }
    Text(title, style = Gx.title, color = Gx.colors.ink)
    Text(hint, Modifier.padding(top = 2.dp, bottom = 18.dp), style = Gx.small, color = Gx.colors.ink3)
    MoodPicker(sel, { sel = it }, score) { score = it }
    if (note) NoteField(text, { text = it }, "想写点什么吗？只保存在这部手机里。", Modifier.padding(top = 18.dp))
    Spacer(Modifier.height(22.dp))
    PrimaryButton(confirm, Modifier.fillMaxWidth()) { onDone(sel, score.toInt(), text) }
    if (skip != null) QuietButton(skip, Modifier.fillMaxWidth(), onClick = onSkip)
}

@Composable
fun NameSheet(title: String, onDismiss: () -> Unit, initial: String = "", placeholder: String = "起个名字", onDone: (String) -> Unit) = GxSheet(onDismiss) {
    var text by rememberSaveable { mutableStateOf(initial) }
    Text(title, Modifier.padding(bottom = 16.dp), style = Gx.title, color = Gx.colors.ink)
    NoteField(text, { text = it.take(16) }, placeholder, minHeight = 52, singleLine = true)
    Spacer(Modifier.height(20.dp))
    PrimaryButton("保存", Modifier.fillMaxWidth()) { onDone(text.trim()) }
}

@Composable
fun ConfirmSheet(title: String, text: String, confirm: String, onDismiss: () -> Unit, cancel: String = "再想想", onConfirm: () -> Unit) = GxSheet(onDismiss) {
    Text(title, style = Gx.title, color = Gx.colors.ink)
    Text(text, Modifier.padding(top = 8.dp, bottom = 22.dp), style = Gx.body, color = Gx.colors.ink2)
    PrimaryButton(confirm, Modifier.fillMaxWidth(), onClick = onConfirm)
    QuietButton(cancel, Modifier.fillMaxWidth(), onClick = onDismiss)
}
