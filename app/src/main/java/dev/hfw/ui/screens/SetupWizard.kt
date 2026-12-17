package dev.hfw.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.runtime.State
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import dev.hfw.ui.theme.Palettes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import dev.hfw.ui.components.HfwGlyph
import dev.hfw.HfwViewModel
import dev.hfw.R
import dev.hfw.SETUP_DEMO
import dev.hfw.SetupChoices
import dev.hfw.app.Syncer
import dev.hfw.data.AppIcon
import dev.hfw.data.AppIcons
import dev.hfw.data.Caps
import dev.hfw.data.IconHealth
import dev.hfw.data.IconMark
import dev.hfw.data.ThemeMode
import dev.hfw.state.HideCategory
import dev.hfw.state.StateData
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Step { INTRO, CHECK, LOOK, HIDE }

// The wizard keeps the look of the logo whatever theme is chosen: its opal gradient (pink, purple, blue) marks selections,
// buttons and the background. Light or dark and the surfaces still follow the theme.
private val BrandPink = Color(AppIcons.OPAL[0])
private val BrandPurple = Color(AppIcons.OPAL[1])
private val BrandBlue = Color(AppIcons.OPAL[2])
private val BrandBrush = Brush.linearGradient(listOf(BrandBlue, BrandPurple, BrandPink))

/** True when the person asked the system for less motion: every animation in the wizard is then skipped. */
private val LocalWizardReduce = compositionLocalOf { false }

/**
 * First-run setup: an intro, the look (theme, icon), what to hide, and a closing screen. A quick check of the module
 * only joins in when something is wrong. One decision per page; nothing is required and "Skip setup" leaves everything
 * at its defaults. Hiding choices, the network switch and the launcher icon are applied together at the end, after a
 * short closing animation; the theme is applied live so the wizard shows what it does. Only the intro and the closing
 * screen use the handwritten title. Pages slide sideways over one shared background.
 */
@Composable
fun SetupWizard(vm: HfwViewModel) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    // Decided once when the intro is left, so the page list does not shift while the wizard is used.
    var checkNeeded by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var netAnswer by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var welcomePlayed by rememberSaveable { mutableStateOf(false) }
    var closing by rememberSaveable { mutableStateOf(false) }
    val steps = Step.entries.filter {
        when (it) {
            Step.CHECK -> checkNeeded == true
            Step.HIDE -> Caps.hide
            else -> true
        }
    }
    // In demo mode every page starts from what a fresh install has, not from the current settings.
    val baseIcon = if (SETUP_DEMO) AppIcons.default else vm.appIcon
    val network = netAnswer ?: (!SETUP_DEMO && vm.networkAccess)
    var hideModules by rememberSaveable { mutableStateOf(if (SETUP_DEMO) StateData().autoHide else vm.autoHideModules) }
    var hideClones by rememberSaveable { mutableStateOf(if (SETUP_DEMO) StateData().autoHideClone else vm.autoHideClones) }
    var categories by rememberSaveable { mutableIntStateOf(if (SETUP_DEMO) 0 else vm.autoHideCategories and HideCategory.CATEGORIES) }
    var hideSelf by rememberSaveable { mutableStateOf(false) }
    var bgId by rememberSaveable { mutableStateOf(baseIcon.background.id) }
    var markName by rememberSaveable { mutableStateOf(baseIcon.mark.name) }
    val reduce = vm.reduceMotion
    val last = steps.lastIndex
    val safeIndex = index.coerceIn(0, last)

    fun needsCheck(): Boolean {
        val ownUser = android.os.Process.myUid() / 100_000
        return vm.link != Syncer.Link.ONLINE || (Caps.legacyIconHooks && !vm.legacyLauncherActive(ownUser))
    }
    fun go(to: Int) {
        if (safeIndex == 0) {
            welcomePlayed = true
            if (checkNeeded == null) checkNeeded = needsCheck()
        }
        index = to.coerceAtLeast(0)
    }
    BackHandler(enabled = safeIndex > 0 && !closing) { go(safeIndex - 1) }
    BackHandler(enabled = closing) { }

    fun pickedIcon() = AppIcons.of(AppIcons.backgrounds.first { it.id == bgId }, IconMark.valueOf(markName))

    fun choices() = SetupChoices(
        network = network,
        hideModules = hideModules,
        hideClones = hideClones,
        categories = categories,
        hideSelf = hideSelf,
        icon = pickedIcon().takeIf { it.id != baseIcon.id },
    )

    CompositionLocalProvider(LocalWizardReduce provides reduce) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                WizardBackground()
                if (closing) {
                    val picked = pickedIcon()
                    val hidden = if (Caps.hide) vm.previewHideCount(hideModules, hideClones, categories) else 0
                    ClosingScreen(icon = picked, hiddenCount = hidden) { vm.completeSetup(choices()) }
                } else {
                    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                        if (SETUP_DEMO) {
                            Text(
                                stringResource(R.string.wiz_demo_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                // Dots for the pages after the intro.
                                if (safeIndex > 0) StepDots(count = last, current = safeIndex - 1)
                            }
                            TextButton(
                                onClick = { vm.skipSetup() },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                            ) { Text(stringResource(R.string.wiz_skip)) }
                        }
                        AnimatedContent(
                            targetState = safeIndex,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            transitionSpec = {
                                if (reduce) {
                                    fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                                } else {
                                    // A whole page slides: forward the next one comes in from the right, back from the left.
                                    val dir = if (targetState > initialState) 1 else -1
                                    slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { it * dir } togetherWith
                                        slideOutHorizontally(tween(340, easing = FastOutSlowInEasing)) { -it * dir }
                                }
                            },
                            label = "wizard-page",
                        ) { i ->
                            when (steps.getOrElse(i) { Step.LOOK }) {
                                Step.INTRO -> IntroPage(animate = !welcomePlayed && !reduce) { go(i + 1) }
                                Step.CHECK -> CheckPage(vm) { go(i + 1) }
                                Step.LOOK -> LookPage(
                                    vm = vm,
                                    baseIconId = baseIcon.id,
                                    bgId = bgId,
                                    markName = markName,
                                    onBackground = { bgId = it },
                                    onMark = { markName = it },
                                    primary = stringResource(if (i == last) R.string.wiz_finish else R.string.wiz_next),
                                    onPrimary = { if (i == last) closing = true else go(i + 1) },
                                )
                                Step.HIDE -> HidePage(
                                    vm = vm,
                                    network = network,
                                    modules = hideModules,
                                    clones = hideClones,
                                    categories = categories,
                                    hideSelf = hideSelf,
                                    onNetwork = { netAnswer = it },
                                    onModules = { hideModules = it },
                                    onClones = { hideClones = it },
                                    onCategories = { categories = it },
                                    onHideSelf = { hideSelf = it },
                                    onFinish = { closing = true },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A few soft blobs in the logo colours that drift slowly behind every page; still when motion is reduced. */
@Composable
private fun WizardBackground() {
    val reduce = LocalWizardReduce.current
    val transition = rememberInfiniteTransition(label = "wizard-background")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Reverse),
        label = "wizard-drift",
    )
    val p = if (reduce) 0.5f else drift
    val alpha = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) 0.22f else 0.16f
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        fun blob(color: Color, cx: Float, cy: Float, radius: Float) {
            val center = Offset(cx, cy)
            drawCircle(
                brush = Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center = center, radius = radius),
                radius = radius,
                center = center,
            )
        }
        blob(BrandBlue, w * (0.85f - 0.15f * p), h * (0.12f + 0.06f * p), w * 0.75f)
        blob(BrandPurple, w * (0.10f + 0.12f * p), h * (0.55f - 0.10f * p), w * 0.70f)
        blob(BrandPink, w * (0.75f - 0.20f * p), h * (0.92f - 0.07f * p), w * 0.80f)
    }
}

/** Progress as dots: the current one stretches into a small bar. */
@Composable
private fun StepDots(count: Int, current: Int) {
    val idle = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val on = i == current
            val width by animateDpAsState(if (on) 22.dp else 8.dp, tween(250), label = "dot-width")
            Box(
                Modifier.height(8.dp).width(width).clip(CircleShape).then(
                    if (on) Modifier.background(BrandBrush) else Modifier.background(idle),
                ),
            )
        }
    }
}

/** The one button of a page: a small pill in the logo gradient. */
@Composable
private fun BrandButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Color.Transparent,
        contentColor = Color.White,
        modifier = modifier.widthIn(min = 180.dp),
    ) {
        Box(Modifier.background(BrandBrush).padding(horizontal = 32.dp, vertical = 13.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The HFW lettering of the launcher icon on its own, in the opal gradient, without the round background. */
@Composable
private fun HfwGlyphLogo(widthDp: Int) {
    val glyph = remember { PathParser().parsePathString(HfwGlyph.PATH).toPath() }
    val k = widthDp / 72f
    Canvas(Modifier.size(widthDp.dp, (40f * k).dp)) {
        val unit = size.width / 72f
        withTransform({
            // The lettering sits around the middle (54, 54) of the 72 unit window that starts at (18, 18).
            translate(0f, size.height / 2f - 36f * unit)
            scale(unit, unit, Offset.Zero)
            translate(-18f, -18f)
        }) {
            val brush = Brush.linearGradient(
                colors = AppIcons.OPAL.map { Color(it) },
                start = Offset(24f, 64f),
                end = Offset(84f, 43f),
            )
            drawPath(glyph, brush, style = Fill)
        }
    }
}

/** Title, one line of explanation, the page's content and one small button at the bottom. */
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
            Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp), contentAlignment = Alignment.Center) {
                BrandButton(primary, onPrimary)
            }
        }
    }
}
/**
 * Lets [content] open downwards one after another: the height grows from the top edge while it fades in. [index] sets
 * the order, [baseDelayMs] holds the whole group back (a page waits for its slide, the intro for its handwriting).
 */
@Composable
private fun Reveal(index: Int, baseDelayMs: Long = 260, enabled: Boolean = true, content: @Composable () -> Unit) {
    val animated = enabled && !LocalWizardReduce.current
    var shown by remember { mutableStateOf(!animated) }
    LaunchedEffect(Unit) {
        if (!shown) {
            delay(baseDelayMs + index * 70L)
            shown = true
        }
    }
    AnimatedVisibility(
        visible = shown,
        enter = expandVertically(tween(300), expandFrom = Alignment.Top) + fadeIn(tween(260)),
        exit = ExitTransition.None,
    ) { content() }
}
// ---------------------------------------------------------------------------------------------------------------
// Handwriting

private class HandGlyphs(
    val path: android.graphics.Path,
    val lengths: FloatArray,
    val total: Float,
    val widthPx: Float,
    val heightPx: Float,
)

/**
 * The handwriting face: Sacramento (SIL Open Font License, shipped in assets/fonts together with its licence text).
 * If the file is missing the system "cursive" face is used instead, so the wizard still works.
 */
private fun handwritingTypeface(ctx: android.content.Context): android.graphics.Typeface =
    runCatching { android.graphics.Typeface.createFromAsset(ctx.assets, "fonts/Sacramento-Regular.ttf") }.getOrNull()
        ?: android.graphics.Typeface.create("cursive", android.graphics.Typeface.NORMAL)

/** Glyph outlines of [text] in [face], shrunk to fit [maxPx]; the contour lengths drive the pen. */
private fun buildGlyphs(text: String, face: android.graphics.Typeface, maxPx: Float, sizePx: Float, padPx: Float): HandGlyphs {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.typeface = face
    paint.textSize = sizePx
    val room = (maxPx - 2 * padPx).coerceAtLeast(1f)
    var width = paint.measureText(text)
    if (width > room && width > 0f) {
        paint.textSize = sizePx * room / width
        width = paint.measureText(text)
    }
    val fm = paint.fontMetrics
    val path = android.graphics.Path()
    paint.getTextPath(text, 0, text.length, padPx, padPx - fm.ascent, path)
    val measure = android.graphics.PathMeasure(path, false)
    val lengths = ArrayList<Float>()
    do {
        lengths.add(measure.length)
    } while (measure.nextContour())
    return HandGlyphs(path, lengths.toFloatArray(), lengths.sum(), width + 2 * padPx, fm.descent - fm.ascent + 2 * padPx)
}

/**
 * A title that writes itself: the outlines are traced contour by contour like a pen, then the letters fill in.
 * Scripts the cursive face cannot draw fall back to plain text. With [animate] false it appears finished.
 */
@Composable
private fun HandwrittenTitle(
    text: String,
    animate: Boolean,
    modifier: Modifier = Modifier,
    size: TextUnit = 64.sp,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    if (!text.all { it.code < 0x250 || !it.isLetter() }) {
        Text(
            text,
            modifier = modifier.fillMaxWidth(),
            style = MaterialTheme.typography.headlineLarge,
            color = color,
            fontFamily = FontFamily.Cursive,
            textAlign = TextAlign.Center,
        )
        return
    }
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val maxPx = with(density) { maxWidth.toPx() }
        val sizePx = with(density) { size.toPx() }
        val strokePx = with(density) { 1.5f.dp.toPx() }
        val ctx = LocalContext.current
        val face = remember { handwritingTypeface(ctx) }
        val glyphs = remember(text, face, maxPx, sizePx) { buildGlyphs(text, face, maxPx, sizePx, strokePx * 2) }
        val progress = remember { Animatable(if (animate) 0f else 1f) }
        LaunchedEffect(Unit) {
            if (progress.value < 1f) progress.animateTo(1f, tween(1300, easing = LinearEasing))
        }
        val fillPaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
        val strokePaint = remember(strokePx) {
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = strokePx
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
            }
        }
        val width = with(density) { glyphs.widthPx.toDp() }
        val height = with(density) { glyphs.heightPx.toDp() }
        Canvas(Modifier.size(width, height).semantics { contentDescription = text }) {
            val p = progress.value
            val tracePart = (p / 0.75f).coerceIn(0f, 1f)
            val fillAlpha = ((p - 0.6f) / 0.4f).coerceIn(0f, 1f)
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                if (fillAlpha > 0f) {
                    fillPaint.color = color.copy(alpha = fillAlpha).toArgb()
                    native.drawPath(glyphs.path, fillPaint)
                }
                if (fillAlpha < 1f) {
                    strokePaint.color = color.copy(alpha = 1f - fillAlpha).toArgb()
                    var remaining = glyphs.total * tracePart
                    val measure = android.graphics.PathMeasure(glyphs.path, false)
                    val segment = android.graphics.Path()
                    var i = 0
                    do {
                        if (remaining <= 0f || i >= glyphs.lengths.size) break
                        val length = glyphs.lengths[i]
                        segment.reset()
                        measure.getSegment(0f, min(length, remaining), segment, true)
                        native.drawPath(segment, strokePaint)
                        remaining -= length
                        i++
                    } while (measure.nextContour())
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Pages

/** The opening: the lettering pops in, "Welcome" writes itself, then the question and the button open below it. */
@Composable
private fun IntroPage(animate: Boolean, onStart: () -> Unit) {
    val scale = remember { Animatable(if (animate) 0.7f else 1f) }
    LaunchedEffect(Unit) {
        if (scale.value < 1f) scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }
    // Everything after the title waits for the handwriting.
    val wait = if (animate) 1100L else 0L
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }) { HfwGlyphLogo(widthDp = 260) }
            Spacer(Modifier.height(4.dp))
            HandwrittenTitle(stringResource(R.string.wiz_welcome_title), animate)
            Reveal(0, wait, animate) {
                Text(
                    stringResource(R.string.wiz_tagline),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        }
        Reveal(1, wait, animate) {
            Box(Modifier.fillMaxWidth().padding(bottom = 56.dp), contentAlignment = Alignment.Center) {
                BrandButton(stringResource(R.string.wiz_ready), onStart)
            }
        }
    }
}
/** Is the module connected, and can icons be drawn? A problem opens its row and says what to do. */
@Composable
private fun CheckPage(vm: HfwViewModel, onNext: () -> Unit) {
    val ownUser = android.os.Process.myUid() / 100_000
    Page(
        title = stringResource(R.string.wiz_check_title),
        subtitle = stringResource(R.string.wiz_check_sub),
        primary = stringResource(R.string.wiz_next),
        onPrimary = onNext,
    ) {
        Reveal(0) {
            when (vm.link) {
                Syncer.Link.ONLINE -> CheckRow(true, stringResource(R.string.wiz_status_ok), null)
                Syncer.Link.UNKNOWN -> CheckRow(null, stringResource(R.string.wiz_status_checking), null)
                else -> CheckRow(false, stringResource(R.string.wiz_status_off_title)) {
                    Text(stringResource(R.string.wiz_status_off), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Reveal(1) {
            if (Caps.legacyIconHooks) {
                // Android 8-13: the launcher and Settings draw the icons, so they must be in the module's scope.
                val reporting = vm.legacyLauncherActive(ownUser)
                CheckRow(
                    if (reporting) true else null,
                    stringResource(if (reporting) R.string.wiz_icons_launcher_ok else R.string.wiz_icons_launcher_wait),
                ) {
                    val launchers = stringArrayResource(R.array.xposed_scope).filter { it != "system" && it != "com.android.settings" }
                    Text(stringResource(R.string.wiz_icons_legacy_head), style = MaterialTheme.typography.bodyMedium)
                    InfoCard(stringResource(R.string.wiz_icons_launcher), launchers.joinToString("\n"))
                    InfoCard(stringResource(R.string.wiz_icons_settings), "com.android.settings")
                    Text(stringResource(R.string.wiz_icons_third), style = MaterialTheme.typography.bodySmall)
                }
            } else {
                val working = vm.iconHealth == IconHealth.WORKING
                CheckRow(
                    if (working) true else null,
                    stringResource(if (working) R.string.wiz_icons_modern_ok else R.string.wiz_icons_modern_wait),
                ) {
                    Text(stringResource(R.string.wiz_icons_modern), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

private class CategoryTile(val bit: Int, val label: Int, val icon: ImageVector)

private val CATEGORY_TILES = listOf(
    CategoryTile(HideCategory.GAME, R.string.cat_games, Icons.Rounded.SportsEsports),
    CategoryTile(HideCategory.SOCIAL, R.string.cat_social, Icons.Rounded.Forum),
    CategoryTile(HideCategory.PRODUCTIVITY, R.string.cat_productivity, Icons.Rounded.Work),
    CategoryTile(HideCategory.AUDIO, R.string.cat_audio, Icons.Rounded.MusicNote),
    CategoryTile(HideCategory.VIDEO, R.string.cat_video, Icons.Rounded.Movie),
    CategoryTile(HideCategory.IMAGE, R.string.cat_images, Icons.Rounded.Image),
    CategoryTile(HideCategory.MAPS, R.string.cat_maps, Icons.Rounded.Map),
    CategoryTile(HideCategory.NEWS, R.string.cat_news, Icons.Rounded.Newspaper),
)

@Composable
private fun plural(id: Int, n: Int): String = LocalContext.current.resources.getQuantityString(id, n, n)

@Composable
private fun HidePage(
    vm: HfwViewModel,
    network: Boolean,
    modules: Boolean,
    clones: Boolean,
    categories: Int,
    hideSelf: Boolean,
    onNetwork: (Boolean) -> Unit,
    onModules: (Boolean) -> Unit,
    onClones: (Boolean) -> Unit,
    onCategories: (Int) -> Unit,
    onHideSelf: (Boolean) -> Unit,
    onFinish: () -> Unit,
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
    val total = remember(modules, clones, categories, tick) { vm.previewHideCount(modules, clones, categories) }
    val shownTotal by animateIntAsState(total, tween(450), label = "hide-total")
    // How many apps each tile would hide on its own, so the person sees what a tap is worth.
    val moduleCount = remember(tick) { vm.previewHideCount(true, false, 0) }
    val cloneCount = remember(tick) { vm.previewHideCount(false, true, 0) }
    val categoryCounts = remember(tick) { CATEGORY_TILES.map { vm.previewHideCount(false, false, it.bit) } }
    fun tap(block: () -> Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        block()
    }
    Page(
        title = stringResource(R.string.wiz_hide_title),
        subtitle = stringResource(R.string.wiz_hide_sub),
        primary = stringResource(R.string.wiz_finish),
        onPrimary = onFinish,
    ) {
        Reveal(0) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    shownTotal.toString(),
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                    color = BrandBlue,
                )
                Text(
                    LocalContext.current.resources.getQuantityString(R.plurals.wiz_hide_label, total),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(if (network) R.string.wiz_hide_approx_net else R.string.wiz_hide_approx),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Reveal(1) {
            HideTile(
                icon = Icons.Rounded.Extension,
                label = stringResource(R.string.set_auto_modules),
                sub = plural(R.plurals.wiz_apps, moduleCount),
                selected = modules,
                compact = false,
                modifier = Modifier.fillMaxWidth().alpha(if (moduleCount == 0) 0.6f else 1f),
            ) { tap { onModules(!modules) } }
        }
        Reveal(2) {
            HideTile(
                icon = Icons.Rounded.ContentCopy,
                label = stringResource(R.string.set_auto_clones),
                sub = plural(R.plurals.wiz_apps, cloneCount),
                selected = clones,
                compact = false,
                modifier = Modifier.fillMaxWidth().alpha(if (cloneCount == 0) 0.6f else 1f),
            ) { tap { onClones(!clones) } }
        }
        Reveal(3) {
            CompactSwitchRow(
                stringResource(R.string.wiz_net_switch),
                stringResource(R.string.wiz_net_switch_sub),
                network,
                onNetwork,
            )
        }
        CATEGORY_TILES.withIndex().chunked(2).forEachIndexed { row, pair ->
            Reveal(4 + row) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { (i, tile) ->
                        HideTile(
                            icon = tile.icon,
                            label = stringResource(tile.label),
                            sub = plural(R.plurals.wiz_apps, categoryCounts[i]),
                            selected = (categories and tile.bit) != 0,
                            compact = true,
                            modifier = Modifier.weight(1f).fillMaxHeight().alpha(if (categoryCounts[i] == 0) 0.6f else 1f),
                        ) { tap { onCategories(categories xor tile.bit) } }
                    }
                }
            }
        }
        if (Caps.hide) {
            Reveal(8) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HideTile(
                        icon = Icons.Rounded.VisibilityOff,
                        label = stringResource(R.string.wiz_hide_self),
                        sub = stringResource(R.string.wiz_hide_self_sub),
                        selected = hideSelf,
                        compact = false,
                        modifier = Modifier.fillMaxWidth(),
                    ) { tap { onHideSelf(!hideSelf) } }
                    Text(
                        stringResource(R.string.wiz_hide_self_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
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
    primary: String,
    onPrimary: () -> Unit,
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val bg = AppIcons.backgrounds.first { it.id == bgId }
    val mark = IconMark.valueOf(markName)
    val picked = AppIcons.of(bg, mark)
    var showCustom by remember { mutableStateOf(false) }
    // The palettes only matter while the system colours are off (always the case before Android 12).
    val palettesInUse = android.os.Build.VERSION.SDK_INT < 31 || !vm.shownDynamicColor
    val dark = when (vm.shownThemeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    Page(
        title = stringResource(R.string.wiz_look_title),
        subtitle = stringResource(R.string.wiz_look_sub),
        primary = primary,
        onPrimary = onPrimary,
    ) {
        Reveal(0) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            Reveal(1) {
                SwitchCard(
                    stringResource(R.string.set_dynamic),
                    stringResource(R.string.set_dynamic_sub),
                    vm.shownDynamicColor,
                ) { vm.chooseSetupDynamic(it) }
            }
        }
        Reveal(2) {
            AnimatedVisibility(
                visible = palettesInUse,
                enter = expandVertically(tween(300), expandFrom = Alignment.Top) + fadeIn(tween(250)),
                exit = shrinkVertically(tween(250)) + fadeOut(tween(150)),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.set_palette), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Palettes.list.forEachIndexed { i, p ->
                            Swatch(Palettes.swatch(p), vm.shownPalette == i, true, stringResource(p.nameRes)) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vm.chooseSetupPalette(i)
                            }
                        }
                        Swatch(
                            color = Palettes.swatch(Palettes.fromColor(vm.shownCustomColor)),
                            selected = vm.shownPalette == Palettes.CUSTOM,
                            enabled = true,
                            description = stringResource(R.string.set_palette_custom),
                            icon = Icons.Rounded.Edit,
                        ) { showCustom = true }
                    }
                }
            }
        }
        Reveal(3) {
            AnimatedVisibility(
                visible = dark,
                enter = expandVertically(tween(300), expandFrom = Alignment.Top) + fadeIn(tween(250)),
                exit = shrinkVertically(tween(250)) + fadeOut(tween(150)),
            ) {
                SwitchCard(stringResource(R.string.set_amoled), stringResource(R.string.set_amoled_sub), vm.shownAmoled) {
                    vm.chooseSetupAmoled(it)
                }
            }
        }
        Reveal(4) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HfwIconPreview(bg.color, mark, 112)
                Text(
                    picked.name(ctx),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Reveal(5) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
                items(AppIcons.backgrounds, key = { it.id }) { b ->
                    val on = b.id == bgId
                    val name = stringResource(b.nameRes)
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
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
        }
        Reveal(6) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    }
    if (showCustom) {
        ThemeColorSheet(
            initial = vm.shownCustomColor,
            onDismiss = { showCustom = false },
            onApply = { vm.chooseSetupCustom(it); showCustom = false },
        )
    }
}

/**
 * The mirror of the intro: the chosen icon pops in, "all set" writes itself, a one-line summary fades in, then the
 * choices are applied (the icon switch restarts the app, so it must not cut the animation short).
 */
@Composable
private fun ClosingScreen(icon: AppIcon, hiddenCount: Int, onDone: () -> Unit) {
    val reduce = LocalWizardReduce.current
    val scale = remember { Animatable(if (reduce) 1f else 0.4f) }
    var showSummary by remember { mutableStateOf(reduce) }
    LaunchedEffect(Unit) {
        if (reduce) {
            onDone()
            return@LaunchedEffect
        }
        launch { scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) }
        delay(1500)
        showSummary = true
        delay(1000)
        onDone()
    }
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }) { HfwIconPreview(icon.bg, icon.mark, 120) }
        Spacer(Modifier.height(20.dp))
        HandwrittenTitle(stringResource(R.string.wiz_closing_title), animate = !reduce)
        AnimatedVisibility(
            visible = showSummary && hiddenCount > 0,
            enter = expandVertically(tween(300), expandFrom = Alignment.Top) + fadeIn(tween(300)),
        ) {
            Text(
                plural(R.plurals.wiz_closing_summary, hiddenCount),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}
// ---------------------------------------------------------------------------------------------------------------
// Pieces

/**
 * The fill of a selectable box: the surface colour, with a light wash of the brand blue when selected. Text keeps its
 * normal colours on it, so it stays readable in every theme; the gradient border and the check badge carry the "selected"
 * sign. Unselected boxes have no outline.
 */
@Composable
private fun selectableFill(selected: Boolean): Color {
    val scheme = MaterialTheme.colorScheme
    val target = if (selected) BrandBlue.copy(alpha = 0.12f).compositeOver(scheme.surfaceContainerHigh) else scheme.surfaceContainerHigh
    val fill by animateColorAsState(target, label = "selectable-fill")
    return fill
}
/**
 * A hide choice as a box: icon, name and what it would hide. [compact] stacks it for the two-column grid, otherwise it
 * is one wide row. The chosen box gets a gradient border and a filled check badge.
 */
@Composable
private fun HideTile(
    icon: ImageVector,
    label: String,
    sub: String,
    selected: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val container = selectableFill(selected)
    val scale by animateFloatAsState(if (selected) 1.02f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "tile-scale")
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = container,
        contentColor = scheme.onSurface,
        border = if (selected) BorderStroke(2.dp, BrandBrush) else null,
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale }.semantics { this.selected = selected },
    ) {
        val badge: @Composable () -> Unit = {
            Box(
                Modifier.size(44.dp).clip(CircleShape).then(
                    if (selected) Modifier.background(BrandBrush) else Modifier.background(scheme.surfaceContainerHighest),
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (selected) Icons.Rounded.Check else icon,
                    contentDescription = null,
                    tint = if (selected) Color.White else scheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        if (compact) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                badge()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        } else {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                badge()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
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
        contentColor = scheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Text(body, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = null, colors = brandSwitchColors())
        }
    }
}

@Composable
private fun brandSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = BrandBlue,
    checkedBorderColor = BrandBlue,
)

/** A slim switch line without a card, for small settings that sit between bigger choices. */
@Composable
private fun CompactSwitchRow(title: String, caption: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onChange(!checked) }.padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, colors = brandSwitchColors())
    }
}
@Composable
private fun Pill(modifier: Modifier, selected: Boolean, label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = selectableFill(selected),
        contentColor = scheme.onSurface,
        border = if (selected) BorderStroke(2.dp, BrandBrush) else null,
        modifier = modifier.semantics { this.selected = selected },
    ) {
        Box(Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
}
@Composable
private fun InfoCard(title: String, body: String) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * One check on the welcome page. true = fine (stays closed, tap to read the details), false = a problem, null = still
 * waiting; the last two open by themselves and show [detail], which says what to do.
 */
@Composable
private fun CheckRow(state: Boolean?, title: String, detail: (@Composable ColumnScope.() -> Unit)?) {
    var userOpen by rememberSaveable { mutableStateOf(false) }
    val open = detail != null && (state != true || userOpen)
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (state) {
        true -> BrandBlue.copy(alpha = 0.12f).compositeOver(scheme.surfaceContainerHigh) to scheme.onSurface
        false -> scheme.errorContainer to scheme.onErrorContainer
        null -> scheme.surfaceContainerHigh to scheme.onSurfaceVariant
    }
    Surface(
        onClick = { if (detail != null && state == true) userOpen = !userOpen },
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    when (state) {
                        true -> Icons.Rounded.Check
                        false -> Icons.Rounded.Close
                        null -> Icons.Rounded.Info
                    },
                    contentDescription = null,
                    tint = if (state == true) BrandBlue else content,
                )
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            }
            if (open && detail != null) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = detail)
            }
        }
    }
}
