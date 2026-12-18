package dev.hfw

import android.animation.ValueAnimator
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.animation.PathInterpolator
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Rect
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.lifecycleScope
import dev.hfw.ui.SplashHandoff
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
import dev.hfw.ui.HfwApp
import dev.hfw.ui.screens.SetupWizard
import dev.hfw.ui.theme.HfwTheme
import dev.hfw.ui.theme.resolveDarkTheme

class MainActivity : ComponentActivity() {
    private val vm: HfwViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Services.get(newBase).prefs.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // First launch (Android 12+): the splash lettering flies into the setup intro instead of just fading away.
        val handoff = if (Build.VERSION.SDK_INT >= 31 && savedInstanceState == null && vm.setupPending) SplashHandoff() else null
        if (handoff != null && Build.VERSION.SDK_INT >= 31) {
            splashScreen.setOnExitAnimationListener { splash -> flySplash(splash, handoff) }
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
                this@MainActivity.enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                )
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
                if (vm.setupPending) SetupWizard(vm, handoff) else HfwApp(vm)
            }
        }
    }

    /**
     * Moves the splash lettering to where the intro's own lettering sits (same drawing, so the swap is invisible), fading
     * the splash background out on the way. Falls back to a plain fade when the position is not known in time.
     */
    @RequiresApi(31)
    private fun flySplash(splash: android.window.SplashScreenView, handoff: SplashHandoff) {
        val handler = Handler(Looper.getMainLooper())
        val reduce = vm.reduceMotion
        val icon = splash.iconView
        fun finish() {
            handoff.done = true
            handler.postDelayed({ splash.remove() }, 80)
        }
        fun fly(target: Rect?) {
            if (target == null || icon == null || icon.width == 0 || reduce) {
                splash.animate().alpha(0f).setDuration(if (reduce) 0L else 200L).withEndAction { finish() }.start()
                return
            }
            val at = IntArray(2)
            icon.getLocationInWindow(at)
            // The lettering fills 72 of the drawable's 108 units; the intro's lettering is its whole canvas.
            val scale = target.width / (icon.width * 72f / 108f)
            val dx = target.center.x - (at[0] + icon.width / 2f)
            val dy = target.center.y - (at[1] + icon.height / 2f)
            icon.animate()
                .translationX(dx).translationY(dy).scaleX(scale).scaleY(scale)
                .setDuration(600)
                .setInterpolator(PathInterpolator(0.2f, 0f, 0f, 1f))
                .start()
            val bg = ContextCompat.getColor(this, R.color.hfw_splash_bg)
            ValueAnimator.ofInt(255, 0).apply {
                duration = 450
                addUpdateListener { splash.setBackgroundColor(ColorUtils.setAlphaComponent(bg, it.animatedValue as Int)) }
            }.start()
            handler.postDelayed({ finish() }, 620)
        }
        // The first frame may come before the intro has reported its position: wait a moment for it.
        val started = SystemClock.uptimeMillis()
        fun poll() {
            val t = handoff.target
            if (t != null || SystemClock.uptimeMillis() - started > 400) fly(t) else handler.postDelayed({ poll() }, 16)
        }
        poll()
    }
}
