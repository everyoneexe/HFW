package dev.hfw.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.runtime.CompositionLocalProvider
import dev.hfw.ui.screens.RowCard
import dev.hfw.ui.screens.RowIcon
import dev.hfw.ui.screens.SettingItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.hfw.HfwViewModel
import dev.hfw.R
import dev.hfw.app.IconPackInfo
import dev.hfw.app.PackMatcher
import kotlinx.coroutines.launch

@Composable
private fun SheetFrame(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            CompositionLocalProvider(LocalSegments provides null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PackLine(text: String, sub: String? = null, onClick: () -> Unit) {
    RowCard(onClick = onClick) {
        SettingItem(
            leadingContent = {},
            headlineContent = { Text(text, fontWeight = FontWeight.Medium) },
            supportingContent = sub?.let { { Text(it) } },
            trailingContent = {},
        )
    }
}

/** Where a new foreground icon comes from. A sheet from the bottom, like every other chooser here. */
@Composable
fun IconSourceSheet(onGallery: () -> Unit, onPack: () -> Unit, onDismiss: () -> Unit) {
    SheetFrame(stringResource(R.string.layered_fg), onDismiss) {
        RowCard(onClick = onGallery) {
            SettingItem(
                leadingContent = { RowIcon(Icons.Rounded.Image) },
                headlineContent = { Text(stringResource(R.string.icon_source_gallery), fontWeight = FontWeight.Medium) },
                trailingContent = {},
            )
        }
        RowCard(onClick = onPack) {
            SettingItem(
                leadingContent = { RowIcon(Icons.Rounded.Apps) },
                headlineContent = { Text(stringResource(R.string.icon_source_pack), fontWeight = FontWeight.Medium) },
                trailingContent = {},
            )
        }
    }
}

/** Picks one icon pack: the ones HFW found, plus a way to add an app by hand when HFW missed the pack. */
@Composable
fun PackChooserSheet(
    vm: HfwViewModel,
    title: String,
    exclude: Set<String>,
    allowNone: Boolean,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var packs by remember { mutableStateOf<List<IconPackInfo>?>(null) }
    var manual by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<IconPackInfo>?>(null) }
    var query by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val noPackText = stringResource(R.string.pack_not_a_pack)
    LaunchedEffect(Unit) { packs = vm.installedPacks() }
    LaunchedEffect(manual) { if (manual && apps == null) apps = vm.installedAppsForPackPicker() }

    SheetFrame(if (manual) stringResource(R.string.pack_add_manual_title) else title, onDismiss) {
        if (!manual) {
            LazyColumn(Modifier.fillMaxWidth().height(380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (allowNone) item { PackLine(stringResource(R.string.pack_none)) { onPick(null) } }
                val list = packs
                if (list == null) item { Text(stringResource(R.string.pack_loading)) }
                else items(list.filter { it.pkg !in exclude }, key = { it.pkg }) { p ->
                    PackLine(p.label, if (p.pkg in vm.manualPacks) stringResource(R.string.pack_added_by_hand) else null) { onPick(p.pkg) }
                }
                item { PackLine(stringResource(R.string.pack_add_manual), stringResource(R.string.pack_add_manual_sub)) { manual = true } }
            }
        } else {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text(stringResource(R.string.pack_search)) }, modifier = Modifier.fillMaxWidth(),
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
            LazyColumn(Modifier.fillMaxWidth().height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val list = apps
                if (list == null) item { Text(stringResource(R.string.pack_loading)) }
                else items(list.filter { it.pkg !in exclude && (query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true)) }, key = { it.pkg }) { a ->
                    PackLine(a.label, a.pkg) {
                        scope.launch {
                            if (vm.addManualPack(a.pkg)) onPick(a.pkg) else error = noPackText
                        }
                    }
                }
            }
            TextButton(onClick = { manual = false; error = null }) { Text(stringResource(R.string.pack_back)) }
        }
    }
}

/** Packs asked, in order, for apps the default pack has no icon for. */
@Composable
fun FallbackPacksSheet(vm: HfwViewModel, onDismiss: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    val list = vm.fallbackPacks
    SheetFrame(stringResource(R.string.pack_fallbacks_title), onDismiss) {
        Text(stringResource(R.string.pack_fallbacks_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        if (list.isEmpty()) Text(stringResource(R.string.pack_fallbacks_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
        list.forEachIndexed { i, pkg ->
            RowCard {
                SettingItem(
                    leadingContent = { Text("${i + 1}", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) },
                    headlineContent = { Text(vm.packLabel(pkg) ?: pkg, fontWeight = FontWeight.Medium) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { vm.chooseFallbackPacks(list.toMutableList().also { it.add(i - 1, it.removeAt(i)) }) }, enabled = i > 0) {
                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null)
                            }
                            IconButton(onClick = { vm.chooseFallbackPacks(list.toMutableList().also { it.add(i + 1, it.removeAt(i)) }) }, enabled = i < list.lastIndex) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null)
                            }
                            IconButton(onClick = { vm.chooseFallbackPacks(list - pkg) }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.pack_remove))
                            }
                        }
                    },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { adding = true }, enabled = list.size < PackMatcher.MAX_FALLBACKS, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.pack_add))
            }
            Button(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.pack_done)) }
        }
    }
    if (adding) PackChooserSheet(
        vm, stringResource(R.string.pack_add), exclude = list.toSet() + listOfNotNull(vm.defaultPack), allowNone = false,
        onPick = { p -> if (p != null) vm.chooseFallbackPacks(list + p); adding = false },
        onDismiss = { adding = false },
    )
}

/** Shows what the packs would change, then applies it in batches. */
@Composable
fun PackApplySheet(vm: HfwViewModel, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { vm.computePackPlan() }
    val plan = vm.packPlan
    val progress = vm.packProgress
    SheetFrame(stringResource(R.string.pack_apply_title), onDismiss) {
        when {
            progress != null -> {
                Text(stringResource(R.string.pack_progress, progress.first, progress.second))
                Spacer(Modifier.height(8.dp))
                LinearWavyProgressIndicator(progress = { if (progress.second == 0) 0f else progress.first / progress.second.toFloat() }, modifier = Modifier.fillMaxWidth())
            }
            vm.packPlanning || plan == null -> {
                Text(stringResource(R.string.pack_planning))
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
            else -> {
                RowCard {
                    SettingItem(
                        leadingContent = {},
                        headlineContent = { Text(stringResource(R.string.pack_plan_total, plan.matches.size), fontWeight = FontWeight.Medium) },
                        supportingContent = if (plan.perPack.isEmpty()) null else {
                            { Text(plan.perPack.entries.joinToString("\n") { "${vm.packLabel(it.key) ?: it.key}: ${it.value}" }) }
                        },
                        trailingContent = {},
                    )
                }
                if (plan.unmatched.isNotEmpty() || plan.skipped.isNotEmpty()) RowCard {
                    SettingItem(
                        leadingContent = {},
                        headlineContent = {
                            Text(
                                listOfNotNull(
                                    plan.unmatched.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.pack_plan_unmatched, it.size) },
                                    plan.skipped.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.pack_plan_skipped, it.size) },
                                ).joinToString("\n"),
                            )
                        },
                        trailingContent = {},
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.protected_cancel)) }
                    Button(onClick = { vm.applyPackPlan() }, enabled = plan.matches.isNotEmpty() || vm.packIconCount > 0, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.custom_apply))
                    }
                }
            }
        }
    }
}
