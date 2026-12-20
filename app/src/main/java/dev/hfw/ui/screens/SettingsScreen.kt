package dev.hfw.ui.screens

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Alignment
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import dev.hfw.ui.components.ChoiceSegments
import dev.hfw.ui.components.LocalSegments
import dev.hfw.ui.components.SegmentCounter
import dev.hfw.ui.components.segmentShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.hfw.R
import dev.hfw.HfwViewModel
import dev.hfw.BuildConfig
import dev.hfw.data.AppIcon
import dev.hfw.data.AppIcons
import dev.hfw.data.IconMark
import dev.hfw.data.Caps
import dev.hfw.data.IconHealth
import dev.hfw.data.IconSize
import dev.hfw.data.ThemeMode
import dev.hfw.data.UpdateState
import dev.hfw.ui.components.SectionTitle
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    vm: HfwViewModel,
    listState: LazyListState,
    onShowModule: () -> Unit,
    onExportModule: () -> Unit,
    modifier: Modifier = Modifier,
    /** false: the Personalize tab (icons, hiding); true: the System screen behind the gear (theme, scope, diagnostics, backup, remove). */
    system: Boolean = false,
) {
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> if (uri != null) vm.exportBackup(uri) }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) vm.importBackup(uri) }
    var confirmImport by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var showIconDetails by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var showRebootInfo by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var showCategories by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var showHideDefaults by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (confirmImport) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmImport = false },
            title = { Text(stringResource(R.string.backup_import_title)) },
            text = { Text(stringResource(R.string.backup_import_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirmImport = false
                    importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed"))
                }) { Text(stringResource(R.string.backup_import_ok)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmImport = false }) { Text(stringResource(R.string.protected_cancel)) }
            },
        )
    }
    // 0 = closed, 1 = what will be removed, 2 = last confirmation
    // not saveable on purpose: after the process was killed the destructive confirmation must not come back by itself
    var removeStep by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
    if (removeStep == 1) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { removeStep = 0 },
            title = { Text(stringResource(R.string.remove_confirm_title)) },
            text = { Text(stringResource(R.string.remove_confirm_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { removeStep = 2 }) { Text(stringResource(R.string.remove_continue)) }
            },
            dismissButton = {
                androidx.compose.foundation.layout.Row {
                    androidx.compose.material3.TextButton(onClick = {
                        removeStep = 0
                        exportLauncher.launch("${dev.hfw.Identity.APP_NAME}-backup.zip")
                    }) { Text(stringResource(R.string.remove_backup_first)) }
                    androidx.compose.material3.TextButton(onClick = { removeStep = 0 }) { Text(stringResource(R.string.protected_cancel)) }
                }
            },
        )
    }
    if (removeStep == 2) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { removeStep = 0 },
            title = { Text(stringResource(R.string.remove_last_title)) },
            text = { Text(stringResource(R.string.remove_last_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { removeStep = 0; vm.removeModule() }) {
                    Text(stringResource(R.string.remove_now), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { removeStep = 0 }) { Text(stringResource(R.string.protected_cancel)) }
            },
        )
    }
    when (val rs = vm.removeState) {
        dev.hfw.data.RemoveState.Idle -> Unit
        dev.hfw.data.RemoveState.Running -> androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.remove_running_title)) },
            text = {
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(28.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(R.string.remove_running_body))
                }
            },
            confirmButton = {},
        )
        is dev.hfw.data.RemoveState.Failed -> androidx.compose.material3.AlertDialog(
            onDismissRequest = { vm.dismissRemoveResult() },
            title = { Text(stringResource(R.string.remove_failed_title)) },
            text = {
                Text(
                    stringResource(
                        when (rs.reason) {
                            dev.hfw.data.RemoveFailure.UNREACHABLE -> R.string.remove_failed_unreachable
                            dev.hfw.data.RemoveFailure.REFUSED -> R.string.remove_failed_refused
                        },
                    ),
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { vm.dismissRemoveResult() }) { Text(stringResource(android.R.string.ok)) }
            },
        )
        is dev.hfw.data.RemoveState.Done -> androidx.compose.material3.AlertDialog(
            onDismissRequest = { vm.dismissRemoveResult() },
            title = { Text(stringResource(if (rs.report.clean) R.string.remove_done_title else R.string.remove_done_title_problems)) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    Text(stringResource(R.string.remove_done_summary, rs.report.overlaysRemoved, rs.report.filesDeleted))
                    if (!rs.report.settled) Text(stringResource(R.string.remove_problem_unsettled), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    if (rs.report.overlaysLeft > 0) Text(stringResource(R.string.remove_problem_overlays, rs.report.overlaysLeft), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    if (!rs.report.overlaysListed) Text(stringResource(R.string.remove_problem_unlisted), modifier = Modifier.padding(top = 8.dp))
                    if (rs.report.filesLeft > 0) Text(stringResource(R.string.remove_problem_files, rs.report.filesLeft), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    if (!rs.localCleared) Text(stringResource(R.string.remove_problem_local), modifier = Modifier.padding(top = 8.dp))
                    Text(stringResource(R.string.remove_steps_title), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp))
                    // The SELinux module step only exists on Android 14+ and only when the module is installed.
                    val steps = buildList {
                        if (vm.selinuxModuleInstalled) add(stringResource(R.string.remove_step_selinux))
                        add(stringResource(R.string.remove_step_app))
                        add(stringResource(R.string.remove_step_reboot))
                    }
                    steps.forEachIndexed { i, step ->
                        Text("${i + 1}. $step", modifier = Modifier.padding(top = 6.dp))
                    }
                    Text(stringResource(R.string.remove_steps_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { vm.dismissRemoveResult() }) { Text(stringResource(android.R.string.ok)) }
            },
        )
    }
    var showLog by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    // The sheet is saveable, but the ViewModel/log lines are not. Restore an open sheet with fresh evidence.
    androidx.compose.runtime.LaunchedEffect(showLog) { if (showLog) vm.loadLog() }
    if (showLog) dev.hfw.ui.components.LogSheet(vm.logLines, vm.logLoading, onRefresh = { vm.loadLog() }, onDismiss = { showLog = false })
    run {
        LazyColumn(
            state = listState,
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = dev.hfw.ui.components.LocalListTopPadding.current + 6.dp,
                bottom = dev.hfw.ui.components.LocalListBottomPadding.current,
            ),
        ) {
            // ---- appearance ----
            if (system) item(key = "appearance") {
                Group(R.string.group_appearance, (if (android.os.Build.VERSION.SDK_INT >= 31) 9 else 8) + (if (vm.fullNameUnlocked) 1 else 0)) {
                    ChoiceRow(
                        title = stringResource(R.string.set_theme),
                        options = listOf(
                            stringResource(R.string.theme_system),
                            stringResource(R.string.theme_light),
                            stringResource(R.string.theme_dark),
                        ),
                        selected = vm.themeMode.ordinal,
                        onSelect = { vm.themeMode = ThemeMode.entries[it] },
                    )
                    if (android.os.Build.VERSION.SDK_INT >= 31) {
                    SwitchRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = stringResource(R.string.set_dynamic),
                        subtitle = stringResource(R.string.set_dynamic_sub),
                        checked = vm.dynamicColor,
                        onChange = { vm.dynamicColor = it },
                    )
                    }
                    SwitchRow(
                        icon = Icons.Rounded.DarkMode,
                        title = stringResource(R.string.set_amoled),
                        subtitle = stringResource(R.string.set_amoled_sub),
                        checked = vm.amoled,
                        onChange = { vm.amoled = it },
                    )
                    SliderRow(
                        icon = Icons.Rounded.FormatSize,
                        title = stringResource(R.string.set_scale),
                        valueText = "${(vm.uiScale * 100).roundToInt()}%",
                        value = vm.uiScale,
                        onChange = { vm.uiScale = (it * 20).roundToInt() / 20f },
                    )
                    PaletteRow(vm)
                    AppIconRow(vm)
                    SwitchRow(
                        icon = Icons.Rounded.Layers,
                        title = stringResource(R.string.set_reduce_motion),
                        subtitle = stringResource(R.string.set_reduce_motion_sub),
                        checked = vm.reduceMotion,
                        onChange = { vm.reduceMotion = it },
                    )
                    ChoiceRow(
                        title = stringResource(R.string.set_navbar),
                        options = listOf(stringResource(R.string.navbar_wide), stringResource(R.string.navbar_compact)),
                        selected = vm.navStyle,
                        onSelect = { vm.navStyle = it },
                    )
                    LanguageRow(vm)
                    if (vm.fullNameUnlocked) {
                        SwitchRow(
                            icon = Icons.Rounded.Edit,
                            title = stringResource(R.string.set_full_name),
                            subtitle = stringResource(R.string.set_full_name_sub),
                            checked = vm.fullNameOn,
                            onChange = { vm.fullNameOn = it },
                        )
                    }
                }
            }

            // ---- hiding ----
            if (!system && Caps.hide) item(key = "hiding") {
                val catMask = vm.autoHideCategories
                val activeCatNames = buildList {
                    if ((catMask and dev.hfw.state.HideCategory.GAME) != 0) add(stringResource(R.string.cat_games))
                    if ((catMask and dev.hfw.state.HideCategory.SOCIAL) != 0) add(stringResource(R.string.cat_social))
                    if ((catMask and dev.hfw.state.HideCategory.PRODUCTIVITY) != 0) add(stringResource(R.string.cat_productivity))
                    if ((catMask and dev.hfw.state.HideCategory.AUDIO) != 0) add(stringResource(R.string.cat_audio))
                    if ((catMask and dev.hfw.state.HideCategory.VIDEO) != 0) add(stringResource(R.string.cat_video))
                    if ((catMask and dev.hfw.state.HideCategory.IMAGE) != 0) add(stringResource(R.string.cat_images))
                    if ((catMask and dev.hfw.state.HideCategory.MAPS) != 0) add(stringResource(R.string.cat_maps))
                    if ((catMask and dev.hfw.state.HideCategory.NEWS) != 0) add(stringResource(R.string.cat_news))
                }
                val catSub = if (activeCatNames.isEmpty()) stringResource(R.string.set_auto_categories_off) else activeCatNames.joinToString(", ")
                val defaultsOn = listOf(
                    vm.hideLauncher, vm.hideSuggestions, vm.hideSearch, vm.hideIntentChooser, vm.hideShortcuts,
                    vm.hideShortcutConfigs, vm.hideShareTargets, vm.hideWidgets, vm.hideNotifications,
                ).count { it }
                Group(R.string.group_hiding, 4) {
                    SwitchRow(
                        icon = Icons.Rounded.Extension,
                        title = stringResource(R.string.set_auto_modules),
                        subtitle = stringResource(R.string.set_auto_modules_sub),
                        checked = vm.autoHideModules,
                        onChange = { vm.autoHideModules = it },
                    )
                    SwitchRow(
                        icon = Icons.Rounded.Layers,
                        title = stringResource(R.string.set_auto_clones),
                        subtitle = stringResource(R.string.set_auto_clones_sub),
                        checked = vm.autoHideClones,
                        onChange = { vm.autoHideClones = it },
                    )
                    InfoRow(
                        icon = Icons.Rounded.Tune,
                        title = stringResource(R.string.group_hide_defaults),
                        subtitle = stringResource(R.string.set_hide_defaults_sub, defaultsOn, HIDE_DEFAULT_COUNT),
                        ok = defaultsOn != 0,
                        chevron = true,
                        onClick = { showHideDefaults = true },
                    )
                    InfoRow(
                        icon = Icons.Rounded.Widgets,
                        title = stringResource(R.string.set_auto_categories),
                        subtitle = catSub,
                        ok = catMask != 0,
                        chevron = true,
                        onClick = { showCategories = true },
                    )
                }
            }

            // ---- icons ----
            if (!system) item(key = "icons") {
                Group(if (Caps.icon) R.string.group_icons else R.string.group_launcher, if (Caps.icon) 3 else 2) {
                    if (Caps.icon) {
                        ChoiceRow(
                            title = stringResource(R.string.set_icon_size),
                            options = IconSize.entries.map { "${it.px} px" },
                            selected = vm.iconSize.ordinal,
                            onSelect = { vm.iconSize = IconSize.entries[it] },
                        )
                    }
                    SwitchRow(
                        icon = Icons.Rounded.Refresh,
                        title = stringResource(R.string.set_auto_restart),
                        subtitle = stringResource(R.string.set_auto_restart_sub),
                        checked = vm.autoRestartLauncher,
                        onChange = { vm.autoRestartLauncher = it },
                    )
                    InfoRow(
                        icon = Icons.Rounded.Refresh,
                        title = stringResource(R.string.set_refresh),
                        subtitle = stringResource(R.string.set_refresh_sub),
                        ok = true,
                        onClick = { vm.refreshLaunchers() },
                    )
                }
            }

            // ---- icon packs ----
            if (!system && Caps.icon) item(key = "packs") {
                var choosing by remember { mutableStateOf(false) }
                var styling by remember { mutableStateOf(false) }
                var applying by remember { mutableStateOf(false) }
                Group(R.string.group_packs, 4) {
                    InfoRow(
                        icon = Icons.Rounded.Apps,
                        title = stringResource(R.string.pack_settings),
                        subtitle = vm.packLabel(vm.defaultPack)?.let {
                            if (vm.fallbackPacks.isEmpty()) it else stringResource(R.string.pack_summary_fallbacks, it, vm.fallbackPacks.size)
                        } ?: stringResource(R.string.pack_settings_sub),
                        ok = true,
                        onClick = { choosing = true },
                        chevron = true,
                    )
                    InfoRow(
                        icon = Icons.Rounded.Palette,
                        title = stringResource(R.string.pack_style),
                        subtitle = stringResource(
                            when (vm.packStyle) {
                                dev.hfw.app.PackStyle.LAUNCHER -> R.string.pack_style_launcher
                                dev.hfw.app.PackStyle.SYSTEM -> R.string.pack_style_system
                                dev.hfw.app.PackStyle.FIXED -> R.string.pack_style_fixed
                                dev.hfw.app.PackStyle.AUTO -> R.string.pack_style_auto
                            },
                        ),
                        ok = true,
                        onClick = { styling = true },
                        chevron = true,
                    )
                    InfoRow(
                        icon = Icons.Rounded.Refresh,
                        title = stringResource(R.string.pack_apply),
                        subtitle = stringResource(R.string.pack_apply_sub),
                        ok = vm.defaultPack != null || vm.fallbackPacks.isNotEmpty(),
                        onClick = { applying = true },
                        chevron = true,
                    )
                    DangerRow(
                        icon = Icons.Rounded.Warning,
                        title = stringResource(R.string.pack_remove_all),
                        subtitle = stringResource(R.string.pack_remove_all_sub, vm.packIconCount),
                        enabled = vm.packIconCount > 0 && vm.packProgress == null,
                        onClick = { vm.removePackIcons() },
                    )
                }
                if (choosing) dev.hfw.ui.components.PackSettingsSheet(vm, onDismiss = { choosing = false })
                if (styling) dev.hfw.ui.components.PackStyleSheet(vm, onDismiss = { styling = false })
                if (applying) dev.hfw.ui.components.PackApplySheet(vm, onDismiss = { applying = false })
            }

            // ---- scope ----
            if (system) item(key = "scope") {
                val showUpdate = vm.updateState != UpdateState.UNKNOWN
                Group(R.string.group_scope, (if (Caps.iconOverlay) 4 else 2) + (if (showUpdate) 1 else 0)) {
                    if (showUpdate) UpdateStatusRow(vm.updateState)
                    val scopeActive = vm.link == dev.hfw.app.Syncer.Link.ONLINE && !vm.hookRemoved
                    val scopeSub = when {
                        vm.hookRemoved -> stringResource(R.string.scope_inactive_sub)
                        vm.link == dev.hfw.app.Syncer.Link.UNKNOWN -> stringResource(R.string.hook_row_checking)
                        scopeActive -> stringResource(R.string.scope_system_sub)
                        else -> stringResource(R.string.scope_inactive_sub)
                    }
                    InfoRow(Icons.Rounded.Tune, stringResource(R.string.scope_system_name), scopeSub, scopeActive, failIcon = Icons.Rounded.Warning)
                    InfoRow(Icons.Rounded.Tune, stringResource(R.string.scope_android_name), if (scopeActive) stringResource(R.string.scope_android_sub) else scopeSub, scopeActive, failIcon = Icons.Rounded.Warning)
                    if (Caps.iconOverlay) {
                        val probe = vm.iconProbe
                        val testedTime = if (probe != null && probe.ts > 0L) {
                            android.text.format.DateUtils.getRelativeTimeSpanString(probe.ts, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()
                        } else {
                            stringResource(R.string.icon_test_state_unknown)
                        }
                        val sub = when {
                            vm.moduleRebootPending -> stringResource(R.string.icon_health_update_reboot)
                            vm.moduleUpdateAvailable -> stringResource(
                                R.string.icon_health_update_available,
                                vm.activeSepolicyVersion,
                                BuildConfig.BUNDLED_MODULE_VERSION,
                            )
                            vm.iconHealth == IconHealth.WORKING -> stringResource(R.string.icon_health_working, testedTime)
                            vm.iconHealth == IconHealth.MODULE_MISSING -> stringResource(R.string.icon_health_missing)
                            vm.iconHealth == IconHealth.REBOOT_NEEDED -> stringResource(R.string.icon_health_reboot)
                            vm.iconHealth == IconHealth.INSTALLED_INEFFECTIVE -> stringResource(R.string.icon_health_ineffective)
                            vm.iconHealth == IconHealth.FAILED_OTHER -> stringResource(R.string.icon_health_failed, probe?.detail?.ifEmpty { null } ?: "error")
                            else -> stringResource(R.string.icon_health_unknown)
                        }
                        InfoRow(
                            icon = Icons.Rounded.Security,
                            title = stringResource(R.string.status_selinux),
                            subtitle = sub,
                            ok = vm.iconHealth == IconHealth.WORKING && !vm.moduleUpdateAvailable && !vm.moduleRebootPending,
                            onClick = {
                                when {
                                    vm.moduleRebootPending -> showRebootInfo = true
                                    vm.moduleUpdateAvailable || vm.iconHealth == IconHealth.MODULE_MISSING || vm.iconHealth == IconHealth.UNKNOWN -> onShowModule()
                                    vm.iconHealth == IconHealth.REBOOT_NEEDED -> showRebootInfo = true
                                    vm.iconHealth != IconHealth.UNSUPPORTED -> showIconDetails = true
                                }
                            },
                        )
                        // always available, so the module can be installed, reinstalled or shared whatever the status says
                        InfoRow(
                            icon = Icons.Rounded.Download,
                            title = stringResource(R.string.module_export_title),
                            subtitle = stringResource(R.string.module_export_sub, BuildConfig.BUNDLED_MODULE_VERSION),
                            ok = false,
                            onClick = onExportModule,
                        )
                    }
                }
            }

            // ---- diagnostics ----
            if (system) item(key = "diagnostics") {
                Group(R.string.group_diag, 3) {
                    val loaded = vm.hookLoadedAt
                    val hookSub = when {
                        vm.hookRemoved -> stringResource(R.string.hook_row_removed)
                        vm.link == dev.hfw.app.Syncer.Link.UNKNOWN -> stringResource(R.string.hook_row_checking)
                        vm.link != dev.hfw.app.Syncer.Link.ONLINE -> stringResource(R.string.hook_row_offline)
                        loaded > 0L -> stringResource(
                            R.string.hook_row_loaded,
                            java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(loaded)),
                            vm.hooksOk,
                        )
                        else -> stringResource(R.string.hook_row_loaded_unknown, vm.hooksOk)
                    }
                    InfoRow(
                        icon = Icons.Rounded.Bolt,
                        title = stringResource(R.string.hook_row_title),
                        subtitle = hookSub,
                        ok = vm.link == dev.hfw.app.Syncer.Link.ONLINE && vm.hooksProblems == 0 && !vm.hookRemoved,
                        onClick = { vm.refresh() },
                    )
                    InfoRow(
                        icon = Icons.Rounded.Refresh,
                        title = stringResource(R.string.set_sync),
                        subtitle = stringResource(R.string.set_sync_sub),
                        ok = vm.link == dev.hfw.app.Syncer.Link.ONLINE && vm.pending == 0,
                        onClick = { vm.refresh() },
                    )
                    InfoRow(
                        icon = Icons.Rounded.Info,
                        title = stringResource(R.string.set_log),
                        subtitle = stringResource(R.string.set_log_sub),
                        ok = true,
                        onClick = { showLog = true },
                    )
                }
            }

            // ---- backup ----
            if (system) item(key = "backup") {
                Group(R.string.group_backup, 2) {
                    InfoRow(
                        icon = Icons.Rounded.Upload,
                        title = stringResource(R.string.backup_export),
                        subtitle = stringResource(R.string.backup_export_sub),
                        ok = true,
                        onClick = { exportLauncher.launch("${dev.hfw.Identity.APP_NAME}-backup.zip") },
                        chevron = true,
                    )
                    InfoRow(
                        icon = Icons.Rounded.Download,
                        title = stringResource(R.string.backup_import),
                        subtitle = stringResource(R.string.backup_import_sub),
                        ok = true,
                        onClick = { confirmImport = true },
                        chevron = true,
                    )
                }
            }

            // ---- updates ----
            if (system) item(key = "updates") {
                val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                Group(R.string.group_updates, 3) {
                    SwitchRow(
                        icon = Icons.Rounded.Public,
                        title = stringResource(R.string.network_access),
                        subtitle = stringResource(R.string.network_access_sub),
                        checked = vm.networkAccess,
                        onChange = { vm.chooseNetworkAccess(it) },
                    )
                    SwitchRow(
                        icon = Icons.Rounded.Download,
                        title = stringResource(R.string.update_auto),
                        subtitle = stringResource(R.string.update_auto_sub),
                        checked = vm.updateCheck && vm.networkAccess,
                        onChange = { vm.chooseUpdateCheck(it) },
                        enabled = vm.networkAccess,
                    )
                    val u = vm.appUpdate
                    InfoRow(
                        icon = Icons.Rounded.Refresh,
                        title = when (u) {
                            is HfwViewModel.AppUpdate.Available -> stringResource(R.string.update_available, u.tag)
                            else -> stringResource(R.string.update_check_now)
                        },
                        subtitle = when (u) {
                            HfwViewModel.AppUpdate.Idle -> if (vm.networkAccess) stringResource(R.string.update_idle, BuildConfig.VERSION_NAME) else stringResource(R.string.update_network_off)
                            is HfwViewModel.AppUpdate.Downloading -> stringResource(R.string.update_downloading, u.percent)
                            HfwViewModel.AppUpdate.Checking -> stringResource(R.string.update_checking)
                            HfwViewModel.AppUpdate.UpToDate -> stringResource(R.string.update_uptodate, BuildConfig.VERSION_NAME)
                            HfwViewModel.AppUpdate.Failed -> stringResource(R.string.update_failed)
                            is HfwViewModel.AppUpdate.Available -> stringResource(R.string.update_open)
                        },
                        ok = u is HfwViewModel.AppUpdate.UpToDate,
                        onClick = {
                            if (u is HfwViewModel.AppUpdate.Available) vm.installUpdate() else vm.checkForUpdate()
                        },
                        failIcon = Icons.Rounded.Refresh,
                    )
                }
            }

            // ---- setup ----
            if (system && !dev.hfw.SETUP_DEMO) item(key = "setup") {
                Group(R.string.group_setup, 1) {
                    InfoRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = stringResource(R.string.setup_again),
                        subtitle = stringResource(R.string.setup_again_sub),
                        ok = false,
                        chevron = true,
                        onClick = { vm.replaySetup() },
                    )
                }
            }

            // ---- remove module ----
            if (system) item(key = "remove") {
                Group(R.string.group_remove, 1) {
                    DangerRow(
                        icon = Icons.Rounded.Warning,
                        title = stringResource(R.string.remove_title),
                        subtitle = stringResource(if (vm.hookRemoved) R.string.remove_sub_done else R.string.remove_sub),
                        enabled = vm.link == dev.hfw.app.Syncer.Link.ONLINE && !vm.hookRemoved,
                        onClick = { removeStep = 1 },
                    )
                }
            }

            // ---- about ----
            if (system) item(key = "about") {
                // Plain centred footer: source link, then the app version.
                val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                Column(
                    Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(R.string.about_source),
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted,
                        modifier = Modifier
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                            .clickable { runCatching { uriHandler.openUri("https://github.com/everyoneexe/HFW") } }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    Text(
                        "${stringResource(R.string.about_app)} ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
    if (showCategories) {
        val catItems = listOf(
            Triple(dev.hfw.state.HideCategory.GAME, R.string.cat_games, R.string.cat_games_sub),
            Triple(dev.hfw.state.HideCategory.SOCIAL, R.string.cat_social, R.string.cat_social_sub),
            Triple(dev.hfw.state.HideCategory.PRODUCTIVITY, R.string.cat_productivity, R.string.cat_productivity_sub),
            Triple(dev.hfw.state.HideCategory.AUDIO, R.string.cat_audio, R.string.cat_audio_sub),
            Triple(dev.hfw.state.HideCategory.VIDEO, R.string.cat_video, R.string.cat_video_sub),
            Triple(dev.hfw.state.HideCategory.IMAGE, R.string.cat_images, R.string.cat_images_sub),
            Triple(dev.hfw.state.HideCategory.MAPS, R.string.cat_maps, R.string.cat_maps_sub),
            Triple(dev.hfw.state.HideCategory.NEWS, R.string.cat_news, R.string.cat_news_sub),
        )
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showCategories = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text(stringResource(R.string.set_auto_categories), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.set_auto_categories_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                vm.categoryScan?.let { (done, total) ->
                    Spacer(Modifier.height(12.dp))
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { if (total > 0) done.toFloat() / total else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.cat_scanning, done, total),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (vm.categoryScanFailed) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.cat_scan_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Group(null, catItems.size) {
                    for ((flag, labelRes, subRes) in catItems) {
                        val checked = (vm.autoHideCategories and flag) != 0
                        SwitchRow(
                            icon = Icons.Rounded.Widgets,
                            title = stringResource(labelRes),
                            subtitle = stringResource(subRes),
                            checked = checked,
                            onChange = { vm.toggleAutoHideCategory(flag) },
                        )
                    }
                }
            }
        }
    }
    if (showHideDefaults) {
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showHideDefaults = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text(stringResource(R.string.group_hide_defaults), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.scope_global_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                Group(null, HIDE_DEFAULT_COUNT) {
                    SwitchRow(Icons.Rounded.Home, stringResource(R.string.scope_launcher), stringResource(R.string.scope_launcher_sub), vm.hideLauncher, { vm.hideLauncher = it })
                    SwitchRow(Icons.Rounded.AutoAwesome, stringResource(R.string.scope_suggestions), stringResource(R.string.scope_suggestions_sub), vm.hideSuggestions, { vm.hideSuggestions = it })
                    SwitchRow(Icons.Rounded.Search, stringResource(R.string.scope_search), stringResource(R.string.scope_search_sub), vm.hideSearch, { vm.hideSearch = it })
                    SwitchRow(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.scope_chooser), stringResource(R.string.scope_chooser_sub), vm.hideIntentChooser, { vm.hideIntentChooser = it })
                    SwitchRow(Icons.Rounded.Bolt, stringResource(R.string.scope_shortcuts), stringResource(R.string.scope_shortcuts_sub), vm.hideShortcuts, { vm.hideShortcuts = it })
                    SwitchRow(Icons.Rounded.Tune, stringResource(R.string.scope_shortcut_configs), stringResource(R.string.scope_shortcut_configs_sub), vm.hideShortcutConfigs, { vm.hideShortcutConfigs = it })
                    SwitchRow(Icons.Rounded.Share, stringResource(R.string.scope_share_targets), stringResource(R.string.scope_share_targets_sub), vm.hideShareTargets, { vm.hideShareTargets = it })
                    SwitchRow(Icons.Rounded.Widgets, stringResource(R.string.scope_widgets), stringResource(R.string.scope_widgets_sub), vm.hideWidgets, { vm.hideWidgets = it })
                    SwitchRow(Icons.Rounded.NotificationsOff, stringResource(R.string.scope_notifications), stringResource(R.string.scope_notifications_sub), vm.hideNotifications, { vm.hideNotifications = it })
                }
            }
        }
    }
    if (showRebootInfo) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showRebootInfo = false },
            title = { Text(stringResource(R.string.status_selinux)) },
            text = { Text(stringResource(if (vm.moduleRebootPending) R.string.icon_details_update_reboot_msg else R.string.icon_details_reboot_msg)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { showRebootInfo = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
    if (showIconDetails) {
        val probe = vm.iconProbe
        val context = androidx.compose.ui.platform.LocalContext.current
        val stateLine = stringResource(R.string.icon_details_state, vm.iconHealth.name)
        val copiedMessage = stringResource(R.string.icon_details_copied)
        val detailsText = if (probe == null) {
            stateLine
        } else {
            val modeText = stringResource(if (probe.enforcing) R.string.icon_details_selinux_enforcing else R.string.icon_details_selinux_permissive)
            val markerText = if (probe.markerPresent) {
                stringResource(R.string.icon_details_marker_present, probe.markerVersion)
            } else {
                stringResource(R.string.icon_details_marker_absent)
            }
            val causeLine = stringResource(R.string.icon_details_cause, probe.cause)
            val selinuxLine = stringResource(R.string.icon_details_selinux, modeText)
            val markerLine = stringResource(R.string.icon_details_marker, markerText)
            val bootLine = stringResource(R.string.icon_details_boot, probe.boot)
            val testedLine = if (probe.ts > 0L) {
                stringResource(R.string.icon_details_tested, java.text.DateFormat.getDateTimeInstance().format(java.util.Date(probe.ts)))
            } else {
                null
            }
            val detailLine = if (probe.detail.isNotEmpty()) stringResource(R.string.icon_details_detail, probe.detail) else null
            listOfNotNull(stateLine, causeLine, selinuxLine, markerLine, bootLine, testedLine, detailLine).joinToString("\n")
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showIconDetails = false },
            title = { Text(stringResource(R.string.icon_details_title)) },
            text = {
                Text(
                    text = detailsText,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("HFW Icon Health", detailsText))
                        android.widget.Toast.makeText(context, copiedMessage, android.widget.Toast.LENGTH_SHORT).show()
                        showIconDetails = false
                    },
                ) { Text(stringResource(R.string.icon_details_copy)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showIconDetails = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------------------
// building blocks

/** A titled stack of small boxes, one per setting, cut from one block (see [segmentShape]). [count] = number of rows. */
@Composable
private fun Group(titleRes: Int?, count: Int, content: @Composable ColumnScope.() -> Unit) {
    val segments = remember(count) { SegmentCounter(count) }
    Column(Modifier.fillMaxWidth()) {
        if (titleRes != null) SectionTitle(stringResource(titleRes))
        CompositionLocalProvider(LocalSegments provides segments) {
            Column(
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(3.dp),
                content = content,
            )
        }
    }
}

/** One setting: a box whose corners come from its position in the group. */
@Composable
internal fun RowCard(onClick: (() -> Unit)? = null, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val segments = LocalSegments.current
    val shape = remember(segments) { segments?.let { segmentShape(it.take(), it.count) } ?: RoundedCornerShape(24.dp) }
    val color = MaterialTheme.colorScheme.surfaceContainerHigh
    if (onClick != null) {
        Surface(onClick = onClick, shape = shape, color = color, modifier = modifier.fillMaxWidth(), content = content)
    } else {
        Surface(shape = shape, color = color, modifier = Modifier.fillMaxWidth().clip(shape).then(modifier), content = content)
    }
}

/** Row with leading/trailing content centered against the whole text block (ListItem pins them to the top). */
@Composable
internal fun SettingItem(
    leadingContent: @Composable () -> Unit,
    headlineContent: @Composable () -> Unit,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingContent: @Composable () -> Unit,
) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        leadingContent()
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            ProvideTextStyle(MaterialTheme.typography.bodyLarge) { headlineContent() }
            if (supportingContent != null) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) { supportingContent() }
                }
            }
        }
        trailingContent()
    }
}

@Composable
internal fun RowIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    RowCard(
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    ) {
        SettingItem(
            leadingContent = { RowIcon(icon) },
            headlineContent = { Text(title, fontWeight = FontWeight.Medium) },
            supportingContent = if (subtitle != null) {
                { Text(subtitle) }
            } else {
                null
            },
            trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        )
    }
}

@Composable
private fun UpdateStatusRow(state: UpdateState) {
    val sub = stringResource(
        when (state) {
            UpdateState.CURRENT -> R.string.update_current
            UpdateState.APPLYING -> R.string.update_applying
            UpdateState.FAILED -> R.string.update_failed_reload
            UpdateState.RESTART_NEEDED -> R.string.update_restart_no_reload
            UpdateState.UNKNOWN -> R.string.update_current
        },
    )
    RowCard {
        SettingItem(
            leadingContent = {
                RowIcon(
                    when (state) {
                        UpdateState.FAILED -> Icons.Rounded.Warning
                        UpdateState.RESTART_NEEDED -> Icons.Rounded.Info
                        else -> Icons.Rounded.Refresh
                    },
                )
            },
            headlineContent = { Text(stringResource(R.string.update_status), fontWeight = FontWeight.Medium) },
            supportingContent = {
                Text(
                    sub,
                    color = if (state == UpdateState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingContent = {
                when (state) {
                    UpdateState.APPLYING -> androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                    UpdateState.CURRENT -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    UpdateState.FAILED -> Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    UpdateState.RESTART_NEEDED -> Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    UpdateState.UNKNOWN -> Unit
                }
            },
        )
    }
}

@Composable
private fun InfoRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    ok: Boolean,
    onClick: (() -> Unit)? = null,
    chevron: Boolean = false,
    failIcon: ImageVector = Icons.Rounded.Download,
) {
    RowCard(onClick = onClick) {
        SettingItem(
            leadingContent = { RowIcon(icon) },
            headlineContent = { Text(title, fontWeight = FontWeight.Medium) },
            supportingContent = { Text(subtitle) },
            trailingContent = {
                if (chevron) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) else Icon(
                    imageVector = if (ok) Icons.Rounded.CheckCircle else failIcon,
                    contentDescription = null,
                    tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
    }
}

/** Like [InfoRow], but the title is in the error colour and the trailing icon is a warning: the one action here that deletes things. */
@Composable
private fun DangerRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    RowCard(onClick = if (enabled) onClick else null) {
        SettingItem(
            leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.error.copy(alpha = if (enabled) 1f else 0.4f)) },
            headlineContent = {
                Text(title, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.error.copy(alpha = if (enabled) 1f else 0.4f))
            },
            supportingContent = { Text(subtitle) },
            trailingContent = {},
        )
    }
}

@Composable
private fun ChoiceRow(
    title: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    footnote: String? = null,
) {
    RowCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            ChoiceSegments(options, selected, onSelect, Modifier.padding(top = 10.dp))
            if (footnote != null) {
                Text(
                    text = footnote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun SliderRow(
    icon: ImageVector,
    title: String,
    valueText: String,
    value: Float,
    onChange: (Float) -> Unit,
) {
    val sliderState = rememberSliderState(value = value, steps = 9, trackRange = 0.8f..1.3f)
    androidx.compose.runtime.LaunchedEffect(value) { sliderState.value = value }
    RowCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                RowIcon(icon)
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f).padding(start = 16.dp),
                )
                Text(text = valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                state = sliderState,
                onValueChange = {
                    sliderState.value = it
                    onChange(it)
                },
            )
        }
    }
}

/**
 * Language: always picks inside the app. On Android 13+, supported locales are read from the generated
 * `LocaleConfig` and applied via `LocaleManager`; on Android 12 and below, stored in `Prefs`.
 */
@Composable
private fun LanguageRow(vm: HfwViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var dialog by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val system = stringResource(R.string.lang_system)
    val selectedTag = if (android.os.Build.VERSION.SDK_INT >= 33) {
        val locales = context.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales
        if (locales == null || locales.isEmpty) "" else locales[0].toLanguageTag()
    } else {
        vm.languageTag
    }
    fun displayNameFor(tag: String): String {
        if (tag.isEmpty()) return system
        val loc = java.util.Locale.forLanguageTag(tag)
        return loc.getDisplayName(loc).replaceFirstChar { c -> c.titlecase(loc) }
    }
    val current = displayNameFor(selectedTag)
    RowCard(onClick = { dialog = true }) {
        SettingItem(
            leadingContent = { RowIcon(Icons.Rounded.Language) },
            headlineContent = { Text(stringResource(R.string.set_language), fontWeight = FontWeight.Medium) },
            supportingContent = { Text(current) },
            trailingContent = {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            },
        )
    }
    if (dialog) {
        val options = remember(context) {
            val tags = LinkedHashSet<String>()
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                val supported = try {
                    android.app.LocaleConfig(context).supportedLocales
                } catch (_: Throwable) {
                    null
                }
                if (supported != null) {
                    for (i in 0 until supported.size()) {
                        supported[i]?.toLanguageTag()?.takeIf { it.isNotEmpty() }?.let(tags::add)
                    }
                }
            }
            if (tags.isEmpty()) tags.add("en")
            listOf("") + tags.sortedBy { displayNameFor(it).lowercase() }
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text(stringResource(R.string.set_language)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    options.forEach { tag ->
                        val isSelected = if (tag.isEmpty()) {
                            selectedTag.isEmpty()
                        } else {
                            selectedTag.equals(tag, ignoreCase = true)
                        }
                        androidx.compose.foundation.layout.Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    vm.languageTag = tag
                                    if (android.os.Build.VERSION.SDK_INT >= 33) {
                                        val list = if (tag.isEmpty()) {
                                            android.os.LocaleList.getEmptyLocaleList()
                                        } else {
                                            android.os.LocaleList.forLanguageTags(tag)
                                        }
                                        context.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales = list
                                    }
                                    dialog = false
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.RadioButton(selected = isSelected, onClick = null)
                            Text(displayNameFor(tag), modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { dialog = false }) { Text(stringResource(R.string.protected_cancel)) }
            },
        )
    }
}

/** Palette picker: a sideways-scrolling row of swatches, the last one opens the custom color dialog. */
@Composable
private fun PaletteRow(vm: HfwViewModel) {
    var showCustom by remember { mutableStateOf(false) }
    val palettesInUse = android.os.Build.VERSION.SDK_INT < 31 || !vm.dynamicColor
    RowCard {
        Column(Modifier.padding(vertical = 12.dp)) {
            Text(stringResource(R.string.set_palette), fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 16.dp))
            Text(
                stringResource(R.string.set_palette_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
            androidx.compose.foundation.lazy.LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
            ) {
                items(dev.hfw.ui.theme.Palettes.displayOrder) { i ->
                    val p = dev.hfw.ui.theme.Palettes.list[i]
                    Swatch(dev.hfw.ui.theme.Palettes.swatch(p), vm.palette == i && palettesInUse, true, stringResource(p.nameRes), colors = p.swatchColors) { vm.palette = i; vm.dynamicColor = false }
                }
                item {
                    val custom = dev.hfw.ui.theme.Palettes.fromColor(vm.customColor)
                    Swatch(
                        color = dev.hfw.ui.theme.Palettes.swatch(custom),
                        selected = vm.palette == dev.hfw.ui.theme.Palettes.CUSTOM && palettesInUse,
                        enabled = true,
                        description = stringResource(R.string.set_palette_custom),
                        icon = Icons.Rounded.Edit,
                    ) { showCustom = true }
                }
            }
        }
    }
    if (showCustom) {
        ThemeColorSheet(
            initial = vm.customColor,
            onDismiss = { showCustom = false },
            onApply = { vm.customColor = it; vm.palette = dev.hfw.ui.theme.Palettes.CUSTOM; vm.dynamicColor = false; showCustom = false },
        )
    }
}

@Composable
internal fun Swatch(
    color: Color,
    selected: Boolean,
    enabled: Boolean,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    colors: List<Color>? = null,
    onClick: () -> Unit,
) {
    androidx.compose.foundation.layout.Box(
        Modifier
            .size(40.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (colors != null) androidx.compose.ui.graphics.Brush.linearGradient(colors) else androidx.compose.ui.graphics.SolidColor(color))
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, androidx.compose.foundation.shape.CircleShape) else Modifier)
            .semantics {
                contentDescription = description
                semanticsSelected = selected
            }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected && icon == null) Icon(Icons.Rounded.CheckCircle, null, tint = Color.White, modifier = Modifier.size(20.dp))
        if (icon != null) Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

/** Shared bottom-sheet frame for the color / icon pickers: title, scrolling content, Cancel + Apply. */
@Composable
private fun PickerSheet(
    title: String,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
    applyEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            // The sheet is its own block: settings-group segment corners must not leak into it.
            CompositionLocalProvider(LocalSegments provides null) {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) { content() }
            }
            Spacer(Modifier.height(16.dp))
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.material3.OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.protected_cancel))
                }
                androidx.compose.material3.Button(onClick = onApply, enabled = applyEnabled, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.custom_apply))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun ThemeColorSheet(initial: Int, onDismiss: () -> Unit, onApply: (Int) -> Unit) {
    var color by remember { mutableStateOf(initial) }
    var hexValid by remember { mutableStateOf(true) }
    PickerSheet(
        title = stringResource(R.string.set_palette_custom),
        onDismiss = onDismiss,
        onApply = { onApply(color) },
        applyEnabled = hexValid,
    ) {
        dev.hfw.ui.components.HfwColorPicker(color = initial, onColor = { color = it }, onValidChange = { hexValid = it })
    }
}

private fun IconMark.stops(): List<Int> = when (this) {
    IconMark.BLACK -> listOf(0xFF000000.toInt())
    IconMark.WHITE -> listOf(0xFFFFFFFF.toInt())
    IconMark.OPAL -> AppIcons.OPAL
}

/** The launcher icon drawn like a launcher shows it: the middle 72 dp of the 108 dp layers, cut to a circle. */
@Composable
internal fun HfwIconPreview(bg: Int, mark: IconMark, sizeDp: Int, modifier: Modifier = Modifier) {
    val glyph = remember { androidx.compose.ui.graphics.vector.PathParser().parsePathString(dev.hfw.ui.components.HfwGlyph.PATH).toPath() }
    val mod = modifier
        .size(sizeDp.dp)
        .clip(androidx.compose.foundation.shape.CircleShape)
        .background(Color(bg))
    androidx.compose.foundation.Canvas(mod) {
        val k = size.minDimension / 72f
        withTransform({
            scale(k, k, androidx.compose.ui.geometry.Offset.Zero)
            translate(-18f, -18f)
        }) {
            val stops = mark.stops().map { Color(it) }
            if (stops.size == 1) {
                drawPath(glyph, stops[0], style = androidx.compose.ui.graphics.drawscope.Fill)
            } else {
                // same direction as the opal mark of the launcher icon: bottom left to top right
                val brush = androidx.compose.ui.graphics.Brush.linearGradient(
                    colors = stops,
                    start = androidx.compose.ui.geometry.Offset(24f, 64f),
                    end = androidx.compose.ui.geometry.Offset(84f, 43f),
                )
                drawPath(glyph, brush, style = androidx.compose.ui.graphics.drawscope.Fill)
            }
        }
    }
}

/**
 * Settings row with the icon in use. It opens a picker where the icon is built from a background (a strip to swipe through)
 * and a text style (three cards): a text style that does not read on the background is off. Applying asks first because the
 * app restarts to switch.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AppIconRow(vm: HfwViewModel) {
    var showPicker by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<AppIcon?>(null) }
    val cur = vm.shownIcon
    val iconCtx = androidx.compose.ui.platform.LocalContext.current
    RowCard(onClick = { showPicker = true }) {
        SettingItem(
            leadingContent = { HfwIconPreview(cur.bg, cur.mark, 32) },
            headlineContent = { Text(stringResource(R.string.set_app_icon), fontWeight = FontWeight.Medium) },
            supportingContent = { Text(cur.name(iconCtx)) },
            trailingContent = {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            },
        )
    }
    if (showPicker) {
        // Save the background id (String) instead of the IconBackground instance:
        // IconBackground is not Parcelable, and AppIcons.of() uses reference identity.
        var bgId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(cur.background.id) }
        val bg = AppIcons.backgrounds.firstOrNull { it.id == bgId } ?: cur.background
        var mark by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(cur.mark) }
        val pending = AppIcons.of(bg, mark)
        PickerSheet(
            title = stringResource(R.string.set_app_icon),
            onDismiss = { showPicker = false },
            applyEnabled = pending.id != cur.id,
            onApply = { confirm = pending },
        ) {
            val backgrounds = AppIcons.backgrounds
            val pagerState = androidx.compose.foundation.pager.rememberPagerState(initialPage = backgrounds.indexOf(bg)) { backgrounds.size }
            // The strip is the source of the background; the text style is a separate choice that any background takes.
            androidx.compose.runtime.LaunchedEffect(pagerState) {
                androidx.compose.runtime.snapshotFlow { pagerState.currentPage }.collect { page -> bgId = backgrounds[page].id }
            }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                HfwIconPreview(bg.color, mark, 132)
            }
            Text(
                pending.name(iconCtx),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Text(stringResource(R.string.icon_background), style = MaterialTheme.typography.titleSmall)
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val swatch = 56.dp
                androidx.compose.foundation.pager.HorizontalPager(
                    state = pagerState,
                    pageSize = androidx.compose.foundation.pager.PageSize.Fixed(swatch + 16.dp),
                    contentPadding = PaddingValues(horizontal = (maxWidth - swatch - 16.dp) / 2),
                    modifier = Modifier.fillMaxWidth(),
                ) { page ->
                    val b = backgrounds[page]
                    val bName = stringResource(b.nameRes)
                    val distance = kotlin.math.abs(pagerState.getOffsetDistanceInPages(page)).coerceAtMost(2f)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val scale = 1f - 0.18f * distance
                                scaleX = scale
                                scaleY = scale
                                alpha = 1f - 0.25f * distance
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        HfwIconPreview(
                            b.color, mark, 56,
                            Modifier
                                .clickable { scope.launch { pagerState.animateScrollToPage(page) } }
                                .semantics { contentDescription = bName },
                        )
                    }
                }
            }
            Text(stringResource(R.string.icon_mark), style = MaterialTheme.typography.titleSmall)
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconMark.entries.forEach { m ->
                    val on = mark == m
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .border(
                                width = if (on) 2.dp else 1.dp,
                                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(16.dp),
                            )
                            .clickable { mark = m }
                            .padding(vertical = 12.dp)
                            .semantics { semanticsSelected = on },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        HfwIconPreview(bg.color, m, 48)
                        Text(stringResource(m.labelRes), style = MaterialTheme.typography.bodySmall, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
    }
    confirm?.let { icon ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.icon_change_title)) },
            text = { Text(stringResource(R.string.icon_change_restarts, icon.name(iconCtx))) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirm = null
                    showPicker = false
                    vm.setAppIcon(icon)
                }) { Text(stringResource(R.string.icon_change_confirm)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.protected_cancel)) }
            },
        )
    }
}

/** The switches in the Hiding defaults sheet: one per place an app can be hidden from. */
private const val HIDE_DEFAULT_COUNT = 9
