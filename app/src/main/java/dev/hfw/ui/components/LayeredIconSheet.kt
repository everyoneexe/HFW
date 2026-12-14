package dev.hfw.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Image
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalUriHandler
import dev.hfw.data.AppItem
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import dev.hfw.app.IconPackRepo
import kotlinx.coroutines.launch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.hfw.R
import dev.hfw.app.AdaptiveInfo
import dev.hfw.app.IconCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val SLOT_FG = 1
private const val SLOT_BG = 2
private const val SLOT_MONO = 3

private const val BG_IMAGE = 0
private const val BG_COLOR = 1
private const val BG_OWN = 2

private const val GUIDE_URL = "https://github.com/everyoneexe/HFW/blob/main/docs/ICONS.md"

/**
 * The one place to change an app's icon: three rows, always the same. The icon itself (a file now, an icon pack later), its
 * background, and an optional themed (monochrome) layer. Nothing switches by itself; what to do with the pixels (size, crop,
 * transparent room, silhouette) is decided afterwards by the backend, see [IconPlan].
 */
@Composable
fun ChangeIconSheet(
    app: AppItem,
    packs: IconPackRepo? = null,
    current: dev.hfw.HfwViewModel.CurrentIcon? = null,
    onApply: (fg: Uri?, bg: Uri?, bgColor: Int?, mono: Uri?, fit: Boolean) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    needsModuleBanner: Boolean = false,
    legacyScopeBanner: Boolean = false,
    legacyHookActive: Boolean = false,
    onSetupModule: () -> Unit = {},
) {
    SheetShell(onDismiss, fixedHeight = true) {
        ChangeIconPages(
            app, packs, current, onApply, onReset, onDismiss,
            needsModuleBanner, legacyScopeBanner, legacyHookActive, onSetupModule,
        )
    }
}

private const val ICON_MAIN = 0
private const val ICON_PACKS = 1

/**
 * The Change icon pages: the three rows, then one page deeper where the icon comes from (gallery or an icon pack), then the
 * pack's own icons. Lives in a sheet of its own ([ChangeIconSheet]) or as a page of another sheet.
 */
@Composable
fun ChangeIconPages(
    app: AppItem,
    packs: IconPackRepo? = null,
    current: dev.hfw.HfwViewModel.CurrentIcon? = null,
    onApply: (fg: Uri?, bg: Uri?, bgColor: Int?, mono: Uri?, fit: Boolean) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    needsModuleBanner: Boolean = false,
    legacyScopeBanner: Boolean = false,
    legacyHookActive: Boolean = false,
    onSetupModule: () -> Unit = {},
) {
    val pkg = app.pkg
    val scheme = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var fg by rememberSaveable { mutableStateOf<Uri?>(null) }
    var bg by rememberSaveable { mutableStateOf<Uri?>(null) }
    var mono by rememberSaveable { mutableStateOf<Uri?>(null) }
    var bgMode by rememberSaveable { mutableStateOf(BG_OWN) }
    var bgColor by rememberSaveable { mutableStateOf(0xFF3B6FD9.toInt()) }
    var colorValid by remember { mutableStateOf(true) }
    var slot by rememberSaveable { mutableStateOf(0) }
    var fit by rememberSaveable { mutableStateOf(false) }
    var seeded by rememberSaveable { mutableStateOf(false) }
    // a themed layer taken over from the current icon belongs to the old foreground: a new foreground drops it
    var monoSeeded by rememberSaveable { mutableStateOf(false) }
    // start from the icon the app wears now, so one row can change without picking everything again
    androidx.compose.runtime.LaunchedEffect(current) {
        val c = current
        if (c != null && !seeded && fg == null && bg == null && mono == null && bgMode == BG_OWN) {
            seeded = true
            if (c.layered) {
                fg = c.fg
                bg = c.bg
                mono = c.mono
                monoSeeded = c.mono != null
                when {
                    c.bgColor != null -> { bgMode = BG_COLOR; bgColor = c.bgColor }
                    c.bg != null -> bgMode = BG_IMAGE
                    else -> bgMode = BG_OWN
                }
            } else {
                fg = c.flat
            }
        }
    }
    var help by rememberSaveable { mutableStateOf(false) }
    var iconPage by rememberSaveable { mutableStateOf(ICON_MAIN) }
    // the Icon card opens in place to ask where the icon comes from
    var sourceOpen by rememberSaveable { mutableStateOf(false) }
    var monoOpen by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = iconPage != ICON_MAIN) { iconPage = ICON_MAIN }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) when (slot) {
            SLOT_FG -> { fg = uri; if (monoSeeded) { mono = null; monoSeeded = false } }
            SLOT_BG -> bg = uri
            SLOT_MONO -> { mono = uri; monoSeeded = false }
        }
    }
    fun pick(s: Int) { slot = s; picker.launch("image/*") }

    val fgImg by rememberLayerBitmap(fg)
    val bgImg by rememberLayerBitmap(bg)
    val monoImg by rememberLayerBitmap(mono)
    // how this app builds its icon: decides what each row says and which combinations can work
    val info by produceState<AdaptiveInfo?>(null, pkg) { value = withContext(Dispatchers.IO) { AdaptiveInfo.read(ctx.packageManager, pkg) } }

    val bgChosen = (bgMode == BG_COLOR && colorValid) || (bgMode == BG_IMAGE && bg != null)
    val anyLayer = fg != null || mono != null || bgChosen
    val i = info
    // a layer on its own needs something to replace; say why when it cannot work instead of applying nothing
    val blocked: Int? = when {
        fg != null || i == null || !anyLayer -> null
        !i.adaptive -> R.string.layered_need_fg_flat
        bgChosen && i.backgroundForeign -> R.string.layered_need_fg_system_bg
        mono != null && i.monochromeShared -> R.string.layered_need_fg_shared
        mono != null && !i.hasMonochrome -> R.string.layered_need_fg_no_mono
        else -> null
    }
    val showFit = fg != null && fit

    Paged(iconPage, depth = { it }, fill = true) { pg ->
    when (pg) {
        ICON_PACKS -> if (packs != null) IconPackPage(
            repo = packs,
            suggestFor = pkg,
            onPick = { pack, drawable ->
                iconPage = ICON_MAIN
                scope.launch {
                    val files = withContext(Dispatchers.IO) { packs.export(pack, drawable) }
                    if (files != null) {
                        // an adaptive pack icon fills all three rows, a flat one only the icon row; each row stays editable
                        fit = false
                        monoSeeded = false
                        if (files.adaptive) {
                            fg = files.foreground
                            mono = files.monochrome
                            when {
                                files.backgroundColor != null -> { bgMode = BG_COLOR; bgColor = files.backgroundColor }
                                files.background != null -> { bgMode = BG_IMAGE; bg = files.background }
                                else -> { bgMode = BG_OWN; bg = null }
                            }
                        } else {
                            fg = files.flat
                            mono = null
                            bg = null
                            bgMode = BG_OWN
                        }
                    }
                }
            },
            onBack = { iconPage = ICON_MAIN },
        )
        // same layout as the settings pickers: left title, blocks in the app's card colour, Cancel / Apply at the bottom
        else -> Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.layered_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { help = true }) {
                    Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = stringResource(R.string.icon_help_cd))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.layered_hint), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (needsModuleBanner) {
                    Surface(shape = RoundedCornerShape(16.dp), color = scheme.errorContainer, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.icon_banner_need_module),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onErrorContainer,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            )
                            TextButton(onClick = { onDismiss(); onSetupModule() }) { Text(stringResource(R.string.icon_banner_setup)) }
                        }
                    }
                }
                if (legacyScopeBanner && !legacyHookActive) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = scheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    ) {
                        Text(
                            stringResource(R.string.icon_banner_legacy_scope),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
                Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PreviewTile(stringResource(R.string.layered_preview_normal)) {
                            Layers(
                                fgImg, if (bgMode == BG_IMAGE) bgImg else null, if (bgMode == BG_COLOR) Color(bgColor) else null,
                                null, null, fitFraction = if (showFit) IconCodec.FIT_FRACTION else null,
                            )
                        }
                        PreviewTile(stringResource(R.string.layered_preview_themed)) {
                            Layers(
                                null, null, scheme.primaryContainer, monoImg ?: fgImg, scheme.onPrimaryContainer,
                                fitFraction = if (showFit && monoImg == null) IconCodec.FIT_FRACTION else null,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                val count = 3
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    SlotCard(
                        shape = segmentShape(0, count),
                        title = stringResource(R.string.layered_fg),
                        text = if (i != null && !i.adaptive) stringResource(R.string.layered_state_flat) else stringResource(R.string.layered_state_own),
                        thumb = fgImg,
                        chosen = fg != null,
                        onClear = { fg = null; fit = false },
                        onClick = { if (packs != null) sourceOpen = !sourceOpen else pick(SLOT_FG) },
                    ) {
                        if (sourceOpen && packs != null) {
                            SourceChoice(Icons.Rounded.Image, stringResource(R.string.icon_source_gallery)) { sourceOpen = false; pick(SLOT_FG) }
                            SourceChoice(Icons.Rounded.Apps, stringResource(R.string.icon_source_pack)) { sourceOpen = false; iconPage = ICON_PACKS }
                            Spacer(Modifier.height(8.dp))
                        }
                        if (fg != null) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(stringResource(R.string.icon_fit), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(stringResource(R.string.icon_fit_note), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                }
                                Switch(checked = fit, onCheckedChange = { fit = it })
                            }
                        }
                    }
                    SlotCard(
                        shape = segmentShape(1, count),
                        title = stringResource(R.string.layered_bg),
                        text = when {
                            bgMode == BG_OWN && i != null && i.backgroundForeign -> stringResource(R.string.layered_state_system_bg)
                            bgMode == BG_OWN -> stringResource(R.string.layered_state_own)
                            bgMode == BG_COLOR -> stringResource(R.string.layered_bg_color)
                            else -> stringResource(R.string.layered_not_chosen)
                        },
                        thumb = if (bgMode == BG_IMAGE) bgImg else null,
                        swatch = if (bgMode == BG_COLOR) Color(bgColor) else null,
                        chosen = bgMode == BG_IMAGE && bg != null,
                        onClear = { bg = null },
                        onClick = { if (bgMode == BG_IMAGE) pick(SLOT_BG) },
                    ) {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = bgMode == BG_IMAGE, onClick = { bgMode = BG_IMAGE }, label = { Text(stringResource(R.string.layered_bg_image)) })
                            FilterChip(selected = bgMode == BG_COLOR, onClick = { bgMode = BG_COLOR }, label = { Text(stringResource(R.string.layered_bg_color)) })
                            FilterChip(
                                selected = bgMode == BG_OWN,
                                onClick = { bgMode = BG_OWN },
                                label = { Text(stringResource(R.string.layered_own_chip)) },
                            )
                        }
                        if (bgMode == BG_COLOR) {
                            HfwColorPicker(
                                color = bgColor,
                                onColor = { bgColor = it },
                                onValidChange = { colorValid = it },
                                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            )
                        }
                    }
                    SlotCard(
                        shape = segmentShape(2, 3),
                        title = stringResource(R.string.layered_mono),
                        text = when {
                            i != null && !i.hasMonochrome -> stringResource(R.string.layered_state_no_mono)
                            i != null && i.monochromeShared -> stringResource(R.string.layered_state_shared)
                            fg != null -> stringResource(R.string.layered_state_auto)
                            else -> stringResource(R.string.layered_state_own)
                        },
                        thumb = monoImg,
                        chosen = mono != null,
                        onClear = { mono = null },
                        onClick = { monoOpen = !monoOpen },
                    ) {
                        if (monoOpen) {
                            SourceChoice(Icons.Rounded.Image, stringResource(R.string.icon_source_gallery)) { monoOpen = false; pick(SLOT_MONO) }
                            SourceChoice(Icons.Rounded.AutoAwesome, stringResource(R.string.mono_automatic)) { monoOpen = false; mono = null }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
                Text(
                    stringResource(R.string.layered_safe_zone),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp),
                )
                if (blocked != null) {
                    Text(
                        stringResource(blocked),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
                    )
                }
                if (app.iconChanged) {
                    TextButton(onClick = { onReset(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.icon_reset))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.protected_cancel)) }
                Button(
                    onClick = {
                        onApply(fg, if (bgMode == BG_IMAGE) bg else null, if (bgMode == BG_COLOR) bgColor else null, mono, fit)
                        onDismiss()
                    },
                    enabled = anyLayer && blocked == null && !(bgMode == BG_COLOR && !colorValid) && (i != null || fg != null),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.layered_apply)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    } }
    if (help) {
        AlertDialog(
            onDismissRequest = { help = false },
            title = { Text(stringResource(R.string.icon_help_title)) },
            text = { Text(stringResource(R.string.icon_help_body)) },
            confirmButton = {
                TextButton(onClick = { help = false; uriHandler.openUri(GUIDE_URL) }) { Text(stringResource(R.string.icon_help_open)) }
            },
            dismissButton = { TextButton(onClick = { help = false }) { Text(stringResource(R.string.icon_help_close)) } },
        )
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

/**
 * One layer as a card of the settings style: its name, and either a note ("App's own", what this app allows) or a small
 * picture of the chosen file with a clear button. [extra] sits under the row inside the same card.
 */
@Composable
private fun SlotCard(
    shape: Shape,
    title: String,
    text: String,
    thumb: ImageBitmap?,
    chosen: Boolean,
    onClear: () -> Unit,
    onClick: () -> Unit,
    swatch: Color? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.animateContentSize()) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    if (!(chosen && thumb != null)) {
                        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (swatch != null) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(swatch))
                } else if (chosen && thumb != null) {
                    Image(
                        bitmap = thumb,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                    IconButton(onClick = onClear, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.layered_clear), modifier = Modifier.size(20.dp))
                    }
                }
            }
            extra?.invoke(this)
        }
    }
}

@Composable
private fun SourceChoice(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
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
private fun Layers(fg: ImageBitmap?, bg: ImageBitmap?, bgColor: Color?, monoOnColor: ImageBitmap?, monoTint: Color?, fitFraction: Float? = null) {
    val empty = MaterialTheme.colorScheme.surfaceVariant
    Canvas(Modifier.size(96.dp).clip(SystemIconShape).background(empty)) {
        if (bgColor != null) drawRect(bgColor)
        if (bg != null) drawLayer(bg, null)
        if (fg != null) drawLayer(fg, null, fitFraction)
        if (monoOnColor != null) drawLayer(monoOnColor, monoTint, fitFraction)
    }
}

/** [fit] draws the whole picture at that fraction of the visible window instead of filling it. */
private fun DrawScope.drawLayer(img: ImageBitmap, tint: Color?, fit: Float? = null) {
    val side = minOf(img.width, img.height)
    val big = (size.width * (fit ?: 1.5f)).roundToInt()
    val off = -((big - size.width) / 2f).roundToInt()  // negative when the layer overflows the window, positive when it is inset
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
