package dev.hfw.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import dev.hfw.ui.SplashHandoff
import dev.hfw.ui.components.ChoiceSegments
import dev.hfw.ui.components.ProtectedDialog
import dev.hfw.ui.components.RiskKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.GraphicsLayerScope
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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Step { INTRO, LOOK, STATUS, NET, HIDE }


/** True when the person asked the system for less motion: every animation in the wizard is then skipped. */
internal val LocalWizardReduce = compositionLocalOf { false }

/**
 * First-run setup: an intro, the module status, the internet question, what to hide, and the look; then a closing
 * screen. One decision per page; nothing is required and "Skip setup" leaves everything at its defaults. Hiding
 * choices, the network answer and the launcher icon are applied together at the end, after a short closing animation;
 * the theme is applied live. Plain Material components in the app's own theme; only the intro and the closing screen use
 * the handwritten title. Pages slide sideways.
 */
@Composable
fun SetupWizard(vm: HfwViewModel, handoff: SplashHandoff? = null) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var netAnswer by rememberSaveable { mutableStateOf<Boolean?>(if (!SETUP_DEMO && vm.setupReplay) vm.networkAccess else null) }
    var welcomePlayed by rememberSaveable { mutableStateOf(false) }
    var closing by rememberSaveable { mutableStateOf(false) }
    val steps = Step.entries.filter { it != Step.HIDE || Caps.hide }
    // In demo mode every page starts from what a fresh install has, not from the current settings.
    val baseIcon = if (SETUP_DEMO) AppIcons.default else vm.shownIcon
    val network = netAnswer ?: (!SETUP_DEMO && vm.networkAccess)
    var hideModules by rememberSaveable { mutableStateOf(if (SETUP_DEMO) StateData().autoHide else vm.autoHideModules) }
    var hideClones by rememberSaveable { mutableStateOf(if (SETUP_DEMO) StateData().autoHideClone else vm.autoHideClones) }
    var categories by rememberSaveable { mutableIntStateOf(if (SETUP_DEMO) 0 else vm.autoHideCategories and HideCategory.CATEGORIES) }
    var hideSelf by rememberSaveable { mutableStateOf(!SETUP_DEMO && vm.selfHidden) }
    var bgId by rememberSaveable { mutableStateOf(baseIcon.background.id) }
    var markName by rememberSaveable { mutableStateOf(baseIcon.mark.name) }
    val haptic = LocalHapticFeedback.current
    val reduce = vm.reduceMotion
    // While the answer is "allow", Google Play categories are looked up in the background so the hide counts are exact.
    LaunchedEffect(netAnswer) { vm.setupPlayLookup(netAnswer == true) }
    DisposableEffect(Unit) { onDispose { vm.endSetupPreview() } }
    // Messages (such as "could not save") would otherwise wait for the app behind the wizard.
    val toastCtx = LocalContext.current
    val toastRes = androidx.compose.ui.platform.LocalResources.current
    LaunchedEffect(Unit) {
        vm.messages.collect { m -> android.widget.Toast.makeText(toastCtx, toastRes.getString(m.res, *m.args), android.widget.Toast.LENGTH_SHORT).show() }
    }
    // Saving the hide choices failed: back to the last page, where Finish can be tried again.
    LaunchedEffect(vm.setupSaveFailed) {
        if (vm.setupSaveFailed) {
            closing = false
            vm.clearSetupSaveFailed()
        }
    }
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
    // Pages move like the main tabs: the pager glides to the target page, and back drags it with the finger.
    val pagerState = rememberPagerState(initialPage = safeIndex) { steps.size }
    var fastSettle by remember { mutableStateOf(false) }
    LaunchedEffect(safeIndex) {
        val spec = if (reduce) {
            snap<Float>()
        } else if (fastSettle) {
            tween<Float>(240, easing = LinearOutSlowInEasing)
        } else {
            tween<Float>(420, easing = FastOutSlowInEasing)
        }
        fastSettle = false
        pagerState.animateScrollToPage(safeIndex, animationSpec = spec)
    }
    PredictiveBackHandler(enabled = safeIndex > 0 && !closing) { progress ->
        val start = safeIndex
        try {
            progress.collect { event ->
                val size = pagerState.layoutInfo.pageSize + pagerState.layoutInfo.pageSpacing
                val current = (pagerState.currentPage + pagerState.currentPageOffsetFraction) * size
                val target = (start - event.progress) * size
                pagerState.scroll { scrollBy(target - current) }
            }
            fastSettle = true
            go(start - 1)
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                pagerState.animateScrollToPage(start, animationSpec = tween<Float>(200, easing = LinearOutSlowInEasing))
            }
        }
    }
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
        val pageColor = MaterialTheme.colorScheme.background
        val splashColor = colorResource(R.color.hfw_splash_bg)
        val handing = handoff != null && !handoff.done
        // During the hand-over the page wears the splash colour and fades into its own.
        val surfaceColor = if (handing && handoff != null) androidx.compose.ui.graphics.lerp(splashColor, pageColor, handoff.progress) else pageColor
        val chromeAlpha by animateFloatAsState(if (handing) 0f else 1f, tween(200), label = "wizard-chrome")
        Surface(Modifier.fillMaxSize(), color = surfaceColor) {
            Box(Modifier.fillMaxSize()) {
                if (closing) {
                    val hidden = if (Caps.hide) vm.previewHideCount(hideModules, hideClones, categories) else 0
                    ClosingScreen(hiddenCount = hidden) { vm.completeSetup(choices()) }
                } else {
                    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                        Row(
                            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp).graphicsLayer { alpha = chromeAlpha },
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
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            userScrollEnabled = false,
                            key = { it },
                        ) { i ->
                            when (steps.getOrElse(i) { Step.LOOK }) {
                                Step.INTRO -> IntroPage(animate = !welcomePlayed && !reduce, handoff = handoff) { next(i) }
                                Step.STATUS -> StatusPage(vm, primary = stringResource(if (i == last) R.string.wiz_finish else R.string.wiz_next)) { next(i) }
                                Step.NET -> NetworkPage(
                                    answer = netAnswer,
                                    primary = stringResource(
                                        if (netAnswer == true) {
                                            if (i == last) R.string.wiz_finish else R.string.wiz_next
                                        } else {
                                            if (i == last) R.string.wiz_net_decline_finish else R.string.wiz_net_decline
                                        },
                                    ),
                                    onAnswer = { yes ->
                                        netAnswer = yes
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    },
                                    onNext = {
                                        if (netAnswer == null) netAnswer = false
                                        next(i)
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
                if (handoff != null) SplashDriver(handoff)
            }
        }
    }
}

/**
 * Drives the hand-over from the system splash to the intro. Once the system has told where its lettering is
 * ([SplashHandoff.start]) the intro's own lettering is drawn there (see [IntroPage]); two frames later the system
 * splash is removed, which cannot be seen. After a short rest [SplashHandoff.progress] runs 0 to 1: the lettering
 * flies to its place and the colour fades to the page colour, all on one clock. Nothing is drawn here, so there is
 * only one lettering and it cannot end up beside where it should be.
 */
@Composable
internal fun SplashDriver(handoff: SplashHandoff) {
    val start = handoff.start ?: return
    val reduce = LocalWizardReduce.current
    LaunchedEffect(start) {
        var tries = 0
        while (handoff.target == null && tries++ < 25) delay(16)
        withFrameNanos { }
        withFrameNanos { }
        handoff.onOverlayReady?.invoke()
        if (handoff.target != null) {
            if (reduce) {
                handoff.progress = 1f
            } else {
                // Hold the splash look at least a moment, and until the app behind has drawn a few smooth frames:
                // its first composition is heavy and would make the flight stutter.
                val t0 = withFrameNanos { it }
                var last = t0
                var calm = 0
                while ((calm < 5 || last - t0 < 280_000_000L) && last - t0 < 900_000_000L) {
                    val now = withFrameNanos { it }
                    if (now - last < 20_000_000L) calm++ else calm = 0
                    last = now
                }
                Animatable(0f).animateTo(1f, tween(480, easing = FastOutSlowInEasing)) { handoff.progress = value }
            }
        }
        handoff.done = true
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
private fun WizardButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, shift: Int = 0) {
    val reduce = LocalWizardReduce.current
    Button(
        onClick = onClick,
        modifier = modifier.widthIn(min = 150.dp).height(44.dp),
        contentPadding = PaddingValues(horizontal = 28.dp),
    ) {
        // A new label slides in from the side its choice is on (shift > 0: right) and the button grows or shrinks with it.
        AnimatedContent(
            targetState = label,
            transitionSpec = {
                if (reduce) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val dir = if (shift >= 0) 1 else -1
                    (slideInHorizontally(tween(260)) { dir * it / 2 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(260)) { -dir * it / 2 } + fadeOut(tween(120))) using SizeTransform(clip = true)
                }
            },
            label = "wizard-button-label",
        ) { text -> Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
    }
}
/**
 * While the splash hand-over runs, the lettering is drawn where the system splash had it and flies to its own place as
 * [SplashHandoff.progress] goes 0 to 1 (hidden until both places are known). Afterwards [rest] applies the normal look.
 */
internal fun Modifier.splashFlight(handoff: SplashHandoff?, rest: GraphicsLayerScope.() -> Unit = {}): Modifier = graphicsLayer {
    val s = handoff?.start
    val t = handoff?.target
    if (handoff != null && !handoff.done) {
        if (s == null || t == null) {
            alpha = 0f
        } else {
            val p = handoff.progress
            translationX = (s.cx - t.center.x) * (1f - p)
            translationY = (s.cy - t.center.y) * (1f - p)
            val k = lerp(s.glyphWidthPx / t.width, 1f, p)
            scaleX = k
            scaleY = k
        }
    } else {
        rest()
    }
}

/** The HFW lettering of the launcher icon on its own, in the opal gradient, without the round background. */
@Composable
internal fun HfwGlyphLogo(widthDp: Int) {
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
    primaryShift: Int = 0,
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
                WizardButton(primary, onPrimary, shift = primaryShift)
            }
        }
    }
}
/**
 * Lets [content] open downwards one after another: the height grows from the top edge while it fades in. [index] sets
 * the order, [baseDelayMs] holds the whole group back (a page waits for its slide, the intro for its handwriting).
 */
@Composable
private fun Reveal(index: Int, baseDelayMs: Long = 260, enabled: Boolean = true, start: Boolean = true, content: @Composable () -> Unit) {
    val animated = enabled && !LocalWizardReduce.current
    var shown by remember { mutableStateOf(!animated) }
    LaunchedEffect(start) {
        if (start && !shown) {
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

/** Extra thickness of the handwriting, as a fraction of the font size. */
private const val HAND_BOLD = 0.03f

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
internal fun HandwrittenTitle(
    text: String,
    animate: Boolean,
    modifier: Modifier = Modifier,
    start: Boolean = true,
    fontSize: TextUnit = 44.sp,
    color: Color = MaterialTheme.colorScheme.onSurface,
    alignStart: Boolean = false,
    /** Extra stroke around every letter as a share of the font size; 0 keeps the face as thin as it is drawn. */
    bold: Float = HAND_BOLD,
) {
    if (!text.all { it.code < 0x250 || !it.isLetter() }) {
        Text(
            text,
            modifier = modifier.fillMaxWidth(),
            style = MaterialTheme.typography.headlineLarge,
            color = color,
            fontFamily = FontFamily.Cursive,
            textAlign = if (alignStart) TextAlign.Start else TextAlign.Center,
        )
        return
    }
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = if (alignStart) Alignment.CenterStart else Alignment.Center) {
        val maxPx = with(density) { maxWidth.toPx() }
        val sizePx = with(density) { fontSize.toPx() }
        val padPx = with(density) { 4.dp.toPx() }
        val ctx = LocalContext.current
        val face = remember { handwritingTypeface(ctx) }
        val glyphs = remember(text, face, maxPx, sizePx) { buildGlyphs(text, face, maxPx, sizePx, padPx) }
        val progress = remember { Animatable(if (animate) 0f else 1f) }
        LaunchedEffect(start) {
            if (start && progress.value < 1f) progress.animateTo(1f, tween(1100, easing = LinearEasing))
        }
        // The cursive face is thin: a stroke in the same colour thickens every letter a little.
        val fillPaint = remember {
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.FILL_AND_STROKE
                strokeJoin = android.graphics.Paint.Join.ROUND
                strokeCap = android.graphics.Paint.Cap.ROUND
            }
        }
        val boldPx = sizePx * bold
        val width = with(density) { glyphs.widthPx.toDp() }
        val height = with(density) { glyphs.heightPx.toDp() }
        Canvas(Modifier.size(width, height).semantics { contentDescription = text }) {
            val overlap = 1.6f
            val t = progress.value * (glyphs.letters.size + overlap)
            fillPaint.color = color.toArgb()
            fillPaint.strokeWidth = boldPx
            fillPaint.style = if (boldPx > 0f) android.graphics.Paint.Style.FILL_AND_STROKE else android.graphics.Paint.Style.FILL
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                glyphs.letters.forEachIndexed { i, letter ->
                    val q = ((t - i) / overlap).coerceIn(0f, 1f)
                    if (q > 0f && letter.right > letter.left) {
                        native.save()
                        native.clipRect(letter.left - boldPx, 0f, letter.left + (letter.right - letter.left) * q + boldPx, glyphs.heightPx)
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
private fun IntroPage(animate: Boolean, handoff: SplashHandoff?, onStart: () -> Unit) {
    // With a splash hand-off the lettering arrives already at full size, flown in from the splash, so it does not pop in.
    val waiting = handoff != null && !handoff.done
    val scale = remember { Animatable(if (animate && handoff == null) 0.7f else 1f) }
    LaunchedEffect(Unit) {
        if (scale.value < 1f) scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }
    // Everything after the title waits for the handwriting.
    val wait = if (animate) 1000L else 0L
    // The bar above the pages is 56dp high; the bottom padding puts the middle on the middle of the screen.
    Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = 20.dp), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.onGloballyPositioned { handoff?.target = it.boundsInWindow() }) {
                Box(Modifier.splashFlight(handoff) { scaleX = scale.value; scaleY = scale.value }) { HfwGlyphLogo(widthDp = 150) }
            }
        }
        HandwrittenTitle(stringResource(R.string.wiz_welcome_title), animate, start = !waiting)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Reveal(0, wait, animate, start = !waiting) {
                    Text(
                        stringResource(R.string.wiz_tagline),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
                Reveal(1, wait, animate, start = !waiting) {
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
        Text(
            stringResource(R.string.wiz_status_device, device, android.os.Build.VERSION.RELEASE),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (vm.link) {
            Syncer.Link.ONLINE -> StatusRow(Icons.Rounded.Extension, stringResource(R.string.wiz_status_ok), stringResource(R.string.wiz_status_ok_detail), true)
            Syncer.Link.UNKNOWN -> StatusRow(Icons.Rounded.Extension, stringResource(R.string.wiz_status_checking), null, null)
            else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusRow(Icons.Rounded.Extension, stringResource(R.string.wiz_status_off_title), stringResource(R.string.wiz_status_off), false)
                TextButton(onClick = { vm.requestSync() }) { Text(stringResource(R.string.wiz_status_recheck)) }
            }
        }
        if (Caps.hide) {
            StatusRow(Icons.Rounded.VisibilityOff, stringResource(R.string.wiz_status_hide_ok), stringResource(R.string.wiz_status_hide_ok_detail), true)
        } else {
            StatusRow(Icons.Rounded.VisibilityOff, stringResource(R.string.wiz_status_hide_no), stringResource(R.string.wiz_status_hide_no_detail), false)
        }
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
        if (Caps.legacyIconHooks) {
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

/**
 * The internet question: two choices that only choose (Not now on the left, Allow on the right) and the usual button at
 * the bottom to go on. Both fill with the same colour when chosen. Left unanswered, going on counts as a no.
 */
@Composable
private fun NetworkPage(answer: Boolean?, primary: String, onAnswer: (Boolean) -> Unit, onNext: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Page(
        title = stringResource(R.string.wiz_net_title),
        subtitle = stringResource(R.string.wiz_net_sub),
        primary = primary,
        onPrimary = onNext,
        primaryShift = if (answer == true) 1 else -1,
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(scheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Public, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(36.dp))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AnswerButton(stringResource(R.string.wiz_net_no), chosen = answer == false, modifier = Modifier.weight(1f)) { onAnswer(false) }
            AnswerButton(stringResource(R.string.wiz_net_yes), chosen = answer == true, modifier = Modifier.weight(1f)) { onAnswer(true) }
        }
    }
}

/** A choice button: soft grey while open, filled with the selection colour (like the boxes of the hide page) once chosen. */
@Composable
private fun AnswerButton(label: String, chosen: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = selectableFill(chosen), contentColor = selectableContent(chosen)),
        modifier = modifier.height(52.dp),
    ) {
        AnimatedVisibility(
            visible = chosen,
            enter = expandHorizontally(tween(200)) + fadeIn(tween(200)),
            exit = shrinkHorizontally(tween(200)) + fadeOut(tween(120)),
        ) {
            Row {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
            }
        }
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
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
    var confirmHideSelf by remember { mutableStateOf(false) }
    // The app list may still be loading when the page opens: look again for a few seconds.
    val gen = vm.inventoryGen
    val play = vm.setupPlay
    val total = remember(modules, clones, categories, gen, play) { vm.previewHideCount(modules, clones, categories) }
    val shownTotal by animateIntAsState(total, tween(450), label = "hide-total")
    // How many apps each tile would hide on its own, so the person sees what a tap is worth.
    val moduleCount = remember(gen, play) { vm.previewHideCount(true, false, 0) }
    // Clones only widen what modules and categories match in other profiles, so a tap is worth the difference.
    val cloneCount = remember(gen, play, modules, categories) {
        vm.previewHideCount(modules, true, categories) - vm.previewHideCount(modules, false, categories)
    }
    val categoryCounts = remember(gen, play) { CATEGORY_TILES.map { vm.previewHideCount(false, false, it.bit) } }
    fun tap(block: () -> Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        block()
    }
    val lookup = vm.setupPlayProgress
    val note = when {
        !network -> stringResource(R.string.wiz_hide_approx)
        lookup != null -> stringResource(R.string.wiz_hide_play_checking, lookup.first, lookup.second)
        vm.setupPlayFailed -> stringResource(R.string.wiz_hide_play_failed)
        else -> stringResource(R.string.wiz_hide_play_done)
    }
    Page(
        title = stringResource(R.string.wiz_hide_title),
        subtitle = stringResource(R.string.wiz_hide_sub),
        primary = primary,
        onPrimary = onNext,
    ) {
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
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        HideTile(
            icon = Icons.Rounded.Extension,
            label = stringResource(R.string.set_auto_modules),
            sub = plural(R.plurals.wiz_apps, moduleCount),
            selected = modules,
            compact = false,
            modifier = Modifier.fillMaxWidth(),
            dim = moduleCount == 0,
        ) { tap { onModules(!modules) } }
        HideTile(
            icon = Icons.Rounded.ContentCopy,
            label = stringResource(R.string.set_auto_clones),
            sub = plural(R.plurals.wiz_apps, cloneCount),
            selected = clones,
            compact = false,
            modifier = Modifier.fillMaxWidth(),
            dim = cloneCount == 0,
        ) { tap { onClones(!clones) } }
        CATEGORY_TILES.withIndex().chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { (i, tile) ->
                    HideTile(
                        icon = tile.icon,
                        label = stringResource(tile.label),
                        sub = plural(R.plurals.wiz_apps, categoryCounts[i]),
                        selected = (categories and tile.bit) != 0,
                        compact = true,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        dim = categoryCounts[i] == 0,
                    ) { tap { onCategories(categories xor tile.bit) } }
                }
            }
        }
        if (Caps.hide) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HideTile(
                    icon = Icons.Rounded.VisibilityOff,
                    label = stringResource(R.string.wiz_hide_self),
                    sub = stringResource(R.string.wiz_hide_self_sub),
                    selected = hideSelf,
                    compact = false,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    tap {
                        if (!hideSelf && !vm.hideSelfWarning) confirmHideSelf = true else onHideSelf(!hideSelf)
                    }
                }
                Text(
                    stringResource(R.string.wiz_hide_self_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
    if (confirmHideSelf) {
        ProtectedDialog(
            kind = RiskKind.SELF_HIDE,
            onCancel = { confirmHideSelf = false },
            onConfirm = { dontShow ->
                if (dontShow) vm.hideSelfWarning = true
                confirmHideSelf = false
                onHideSelf(true)
            },
        )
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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.set_theme), style = MaterialTheme.typography.titleSmall)
            ChoiceSegments(
                options = ThemeMode.entries.map {
                    stringResource(
                        when (it) {
                            ThemeMode.SYSTEM -> R.string.theme_system
                            ThemeMode.LIGHT -> R.string.theme_light
                            ThemeMode.DARK -> R.string.theme_dark
                        },
                    )
                },
                selected = vm.shownThemeMode.ordinal,
                onSelect = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    vm.chooseSetupTheme(ThemeMode.entries[it])
                },
            )
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            SwitchCard(
                stringResource(R.string.set_dynamic),
                stringResource(R.string.set_dynamic_sub),
                vm.shownDynamicColor,
            ) { vm.chooseSetupDynamic(it) }
        }
        AnimatedVisibility(
            visible = palettesInUse,
            enter = expandVertically(tween(300), expandFrom = Alignment.Top) + fadeIn(tween(250)),
            exit = shrinkVertically(tween(250)) + fadeOut(tween(150)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.set_palette), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Palettes.displayOrder.forEach { i ->
                        val p = Palettes.list[i]
                        Swatch(Palettes.swatch(p), vm.shownPalette == i, true, stringResource(p.nameRes), colors = p.swatchColors) {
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
        AnimatedVisibility(
            visible = dark,
            enter = expandVertically(tween(300), expandFrom = Alignment.Top) + fadeIn(tween(250)),
            exit = shrinkVertically(tween(250)) + fadeOut(tween(150)),
        ) {
            SwitchCard(stringResource(R.string.set_amoled), stringResource(R.string.set_amoled_sub), vm.shownAmoled) {
                vm.chooseSetupAmoled(it)
            }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HfwIconPreview(bg.color, mark, 112)
            Text(
                picked.name(ctx),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        }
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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceSegments(
                options = IconMark.entries.map { stringResource(it.labelRes) },
                selected = mark.ordinal,
                onSelect = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onMark(IconMark.entries[it].name)
                },
            )
            if (picked.id != baseIconId) {
                Text(
                    stringResource(R.string.wiz_look_icon_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
 * The mirror of the intro, without the logo: "all set" writes itself exactly where "Welcome" was (same three slots, same
 * padding), a one-line summary fades in where the tagline was, then the choices are applied (the icon switch restarts
 * the app, so it must not cut the animation short).
 */
@Composable
private fun ClosingScreen(hiddenCount: Int, onDone: () -> Unit) {
    val reduce = LocalWizardReduce.current
    var showSummary by remember { mutableStateOf(reduce) }
    val scale = remember { Animatable(if (reduce) 1f else 0.7f) }
    LaunchedEffect(Unit) {
        if (scale.value < 1f) scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }
    LaunchedEffect(Unit) {
        if (reduce) {
            onDone()
            return@LaunchedEffect
        }
        delay(1500)
        showSummary = true
        delay(1000)
        onDone()
    }
    // The intro has a 56dp bar above its page and 56dp of bottom padding; the same margins keep the title on the same spot.
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars).padding(start = 24.dp, end = 24.dp, top = 56.dp, bottom = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = 20.dp), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }) { HfwGlyphLogo(widthDp = 150) }
        }
        HandwrittenTitle(stringResource(R.string.wiz_closing_title), animate = !reduce)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            ClosingSummary(visible = showSummary && hiddenCount > 0, hiddenCount = hiddenCount)
        }
    }
}

// Its own function: inside the Column above, AnimatedVisibility would resolve to the ColumnScope variant and fail.
@Composable
private fun ClosingSummary(visible: Boolean, hiddenCount: Int) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(300), expandFrom = Alignment.Top) + fadeIn(tween(300)),
    ) {
        Text(
            plural(R.plurals.wiz_closing_summary, hiddenCount),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}
// ---------------------------------------------------------------------------------------------------------------
// Pieces

/**
 * The fill of a selectable box: the surface colour, flowing into the theme's container colour when selected, like the
 * highlight of the bottom bar. No outline and no size change; the content colours follow the fill.
 */
@Composable
private fun selectableFill(selected: Boolean): Color {
    val scheme = MaterialTheme.colorScheme
    val fill by animateColorAsState(
        if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh,
        tween(280),
        label = "selectable-fill",
    )
    return fill
}

@Composable
private fun selectableContent(selected: Boolean): Color {
    val scheme = MaterialTheme.colorScheme
    val color by animateColorAsState(
        if (selected) scheme.onPrimaryContainer else scheme.onSurface,
        tween(280),
        label = "selectable-content",
    )
    return color
}

/**
 * A hide choice as a box: icon, name and what it would hide. [compact] stacks it for the two-column grid, otherwise it
 * is one wide row. The chosen box fills with the container colour and its badge turns into a check. [dim] fades the
 * content of a box that would hide nothing.
 */
@Composable
private fun HideTile(
    icon: ImageVector,
    label: String,
    sub: String,
    selected: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    dim: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val fg = selectableContent(selected)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = selectableFill(selected),
        contentColor = fg,
        modifier = modifier.semantics { this.selected = selected },
    ) {
        val badgeColor by animateColorAsState(if (selected) scheme.primary else scheme.surfaceContainerHighest, tween(280), label = "tile-badge")
        val badgeIcon by animateColorAsState(if (selected) scheme.onPrimary else scheme.onSurfaceVariant, tween(280), label = "tile-badge-icon")
        val badge: @Composable () -> Unit = {
            Box(Modifier.size(44.dp).clip(CircleShape).background(badgeColor), contentAlignment = Alignment.Center) {
                Icon(
                    if (selected) Icons.Rounded.Check else icon,
                    contentDescription = null,
                    tint = badgeIcon,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        val subColor = fg.copy(alpha = 0.72f)
        Box(Modifier.alpha(if (dim) 0.55f else 1f)) {
            if (compact) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    badge()
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = subColor)
                    }
                }
            } else {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    badge()
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = subColor)
                    }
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
