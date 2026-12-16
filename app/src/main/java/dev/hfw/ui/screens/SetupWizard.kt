package dev.hfw.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.hfw.HfwViewModel
import dev.hfw.R
import dev.hfw.SETUP_DEMO
import dev.hfw.SetupChoices
import dev.hfw.app.Syncer
import dev.hfw.data.AppIcons
import dev.hfw.data.Caps
import dev.hfw.data.IconHealth
import dev.hfw.data.IconMark
import dev.hfw.data.ThemeMode
import dev.hfw.state.HideCategory
import dev.hfw.state.StateData
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Step { WELCOME, NETWORK, ICONS, HIDE, LOOK, DONE }

/**
 * First-run setup: one decision per page, the choice shows at once and the page moves on. Nothing here is required;
 * "Skip setup" leaves everything at its defaults. Hiding choices, the network switch and the launcher icon are applied
 * together at the end; the theme is applied live so the wizard itself shows what it does.
 */
@Composable
fun SetupWizard(vm: HfwViewModel) {
    val steps = remember { Step.entries.filter { it != Step.HIDE || Caps.hide } }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var netAnswer by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var advancing by remember { mutableStateOf(false) }
    // In demo mode every page starts from what a fresh install has, not from the current settings.
    val baseIcon = if (SETUP_DEMO) AppIcons.default else vm.appIcon
    var hideModules by rememberSaveable { mutableStateOf(if (SETUP_DEMO) StateData().autoHide else vm.autoHideModules) }
    var hideClones by rememberSaveable { mutableStateOf(if (SETUP_DEMO) StateData().autoHideClone else vm.autoHideClones) }
    var categories by rememberSaveable { mutableIntStateOf(if (SETUP_DEMO) 0 else vm.autoHideCategories and HideCategory.CATEGORIES) }
    var hideSelf by rememberSaveable { mutableStateOf(false) }
    var bgId by rememberSaveable { mutableStateOf(baseIcon.background.id) }
    var markName by rememberSaveable { mutableStateOf(baseIcon.mark.name) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val reduce = vm.reduceMotion
    val last = steps.lastIndex
    val safeIndex = index.coerceIn(0, last)

    fun go(to: Int) {
        index = to.coerceIn(0, last)
    }
    BackHandler(enabled = safeIndex > 0) { go(safeIndex - 1) }

    fun pickedIcon() = AppIcons.of(AppIcons.backgrounds.first { it.id == bgId }, IconMark.valueOf(markName))

    fun choices() = SetupChoices(
        network = netAnswer ?: vm.networkAccess,
        hideModules = hideModules,
        hideClones = hideClones,
        categories = categories,
        hideSelf = hideSelf,
        icon = pickedIcon().takeIf { it.id != baseIcon.id },
    )

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
            val progress by animateFloatAsState((safeIndex + 1f) / steps.size, tween(if (reduce) 0 else 300), label = "wizard-progress")
            if (SETUP_DEMO) {
                Text(
                    stringResource(R.string.wiz_demo_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (safeIndex > 0) {
                    IconButton(onClick = { go(safeIndex - 1) }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.wiz_back))
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp).clip(RoundedCornerShape(50)),
                )
                if (steps[safeIndex] != Step.DONE) {
                    TextButton(onClick = { vm.skipSetup() }) { Text(stringResource(R.string.wiz_skip)) }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
            }
            AnimatedContent(
                targetState = safeIndex,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    if (reduce) {
                        fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                    } else {
                        val dir = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(tween(280)) { it / 4 * dir } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(280)) { -it / 4 * dir } + fadeOut(tween(140)))
                    }
                },
                label = "wizard-page",
            ) { i ->
                when (steps[i]) {
                    Step.WELCOME -> WelcomePage(vm, baseIcon) { go(i + 1) }
                    Step.NETWORK -> NetworkPage(
                        answer = netAnswer,
                        onAnswer = { yes ->
                            if (!advancing) {
                                netAnswer = yes
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                advancing = true
                                scope.launch {
                                    delay(if (reduce) 0 else 240)
                                    advancing = false
                                    go(i + 1)
                                }
                            }
                        },
                    )
                    Step.ICONS -> IconsPage(vm) { go(i + 1) }
                    Step.HIDE -> HidePage(
                        vm = vm,
                        network = netAnswer ?: vm.networkAccess,
                        modules = hideModules,
                        clones = hideClones,
                        categories = categories,
                        onModules = { hideModules = it },
                        onClones = { hideClones = it },
                        onCategories = { categories = it },
                        onNext = { go(i + 1) },
                    )
                    Step.LOOK -> LookPage(
                        vm = vm,
                        baseIconId = baseIcon.id,
                        bgId = bgId,
                        markName = markName,
                        onBackground = { bgId = it },
                        onMark = { markName = it },
                        onNext = { go(i + 1) },
                    )
                    Step.DONE -> DonePage(
                        hideSelf = hideSelf,
                        onHideSelf = { hideSelf = it },
                        onFinish = { vm.completeSetup(choices()) },
                    )
                }
            }
        }
    }
}

/** Title, one line of explanation, the page's content and one big button at the bottom. */
@Composable
private fun Page(
    title: String,
    subtitle: String,
    primary: String?,
    onPrimary: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            content()
        }
        if (primary != null) {
            Button(
                onClick = onPrimary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp).height(56.dp),
            ) { Text(primary, style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun WelcomePage(vm: HfwViewModel, icon: dev.hfw.data.AppIcon, onNext: () -> Unit) {
    Page(
        title = stringResource(R.string.wiz_welcome_title),
        subtitle = stringResource(R.string.wiz_welcome_sub),
        primary = stringResource(R.string.wiz_next),
        onPrimary = onNext,
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            HfwIconPreview(icon.bg, icon.mark, 112)
        }
        when (vm.link) {
            Syncer.Link.ONLINE -> StatusBanner(true, stringResource(R.string.wiz_status_ok))
            Syncer.Link.UNKNOWN -> StatusBanner(null, stringResource(R.string.wiz_status_checking))
            else -> StatusBanner(false, stringResource(R.string.wiz_status_off))
        }
    }
}

@Composable
private fun NetworkPage(answer: Boolean?, onAnswer: (Boolean) -> Unit) {
    Page(
        title = stringResource(R.string.wiz_net_title),
        subtitle = stringResource(R.string.wiz_net_sub),
        primary = null,
        onPrimary = {},
    ) {
        ChoiceCard(
            selected = answer == true,
            title = stringResource(R.string.wiz_net_yes),
            body = stringResource(R.string.wiz_net_yes_sub),
            icon = Icons.Rounded.Public,
            onClick = { onAnswer(true) },
        )
        ChoiceCard(
            selected = answer == false,
            title = stringResource(R.string.wiz_net_no),
            body = stringResource(R.string.wiz_net_no_sub),
            icon = Icons.Rounded.Block,
            onClick = { onAnswer(false) },
        )
    }
}

/** Optional page: says what custom icons need on this Android version and shows whether it is already in place. */
@Composable
private fun IconsPage(vm: HfwViewModel, onNext: () -> Unit) {
    Page(
        title = stringResource(R.string.wiz_icons_title),
        subtitle = stringResource(R.string.wiz_icons_sub),
        primary = stringResource(R.string.wiz_next),
        onPrimary = onNext,
    ) {
        if (Caps.legacyIconHooks) {
            // Android 8-13: the launcher and Settings draw the icons, so they must be in the module's scope.
            val launchers = stringArrayResource(R.array.xposed_scope).filter { it != "system" && it != "com.android.settings" }
            val ownUser = android.os.Process.myUid() / 100_000
            Text(stringResource(R.string.wiz_icons_legacy_head), style = MaterialTheme.typography.bodyLarge)
            InfoCard(stringResource(R.string.wiz_icons_launcher), launchers.joinToString("\n"))
            InfoCard(stringResource(R.string.wiz_icons_settings), "com.android.settings")
            Text(
                stringResource(R.string.wiz_icons_third),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val reporting = vm.legacyLauncherActive(ownUser)
            StatusBanner(
                if (reporting) true else null,
                stringResource(if (reporting) R.string.wiz_icons_launcher_ok else R.string.wiz_icons_launcher_wait),
            )
        } else {
            Text(stringResource(R.string.wiz_icons_modern), style = MaterialTheme.typography.bodyLarge)
            val working = vm.iconHealth == IconHealth.WORKING
            StatusBanner(
                if (working) true else null,
                stringResource(if (working) R.string.wiz_icons_modern_ok else R.string.wiz_icons_modern_wait),
            )
        }
    }
}

private val CATEGORY_LABELS = listOf(
    HideCategory.GAME to R.string.cat_games,
    HideCategory.SOCIAL to R.string.cat_social,
    HideCategory.PRODUCTIVITY to R.string.cat_productivity,
    HideCategory.AUDIO to R.string.cat_audio,
    HideCategory.VIDEO to R.string.cat_video,
    HideCategory.IMAGE to R.string.cat_images,
    HideCategory.MAPS to R.string.cat_maps,
    HideCategory.NEWS to R.string.cat_news,
)

@Composable
private fun HidePage(
    vm: HfwViewModel,
    network: Boolean,
    modules: Boolean,
    clones: Boolean,
    categories: Int,
    onModules: (Boolean) -> Unit,
    onClones: (Boolean) -> Unit,
    onCategories: (Int) -> Unit,
    onNext: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    // The app list may still be loading when the page opens: look again for a few seconds.
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        repeat(8) {
            delay(600)
            tick++
        }
    }
    val count = remember(modules, clones, categories, tick) { vm.previewHideCount(modules, clones, categories) }
    Page(
        title = stringResource(R.string.wiz_hide_title),
        subtitle = stringResource(R.string.wiz_hide_sub),
        primary = stringResource(R.string.wiz_next),
        onPrimary = onNext,
    ) {
        SwitchCard(stringResource(R.string.set_auto_modules), stringResource(R.string.set_auto_modules_sub), modules, onModules)
        SwitchCard(stringResource(R.string.set_auto_clones), stringResource(R.string.set_auto_clones_sub), clones, onClones)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CATEGORY_LABELS.forEach { (bit, label) ->
                val on = (categories and bit) != 0
                FilterChip(
                    selected = on,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCategories(categories xor bit)
                    },
                    label = { Text(stringResource(label)) },
                    leadingIcon = if (on) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else {
                        null
                    },
                )
            }
        }
        Text(
            if (count > 0) stringResource(R.string.wiz_hide_count, count) else stringResource(R.string.wiz_hide_count_none),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        if (network && categories != 0) {
            Text(
                stringResource(R.string.wiz_hide_net_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LookPage(
    vm: HfwViewModel,
    baseIconId: String,
    bgId: String,
    markName: String,
    onBackground: (String) -> Unit,
    onMark: (String) -> Unit,
    onNext: () -> Unit,
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val bg = AppIcons.backgrounds.first { it.id == bgId }
    val mark = IconMark.valueOf(markName)
    val picked = AppIcons.of(bg, mark)
    Page(
        title = stringResource(R.string.wiz_look_title),
        subtitle = stringResource(R.string.wiz_look_sub),
        primary = stringResource(R.string.wiz_next),
        onPrimary = onNext,
    ) {
        Text(stringResource(R.string.set_theme), style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
                val label = when (mode) {
                    ThemeMode.SYSTEM -> R.string.theme_system
                    ThemeMode.LIGHT -> R.string.theme_light
                    ThemeMode.DARK -> R.string.theme_dark
                }
                Pill(Modifier.weight(1f), vm.shownThemeMode == mode, stringResource(label)) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    vm.chooseSetupTheme(mode)
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            SwitchCard(
                stringResource(R.string.set_dynamic),
                stringResource(R.string.set_dynamic_sub),
                vm.shownDynamicColor,
            ) { vm.chooseSetupDynamic(it) }
        }
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            HfwIconPreview(bg.color, mark, 112)
        }
        Text(
            picked.name(ctx),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
            items(AppIcons.backgrounds, key = { it.id }) { b ->
                val on = b.id == bgId
                val name = stringResource(b.nameRes)
                Box(
                    Modifier
                        .clip(CircleShape)
                        .border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                        .padding(3.dp)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onBackground(b.id)
                        }
                        .semantics {
                            contentDescription = name
                            selected = on
                        },
                ) { HfwIconPreview(b.color, mark, 48) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconMark.entries.forEach { m ->
                Pill(Modifier.weight(1f), m == mark, stringResource(m.labelRes)) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onMark(m.name)
                }
            }
        }
        if (picked.id != baseIconId) {
            Text(
                stringResource(R.string.wiz_look_icon_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DonePage(hideSelf: Boolean, onHideSelf: (Boolean) -> Unit, onFinish: () -> Unit) {
    Page(
        title = stringResource(R.string.wiz_done_title),
        subtitle = stringResource(R.string.wiz_done_sub),
        primary = stringResource(R.string.wiz_finish),
        onPrimary = onFinish,
    ) {
        if (Caps.hide) {
            SwitchCard(stringResource(R.string.wiz_hide_self), stringResource(R.string.wiz_hide_self_sub), hideSelf, onHideSelf)
            Text(
                stringResource(R.string.wiz_hide_self_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A big tappable choice: the selected one grows a little and takes the primary colours. */
@Composable
private fun ChoiceCard(selected: Boolean, title: String, body: String, icon: ImageVector, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh, label = "choice-container")
    val scale by animateFloatAsState(if (selected) 1.02f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "choice-scale")
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = container,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .semantics { this.selected = selected },
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(32.dp), tint = if (selected) scheme.primary else scheme.onSurfaceVariant)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SwitchCard(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = { onChange(!checked) },
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Text(body, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun Pill(modifier: Modifier, selected: Boolean, label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh, label = "pill")
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = container,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant),
        modifier = modifier.semantics { this.selected = selected },
    ) {
        Box(Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** true = fine (primary colours), false = a problem (error colours), null = still waiting (neutral). */
@Composable
private fun StatusBanner(state: Boolean?, text: String) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (state) {
        true -> scheme.primaryContainer to scheme.onPrimaryContainer
        false -> scheme.errorContainer to scheme.onErrorContainer
        null -> scheme.surfaceContainerHigh to scheme.onSurfaceVariant
    }
    Surface(color = container, contentColor = content, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                when (state) {
                    true -> Icons.Rounded.Check
                    false -> Icons.Rounded.Close
                    null -> Icons.Rounded.Info
                },
                contentDescription = null,
            )
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
