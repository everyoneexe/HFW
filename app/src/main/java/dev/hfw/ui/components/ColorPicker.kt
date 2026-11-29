package dev.hfw.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.hfw.R

private fun hexOf(argb: Int): String = "%06X".format(argb and 0xFFFFFF)

private fun parseHexColor(text: String): Int? {
    val t = text.trim().removePrefix("#")
    if (t.length != 6 || !t.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return (0xFF000000L or t.toLong(16)).toInt()
}

/**
 * Drag-to-pick color picker: a saturation/value square, a hue bar and a hex field.
 * [color] is only read once; give the picker a new `key` to restart it from another color.
 */
@Composable
fun HfwColorPicker(color: Int, onColor: (Int) -> Unit, modifier: Modifier = Modifier) {
    val start = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) } }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var value by remember { mutableFloatStateOf(start[2]) }
    var hex by remember { mutableStateOf(hexOf(color)) }
    val emit by rememberUpdatedState(onColor)

    fun current(): Int = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))
    fun changed() {
        val c = current()
        hex = hexOf(c)
        emit(c)
    }

    val ring = MaterialTheme.colorScheme.outlineVariant
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // saturation (x) / value (y) square
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(20.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        fun at(p: Offset) {
                            sat = (p.x / size.width).coerceIn(0f, 1f)
                            value = 1f - (p.y / size.height).coerceIn(0f, 1f)
                            changed()
                        }
                        at(down.position)
                        do {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull()?.let {
                                at(it.position)
                                it.consume()
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            drawRect(Color.hsv(hue, 1f, 1f))
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.Transparent)))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val c = Offset(sat * size.width, (1f - value) * size.height)
            drawCircle(Color(current()), radius = 10.dp.toPx(), center = c)
            drawCircle(Color.White, radius = 10.dp.toPx(), center = c, style = Stroke(3.dp.toPx()))
            drawCircle(Color.Black.copy(alpha = 0.25f), radius = 12.dp.toPx(), center = c, style = Stroke(1.dp.toPx()))
        }

        // hue bar
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(CircleShape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        fun at(x: Float) {
                            hue = (x / size.width).coerceIn(0f, 1f) * 360f
                            changed()
                        }
                        at(down.position.x)
                        do {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull()?.let {
                                at(it.position.x)
                                it.consume()
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            drawRect(Brush.horizontalGradient(List(7) { Color.hsv(it * 60f, 1f, 1f) }))
            val r = size.height / 2f
            val cx = (hue / 360f * size.width).coerceIn(r, size.width - r)
            val c = Offset(cx, r)
            drawCircle(Color.hsv(hue, 1f, 1f), radius = r - 3.dp.toPx(), center = c)
            drawCircle(Color.White, radius = r - 1.5.dp.toPx(), center = c, style = Stroke(3.dp.toPx()))
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(current()))
                    .border(1.dp, ring, CircleShape),
            )
            OutlinedTextField(
                value = hex,
                onValueChange = { v ->
                    hex = v.trim().removePrefix("#").uppercase().take(6)
                    parseHexColor(hex)?.let { c ->
                        val f = FloatArray(3)
                        android.graphics.Color.colorToHSV(c, f)
                        hue = f[0]; sat = f[1]; value = f[2]
                        emit(c)
                    }
                },
                prefix = { Text("#") },
                label = { Text(stringResource(R.string.custom_hex)) },
                isError = parseHexColor(hex) == null,
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
