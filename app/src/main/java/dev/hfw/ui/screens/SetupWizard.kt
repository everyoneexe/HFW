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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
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
import androidx.compose.material.icons.rounded.Public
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

private enum class Step { INTRO, LOOK, STATUS, NET, HIDE }


/** True when the person asked the system for less motion: every animation in the wizard is then skipped. */
private val LocalWizardReduce = compositionLocalOf { false }

/**
 * First-run setup: an intro, the module status, the internet question, what to hide, and the look; then a closing
 * screen. One decision per page; nothing is required and "Skip setup" leaves everything at its defaults. Hiding
 * choices, the network answer and the launcher icon are applied together at the end, after a short closing animation;
 * the theme is applied live. Plain Material components in the app's own theme; only the intro and the closing screen use
 * the handwritten title. Pages slide sideways.
 */
@Composable
fun SetupWizard(vm: HfwViewModel) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var netAnswer by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var advancing by remember { mutableStateOf(false) }
    var welcomePlayed by rememberSaveable { mutableStateOf(false) }
    var closing by rememberSaveable { mutableStateOf(false) }
    val steps = Step.entries.filter { it != Step.HIDE || Caps.hide }
    // In demo mode every page starts from what a fresh install has, not from the current settings.
    val baseIcon = if (SETUP_DEMO) AppIcons.default else vm.appIcon
    val network = netAnswer ?: (!SETUP_DEMO && vm.networkAccess)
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
        if (safeIndex == 0) welcomePlayed = true
        index = to.coerceAtLeast(0)
    }
    // Every page ends the same way: on the last one the wizard closes, otherwise it moves on.
    fun next(from: Int) {
        if (from >= last) closing = true else go(from + 1)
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
                // The opening and the closing screen are mostly empty: two soft shapes fill them. Gone on every other page.
                WizardBackdrop(visible = closing || steps.getOrElse(safeIndex) { Step.LOOK } == Step.INTRO)
                if (closing) {
                    val picked = pickedIcon()
                    val hidden = if (Caps.hide) vm.previewHideCount(hideModules, hideClones, categories) else 0
                    ClosingScreen(icon = picked, hiddenCount = hidden) { vm.completeSetup(choices()) }
                } else {
                    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                        Row(
                            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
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
                                Step.INTRO -> IntroPage(animate = !welcomePlayed && !reduce) { next(i) }
                                Step.STATUS -> StatusPage(vm, primary = stringResource(if (i == last) R.string.wiz_finish else R.string.wiz_next)) { next(i) }
                                Step.NET -> NetworkPage(
                                    answer = netAnswer,
                                    onAnswer = { yes ->
                                        if (!advancing) {
                                            netAnswer = yes
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            advancing = true
                                            scope.launch {
                                                delay(if (reduce) 0 else 240)
                                                advancing = false
                                                next(i)
                                            }
                                        }
                                    },
                                )
                                Step.HIDE -> HidePage(
                                    vm = vm,
                                    network = network,
                                    modules = hideModules,
                                    clones = hideClones,
                                    categories = categories,
                                    hideSelf = hideSelf,
                                    onModules = { hideModules = it },
                                    onClones = { hideClones = it },
                                    onCategories = { categories = it },
                                    onHideSelf = { hideSelf = it },
                                    primary = stringResource(if (i == last) R.string.wiz_finish else R.string.wiz_next),
                                    onNext = { next(i) },
                                )
                                Step.LOOK -> LookPage(
                                    vm = vm,
                                    baseIconId = baseIcon.id,
                                    bgId = bgId,
                                    markName = markName,
                                    onBackground = { bgId = it },
                                    onMark = { markName = it },
                                    primary = stringResource(if (i == last) R.string.wiz_finish else R.string.wiz_next),
                                    onPrimary = { next(i) },
                                )
                            }
                        }
                    }
                }
            }
        }
    
    }
}

/**
 * Two large Material Expressive shapes in container colours, half off the screen, behind the intro and the closing
 * screen. Static; they fade out when the first page is left. Skipped on a pure black (AMOLED) background, where a tint
 * would only be noise.
 */
@Composable
private fun WizardBackdrop(visible: Boolean) {
    val scheme = MaterialTheme.colorScheme
    if (scheme.background.luminance() < 0.01f) return
    val reduce = LocalWizardReduce.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(if (reduce) 1 else 300)),
        exit = fadeOut(tween(if (reduce) 1 else 300)),
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 90.dp, y = (-70).dp)
                    .size(280.dp)
                    .graphicsLayer { rotationZ = 12f }
                    .background(scheme.primaryContainer.copy(alpha = 0.45f), MaterialShapes.Cookie9Sided.toShape()),
            )
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-80).dp, y = 90.dp)
                    .size(240.dp)
                    .graphicsLayer { rotationZ = -10f }
                    .background(scheme.tertiaryContainer.copy(alpha = 0.4f), MaterialShapes.Clover4Leaf.toShape()),
            )
        }
    }
}

/** Progress as dots: the current one stretches into a small bar. */
@Composable
private fun StepDots(count: Int, current: Int) {
    val idle = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
    val active = MaterialTheme.colorScheme.primary
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val on = i == current
            val width by animateDpAsState(if (on) 22.dp else 8.dp, tween(250), label = "dot-width")
            Box(
                Modifier.height(8.dp).width(width).clip(CircleShape).then(
                    if (on) Modifier.background(active) else Modifier.background(idle),
                ),
            )
        }
    }
}

/** The one button of a page: a small standard filled button. */
@Composable
private fun WizardButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.widthIn(min = 150.dp).height(44.dp),
        contentPadding = PaddingValues(horizontal = 28.dp),
    ) { Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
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
                WizardButton(primary, onPrimary)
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

private class HandLetter(val path: android.graphics.Path, val left: Float, val right: Float)

private class HandGlyphs(val letters: List<HandLetter>, val widthPx: Float, val heightPx: Float)

/**
 * The handwriting face: Sacramento (SIL Open Font License, shipped in assets/fonts together with its licence text).
 * If the file is missing the system "cursive" face is used instead, so the wizard still works.
 */
private fun handwritingTypeface(ctx: android.content.Context): android.graphics.Typeface =
    runCatching { android.graphics.Typeface.createFromAsset(ctx.assets, "fonts/Sacramento-Regular.ttf") }.getOrNull()
        ?: android.graphics.Typeface.create("cursive", android.graphics.Typeface.NORMAL)

/** Every letter of [text] as its own filled path in [face], shrunk to fit [maxPx], with the span of its ink. */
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
    val baseline = padPx - fm.ascent
    val bounds = android.graphics.RectF()
    val letters = ArrayList<HandLetter>()
    for (i in text.indices) {
        val path = android.graphics.Path()
        paint.getTextPath(text, i, i + 1, padPx + paint.measureText(text, 0, i), baseline, path)
        path.computeBounds(bounds, true)
        letters.add(HandLetter(path, if (path.isEmpty) 0f else bounds.left, if (path.isEmpty) 0f else bounds.right))
    }
    return HandGlyphs(letters, width + 2 * padPx, fm.descent - fm.ascent + 2 * padPx)
}
/**
 * A title that writes itself: the letters appear already filled in, one after another, each opening from left to right
 * like a pen pass (neighbouring letters overlap a little so the writing flows). Scripts the cursive face cannot draw
 * fall back to plain text. With [animate] false it appears finished.
 */
@Composable
private fun HandwrittenTitle(
    text: String,
    animate: Boolean,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 44.sp,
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
        val sizePx = with(density) { fontSize.toPx() }
        val padPx = with(density) { 4.dp.toPx() }
        val ctx = LocalContext.current
        val face = remember { handwritingTypeface(ctx) }
        val glyphs = remember(text, face, maxPx, sizePx) { buildGlyphs(text, face, maxPx, sizePx, padPx) }
        val progress = remember { Animatable(if (animate) 0f else 1f) }
        LaunchedEffect(Unit) {
            if (progress.value < 1f) progress.animateTo(1f, tween(1100, easing = LinearEasing))
        }
        val fillPaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
        val width = with(density) { glyphs.widthPx.toDp() }
        val height = with(density) { glyphs.heightPx.toDp() }
        Canvas(Modifier.size(width, height).semantics { contentDescription = text }) {
            val overlap = 1.6f
            val t = progress.value * (glyphs.letters.size + overlap)
            fillPaint.color = color.toArgb()
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                glyphs.letters.forEachIndexed { i, letter ->
                    val q = ((t - i) / overlap).coerceIn(0f, 1f)
                    if (q > 0f && letter.right > letter.left) {
                        native.save()
                        native.clipRect(letter.left, 0f, letter.left + (letter.right - letter.left) * q, glyphs.heightPx)
                        fillPaint.alpha = (255 * min(1f, q * 3f)).toInt()
                        native.drawPath(letter.path, fillPaint)
                        native.restore()
                    }
                }
            }
        }
    }
}
// ---------------------------------------------------------------------------------------------------------------
// Pages

/**
 * The opening. Three slots of the same weight keep "Welcome" exactly in the middle: the lettering sits above it, the
 * question and the button right below it.
 */
@Composable
private fun IntroPage(animate: Boolean, onStart: () -> Unit) {
    val scale = remember { Animatable(if (animate) 0.7f else 1f) }
    LaunchedEffect(Unit) {
        if (scale.value < 1f) scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }
    // Everything after the title waits for the handwriting.
    val wait = if (animate) 1000L else 0L
    // The bar above the pages is 56dp high; the bottom padding puts the middle on the middle of the screen.
    Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = 20.dp), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }) { HfwGlyphLogo(widthDp = 150) }
        }
        HandwrittenTitle(stringResource(R.string.wiz_welcome_title), animate)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Reveal(0, wait, animate) {
                    Text(
                        stringResource(R.string.wiz_tagline),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
                Reveal(1, wait, animate) {
                    Box(Modifier.padding(top = 20.dp)) { WizardButton(stringResource(R.string.wiz_ready), onStart) }
                }
            }
        }
    }
}
/** What HFW sees on this phone: the module, hiding and icons, and the scope the icons need on Android 13 and below. */
@Composable
private fun StatusPage(vm: HfwViewModel, primary: String, onNext: () -> Unit) {
    val ownUser = android.os.Process.myUid() / 100_000
    // While the module is not answering, ask again every few seconds for a while.
    LaunchedEffect(Unit) {
        repeat(12) {
            if (vm.link == Syncer.Link.ONLINE) return@LaunchedEffect
            delay(2500)
            vm.requestSync()
        }
    }
    val device = android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + android.os.Build.MODEL
    Page(
        title = stringResource(R.string.wiz_status_title),
        subtitle = stringResource(R.string.wiz_status_sub),
        primary = primary,
        onPrimary = onNext,
    ) {
        Reveal(0) {
            Text(
                stringResource(R.string.wiz_status_device, device, android.os.Build.VERSION.RELEASE),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Reveal(1) {
            when (vm.link) {
                Syncer.Link.ONLINE -> StatusRow(Icons.Rounded.Extension, stringResource(R.string.wiz_status_ok), stringResource(R.string.wiz_status_ok_detail), true)
                Syncer.Link.UNKNOWN -> StatusRow(Icons.Rounded.Extension, stringResource(R.string.wiz_status_checking), null, null)
                else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusRow(Icons.Rounded.Extension, stringResource(R.string.wiz_status_off_title), stringResource(R.string.wiz_status_off), false)
                    TextButton(onClick = { vm.requestSync() }) { Text(stringResource(R.string.wiz_status_recheck)) }
                }
            }
        }
        Reveal(2) {
            if (Caps.hide) {
                StatusRow(Icons.Rounded.VisibilityOff, stringResource(R.string.wiz_status_hide_ok), stringResource(R.string.wiz_status_hide_ok_detail), true)
            } else {
                StatusRow(Icons.Rounded.VisibilityOff, stringResource(R.string.wiz_status_hide_no), stringResource(R.string.wiz_status_hide_no_detail), false)
            }
        }
        Reveal(3) {
            if (Caps.legacyIconHooks) {
                // Android 8-13: the launcher and Settings draw the icons, so they must be in the module's scope.
                val reporting = vm.legacyLauncherActive(ownUser)
                StatusRow(
                    Icons.Rounded.Image,
                    stringResource(if (reporting) R.string.wiz_icons_launcher_ok else R.string.wiz_icons_launcher_wait),
                    stringResource(if (reporting) R.string.wiz_status_icons_ok_detail else R.string.wiz_status_icons_legacy_detail),
                    if (reporting) true else null,
                )
            } else {
                val working = vm.iconHealth == IconHealth.WORKING
                StatusRow(
                    Icons.Rounded.Image,
                    stringResource(if (working) R.string.wiz_icons_modern_ok else R.string.wiz_icons_modern_wait),
                    stringResource(if (working) R.string.wiz_status_icons_ok_detail else R.string.wiz_icons_modern),
                    if (working) true else null,
                )
            }
        }
        if (Caps.legacyIconHooks) {
            Reveal(4) {
                val packages = stringArrayResource(R.array.xposed_scope).filter { it != "system" }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.wiz_status_scope), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        packages.forEach { pkg ->
                            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Text(
                                    pkg,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                    Text(stringResource(R.string.wiz_icons_third), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** One line of the status list: a tinted icon, what it is, one line about it and a small sign. true = fine, false = broken, null = waiting. */
@Composable
private fun StatusRow(icon: ImageVector, title: String, detail: String?, state: Boolean?) {
    val scheme = MaterialTheme.colorScheme
    val tint = when (state) {
        true -> scheme.primary
        false -> scheme.error
        null -> scheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(20.dp), color = scheme.surfaceContainerHigh, contentColor = scheme.onSurface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            Icon(
                when (state) {
                    true -> Icons.Rounded.Check
                    false -> Icons.Rounded.Close
                    null -> Icons.Rounded.Info
                },
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The internet question: small, with two plain answers. There is no default, the page moves on when one is chosen. */
@Composable
private fun NetworkPage(answer: Boolean?, onAnswer: (Boolean) -> Unit) {
    Page(
        title = stringResource(R.string.wiz_net_title),
        subtitle = stringResource(R.string.wiz_net_sub),
        primary = null,
        onPrimary = {},
    ) {
        Reveal(0) {
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(36.dp))
                }
            }
        }
        Reveal(1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pill(Modifier.weight(1f), answer == true, stringResource(R.string.wiz_net_yes)) { onAnswer(true) }
                Pill(Modifier.weight(1f), answer == false, stringResource(R.string.wiz_net_no)) { onAnswer(false) }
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
    onModules: (Boolean) -> Unit,
    onClones: (Boolean) -> Unit,
    onCategories: (Int) -> Unit,
    onHideSelf: (Boolean) -> Unit,
    primary: String,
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
        primary = primary,
        onPrimary = onNext,
    ) {
        Reveal(0) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    shownTotal.toString(),
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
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
        CATEGORY_TILES.withIndex().chunked(2).forEachIndexed { row, pair ->
            Reveal(3 + row) {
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
            Reveal(7) {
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
 * The fill of a selectable box: the surface colour, with a light wash of the theme colour when selected. Text keeps its
 * normal colours on it, so it stays readable in every theme; the solid border and the check badge carry the "selected"
 * sign. Unselected boxes have no outline.
 */
@Composable
private fun selectableFill(selected: Boolean): Color {
    val scheme = MaterialTheme.colorScheme
    val target = if (selected) scheme.primary.copy(alpha = 0.12f).compositeOver(scheme.surfaceContainerHigh) else scheme.surfaceContainerHigh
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
        border = if (selected) BorderStroke(2.dp, scheme.primary) else null,
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale }.semantics { this.selected = selected },
    ) {
        val badge: @Composable () -> Unit = {
            Box(
                Modifier.size(44.dp).clip(CircleShape).then(
                    if (selected) Modifier.background(scheme.primary) else Modifier.background(scheme.surfaceContainerHighest),
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (selected) Icons.Rounded.Check else icon,
                    contentDescription = null,
                    tint = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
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
            Switch(checked = checked, onCheckedChange = null)
        }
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
        border = if (selected) BorderStroke(2.dp, scheme.primary) else null,
        modifier = modifier.semantics { this.selected = selected },
    ) {
        Box(Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
}
