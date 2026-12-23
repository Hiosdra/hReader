package com.hiosdra.hreader.presentation.theme

import android.animation.ValueAnimator
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.Alignment

internal object MotionDuration {
    const val QUICK = 140
    const val STANDARD = 240
    const val EXIT = 120
    const val SCREEN = 320

    fun scaled(durationMillis: Int): Int =
        if (areAnimationsEnabled()) durationMillis else 0

    fun areAnimationsEnabled(): Boolean = ValueAnimator.areAnimatorsEnabled()
}

internal object Motion {
    private const val SCREEN_OFFSET_DIVISOR = 10
    private const val FADE_THROUGH_DELAY = 80
    private const val ICON_SCALE = 0.8f
    private const val SURFACE_SCALE = 0.92f

    private val enterEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    private val standardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    fun <T> enter(durationMillis: Int = MotionDuration.STANDARD, delayMillis: Int = 0): TweenSpec<T> =
        tween(MotionDuration.scaled(durationMillis), MotionDuration.scaled(delayMillis), enterEasing)

    fun <T> exit(): TweenSpec<T> = tween(MotionDuration.scaled(MotionDuration.EXIT), easing = standardEasing)

    fun <T> quick(): TweenSpec<T> = tween(MotionDuration.scaled(MotionDuration.QUICK), easing = standardEasing)

    fun <T> standard(): TweenSpec<T> = tween(MotionDuration.scaled(MotionDuration.STANDARD), easing = standardEasing)

    fun screenEnter(forward: Boolean): EnterTransition =
        fadeIn(enter(delayMillis = FADE_THROUGH_DELAY)) + slideInHorizontally(enter(MotionDuration.SCREEN)) {
            if (forward) it / SCREEN_OFFSET_DIVISOR else -it / SCREEN_OFFSET_DIVISOR
        }

    fun screenExit(forward: Boolean): ExitTransition =
        fadeOut(exit()) + slideOutHorizontally(enter(MotionDuration.SCREEN)) {
            if (forward) -it / SCREEN_OFFSET_DIVISOR else it / SCREEN_OFFSET_DIVISOR
        }

    fun screen(forward: Boolean): ContentTransform = screenEnter(forward) togetherWith screenExit(forward)

    fun contentFade(): ContentTransform =
        fadeIn(enter(delayMillis = FADE_THROUGH_DELAY)) togetherWith fadeOut(exit())

    fun iconSwap(): ContentTransform =
        (fadeIn(quick()) + scaleIn(quick(), ICON_SCALE)) togetherWith (fadeOut(exit()) + scaleOut(exit(), ICON_SCALE))

    fun count(increasing: Boolean): ContentTransform {
        val direction = if (increasing) 1 else -1
        return (fadeIn(standard()) + slideInVertically(standard()) { direction * it / 2 }) togetherWith
            (fadeOut(exit()) + slideOutVertically(standard()) { -direction * it / 2 })
    }

    fun expand(): EnterTransition =
        expandVertically(standard(), Alignment.Top) + fadeIn(standard())

    fun collapse(): ExitTransition =
        shrinkVertically(standard(), Alignment.Top) + fadeOut(exit())

    fun surfaceIn(): EnterTransition = fadeIn(standard()) + scaleIn(enter(), SURFACE_SCALE)

    fun surfaceOut(): ExitTransition = fadeOut(exit()) + scaleOut(exit(), SURFACE_SCALE)
}
