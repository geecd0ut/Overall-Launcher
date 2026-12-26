package com.overall.launcher.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.overall.launcher.CategoryIcons
import com.overall.launcher.app

/** A MutableState that also writes through to a preference. */
@Composable
fun <T> prefState(read: () -> T, write: (T) -> Unit): MutableState<T> {
    val inner = remember { mutableStateOf(read()) }
    return remember {
        object : MutableState<T> {
            override var value: T
                get() = inner.value
                set(v) {
                    inner.value = v
                    write(v)
                }

            override fun component1(): T = value
            override fun component2(): (T) -> Unit = { value = it }
        }
    }
}

/** Bumps whenever the app list, categories or app choices change, so readers recompose. */
@Composable
fun rememberRepoVersion(): Int {
    val repo = LocalContext.current.app.repo
    var v by remember { mutableIntStateOf(0) }
    DisposableEffect(repo) {
        val l: () -> Unit = { v++ }
        repo.addListener(l)
        onDispose { repo.removeListener(l) }
    }
    return v
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp)
    )
}

@Composable
fun HintText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
    )
}

@Composable
fun SwitchRow(
    title: String,
    summary: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = summary?.let { s -> @Composable { Text(s) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange, enabled = enabled) },
        modifier = Modifier.clickable(enabled = enabled) { onChange(!checked) }
    )
}

@Composable
fun NavRow(title: String, summary: String? = null, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = summary?.let { s -> @Composable { Text(s) } },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick)
    )
}

@Composable
fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    valueLabel: (Float) -> String,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueLabel(value), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
    }
}

@Composable
fun <T> ChoiceRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    fontOf: ((T) -> FontFamily)? = null,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.first == selected }?.second ?: ""
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(current, fontFamily = fontOf?.invoke(selected)) },
        modifier = Modifier.clickable { open = true }
    )
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                LazyColumn {
                    items(options) { (value, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelect(value)
                                    open = false
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            RadioButton(selected = value == selected, onClick = {
                                onSelect(value)
                                open = false
                            })
                            Text(label, fontFamily = fontOf?.invoke(value))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } }
        )
    }
}

private val presetColors = listOf(
    0xFFFFFFFF, 0xFF9E9E9E, 0xFF000000, 0xFFEF5350, 0xFFFF7043, 0xFFFFCA28,
    0xFF9CCC65, 0xFF26A69A, 0xFF4FC3F7, 0xFF5C6BC0, 0xFFAB47BC, 0xFFEC407A,
).map { it.toInt() }

private fun toHsv(color: Int) = FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) }
private fun fromHsv(h: Float, s: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))

/** Color setting. With [allowSystem], 0 means "follow the system (Material You) accent". */
@Composable
fun ColorRow(title: String, color: Int, allowSystem: Boolean = false, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shown = if (color == 0) MaterialTheme.colorScheme.primary else Color(color)
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(if (color == 0) "System colors" else "#%06X".format(color and 0xFFFFFF)) },
        trailingContent = {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(shown)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
        },
        modifier = Modifier.clickable { open = true }
    )
    if (open) {
        val start = if (color == 0) MaterialTheme.colorScheme.primary.toArgb() else color
        ColorPickerDialog(
            title = title,
            initial = start,
            allowSystem = allowSystem,
            onDismiss = { open = false },
            onPick = {
                onChange(it)
                open = false
            }
        )
    }
}

/** Hue/saturation/brightness picker with presets and a hex field. Picking 0 means "system colors". */
@Composable
fun ColorPickerDialog(title: String, initial: Int, allowSystem: Boolean, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val hsv0 = remember { toHsv(initial) }
    var hue by remember { mutableFloatStateOf(hsv0[0]) }
    var sat by remember { mutableFloatStateOf(hsv0[1]) }
    var value by remember { mutableFloatStateOf(hsv0[2]) }
    val current = fromHsv(hue, sat, value)
    var hex by remember { mutableStateOf("") }
    var editingHex by remember { mutableStateOf(false) }
    val shownHex = if (editingHex) hex else "%06X".format(current and 0xFFFFFF)

    fun setColor(c: Int) {
        val h = toHsv(c)
        hue = h[0]; sat = h[1]; value = h[2]
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SatValBox(hue, sat, value) { s, v -> editingHex = false; sat = s; value = v }
                HueBar(hue) { editingHex = false; hue = it }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(current))
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    )
                    OutlinedTextField(
                        value = shownHex,
                        onValueChange = {
                            editingHex = true
                            hex = it.removePrefix("#").take(6).uppercase()
                            if (hex.length == 6) hex.toLongOrNull(16)?.let { v -> setColor((0xFF000000 or v).toInt()) }
                        },
                        label = { Text("Hex") },
                        prefix = { Text("#") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presetColors.forEach { c ->
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable { editingHex = false; setColor(c) }
                        )
                    }
                }
                if (allowSystem) {
                    TextButton(onClick = { onPick(0) }) { Text("Use system colors instead") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(current) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Saturation left→right, brightness top→bottom, for the current hue. Drag or tap anywhere. */
@Composable
private fun SatValBox(hue: Float, sat: Float, value: Float, onChange: (Float, Float) -> Unit) {
    val latest by rememberUpdatedState(onChange)
    val hueColor = Color(fromHsv(hue, 1f, 1f))
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(170.dp)
            .clip(RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                fun send(p: Offset) = latest(
                    (p.x / size.width).coerceIn(0f, 1f),
                    1f - (p.y / size.height).coerceIn(0f, 1f)
                )
                awaitEachGesture {
                    val down = awaitFirstDown()
                    send(down.position)
                    drag(down.id) { change ->
                        send(change.position)
                        change.consume()
                    }
                }
            }
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        val center = Offset(sat * size.width, (1f - value) * size.height)
        drawCircle(Color.Black.copy(alpha = 0.4f), radius = 11.dp.toPx(), center = center, style = Stroke(4.dp.toPx()))
        drawCircle(Color.White, radius = 11.dp.toPx(), center = center, style = Stroke(2.5.dp.toPx()))
    }
}

@Composable
private fun HueBar(hue: Float, onChange: (Float) -> Unit) {
    val latest by rememberUpdatedState(onChange)
    val rainbow = remember { (0..6).map { Color(fromHsv(it * 60f % 360f, 1f, 1f)) } }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                fun send(p: Offset) = latest((p.x / size.width).coerceIn(0f, 1f) * 359.9f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    send(down.position)
                    drag(down.id) { change ->
                        send(change.position)
                        change.consume()
                    }
                }
            }
    ) {
        drawRect(Brush.horizontalGradient(rainbow))
        val x = hue / 360f * size.width
        drawCircle(Color.White, radius = size.height / 2f - 2.dp.toPx(), center = Offset(x, size.height / 2f), style = Stroke(3.dp.toPx()))
    }
}

@Composable
fun PermissionCard(title: String, body: String, button: String, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.size(4.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.size(12.dp))
            FilledTonalButton(onClick = onClick) { Text(button) }
        }
    }
}

/** Draws one of the category glyphs. */
@Composable
fun GlyphIcon(key: String, color: Color, size: Dp, modifier: Modifier = Modifier) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(modifier.size(size)) {
        paint.color = color.toArgb()
        drawIntoCanvas { c ->
            CategoryIcons.draw(c.nativeCanvas, key, this.size.width / 2f, this.size.height / 2f, this.size.minDimension, paint)
        }
    }
}
