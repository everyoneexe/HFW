package dev.hfw.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.saveable.rememberSaveable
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

/** Picks an installed app that is an icon pack HFW did not find by itself. [onAdded] runs once the app is accepted as a pack. */
@Composable
private fun ManualPackPage(vm: HfwViewModel, onAdded: () -> Unit, onBack: () -> Unit) {
    var apps by remember { mutableStateOf<List<IconPackInfo>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val noPackText = stringResource(R.string.pack_not_a_pack)
    LaunchedEffect(Unit) { apps = vm.installedAppsForPackPicker() }
    SheetPage(stringResource(R.string.pack_add_manual_title), onBack) {
        SearchPill(query, { query = it }, stringResource(R.string.pack_search))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(4.dp))
        LazyColumn(Modifier.nestedScroll(KeepScrollInList).fillMaxWidth().height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val list = apps
            if (list == null) item { Text(stringResource(R.string.pack_loading)) }
            else items(list.filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }, key = { it.pkg }) { a ->
                PackLine(a.label, a.pkg, a.pkg) {
                    scope.launch { if (vm.addManualPack(a.pkg)) onAdded() else error = noPackText }
                }
            }
        }
    }
}

/** The one place that sets the default pack and the fallback packs: every pack found, each with its role. */
@Composable
fun PackSettingsSheet(vm: HfwViewModel, onDismiss: () -> Unit) {
    SheetShell(onDismiss) { PackSettingsPages(vm, onDone = onDismiss) }
}

/** The pack list and, one page deeper, the manual add. Lives in a sheet of its own or as a page of another sheet. */
@Composable
fun PackSettingsPages(vm: HfwViewModel, onDone: () -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    BackHandler(enabled = adding) { adding = false }
    Paged(adding, depth = { if (it) 1 else 0 }) { manual ->
        if (manual) ManualPackPage(vm, onAdded = { adding = false; reload++ }, onBack = { adding = false })
        else PackListPage(vm, reload, onAdd = { adding = true }, onDone = onDone)
    }
}

@Composable
private fun PackListPage(vm: HfwViewModel, reload: Int, onAdd: () -> Unit, onDone: () -> Unit) {
    var packs by remember { mutableStateOf<List<IconPackInfo>?>(null) }
    var openPack by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reload) { packs = vm.installedPacks() }
    SheetPage(stringResource(R.string.icon_pack_title)) {
        Text(stringResource(R.string.pack_settings_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.nestedScroll(KeepScrollInList).fillMaxWidth().height(380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val list = packs
            if (list == null) item { Text(stringResource(R.string.pack_loading)) }
            else if (list.isEmpty()) item { Text(stringResource(R.string.icon_pack_none), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else {
                val def = list.firstOrNull { it.pkg == vm.defaultPack }
                val fallbacks = vm.fallbackPacks.mapNotNull { pk -> list.firstOrNull { it.pkg == pk } }
                val unused = list.filter { it.pkg != def?.pkg && it.pkg !in vm.fallbackPacks }
                val toggle = { pkg: String -> openPack = if (openPack == pkg) null else pkg }
                item(key = "h_default") { PackHeader(R.string.pack_section_default) }
                if (def != null) item(key = def.pkg) { PackRoleRow(vm, def, openPack == def.pkg, 0) { toggle(def.pkg) } }
                else item(key = "e_default") { PackEmpty(R.string.pack_section_default_empty) }
                item(key = "h_fallback") { PackHeader(R.string.pack_section_fallback) }
                if (fallbacks.isNotEmpty()) items(fallbacks, key = { it.pkg }) { p -> PackRoleRow(vm, p, openPack == p.pkg, fallbacks.size) { toggle(p.pkg) } }
                else item(key = "e_fallback") { PackEmpty(R.string.pack_section_fallback_empty) }
                if (unused.isNotEmpty()) {
                    item(key = "h_unused") { PackHeader(R.string.pack_section_unused) }
                    items(unused, key = { it.pkg }) { p -> PackRoleRow(vm, p, openPack == p.pkg, 0) { toggle(p.pkg) } }
                }
            }
            item(key = "add") { PackLine(stringResource(R.string.pack_add_manual), stringResource(R.string.pack_add_manual_sub)) { onAdd() } }
        }
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pack_done)) }
    }
}

@Composable
private fun PackHeader(text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, top = 8.dp),
    )
}

@Composable
private fun PackEmpty(text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 8.dp),
    )
}

/** [fallbackCount] is how many fallback packs there are (0 for a pack that is not one): two or more show the move arrows. */
@Composable
private fun PackRoleRow(vm: HfwViewModel, p: IconPackInfo, expanded: Boolean, fallbackCount: Int, onToggle: () -> Unit) {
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
                    trailingContent = {
                        if (fallbackAt >= 0 && fallbackCount > 1) {
                            Row {
                                androidx.compose.material3.IconButton(onClick = { vm.moveFallbackPack(p.pkg, -1) }, enabled = fallbackAt > 0) {
                                    androidx.compose.material3.Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = stringResource(R.string.pack_move_up))
                                }
                                androidx.compose.material3.IconButton(onClick = { vm.moveFallbackPack(p.pkg, 1) }, enabled = fallbackAt < fallbackCount - 1) {
                                    androidx.compose.material3.Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.pack_move_down))
                                }
                            }
                        }
                    },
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

/** Lists every app with what the chosen packs would do to it, and applies it. The packs themselves are set on the Icon packs page. */
@Composable
fun PackApplySheet(vm: HfwViewModel, onDismiss: () -> Unit) {
    SheetShell(onDismiss, fixedHeight = true) { PackApplyPages(vm, onDismiss) }
}

private const val APPLY_LIST = 0
private const val APPLY_EDIT = 1
private const val APPLY_PACKS = 2

@Composable
private fun PackApplyPages(vm: HfwViewModel, onDismiss: () -> Unit) {
    // a missing plan is worked out again: first open, a changed choice of packs, after an apply or a removal
    LaunchedEffect(vm.defaultPack, vm.fallbackPacks, vm.packPlan == null, vm.packProgress == null) {
        if (vm.packPlan == null && vm.packProgress == null) vm.computePackPlan()
    }
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableStateOf(APPLY_LIST) }
    var editKey by rememberSaveable { mutableStateOf<String?>(null) }
    // the list keeps its place while a page above it is open
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    fun backToList() {
        page = APPLY_LIST
        // an icon change is written in the background; look again once it has landed
        scope.launch { kotlinx.coroutines.delay(700); vm.computePackPlan() }
    }
    BackHandler(enabled = page != APPLY_LIST) { backToList() }
    Paged(page, depth = { it }, fill = true) { pg ->
        when (pg) {
            APPLY_EDIT -> {
                val app = editKey?.let { vm.find(it) }
                if (app != null) {
                    val currentIcon by androidx.compose.runtime.produceState<HfwViewModel.CurrentIcon?>(null, app.key, app.iconRev) {
                        // an app that already wears an icon starts from it; otherwise from the icon the pack would give it
                        value = if (app.iconChanged) vm.currentIcon(app) else {
                            val m = vm.packPlan?.let { pl -> (pl.matches + pl.excluded).firstOrNull { it.key == app.key } }
                            if (m != null) vm.packIconFor(m.pack, m.drawable) else null
                        }
                    }
                    ChangeIconPages(
                        app = app,
                        packs = vm.iconPackRepo,
                        current = currentIcon,
                        onApply = { fg, bg, bgColor, mono, fit -> vm.setIcon(app, fg, bg, bgColor, mono, fit, false) },
                        onReset = { vm.resetIcon(app, false) },
                        onDismiss = { backToList() },
                        needsModuleBanner = false,
                        onSetupModule = {},
                    )
                }
            }
            APPLY_PACKS -> PackSettingsPages(vm, onDone = { page = APPLY_LIST })
            else -> PackApplyList(vm, listState, onEdit = { editKey = it; page = APPLY_EDIT }, onPacks = { page = APPLY_PACKS }, onDismiss = onDismiss)
        }
    }
}

@Composable
private fun PackApplyList(
    vm: HfwViewModel,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onEdit: (String) -> Unit,
    onPacks: () -> Unit,
    onDismiss: () -> Unit,
) {
    val plan = vm.packPlan
    val progress = vm.packProgress
    val noPacks = vm.defaultPack == null && vm.fallbackPacks.isEmpty()
    SheetPage(stringResource(R.string.pack_apply_title), fill = true) {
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
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.pack_apply_time), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            noPacks -> {
                Text(stringResource(R.string.pack_pick_first), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Button(onClick = onPacks, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pack_open_packs)) }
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
                Text(stringResource(R.string.pack_apply_time), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                val rows = remember(plan) {
                    // what changes first, then what no pack has, then what is left alone on purpose
                    (plan.matches.map { PackRow(it.key, it.pack, on = true, switchable = true) } +
                        plan.excluded.map { PackRow(it.key, it.pack, on = false, switchable = true) }).sortedBy { vm.find(it.key)?.label?.lowercase() ?: it.key } +
                        plan.unmatched.map { PackRow(it, null, on = false, switchable = false, note = R.string.pack_row_none) } +
                        plan.skipped.map { PackRow(it, null, on = false, switchable = false, note = R.string.pack_row_hand) }
                }
                LazyColumn(Modifier.nestedScroll(KeepScrollInList).fillMaxWidth().weight(1f), state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(rows, key = { it.key }) { row ->
                        val app = vm.find(row.key)
                        // the row opens the icon page, so any app can get a hand-picked icon before the pack runs; only the switch turns it off
                        RowCard(onClick = if (app != null) ({ onEdit(app.key) }) else null) {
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
}
