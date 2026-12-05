package com.callsync.app.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry

/**
 * Screen-to-screen motion: the new screen slides in from the right over the old one, which drifts a
 * little to the left. Going back reverses it, and follows the finger with Android's predictive back.
 * Material 3 eases into place; Material 3 Expressive springs into place with a slight overshoot.
 */
object Motion {
    /** Material 3 "emphasized" easing: quick start, long gentle settle. */
    private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    private const val DURATION = 400

    /** Material 3 Expressive's default spatial spring. Set from the chosen style (see App). */
    @Volatile var springy = false

    private fun spec(): FiniteAnimationSpec<IntOffset> =
        if (springy) spring(dampingRatio = 0.8f, stiffness = 380f, visibilityThreshold = IntOffset.VisibilityThreshold)
        else tween(DURATION, easing = Emphasized)

    /** How far the screen underneath moves (a quarter of the width). */
    private fun parallax(width: Int) = width / 4

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideInHorizontally(spec()) { it }
    }
    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutHorizontally(spec()) { -parallax(it) }
    }
    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideInHorizontally(spec()) { -parallax(it) }
    }
    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutHorizontally(spec()) { it }
    }

    /** Same motion for swapping content in place (role picker → main screen). */
    fun <S> forward(): androidx.compose.animation.AnimatedContentTransitionScope<S>.() -> androidx.compose.animation.ContentTransform = {
        (slideInHorizontally(spec()) { it }) togetherWith (slideOutHorizontally(spec()) { -parallax(it) })
    }
}
