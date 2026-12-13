package dev.hfw.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.hfw.HfwViewModel
import dev.hfw.R
import dev.hfw.ui.screens.RowCard
import dev.hfw.app.PackStyle
import dev.hfw.app.TilePolicy

/**
 * How a pack icon that comes as one flat picture gets its background. The first choice hands the picture to the launcher as it
 * is; the others turn it into an adaptive icon on a colour. The preview shows a few of the planned icons in the chosen style.
 */
@Composable
fun PackStyleSheet(vm: HfwViewModel, onDismiss: () -> Unit) {
    SheetShell(onDismiss, fixedHeight = true) { SheetPage(stringResource(R.string.pack_style), fill = true) {
        // the preview needs the plan (which apps get which icon)
        LaunchedEffect(vm.packPlan == null, vm.defaultPack, vm.fallbackPacks) {
            if (vm.packPlan == null && !vm.packPlanning) vm.computePackPlan()
        }
        var previews by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
        LaunchedEffect(vm.packStyle, vm.packStyleColor, vm.packTilePolicy, vm.packPlan, vm.packSquare) {
            previews = vm.packStylePreview(vm.packStyle, vm.packStyleColor, vm.packTilePolicy).map { it.asImageBitmap() }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.pack_style_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (previews.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    // a light plate behind every picture, the way a launcher that draws its own plate shows a flat icon
                    previews.forEach { img ->
                        Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xFFF2F2F2))) {
                            Image(img, contentDescription = null, modifier = Modifier.size(48.dp).clip(CircleShape))
                        }
                    }
                }
            }
            StyleChoice(R.string.pack_style_launcher, R.string.pack_style_launcher_sub, vm.packStyle == PackStyle.LAUNCHER) { vm.choosePackStyle(PackStyle.LAUNCHER) }
            StyleChoice(R.string.pack_style_system, R.string.pack_style_system_sub, vm.packStyle == PackStyle.SYSTEM) { vm.choosePackStyle(PackStyle.SYSTEM) }
            StyleChoice(R.string.pack_style_fixed, R.string.pack_style_fixed_sub, vm.packStyle == PackStyle.FIXED) { vm.choosePackStyle(PackStyle.FIXED) }
            if (vm.packStyle == PackStyle.FIXED) {
                HfwColorPicker(
                    color = vm.packStyleColor,
                    onColor = { vm.choosePackStyleColor(it) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            StyleChoice(R.string.pack_style_auto, R.string.pack_style_auto_sub, vm.packStyle == PackStyle.AUTO) { vm.choosePackStyle(PackStyle.AUTO) }
            // what a style does to icons that already are a filled tile; nothing to choose while the launcher decides
            val tilesOn = vm.packStyle != PackStyle.LAUNCHER
            Text(
                stringResource(R.string.pack_tiles_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp),
            )
            StyleChoice(R.string.pack_tiles_keep, R.string.pack_tiles_keep_sub, vm.packTilePolicy == TilePolicy.KEEP, tilesOn) { vm.choosePackTilePolicy(TilePolicy.KEEP) }
            StyleChoice(R.string.pack_tiles_neutral, R.string.pack_tiles_neutral_sub, vm.packTilePolicy == TilePolicy.NEUTRAL, tilesOn) { vm.choosePackTilePolicy(TilePolicy.NEUTRAL) }
            StyleChoice(R.string.pack_tiles_all, R.string.pack_tiles_all_sub, vm.packTilePolicy == TilePolicy.ALL, tilesOn) { vm.choosePackTilePolicy(TilePolicy.ALL) }
            // per pack: icons on a rounded square tile instead of the launcher's shape (needs a style with a colour)
            val used = listOfNotNull(vm.defaultPack) + vm.fallbackPacks
            if (used.isNotEmpty()) {
                Text(
                    stringResource(R.string.pack_square_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp, top = 8.dp),
                )
                Text(
                    stringResource(R.string.pack_square_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                for (pack in used) {
                    val on = pack in vm.packSquare
                    androidx.compose.material3.Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(enabled = tilesOn) { vm.choosePackSquare(pack, !on) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                vm.packLabel(pack) ?: pack,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                                color = if (tilesOn) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            )
                            androidx.compose.material3.Switch(checked = on, onCheckedChange = null, enabled = tilesOn)
                        }
                    }
                }
            }
            Text(stringResource(R.string.pack_style_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pack_done)) }
    } }
}

@Composable
private fun StyleChoice(title: Int, sub: Int, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    RowCard(onClick = if (enabled) onClick else null, modifier = Modifier.alpha(if (enabled) 1f else 0.5f)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
