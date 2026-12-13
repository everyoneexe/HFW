package dev.hfw.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.hfw.app.GlyphColor
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.hfw.R
import dev.hfw.app.IconPackIndex
import dev.hfw.app.IconPackInfo
import dev.hfw.app.IconPackRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

// keyed by pack, update time and drawable: an updated pack never shows its old pictures
private class Thumb(val image: ImageBitmap, val luminance: Float)
private val thumbCache = LruCache<String, Thumb>(384)

/**
 * A pack picture. A glyph that would vanish on the sheet (white line art on a light sheet) sits on a rounded plate in a colour
 * of the app's own theme, picked for contrast with that glyph, so what is on offer can be told apart. [plate] = false draws the
 * picture bare.
 */
@Composable
internal fun PackThumb(repo: IconPackRepo, pack: String, name: String, size: Dp, plate: Boolean = true) {
    val key = "$pack/$name"
    val thumb by produceState<Thumb?>(thumbCache.get(key), key) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                repo.render(pack, name, 96)?.let { bmp ->
                    val px = IntArray(bmp.width * bmp.height)
                    bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                    Thumb(bmp.asImageBitmap(), GlyphColor.analyze(px, 4).luminance)
                }
            }?.also { thumbCache.put(key, it) }
        }
    }
    val scheme = MaterialTheme.colorScheme
    val sheet = scheme.surfaceContainerLow
    val plateColor = remember(thumb?.luminance, scheme) {
        thumb?.takeIf { plate }?.let { t ->
            val g = (t.luminance * 255).toInt().coerceIn(0, 255)
            val glyph = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
            // only where the glyph is hard to see on the sheet itself
            if (GlyphColor.contrast(glyph, sheet.toArgb()) >= PLATE_NEEDED_BELOW) null else platePick(glyph, scheme)
        }
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (plateColor != null) {
            Box(
                Modifier
                    .size(size + 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(plateColor)
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(14.dp)),
            )
        }
        thumb?.let { Image(it.image, contentDescription = name, modifier = Modifier.size(size)) }
    }
}

private const val PLATE_NEEDED_BELOW = 3f

/** The first of the theme's colours, in order of preference, that the glyph shows well on; else whichever shows it best. */
private fun platePick(glyph: Int, scheme: androidx.compose.material3.ColorScheme): Color {
    val candidates = listOf(
        scheme.primaryContainer, scheme.secondaryContainer, scheme.tertiaryContainer,
        scheme.onPrimaryContainer, scheme.onSecondaryContainer, scheme.primary, scheme.inverseSurface, scheme.onSurface,
    )
    return candidates.firstOrNull { GlyphColor.contrast(glyph, it.toArgb()) >= 4.5f }
        ?: candidates.maxByOrNull { GlyphColor.contrast(glyph, it.toArgb()) }!!
}

/**
 * A page of the Change icon sheet: the icon packs on the device, then the icons of the one picked. [suggestFor] is the package
 * whose icon the pack may have a match for (a calendar's match is today's date).
 */
@Composable
fun IconPackPage(
    repo: IconPackRepo,
    suggestFor: String,
    onPick: (pack: String, drawable: String) -> Unit,
    onBack: () -> Unit,
) {
    val packs by produceState<List<IconPackInfo>?>(null) { value = withContext(Dispatchers.IO) { repo.installedPacks() } }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    // back from a pack's icons goes to the pack list first; composed after the Change icon handler, so it wins
    androidx.activity.compose.BackHandler(enabled = selected != null) { selected = null }
    // the pack list and the icons of one pack are two pages: the second slides in from the right and back out again
    Paged(selected, depth = { if (it == null) 0 else 1 }, fill = true) { sel ->
        val list = packs
        val pack = list?.firstOrNull { it.pkg == sel }
        if (pack == null) {
            SheetPage(stringResource(R.string.icon_pack_title), onBack, fill = true) {
                when {
                    list == null -> Unit
                    list.isEmpty() -> Text(
                        stringResource(R.string.icon_pack_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                    )
                    else -> LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        items(list, key = { it.pkg }) { p ->
                            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Row(
                                    Modifier.fillMaxWidth().clickable { selected = p.pkg }.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PackAppIcon(p.pkg, 44.dp)
                                    Spacer(Modifier.width(16.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(p.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(p.pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            SheetPage(pack.label, onBack = { selected = null }, fill = true) {
                PackIcons(repo, pack, suggestFor, onPick = { onPick(pack.pkg, it) })
            }
        }
    }
}

@Composable
private fun ColumnScope.PackIcons(repo: IconPackRepo, pack: IconPackInfo, suggestFor: String, onPick: (String) -> Unit) {
    val index by produceState<IconPackIndex?>(null, pack.pkg) { value = withContext(Dispatchers.IO) { repo.index(pack.pkg) } }
    val today = remember { Calendar.getInstance().get(Calendar.DAY_OF_MONTH) }
    val suggestion by produceState<String?>(null, pack.pkg, suggestFor) { value = withContext(Dispatchers.IO) { repo.suggestion(pack.pkg, suggestFor, today) } }
    var query by rememberSaveable { mutableStateOf("") }
    val idx = index
    if (idx == null) {
        Text(
            stringResource(R.string.icon_pack_unreadable),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            textAlign = TextAlign.Center,
        )
        return
    }
    SearchPill(query, { query = it }, stringResource(R.string.icon_pack_search), Modifier.padding(vertical = 4.dp))
    val shown = remember(idx, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) idx.drawables else idx.drawables.filter { q in it.lowercase() }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(68.dp),
        modifier = Modifier.fillMaxWidth().weight(1f),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val s = suggestion
        if (s != null && query.isBlank()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.icon_pack_suggested), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 4.dp))
            }
            item(key = "suggested") { Cell(repo, pack.pkg, s, onPick) }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.icon_pack_all, idx.drawables.size), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 4.dp))
            }
        }
        items(shown, key = { "d_$it" }) { name -> Cell(repo, pack.pkg, name, onPick) }
    }
}

@Composable
private fun Cell(repo: IconPackRepo, pack: String, name: String, onPick: (String) -> Unit) {
    Box(Modifier.size(68.dp).clip(RoundedCornerShape(16.dp)).clickable { onPick(name) }, contentAlignment = Alignment.Center) {
        PackThumb(repo, pack, name, 52.dp)
    }
}
