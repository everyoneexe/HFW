package dev.hfw.ui.components

import android.graphics.Bitmap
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
private val thumbCache = LruCache<String, ImageBitmap>(384)

@Composable
private fun PackThumb(repo: IconPackRepo, pack: String, name: String, size: Dp) {
    val key = "$pack/$name"
    val bmp by produceState<ImageBitmap?>(thumbCache.get(key), key) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { repo.render(pack, name, 96)?.asImageBitmap() }?.also { thumbCache.put(key, it) }
        }
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        bmp?.let { Image(it, contentDescription = name, modifier = Modifier.size(size)) }
    }
}

@Composable
private fun PackAppIcon(pkg: String, size: Dp) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            try {
                val d = ctx.packageManager.getApplicationIcon(pkg)
                val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, 96, 96); d.draw(Canvas(b))
                b.asImageBitmap()
            } catch (_: Throwable) { null }
        }
    }
    Box(Modifier.size(size)) { bmp?.let { Image(it, contentDescription = null, modifier = Modifier.size(size)) } }
}

/**
 * The icon packs on the device, then the icons of the one picked. [suggestFor] is the package whose icon the pack may have
 * a match for (a calendar's match is today's date).
 */
@Composable
fun IconPackSheet(
    repo: IconPackRepo,
    suggestFor: String,
    onPick: (pack: String, drawable: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val packs by produceState<List<IconPackInfo>?>(null) { value = withContext(Dispatchers.IO) { repo.installedPacks() } }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp)) {
            val list = packs
            val pack = list?.firstOrNull { it.pkg == selected }
            if (pack == null) {
                Text(stringResource(R.string.icon_pack_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                when {
                    list == null -> Unit
                    list.isEmpty() -> Text(
                        stringResource(R.string.icon_pack_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                    )
                    else -> LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
            } else {
                PackIcons(repo, pack, suggestFor, onBack = { selected = null }, onPick = { onPick(pack.pkg, it) })
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ColumnScope.PackIcons(repo: IconPackRepo, pack: IconPackInfo, suggestFor: String, onBack: () -> Unit, onPick: (String) -> Unit) {
    val index by produceState<IconPackIndex?>(null, pack.pkg) { value = withContext(Dispatchers.IO) { repo.index(pack.pkg) } }
    val today = remember { Calendar.getInstance().get(Calendar.DAY_OF_MONTH) }
    val suggestion by produceState<String?>(null, pack.pkg, suggestFor) { value = withContext(Dispatchers.IO) { repo.suggestion(pack.pkg, suggestFor, today) } }
    var query by rememberSaveable { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.icon_pack_back)) }
        Text(pack.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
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
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        singleLine = true,
        label = { Text(stringResource(R.string.icon_pack_search)) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    )
    val shown = remember(idx, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) idx.drawables else idx.drawables.filter { q in it.lowercase() }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(68.dp),
        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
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
