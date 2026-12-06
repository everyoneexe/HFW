package dev.hfw.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.hfw.R
import dev.hfw.app.IconCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val SLOT_FG = 1
private const val SLOT_BG = 2
private const val SLOT_MONO = 3

/**
 * Builds an adaptive icon from the user's own files: foreground, background (image or one colour) and an optional
 * monochrome layer for themed icons. The preview uses the system's own icon mask.
 */
@Composable
fun LayeredIconSheet(
    onApply: (fg: Uri, bg: Uri?, bgColor: Int?, mono: Uri?) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var fg by rememberSaveable { mutableStateOf<Uri?>(null) }
    var bg by rememberSaveable { mutableStateOf<Uri?>(null) }
    var mono by rememberSaveable { mutableStateOf<Uri?>(null) }
    var bgIsColor by rememberSaveable { mutableStateOf(false) }
    var bgNone by rememberSaveable { mutableStateOf(false) }
    var bgColor by rememberSaveable { mutableStateOf(0xFF3B6FD9.toInt()) }
    var colorValid by remember { mutableStateOf(true) }
    var slot by rememberSaveable { mutableStateOf(0) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) when (slot) {
            SLOT_FG -> fg = uri
            SLOT_BG -> bg = uri
            SLOT_MONO -> mono = uri
        }
    }
    fun pick(s: Int) { slot = s; picker.launch("image/*") }

    val fgImg by rememberLayerBitmap(fg)
    val bgImg by rememberLayerBitmap(bg)
    val monoImg by rememberLayerBitmap(mono)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.layered_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.layered_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                PreviewTile(stringResource(R.string.layered_preview_normal)) {
                    Layers(fgImg, if (bgIsColor) null else bgImg, if (bgIsColor) Color(bgColor) else null, null, null)
                }
                PreviewTile(stringResource(R.string.layered_preview_themed)) {
                    Layers(null, null, scheme.primaryContainer, monoImg ?: fgImg, scheme.onPrimaryContainer)
                }
            }
            Spacer(Modifier.height(16.dp))
            SlotRow(
                title = stringResource(R.string.layered_fg),
                state = if (fg != null) stringResource(R.string.layered_chosen) else stringResource(R.string.layered_not_chosen),
                onClick = { pick(SLOT_FG) },
            )
            SlotRow(
                title = stringResource(R.string.layered_bg),
                state = when {
                    bgNone -> stringResource(R.string.layered_bg_keep)
                    bgIsColor -> stringResource(R.string.layered_bg_color)
                    bg != null -> stringResource(R.string.layered_chosen)
                    else -> stringResource(R.string.layered_not_chosen)
                },
                onClick = { if (!bgIsColor && !bgNone) pick(SLOT_BG) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                FilterChip(selected = !bgIsColor && !bgNone, onClick = { bgIsColor = false; bgNone = false }, label = { Text(stringResource(R.string.layered_bg_image)) })
                FilterChip(selected = bgIsColor, onClick = { bgIsColor = true; bgNone = false }, label = { Text(stringResource(R.string.layered_bg_color)) })
                FilterChip(selected = bgNone, onClick = { bgNone = true; bgIsColor = false }, label = { Text(stringResource(R.string.layered_bg_keep_chip)) })
            }
            if (bgIsColor) {
                HfwColorPicker(
                    color = bgColor,
                    onColor = { bgColor = it },
                    onValidChange = { colorValid = it },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }
            SlotRow(
                title = stringResource(R.string.layered_mono),
                state = if (mono != null) stringResource(R.string.layered_chosen) else stringResource(R.string.layered_mono_auto),
                onClick = { pick(SLOT_MONO) },
            )
            Text(
                stringResource(R.string.layered_safe_zone),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
            )
            val f = fg
            Button(
                onClick = { if (f != null) { onApply(f, if (bgIsColor || bgNone) null else bg, if (bgIsColor) bgColor else null, mono); onDismiss() } },
                enabled = f != null && (bgNone || bgIsColor && colorValid || !bgIsColor && bg != null),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(stringResource(R.string.layered_apply)) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun rememberLayerBitmap(uri: Uri?): androidx.compose.runtime.State<ImageBitmap?> {
    val ctx = LocalContext.current
    return produceState<ImageBitmap?>(null, uri) {
        value = if (uri == null) null else withContext(Dispatchers.IO) {
            IconCodec.decodeSampled({ ctx.contentResolver.openInputStream(uri) }, 512)?.asImageBitmap()
        }
    }
}

@Composable
private fun SlotRow(title: String, state: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(state, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PreviewTile(label: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        content()
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Draws the layers inside the system icon mask. A layer is 108 dp and only the middle 72 dp can show, hence the 1.5x draw size. */
@Composable
private fun Layers(fg: ImageBitmap?, bg: ImageBitmap?, bgColor: Color?, monoOnColor: ImageBitmap?, monoTint: Color?) {
    val empty = MaterialTheme.colorScheme.surfaceVariant
    Canvas(Modifier.size(96.dp).clip(SystemIconShape).background(empty)) {
        if (bgColor != null) drawRect(bgColor)
        if (bg != null) drawLayer(bg, null)
        if (fg != null) drawLayer(fg, null)
        if (monoOnColor != null) drawLayer(monoOnColor, monoTint)
    }
}

private fun DrawScope.drawLayer(img: ImageBitmap, tint: Color?) {
    val side = minOf(img.width, img.height)
    val big = (size.width * 1.5f).roundToInt()
    val off = -((big - size.width) / 2f).roundToInt()
    drawImage(
        image = img,
        srcOffset = IntOffset((img.width - side) / 2, (img.height - side) / 2),
        srcSize = IntSize(side, side),
        dstOffset = IntOffset(off, off),
        dstSize = IntSize(big, big),
        colorFilter = tint?.let { ColorFilter.tint(it) },
        filterQuality = FilterQuality.Medium,
    )
}
