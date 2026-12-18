package dev.hfw.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect

/**
 * Meeting point of the launch splash and the setup intro. The intro reports where its HFW lettering sits ([target], in
 * window coordinates); the activity flies the splash lettering there and then sets [done]. Until then the intro keeps its
 * own lettering invisible and its writing on hold.
 */
class SplashHandoff {
    @Volatile var target: Rect? = null
    var done by mutableStateOf(false)
}
