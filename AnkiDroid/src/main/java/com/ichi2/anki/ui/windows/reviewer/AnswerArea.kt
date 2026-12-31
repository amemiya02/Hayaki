// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.common.android.Animations
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import com.ichi2.anki.common.android.R as CommonR

/**
 * Show answer, then Again, Hard, Good and Easy, in the same place at the bottom of the study screen.
 *
 * The area keeps the answer buttons' height on both sides, so the Card does not move when the
 * answer is shown; Show answer sits at the bottom of it, where the answer buttons will be.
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
    showHardAndEasyButtons: Boolean = true,
    isNarrow: Boolean = false,
    buttonsHeightPercentage: Int = 100,
    onShowAnswerPressTooShort: () -> Unit = {},
    showAnswerMinimumPressMs: Int = 0,
    doubleTapIntervalMs: Int = 0,
) {
    val foundation = MaterialTheme.foundation
    val spacing = foundation.spacing
    val context = LocalContext.current
    val view = LocalView.current
    val animatePress = remember(context) { Animations.areAnimationsEnabled(context) }
    // Subtle 90ms crossfade + scale within the 120ms Answer Rule so reveal feels crisp without moving the card
    val answerRevealProgress by animateFloatAsState(
        targetValue = if (isAnswerShown) 1f else 0f,
        animationSpec = tween(durationMillis = if (animatePress) PRESS_MILLIS else 0),
        label = "answer reveal",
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
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onShowAnswerClicked()
        }
    }
    val pressTooShort by rememberUpdatedState(onShowAnswerPressTooShort)
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Box(
            modifier =
                modifier
                    .fillMaxWidth()
                    .relativeHeight(buttonsHeightPercentage)
                    .padding(top = 6.dp, bottom = 8.dp),
        ) {
            val signals = LocalHayakiSignals.current
            val inTwoRows = showHardAndEasyButtons && (isNarrow || LocalDensity.current.fontScale >= TWO_ROWS_FONT_SCALE)

            fun rate(rating: Rating) =
                guarded {
                    val haptic =
                        when (rating) {
                            Rating.AGAIN ->
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    HapticFeedbackConstants.REJECT
                                } else {
                                    HapticFeedbackConstants.LONG_PRESS
                                }
                            Rating.HARD -> HapticFeedbackConstants.CONTEXT_CLICK
                            Rating.GOOD, Rating.EASY, Rating.UNRECOGNIZED -> HapticFeedbackConstants.CLOCK_TICK
                        }
                    view.performHapticFeedback(haptic)
                    onRatingClicked(rating)
                }
            val firstRatings: @Composable RowScope.() -> Unit = {
                RatingButton(
                    CommonR.string.ease_button_again,
                    nextTimes?.again,
                    signals.learning,
                    signals.learningTint,
                    isAnchor = false,
                    animatePress = animatePress,
                ) {
                    rate(Rating.AGAIN)
                }
                if (showHardAndEasyButtons) {
                    RatingButton(
                        CommonR.string.ease_button_hard,
                        nextTimes?.hard,
                        signals.hard,
                        signals.hardTint,
                        isAnchor = false,
                        animatePress = animatePress,
                    ) {
                        rate(Rating.HARD)
                    }
                }
            }
            val remainingRatings: @Composable RowScope.() -> Unit = {
                RatingButton(
                    CommonR.string.ease_button_good,
                    nextTimes?.good,
                    signals.due,
                    signals.dueTint,
                    isAnchor = true,
                    animatePress = animatePress,
                ) {
                    rate(Rating.GOOD)
                }
                if (showHardAndEasyButtons) {
                    RatingButton(
                        CommonR.string.ease_button_easy,
                        nextTimes?.easy,
                        signals.new,
                        signals.newTint,
                        isAnchor = false,
                        animatePress = animatePress,
                    ) {
                        rate(Rating.EASY)
                    }
                }
            }
            Column(
                modifier =
                    Modifier
                        .invisibleIf(!isAnswerShown)
                        .graphicsLayer {
                            alpha = answerRevealProgress
                            val scale = 0.985f + 0.015f * answerRevealProgress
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
            // where the (last row of) Ratings will be
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomCenter) {
                Button(
                    onClick = reveal,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(if (inTwoRows) 0.5f else 1f)
                            .padding(top = spacing.answerButton - spacing.primaryButton)
                            .invisibleIf(isAnswerShown)
                            .pointerInput(showAnswerMinimumPressMs) {
                                if (showAnswerMinimumPressMs <= 0) return@pointerInput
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
                    shape = ANSWER_BUTTON_SHAPE,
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
 * slightly, so the thumb feels it land.
 */
@Composable
private fun RowScope.RatingButton(
    @StringRes easeName: Int,
    nextTime: String?,
    signal: Color,
    tint: Color,
    isAnchor: Boolean,
    animatePress: Boolean,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val shape = ANSWER_BUTTON_SHAPE
    val name = stringResource(easeName)
    val interactionSource = remember { MutableInteractionSource() }
    val pressEffect =
        if (animatePress) {
            val isPressed by interactionSource.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (isPressed) PRESSED_SCALE else 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 900f),
                label = "answer press",
            )
            Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
        } else {
            Modifier
        }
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
                .then(pressEffect)
                .clip(shape)
                .background(tint)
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

/** Show answer and the Ratings that take its place have the same corners (docs/redesign/ink-and-signal.md §5.5) */
private val ANSWER_BUTTON_SHAPE = RoundedCornerShape(16.dp)

/** From this text size on, the Ratings take two rows of two */
private const val TWO_ROWS_FONT_SCALE = 1.75f

private val RATING_SPACING = 8.dp
private val RATING_PADDING = 2.dp

/** Good's border, in its signal colour */
private val ANCHOR_BORDER = 1.5.dp

/** How far a pressed answer button settles, and how fast: well inside the 120ms answering budget */
private const val PRESSED_SCALE = 0.96f
private const val PRESS_MILLIS = 90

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
