package com.callsync.app.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry

/**
 * Screen-to-screen motion: the new screen slides in from the right over the old one, which drifts a
 * little to the left. Going back reverses it, and follows the finger with Android's predictive back.
 */
object Motion {
    /** Material 3 "emphasized" easing: quick start, long gentle settle. */
    private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    private const val DURATION = 400

    private fun <T> spec(): FiniteAnimationSpec<T> = tween(DURATION, easing = Emphasized)

    /** How far the screen underneath moves (a quarter of the width). */
    private fun parallax(width: Int) = width / 4

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideInHorizontally(spec<IntOffset>()) { it }
    }
    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutHorizontally(spec<IntOffset>()) { -parallax(it) }
    }
    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideInHorizontally(spec<IntOffset>()) { -parallax(it) }
    }
    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutHorizontally(spec<IntOffset>()) { it }
    }

    /** Same motion for swapping content in place (role picker → main screen). */
    fun <S> forward(): androidx.compose.animation.AnimatedContentTransitionScope<S>.() -> androidx.compose.animation.ContentTransform = {
        (slideInHorizontally(spec<IntOffset>()) { it }) togetherWith (slideOutHorizontally(spec<IntOffset>()) { -parallax(it) })
    }
}
