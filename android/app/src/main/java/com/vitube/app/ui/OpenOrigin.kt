package com.vitube.app.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.EnterTransition
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin

/**
 * Where the last touched video card was on screen, so opening a video grows the player out of
 * that card (and not just out of the middle of the screen).
 */
object OpenOrigin {
    /** Bounds of the touched card in window pixels. */
    @Volatile var rect: Rect? = null
    @Volatile var at = 0L
    /** Window size in pixels (set by the app root). */
    @Volatile var windowW = 0f
    @Volatile var windowH = 0f

    fun set(r: Rect?) { rect = r; at = System.currentTimeMillis() }

    /** Enter animation for the watch page: scale from the card's size, anchored so it starts on top of it. */
    fun enter(): EnterTransition {
        val r = rect?.takeIf { System.currentTimeMillis() - at < 3000 && windowW > 0 && windowH > 0 }
        rect = null
        if (r == null || r.width <= 0f) return scaleIn(tween(280), initialScale = 0.86f) + fadeIn(tween(280))
        val s = (r.width / windowW).coerceIn(0.2f, 0.95f)
        // With pivot p and scale s, the scaled page's left edge is p·W·(1−s); solve so it equals the card's left.
        val px = (r.left / (windowW * (1 - s))).coerceIn(0f, 1f)
        val py = (r.top / (windowH * (1 - s))).coerceIn(0f, 1f)
        return scaleIn(tween(340, easing = androidx.compose.animation.core.FastOutSlowInEasing), initialScale = s, transformOrigin = TransformOrigin(px, py)) +
            fadeIn(tween(160))
    }
}
