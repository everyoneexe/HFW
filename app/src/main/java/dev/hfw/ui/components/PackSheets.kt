package dev.hfw.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.asImageBitmap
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

/** Keeps what a list cannot scroll any more (and its fling) from dragging the bottom sheet that holds it. */
private val KeepScrollInList = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = available
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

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

/** The launcher icon of an installed app, for lists of packs. */
@Composable
internal fun PackAppIcon(pkg: String, size: androidx.compose.ui.unit.Dp = 40.dp) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val image = remember(pkg) {
        try {
            val d = ctx.packageManager.getApplicationIcon(pkg)
            val px = 128
            val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, px, px)
            d.draw(android.graphics.Canvas(bmp))
            bmp.asImageBitmap()
        } catch (_: Throwable) { null }
    }
    if (image != null) androidx.compose.foundation.Image(image, contentDescription = null, modifier = Modifier.size(size))
    else Spacer(Modifier.size(size))
}

@Composable
private fun PackLine(text: String, sub: String? = null, pkg: String? = null, onClick: () -> Unit) {
    RowCard(onClick = onClick) {
        SettingItem(
            leadingContent = { if (pkg != null) PackAppIcon(pkg) },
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
    manualOnly: Boolean = false,
) {
    var packs by remember { mutableStateOf<List<IconPackInfo>?>(null) }
    var manual by remember { mutableStateOf(manualOnly) }
    var apps by remember { mutableStateOf<List<IconPackInfo>?>(null) }
    var query by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val noPackText = stringResource(R.string.pack_not_a_pack)
    LaunchedEffect(Unit) { packs = vm.installedPacks() }
    LaunchedEffect(manual) { if (manual && apps == null) apps = vm.installedAppsForPackPicker() }

    SheetFrame(if (manual) stringResource(R.string.pack_add_manual_title) else title, onDismiss) {
        if (!manual) {
            LazyColumn(Modifier.nestedScroll(KeepScrollInList).fillMaxWidth().height(380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (allowNone) item { PackLine(stringResource(R.string.pack_none)) { onPick(null) } }
                val list = packs
                if (list == null) item { Text(stringResource(R.string.pack_loading)) }
                else items(list.filter { it.pkg !in exclude }, key = { it.pkg }) { p ->
                    PackLine(p.label, if (p.pkg in vm.manualPacks) stringResource(R.string.pack_added_by_hand) else null, p.pkg) { onPick(p.pkg) }
                }
                item { PackLine(stringResource(R.string.pack_add_manual), stringResource(R.string.pack_add_manual_sub)) { manual = true } }
            }
        } else {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text(stringResource(R.string.pack_search)) }, modifier = Modifier.fillMaxWidth(),
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
            LazyColumn(Modifier.nestedScroll(KeepScrollInList).fillMaxWidth().height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val list = apps
                if (list == null) item { Text(stringResource(R.string.pack_loading)) }
                else items(list.filter { it.pkg !in exclude && (query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true)) }, key = { it.pkg }) { a ->
                    PackLine(a.label, a.pkg, a.pkg) {
                        scope.launch {
                            if (vm.addManualPack(a.pkg)) onPick(a.pkg) else error = noPackText
                        }
                    }
                }
            }
            TextButton(onClick = { if (manualOnly) onDismiss() else { manual = false; error = null } }) { Text(stringResource(R.string.pack_back)) }
        }
    }
}

/** The one place that sets the default pack and the fallback packs: every pack found, each with its role. */
@Composable
fun PackSettingsSheet(vm: HfwViewModel, onDismiss: () -> Unit) {
    var packs by remember { mutableStateOf<List<IconPackInfo>?>(null) }
    var reload by remember { mutableStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var openPack by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reload) { packs = vm.installedPacks() }
    SheetFrame(stringResource(R.string.icon_pack_title), onDismiss) {
        Text(stringResource(R.string.pack_settings_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.nestedScroll(KeepScrollInList).fillMaxWidth().height(380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val list = packs
            if (list == null) item { Text(stringResource(R.string.pack_loading)) }
            else if (list.isEmpty()) item { Text(stringResource(R.string.icon_pack_none), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else items(list, key = { it.pkg }) { p ->
                PackRoleRow(vm, p, expanded = openPack == p.pkg, onToggle = { openPack = if (openPack == p.pkg) null else p.pkg })
            }
            item { PackLine(stringResource(R.string.pack_add_manual), stringResource(R.string.pack_add_manual_sub)) { adding = true } }
        }
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pack_done)) }
    }
    if (adding) PackChooserSheet(
        vm, stringResource(R.string.pack_add_manual_title), exclude = emptySet(), allowNone = false, manualOnly = true,
        onPick = { adding = false; reload++ },
        onDismiss = { adding = false },
    )
}

@Composable
private fun PackRoleRow(vm: HfwViewModel, p: IconPackInfo, expanded: Boolean, onToggle: () -> Unit) {
    val fallbackAt = vm.fallbackPacks.indexOf(p.pkg)
    val isDefault = p.pkg == vm.defaultPack
    val role = when {
        isDefault -> stringResource(R.string.pack_role_default)
        fallbackAt >= 0 -> stringResource(R.string.pack_role_fallback, fallbackAt + 1)
        else -> stringResource(R.string.pack_role_none)
    }
    // the box grows to show the three choices under the pack, and shrinks back once one is taken
    RowCard(modifier = Modifier.animateContentSize()) {
        Column {
            Box(Modifier.fillMaxWidth().clickable(onClick = onToggle)) {
                SettingItem(
                    leadingContent = { PackAppIcon(p.pkg) },
                    headlineContent = { Text(p.label, fontWeight = FontWeight.Medium) },
                    supportingContent = { Text(role) },
                    trailingContent = {},
                )
            }
            if (expanded) {
                RoleChoice(stringResource(R.string.pack_menu_default), isDefault) {
                    vm.chooseDefaultPack(p.pkg)
                    onToggle()
                }
                RoleChoice(stringResource(R.string.pack_menu_fallback), fallbackAt >= 0) {
                    if (vm.defaultPack == p.pkg) vm.chooseDefaultPack(null)
                    vm.chooseFallbackPacks(vm.fallbackPacks - p.pkg + p.pkg)
                    onToggle()
                }
                RoleChoice(stringResource(R.string.pack_menu_off), !isDefault && fallbackAt < 0) {
                    if (vm.defaultPack == p.pkg) vm.chooseDefaultPack(null) else vm.chooseFallbackPacks(vm.fallbackPacks - p.pkg)
                    onToggle()
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun RoleChoice(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        androidx.compose.material3.RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.size(16.dp))
        Text(text)
    }
}

private class PackRow(val key: String, val pack: String?, val on: Boolean, val switchable: Boolean, val note: Int? = null)

/** Lists every app with what the chosen packs would do to it, and applies it. The packs themselves are chosen in [PackSettingsSheet]. */
@Composable
fun PackApplySheet(vm: HfwViewModel, onOpenPacks: () -> Unit, onDismiss: () -> Unit) {
    // a missing plan is worked out again: first open, a changed choice of packs, after an apply or a removal
    LaunchedEffect(vm.defaultPack, vm.fallbackPacks, vm.packPlan == null, vm.packProgress == null) {
        if (vm.packPlan == null && vm.packProgress == null) vm.computePackPlan()
    }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<dev.hfw.data.AppItem?>(null) }
    val plan = vm.packPlan
    val progress = vm.packProgress
    val noPacks = vm.defaultPack == null && vm.fallbackPacks.isEmpty()
    SheetFrame(stringResource(R.string.pack_apply_title), onDismiss) {
        when {
            progress != null -> {
                Text(stringResource(R.string.pack_progress, progress.first, progress.second))
                Spacer(Modifier.height(8.dp))
                // waits for the real value, then glides there instead of jumping
                val shown by animateFloatAsState(
                    if (progress.second == 0) 0f else progress.first / progress.second.toFloat(),
                    animationSpec = tween(450, easing = FastOutSlowInEasing),
                    label = "packProgress",
                )
                LinearWavyProgressIndicator(progress = { shown }, modifier = Modifier.fillMaxWidth())
            }
            noPacks -> {
                Text(stringResource(R.string.pack_pick_first), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Button(onClick = onOpenPacks, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pack_open_packs)) }
            }
            vm.packPlanning || plan == null -> {
                Text(stringResource(R.string.pack_planning))
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
            else -> {
                Text(
                    stringResource(R.string.pack_plan_total, plan.matches.size) +
                        (if (plan.excluded.isNotEmpty()) " · " + stringResource(R.string.pack_plan_off, plan.excluded.size) else ""),
                    fontWeight = FontWeight.Medium,
                )
                Text(stringResource(R.string.pack_plan_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                val rows = remember(plan) {
                    // what changes first, then what no pack has, then what is left alone on purpose
                    (plan.matches.map { PackRow(it.key, it.pack, on = true, switchable = true) } +
                        plan.excluded.map { PackRow(it.key, it.pack, on = false, switchable = true) }).sortedBy { vm.find(it.key)?.label?.lowercase() ?: it.key } +
                        plan.unmatched.map { PackRow(it, null, on = false, switchable = false, note = R.string.pack_row_none) } +
                        plan.skipped.map { PackRow(it, null, on = false, switchable = false, note = R.string.pack_row_hand) }
                }
                LazyColumn(Modifier.nestedScroll(KeepScrollInList).fillMaxWidth().height(320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(rows, key = { it.key }) { row ->
                        val app = vm.find(row.key)
                        // the row opens the icon panel, so any app can get a hand-picked icon before the pack runs; only the switch turns it off
                        RowCard(onClick = if (app != null) ({ editing = app }) else null) {
                            SettingItem(
                                leadingContent = { if (app != null) AppIcon(app, 40.dp) },
                                headlineContent = { Text(app?.label ?: row.key, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, fontWeight = FontWeight.Medium) },
                                supportingContent = {
                                    Text(
                                        when {
                                            row.note != null -> stringResource(row.note)
                                            row.on -> vm.packLabel(row.pack) ?: row.pack.orEmpty()
                                            else -> stringResource(R.string.pack_row_off, vm.packLabel(row.pack) ?: row.pack.orEmpty())
                                        },
                                    )
                                },
                                trailingContent = {
                                    if (row.switchable) androidx.compose.material3.Switch(checked = row.on, onCheckedChange = { vm.togglePackExcluded(row.key) })
                                },
                            )
                        }
                    }
                }
            }
        }
        if (progress == null) {
            Spacer(Modifier.height(8.dp))
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.protected_cancel)) }
                Button(
                    onClick = { vm.applyPackPlan() },
                    enabled = plan != null && (plan.matches.isNotEmpty() || vm.packIconCount > 0),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.custom_apply)) }
            }
        }
    }
    editing?.let { app ->
        val currentIcon by androidx.compose.runtime.produceState<HfwViewModel.CurrentIcon?>(null, app.key, app.iconRev) {
            // an app that already wears an icon starts from it; otherwise from the icon the pack would give it
            value = if (app.iconChanged) vm.currentIcon(app) else {
                val m = vm.packPlan?.let { pl -> (pl.matches + pl.excluded).firstOrNull { it.key == app.key } }
                if (m != null) vm.packIconFor(m.pack, m.drawable) else null
            }
        }
        ChangeIconSheet(
            app = app,
            packs = vm.iconPackRepo,
            current = currentIcon,
            onApply = { fg, bg, bgColor, mono, fit -> vm.setIcon(app, fg, bg, bgColor, mono, fit, false) },
            onReset = { vm.resetIcon(app, false) },
            onDismiss = {
                editing = null
                // the change is written in the background; look again once it has landed
                scope.launch { kotlinx.coroutines.delay(700); vm.computePackPlan() }
            },
            needsModuleBanner = false,
            onSetupModule = {},
        )
    }
}
