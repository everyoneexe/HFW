package dev.hfw.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.hfw.BuildConfig
import dev.hfw.HfwViewModel
import dev.hfw.R
import dev.hfw.ui.screens.HfwGlyphLogo
import dev.hfw.ui.screens.LocalWizardReduce
import dev.hfw.ui.screens.SplashDriver
import dev.hfw.ui.screens.splashFlight
import kotlinx.coroutines.launch

/**
 * The "What's new" window, drawn over the app in the same window (a separate dialog window could not show the lettering
 * flying in). On a cold start the launch splash hands its lettering over here: it glides into the top of the card and
 * stays, then the card appears around it, like the setup wizard's intro.
 */
@Composable
fun WhatsNewOverlay(vm: HfwViewModel, handoff: SplashHandoff?) {
    val release = WhatsNew.latest
    val reduce = vm.reduceMotion
    val scope = rememberCoroutineScope()
    val enter = remember { Animatable(if (handoff != null || reduce) 1f else 0f) }
    val exit = remember { Animatable(1f) }
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (enter.value < 1f) enter.animateTo(1f, tween(240)) }
    val handing = handoff != null && !handoff.done
    // During the hand-over everything follows the flight: the window colour fades from the splash into the dimmed app in
    // the second half, the card appears while the lettering is still on its way (so it lands on the card), the text last.
    val flight = if (handing && handoff != null) handoff.progress else 1f
    fun ramp(from: Float, to: Float) = ((flight - from) / (to - from)).coerceIn(0f, 1f)
    val cardAlpha = ramp(0.3f, 0.8f)
    val textAlpha = ramp(0.6f, 1f)
    fun close() {
        if (leaving || handing) return
        leaving = true
        scope.launch {
            if (!reduce) exit.animateTo(0f, tween(180))
            vm.dismissWhatsNew()
        }
    }
    BackHandler { close() }
    val splashColor = colorResource(R.color.hfw_splash_bg)
    val scrim = Color.Black.copy(alpha = 0.5f)
    // During the hand-over the window wears the splash colour and fades into the dimmed app behind it.
    val scrimColor = lerp(splashColor, scrim, ramp(0.2f, 0.9f))
    CompositionLocalProvider(LocalWizardReduce provides reduce) {
        if (handoff != null) SplashDriver(handoff)
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = enter.value * exit.value }
                .background(scrimColor)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    // Taps on the card itself do not close the window.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            ) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = cardAlpha }
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(28.dp)),
                )
                // The card is not a Surface, so say which colour its text has (the default is dark, lost on a dark card).
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    // The lettering is not part of the faded card, so it can fly in over the splash first.
                    Box(Modifier.padding(top = 28.dp).onGloballyPositioned { handoff?.target = it.boundsInWindow() }) {
                        Box(Modifier.splashFlight(handoff)) { HfwGlyphLogo(widthDp = 96) }
                    }
                    Column(Modifier.weight(1f, fill = false).alpha(textAlpha), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            stringResource(R.string.whatsnew_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                        Text(
                            BuildConfig.VERSION_NAME,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(Modifier.weight(1f, fill = false).padding(top = 8.dp).verticalScroll(rememberScrollState()).fillMaxWidth()) {
                            release.groups.forEach { group ->
                                Text(
                                    stringResource(group.title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 14.dp),
                                )
                                group.items.forEach { item ->
                                    Row(Modifier.padding(top = 6.dp)) {
                                        Text("•", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 10.dp))
                                        Text(stringResource(item), style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                        Button(onClick = { close() }, modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 24.dp)) {
                            Text(stringResource(R.string.whatsnew_got_it))
                        }
                    }
                }
                }
            }
        }
    }
}
