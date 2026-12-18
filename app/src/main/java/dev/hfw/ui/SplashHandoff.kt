package dev.hfw.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect

/** Where the system splash drew the lettering, in window pixels: its centre and the width of the lettering itself. */
class SplashPose(val cx: Float, val cy: Float, val glyphWidthPx: Float)

/**
 * Meeting point of the launch splash and the setup intro. The activity reports where the splash lettering sits
 * ([start]); the intro reports where its own lettering sits ([target]). The intro then draws the splash look itself
 * (same background, lettering at [start]), lets the system splash go, and moves the lettering to [target], all on one
 * clock. [done] turns true when it has landed: only then the intro shows its own lettering and starts writing.
 */
class SplashHandoff {
    var target by mutableStateOf<Rect?>(null)
    var start by mutableStateOf<SplashPose?>(null)
    var done by mutableStateOf(false)
    /** 0 while the splash look is held, 1 once the lettering has landed; drives the flight and the colour fade. */
    var progress by mutableFloatStateOf(0f)
    /** Called by the intro once its copy of the splash is on screen, so the system splash can be removed. */
    var onOverlayReady: (() -> Unit)? = null
}
