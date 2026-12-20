package dev.maharshpatel.pframe.slideshow

import android.view.ViewTreeObserver
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

/**
 * Immersive sticky mode while the slideshow is shown (F05 section 6, SLD-1): no system bars,
 * a swipe from an edge shows them briefly. Re-applied on resume and whenever the window gets
 * focus back; undone when the slideshow leaves composition, so other screens keep their bars.
 */
@Composable
internal fun ImmersiveEffect() {
    val activity = LocalActivity.current ?: return
    val window = activity.window
    DisposableEffect(window) {
        hideSystemBars(window)
        val observer = window.decorView.viewTreeObserver
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { focused -> if (focused) hideSystemBars(window) }
        observer.addOnWindowFocusChangeListener(listener)
        onDispose {
            val current = window.decorView.viewTreeObserver
            if (current.isAlive) current.removeOnWindowFocusChangeListener(listener)
            if (observer !== current && observer.isAlive) observer.removeOnWindowFocusChangeListener(listener)
            WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
            WindowCompat.setDecorFitsSystemWindows(window, true)
        }
    }
    LifecycleResumeEffect(window) {
        hideSystemBars(window)
        onPauseOrDispose { }
    }
}

private fun hideSystemBars(window: Window) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    WindowCompat.getInsetsController(window, window.decorView).apply {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }
}
