// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import anki.scheduler.CardAnswer.Rating
import com.ichi2.compose.theme.Haptic
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.perform
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import com.ichi2.anki.common.android.R as CommonR

/**
 * Show answer, then Again, Hard, Good and Easy, in the same place at the bottom of the study screen.
 *
 * The area keeps the answer buttons' height on both sides, so the Card does not move when the
 * answer is shown; Show answer has the same 64dp height and 16dp corners as the Ratings and sits
 * in the exact box of [com.ichi2.compose.ui.DockedAction].
 *
 * On reveal, Show answer fades out in 60ms while the Ratings fade in and scale from 0.985 to 1 in
 * 90ms decelerate so the area is never empty. After a Rating ([pendingRating] != null), the chosen
 * Rating holds its press while the others dim to 50% in 60ms until the next Card's question paints,
 * at which point Show answer replaces them in a single frame without a fade. A tap while
 * [pendingRating] is set counts as tapping Show answer for the next Card.
 *
 * With large text, and where it [isNarrow], the four answer buttons take two rows.
 */
@Composable
fun AnswerArea(
    isAnswerShown: Boolean,
    nextTimes: AnswerButtonsNextTime?,
    onRatingClicked: (Rating) -> Unit,
    onShowAnswerClicked: () -> Unit,
    modifier: Modifier = Modifier,
    cardKey: Int = 0,
    pendingRating: Rating? = null,
    showHardAndEasyButtons: Boolean = true,
    isNarrow: Boolean = false,
    inStudyBar: Boolean = false,
    buttonsHeightPercentage: Int = 100,
    onShowAnswerPressTooShort: () -> Unit = {},
    showAnswerMinimumPressMs: Int = 0,
    doubleTapIntervalMs: Int = 0,
) {
    val foundation = MaterialTheme.foundation
    val motion = foundation.motion
    val spacing = foundation.spacing
    val view = LocalView.current

    // Reveal: Show answer fades 1 -> 0 in 60ms while Ratings fade 0 -> 1 and scale .985 -> 1 in 90ms decelerate.
    // Next Card (isAnswerShown -> false): instant swap in the frame the next question is painted.
    val showAnswerAlpha by animateFloatAsState(
        targetValue = if (isAnswerShown) 0f else 1f,
        animationSpec = if (isAnswerShown && motion.enabled) motion.timed(REVEAL_EXIT_MILLIS, LinearEasing) else snap(),
        label = "show answer exit",
    )
    val ratingsRevealProgress by animateFloatAsState(
        targetValue = if (isAnswerShown) 1f else 0f,
        animationSpec = if (isAnswerShown && motion.enabled) motion.quick(Motion.Decelerate) else snap(),
        label = "ratings reveal",
    )

    // "Double tap time interval": a press that follows the last one too soon is a slip, not an answer
    val scope = rememberCoroutineScope()
    var isCoolingDown by remember { mutableStateOf(false) }
    val guarded: (() -> Unit) -> Unit = { action ->
        if (!isCoolingDown) {
            action()
            if (doubleTapIntervalMs > 0) {
                isCoolingDown = true
                scope.launch {
                    delay(doubleTapIntervalMs.milliseconds)
                    isCoolingDown = false
                }
            }
        }
    }
    val reveal by rememberUpdatedState {
        guarded {
            view.perform(Haptic.TICK)
            onShowAnswerClicked()
        }
    }
    val pressTooShort by rememberUpdatedState(onShowAnswerPressTooShort)
    val areaPadding =
        if (inStudyBar) {
            Modifier.padding(vertical = 4.dp)
        } else {
            Modifier.padding(top = 12.dp, bottom = 8.dp)
        }
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Box(
            modifier =
                modifier
                    .fillMaxWidth()
                    .relativeHeight(buttonsHeightPercentage)
                    .then(areaPadding),
        ) {
            val signals = LocalHayakiSignals.current
            val inTwoRows = showHardAndEasyButtons && (isNarrow || LocalDensity.current.fontScale >= TWO_ROWS_FONT_SCALE)

            fun rateOrQueueReveal(rating: Rating) {
                if (pendingRating != null) {
                    reveal()
                    return
                }
                guarded {
                    val haptic =
                        when (rating) {
                            Rating.AGAIN -> Haptic.REJECT
                            Rating.HARD -> Haptic.HARD
                            Rating.GOOD, Rating.EASY, Rating.UNRECOGNIZED -> Haptic.TICK
                        }
                    view.perform(haptic)
                    onRatingClicked(rating)
                }
            }

            key(cardKey, isAnswerShown) {
                val firstRatings: @Composable RowScope.() -> Unit = {
                    RatingButton(
                        rating = Rating.AGAIN,
                        easeName = CommonR.string.ease_button_again,
                        nextTime = nextTimes?.again,
                        signal = signals.learning,
                        tint = signals.learningTint,
                        isAnchor = false,
                        pendingRating = pendingRating,
                    ) {
                        rateOrQueueReveal(Rating.AGAIN)
                    }
                    if (showHardAndEasyButtons) {
                        RatingButton(
                            rating = Rating.HARD,
                            easeName = CommonR.string.ease_button_hard,
                            nextTime = nextTimes?.hard,
                            signal = signals.hard,
                            tint = signals.hardTint,
                            isAnchor = false,
                            pendingRating = pendingRating,
                        ) {
                            rateOrQueueReveal(Rating.HARD)
                        }
                    }
                }
                val remainingRatings: @Composable RowScope.() -> Unit = {
                    RatingButton(
                        rating = Rating.GOOD,
                        easeName = CommonR.string.ease_button_good,
                        nextTime = nextTimes?.good,
                        signal = signals.due,
                        tint = signals.dueTint,
                        isAnchor = true,
                        pendingRating = pendingRating,
                    ) {
                        rateOrQueueReveal(Rating.GOOD)
                    }
                    if (showHardAndEasyButtons) {
                        RatingButton(
                            rating = Rating.EASY,
                            easeName = CommonR.string.ease_button_easy,
                            nextTime = nextTimes?.easy,
                            signal = signals.new,
                            tint = signals.newTint,
                            isAnchor = false,
                            pendingRating = pendingRating,
                        ) {
                            rateOrQueueReveal(Rating.EASY)
                        }
                    }
                }
                Column(
                    modifier =
                        Modifier
                            .invisibleIf(!isAnswerShown)
                            .graphicsLayer {
                                alpha = ratingsRevealProgress
                                val scale = REVEAL_START_SCALE + (1f - REVEAL_START_SCALE) * ratingsRevealProgress
                                scaleX = scale
                                scaleY = scale
                            },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (inTwoRows) {
                        RatingRow(firstRatings)
                        RatingRow(remainingRatings)
                    } else {
                        RatingRow {
                            firstRatings()
                            remainingRatings()
                        }
                    }
                }
            }

            // Show answer: same 64dp height and 16dp corners as the Ratings, aligned to the bottom row in two-row mode
            val showAnswerVisible = !isAnswerShown || showAnswerAlpha > 0f
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomCenter) {
                key(cardKey) {
                    val interactions = remember { MutableInteractionSource() }
                    val pressed by interactions.collectIsPressedAsState()
                    val pressScale by animateFloatAsState(
                        targetValue = if (pressed && motion.enabled) Motion.PRESSED_BUTTON else 1f,
                        animationSpec = motion.press(),
                        label = "show answer press",
                    )
                    Button(
                        onClick = { if (!isAnswerShown) reveal() },
                        interactionSource = interactions,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .then(
                                    if (inTwoRows) {
                                        Modifier.heightIn(min = spacing.answerButton)
                                    } else {
                                        Modifier.fillMaxHeight()
                                    },
                                ).invisibleIf(!showAnswerVisible)
                                .then(if (isAnswerShown) Modifier.clearAndSetSemantics {} else Modifier)
                                .graphicsLayer {
                                    alpha = showAnswerAlpha
                                    scaleX = pressScale
                                    scaleY = pressScale
                                }.pointerInput(showAnswerMinimumPressMs, isAnswerShown) {
                                    if (showAnswerMinimumPressMs <= 0 || isAnswerShown) return@pointerInput
                                    awaitEachGesture {
                                        awaitFirstDown(pass = PointerEventPass.Initial)
                                        val endedBeforeMinimum =
                                            withTimeoutOrNull(showAnswerMinimumPressMs.toLong()) {
                                                // Intercept the physical release before Button's tap handler.
                                                waitForUpOrCancellation(PointerEventPass.Initial)?.let { up ->
                                                    up.consume()
                                                    pressTooShort()
                                                }
                                                true
                                            }
                                        if (endedBeforeMinimum == null) {
                                            reveal()
                                            waitForUpOrCancellation(PointerEventPass.Initial)?.consume()
                                        }
                                    }
                                },
                        shape = foundation.shapes.large,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = foundation.colors.primary,
                                contentColor = foundation.colors.onPrimary,
                            ),
                        elevation = null,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                    ) {
                        Text(stringResource(CommonR.string.show_answer), style = foundation.type.answer, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun RatingRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = MaterialTheme.foundation.spacing.answerButton),
        horizontalArrangement = Arrangement.spacedBy(RATING_SPACING),
        content = content,
    )
}

/** How many pixels [columns] Ratings beside each other need, so that none breaks inside a word */
@Composable
internal fun ratingsMinWidth(columns: Int): Int {
    val names =
        listOf(
            stringResource(CommonR.string.ease_button_again),
            stringResource(CommonR.string.ease_button_hard),
            stringResource(CommonR.string.ease_button_good),
            stringResource(CommonR.string.ease_button_easy),
        )
    val style = MaterialTheme.foundation.type.answer
    val measurer = rememberTextMeasurer()
    val widestWord =
        remember(names, style, measurer) {
            names.flatMap { it.split(' ') }.maxOf { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width }
        }
    return with(LocalDensity.current) {
        columns * (widestWord + RATING_PADDING.roundToPx() * 2) + (columns - 1) * RATING_SPACING.roundToPx()
    }
}

/**
 * The Rating's name in its signal colour on the signal's opaque tint, so the name keeps its
 * contrast whatever the Theme. The time until the Card comes back sits above the name.
 * Good, the [isAnchor], carries a border in its signal colour. A press settles the button
 * slightly, so the thumb feels it land; after rating, the chosen Rating holds its pressed
 * tint (24%) and scale while the other Ratings dim to 50% in 60ms.
 */
@Composable
private fun RowScope.RatingButton(
    rating: Rating,
    @StringRes easeName: Int,
    nextTime: String?,
    signal: Color,
    tint: Color,
    isAnchor: Boolean,
    pendingRating: Rating?,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val motion = foundation.motion
    val shape = foundation.shapes.large
    val name = stringResource(easeName)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isChosen = pendingRating == rating
    val isDimmed = pendingRating != null && !isChosen
    val scale by animateFloatAsState(
        targetValue = if ((isPressed || isChosen) && motion.enabled) Motion.PRESSED_RATING else 1f,
        animationSpec = motion.press(),
        label = "answer press",
    )
    val buttonAlpha by animateFloatAsState(
        targetValue = if (isDimmed) OTHER_RATING_DIM_ALPHA else 1f,
        animationSpec = if (isDimmed && motion.enabled) motion.timed(REVEAL_EXIT_MILLIS) else snap(),
        label = "other rating dim",
    )
    val baseSurface =
        if (tint.luminance() > 0.5f) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val backgroundColor = if (isChosen) signal.copy(alpha = CHOSEN_TINT_ALPHA).compositeOver(baseSurface) else tint
    val text =
        buildAnnotatedString {
            if (nextTime != null) {
                val label = foundation.type.label
                withStyle(
                    SpanStyle(
                        fontSize = label.fontSize,
                        fontWeight = label.fontWeight,
                        fontFeatureSettings = "tnum",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) {
                    append(nextTime)
                }
                // one Text keeps the time and the name together for screen readers
                append("\n")
            }
            append(name)
        }
    Box(
        modifier =
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = buttonAlpha
                }.clip(shape)
                .background(backgroundColor)
                .then(if (isAnchor) Modifier.border(width = ANCHOR_BORDER, color = signal, shape = shape) else Modifier)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = signal),
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = RATING_PADDING, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            // each line takes the direction of its own text, so `<10m` reads the same in Arabic
            style = foundation.type.answer.copy(textDirection = TextDirection.Content),
            color = signal,
            textAlign = TextAlign.Center,
        )
    }
}

/** From this text size on, the Ratings take two rows of two */
private const val TWO_ROWS_FONT_SCALE = 1.75f

private val RATING_SPACING = 8.dp
private val RATING_PADDING = 2.dp

/** Good's border, in its signal colour */
private val ANCHOR_BORDER = 1.5.dp

/** Reveal fade-out of Show answer and dim of unchosen Ratings */
private const val REVEAL_EXIT_MILLIS = 60

/** Scale the Ratings start from as they arrive on reveal */
private const val REVEAL_START_SCALE = 0.985f

/** Chosen Rating's signal tint strength while waiting for the next question to paint */
private const val CHOSEN_TINT_ALPHA = 0.24f

/** Unchosen Ratings' opacity while waiting for the next question to paint */
private const val OTHER_RATING_DIM_ALPHA = 0.5f

private fun Modifier.relativeHeight(percentage: Int): Modifier {
    if (percentage <= 100) return this
    return layout { measurable, constraints ->
        val height =
            (measurable.minIntrinsicHeight(constraints.maxWidth) * percentage / 100)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
        val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}

private fun Modifier.invisibleIf(invisible: Boolean): Modifier {
    if (!invisible) return this
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {}
    }
}
