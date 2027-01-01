// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.navigation

import android.content.Context
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.navigation.NavBackStackEntry
import com.ichi2.anki.common.android.Animations
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.foundation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** How one screen gives way to another */
internal enum class ScreenChange {
    /** In one frame: there is nothing to show between the two */
    CUT,

    /** Two places side by side, such as the tabs. They crossfade where they are. */
    BESIDE,

    /** Into a screen: it comes from the end side */
    INTO,

    /** The same reversed. It follows the finger of a Back gesture. */
    BACK,

    /** The study screen appears in place, so that the first Card can be read at once */
    STUDY,

    /** Study stays until the finished screen knows what to say */
    FINISHED,
}

private typealias ScreenScope = AnimatedContentTransitionScope<NavBackStackEntry>

/**
 * What [changes of screen][ScreenChange] look like, for every NavHost there is. They show where a screen came from, and nothing else.
 *
 * A page is laid out where it ends up before it moves: only how it is drawn changes on the way. With animations off every change
 * is a cut.
 *
 * NavHost only keeps the two pages for as long as they may need. They move on a [clock of their own][steadily], because a page that
 * takes long to build would use up NavHost's time before it is seen. Only a Back gesture is NavHost's: it knows where the finger is.
 *
 * @param changeOf what it is from the first entry to the second, and whether that leads back
 */
@Stable
internal class ScreenTransitions(
    private val context: Context,
    private val changeOf: (from: NavBackStackEntry, to: NavBackStackEntry, isBack: Boolean) -> ScreenChange,
) {
    private val motion = Motion { Animations.areAnimationsEnabled(context) }

    /** How each page on the screen last came or went. NavHost asks for the transitions before it composes the page. */
    private val moves = mutableMapOf<String, Move>()

    /** Whether the finished screen has something to show. The study screen stays drawn until then. */
    private var finishedIsReady by mutableStateOf(true)

    /** A page that comes is [Page]'s alone, which makes it move */
    val enter: ScreenScope.() -> EnterTransition = { EnterTransition.None }
    val exit: ScreenScope.() -> ExitTransition = { stay(move(isBack = false)) }
    val backExit: ScreenScope.() -> ExitTransition = { stay(move(isBack = true)) }
    val gestureExit: ScreenScope.() -> ExitTransition = { stay(move(isBack = true, byFinger = true)) }

    private fun ScreenScope.move(
        isBack: Boolean,
        byFinger: Boolean = false,
    ): Move {
        val (from, to) = initialState.id to targetState.id
        // once the finger is up NavHost asks again, as for any other Back
        moves[from]?.takeIf { it.byFinger && it == moves[to] && it.from == from }?.let { return it }
        val change = if (motion.enabled) changeOf(initialState, targetState, isBack) else ScreenChange.CUT
        return Move(change, from, to, byFinger).also {
            moves[from] = it
            moves[to] = it
        }
    }

    /** Keeps the page that leaves. What is seen of that is up to [Page]. */
    private fun stay(move: Move): ExitTransition {
        val course = move.change.leaving ?: return ExitTransition.None
        return fadeOut(motion.timed(1, delayMillis = if (move.byFinger) course.length else LONGEST_WAIT + course.length))
    }

    /** @param content is given how to draw the page. It goes as soon as the page is out of sight. */
    @Composable
    fun Page(
        scope: AnimatedVisibilityScope,
        entry: NavBackStackEntry,
        content: @Composable (Modifier) -> Unit,
    ) {
        val leaves = scope.transition.targetState != EnterExitState.Visible
        val move = moves[entry.id]
        val course = if (leaves) move?.change?.leaving else move?.change?.arriving
        val page = remember(entry.id) { PageLook(if (leaves || course == null) Look.InPlace else course.away) }
        DisposableEffect(entry.id) {
            onDispose { moves.remove(entry.id) }
        }
        if (move != null && course != null && !move.byFinger) {
            LaunchedEffect(move, leaves) {
                page.isGone = false
                if (move.change == ScreenChange.FINISHED) snapshotFlow { finishedIsReady }.first { it }
                // from where it is, if it was still on its way
                val from = page.look
                val to = if (leaves) course.away else Look.InPlace
                steadily(course.length) { page.look = course.look(from, to, it) }
                page.isGone = leaves
            }
        } else {
            SideEffect {
                page.look = Look.InPlace
                page.isGone = false
            }
        }
        val underFinger = if (course != null && move?.byFinger == true) lookUnderFinger(scope, entry, course, leaves) else null
        if (leaves && page.isGone) return

        val corners = MaterialTheme.foundation.shapes.dialog
        val toEnd = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
        content(
            Modifier.graphicsLayer {
                val now = underFinger?.invoke() ?: page.look
                alpha = now.alpha
                translationX = now.x.dp.toPx() * toEnd
                translationY = now.y.dp.toPx()
                scaleX = now.scale
                scaleY = now.scale
                shape = corners
                clip = now.scale < 1f
            },
        )
    }

    @Composable
    private fun lookUnderFinger(
        scope: AnimatedVisibilityScope,
        entry: NavBackStackEntry,
        course: Course,
        leaves: Boolean,
    ): () -> Look {
        val away by scope.transition.animateFloat({ motion.timed(course.length, LinearEasing) }, label = "back") {
            if (it == EnterExitState.Visible) 0f else 1f
        }
        val isOver = scope.transition.currentState == EnterExitState.Visible && !leaves
        LaunchedEffect(isOver) {
            if (isOver) moves.remove(entry.id)
        }
        return {
            if (leaves) {
                course.look(Look.InPlace, course.away, away * course.length)
            } else {
                course.look(course.away, Look.InPlace, (1f - away) * course.length)
            }
        }
    }

    /** The finished screen is on its way, and has yet to find out what to say */
    fun awaitFinished() {
        finishedIsReady = false
    }

    /** @param hasData returns once the finished screen has something to show. It is shown without it in the end. */
    @Composable
    fun FinishedGate(hasData: suspend () -> Unit) {
        LaunchedEffect(Unit) {
            withTimeoutOrNull(LONGEST_WAIT.toLong()) { hasData() }
            finishedIsReady = true
        }
    }

    private companion object {
        /** How long a page waits for the next one, before the next one comes without it */
        const val LONGEST_WAIT = 400
    }
}

/**
 * One change between two entries. NavHost can ask for the same one several times.
 *
 * @param byFinger whether it follows a Back gesture
 */
private data class Move(
    val change: ScreenChange,
    val from: String,
    val to: String,
    val byFinger: Boolean,
)

/** What is drawn of one page now */
@Stable
private class PageLook(
    first: Look,
) {
    var look by mutableStateOf(first)

    /** Whether it has left, and only NavHost still holds it */
    var isGone by mutableStateOf(false)
}

/**
 * @param x in dp, towards the end side
 * @param y in dp
 */
private data class Look(
    val alpha: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
) {
    companion object {
        val InPlace = Look()
    }
}

/**
 * The way of one page, to its place or from it
 *
 * @param away how it looks at the other end
 * @param length in milliseconds, as are [fadeAfter] and [fadeFor]
 */
private class Course(
    val away: Look,
    val length: Int,
    private val easing: Easing = Motion.Standard,
    private val fadeAfter: Int = 0,
    private val fadeFor: Int = length - fadeAfter,
) {
    fun look(
        from: Look,
        to: Look,
        time: Float,
    ): Look {
        val moved = easing.transform((time / length).coerceIn(0f, 1f))
        val faded = easing.transform(((time - fadeAfter) / fadeFor).coerceIn(0f, 1f))
        return Look(
            alpha = lerp(from.alpha, to.alpha, faded),
            x = lerp(from.x, to.x, moved),
            y = lerp(from.y, to.y, moved),
            scale = lerp(from.scale, to.scale, moved),
        )
    }
}

/** How far a page comes from, in dp */
private const val DISTANCE = 32f

private val ScreenChange.arriving: Course?
    get() =
        when (this) {
            ScreenChange.CUT -> null
            ScreenChange.BESIDE -> Course(Look(alpha = 0f), length = 40 + Motion.TAB, fadeAfter = 40)
            ScreenChange.INTO -> Course(Look(alpha = 0f, x = DISTANCE), Motion.FORWARD, Motion.Decelerate)
            ScreenChange.BACK -> Course(Look(alpha = 0f, x = -DISTANCE), Motion.BACK)
            ScreenChange.STUDY -> Course(Look(alpha = 0f), length = 120)
            ScreenChange.FINISHED -> Course(Look(alpha = 0f, y = 8f), length = 220, Motion.Decelerate)
        }

private val ScreenChange.leaving: Course?
    get() =
        when (this) {
            ScreenChange.CUT -> null
            ScreenChange.BESIDE, ScreenChange.STUDY -> Course(Look(alpha = 0f), length = 80)
            ScreenChange.INTO -> Course(Look(alpha = 0f, x = -DISTANCE), length = 100, Motion.Accelerate)
            ScreenChange.BACK -> Course(Look(alpha = 0f, x = DISTANCE, scale = 0.96f), Motion.BACK, fadeAfter = Motion.BACK - 150)
            ScreenChange.FINISHED -> Course(Look(alpha = 0f), Motion.QUICK)
        }

/**
 * Calls [onTime] in every frame with the milliseconds that have passed, up to [length].
 *
 * A frame that comes late does not count in full. What takes long to build, as a new screen can, would otherwise be seen only when
 * its movement is over.
 */
internal suspend fun steadily(
    length: Int,
    onTime: (Float) -> Unit,
) {
    // as slow as Android's settings ask for
    val scale = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
    var last = withFrameMillis { it }
    var passed = 0L
    while (passed < length * scale) {
        withFrameMillis { now ->
            passed += (now - last).coerceAtMost(LONGEST_STEP)
            last = now
            onTime((passed / scale).coerceAtMost(length.toFloat()))
        }
    }
    onTime(length.toFloat())
}

/** Two frames of a screen with 60 in a second */
private const val LONGEST_STEP = 34L
