package dev.hfw

import android.graphics.Color
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.lifecycle.lifecycleScope
import dev.hfw.ui.SplashHandoff
import dev.hfw.ui.SplashPose
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import android.content.Context
import dev.hfw.app.Services
import androidx.compose.foundation.layout.fillMaxSize
import dev.hfw.ui.HfwApp
import dev.hfw.ui.WhatsNewOverlay
import dev.hfw.ui.screens.SetupWizard
import dev.hfw.ui.theme.HfwTheme
import dev.hfw.ui.theme.resolveDarkTheme

class MainActivity : ComponentActivity() {
    private val vm: HfwViewModel by viewModels()
    /** The system bar style that is applied right now, so it is only set again when the theme really changes. */
    private var barsDark = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Services.get(newBase).prefs.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Before the first frame: the window already wears the colour the app's theme will have, so the hand-over from the
        // splash has no flash, and the system bars get their final style once, not twice.
        val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val startDark = when (vm.shownThemeMode) {
            dev.hfw.data.ThemeMode.SYSTEM -> night
            dev.hfw.data.ThemeMode.LIGHT -> false
            dev.hfw.data.ThemeMode.DARK -> true
        }
        window.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(
                when {
                    startDark && vm.shownAmoled -> Color.BLACK
                    startDark -> 0xFF121212.toInt()
                    else -> 0xFFFAFAFA.toInt()
                },
            ),
        )
        barsDark = startDark
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { startDark },
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { startDark },
        )
        // First launch (Android 12+): the setup intro takes over the splash and moves its lettering into place.
        val handoff = if (Build.VERSION.SDK_INT >= 31 && savedInstanceState == null && (vm.setupPending || vm.whatsNewOpen)) SplashHandoff() else null
        if (handoff != null && Build.VERSION.SDK_INT >= 31) {
            splashScreen.setOnExitAnimationListener { splash -> handOffSplash(splash, handoff) }
            // Safety net: never leave the intro waiting if the system does not call the listener.
            lifecycleScope.launch {
                delay(2500)
                handoff.done = true
            }
        }
        setContent {
            val dark = resolveDarkTheme(vm.shownThemeMode)
            if (android.os.Build.VERSION.SDK_INT < 33) {
                val startLanguage = remember { vm.languageTag }
                LaunchedEffect(vm.languageTag) { if (vm.languageTag != startLanguage) recreate() }
            }
            LaunchedEffect(Unit) { vm.requestSync() }
            DisposableEffect(dark) {
                if (dark != barsDark) {
                    barsDark = dark
                    this@MainActivity.enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                        navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    )
                }
                onDispose { }
            }
            HfwTheme(
                themeMode = vm.shownThemeMode,
                dynamicColor = vm.shownDynamicColor,
                amoled = vm.shownAmoled,
                palette = vm.shownPalette,
                customColor = vm.shownCustomColor,
                reduceMotion = vm.reduceMotion,
                uiScale = vm.uiScale,
            ) {
                if (vm.setupPending) {
                    SetupWizard(vm, handoff)
                } else {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                        HfwApp(vm)
                        if (vm.whatsNewOpen) WhatsNewOverlay(vm, handoff)
                    }
                }
            }
        }
    }

    /**
     * The system splash is not animated here. The intro draws the same picture itself (background and lettering at the
     * spot read from the splash), and once that is on screen the system splash is removed without anyone noticing.
     * The intro then moves the lettering to its place.
     */
    @RequiresApi(31)
    /** Leaving the app (home, another app) is where a waiting icon switch goes unseen; a rotation is not leaving. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            vm.applyPendingIcon()
            vm.endFullNameSession()
        }
    }

    private fun handOffSplash(splash: android.window.SplashScreenView, handoff: SplashHandoff) {
        var removed = false
        fun remove() {
            if (removed) return
            removed = true
            runCatching { splash.remove() }
        }
        val icon = splash.iconView
        if (icon == null || icon.width == 0) {
            remove()
            handoff.done = true
            return
        }
        val at = IntArray(2)
        icon.getLocationInWindow(at)
        handoff.onOverlayReady = { splash.post { remove() } }
        // The icon view is the 192dp masked circle, but the drawable inside it is drawn at 288dp (1.5x); the lettering fills 72 of its 108 units.
        handoff.start = SplashPose(at[0] + icon.width / 2f, at[1] + icon.height / 2f, icon.width * 1.5f * 72f / 108f)
        // Safety net: if the intro never takes over, do not leave the splash on screen.
        lifecycleScope.launch {
            delay(1500)
            remove()
            handoff.done = true
        }
    }
}
