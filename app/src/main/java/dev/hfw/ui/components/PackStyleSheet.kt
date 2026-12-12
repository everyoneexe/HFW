package dev.hfw.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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

/**
 * How a pack icon that comes as one flat picture gets its background. The first choice hands the picture to the launcher as it
 * is; the others turn it into an adaptive icon on a colour. The preview shows a few of the planned icons in the chosen style.
 */
@Composable
fun PackStyleSheet(vm: HfwViewModel, onDismiss: () -> Unit) {
    TitledSheet(stringResource(R.string.pack_style), onDismiss) {
        // the preview needs the plan (which apps get which icon)
        LaunchedEffect(vm.packPlan == null, vm.defaultPack, vm.fallbackPacks) {
            if (vm.packPlan == null && !vm.packPlanning) vm.computePackPlan()
        }
        var previews by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
        LaunchedEffect(vm.packStyle, vm.packStyleColor, vm.packPlan) {
            previews = vm.packStylePreview(vm.packStyle, vm.packStyleColor).map { it.asImageBitmap() }
        }
        Column(Modifier.fillMaxWidth().height(460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            Text(stringResource(R.string.pack_style_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pack_done)) }
    }
}

@Composable
private fun StyleChoice(title: Int, sub: Int, selected: Boolean, onClick: () -> Unit) {
    RowCard(onClick = onClick) {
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
