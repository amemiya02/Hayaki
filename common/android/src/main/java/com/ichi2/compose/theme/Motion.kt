// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable

/**
 * How things move (docs/redesign/ink-and-signal.md §4.7): `MaterialTheme.foundation.motion`.
 *
 * Motion says where something came from, and nothing else. Every movement can be interrupted, and with animations removed,
 * in Android's settings or in the app's own, each of these is a cut.
 *
 * @param areEnabled asked each time, as either setting can change while a screen is open
 */
@Stable
class Motion(
    private val areEnabled: () -> Boolean,
) {
    val enabled: Boolean get() = areEnabled()

    /** A press, the answer that takes the question's place, a digit that changes */
    fun <T> quick(easing: Easing = Standard): FiniteAnimationSpec<T> = timed(QUICK, easing)

    /** Selection, focus, the colour of a bar, a placeholder that gives way */
    fun <T> state(easing: Easing = Standard): FiniteAnimationSpec<T> = timed(STATE, easing)

    /** Something that opens, a pill, a chevron, rows that come or go */
    fun <T> expand(easing: Easing = Standard): FiniteAnimationSpec<T> = timed(EXPAND, easing)

    /** A large button or a Rating under the finger */
    fun <T> press(): FiniteAnimationSpec<T> = if (enabled) spring(dampingRatio = 0.72f, stiffness = 900f) else snap()

    /** The Study button, or a toolbar, that finds its place */
    fun <T> settle(): FiniteAnimationSpec<T> = if (enabled) spring(dampingRatio = 0.9f, stiffness = 600f) else snap()

    /** A time that only one thing needs. Prefer the named ones. */
    fun <T> timed(
        millis: Int,
        easing: Easing = Standard,
        delayMillis: Int = 0,
    ): FiniteAnimationSpec<T> = if (enabled) tween(millis, delayMillis, easing) else snap()

    companion object {
        /** What arrives */
        val Decelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

        /** What leaves */
        val Accelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

        /** What changes in place */
        val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

        const val QUICK = 90
        const val STATE = 150
        const val TAB = 180
        const val EXPAND = 200
        const val BACK = 250
        const val FORWARD = 300

        /** How far a large button, and a Rating, give way to the finger */
        const val PRESSED_BUTTON = 0.97f
        const val PRESSED_RATING = 0.96f
    }
}
