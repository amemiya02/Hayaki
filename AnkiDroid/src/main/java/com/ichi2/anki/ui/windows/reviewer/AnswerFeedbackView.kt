// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.animation.OvershootInterpolator
import androidx.appcompat.widget.AppCompatImageView
import androidx.interpolator.view.animation.FastOutLinearInInterpolator
import anki.scheduler.CardAnswer.Rating
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.R
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.utils.ext.setDuration
import com.ichi2.anki.utils.postDelayed
import kotlin.time.Duration.Companion.milliseconds
import com.ichi2.anki.common.android.R as CommonR

class AnswerFeedbackView : AppCompatImageView {
    constructor(context: Context) : this(context, null)
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, 0)
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr)

    private val fadeOut =
        Runnable {
            if (!Animations.areAnimationsEnabled(context)) {
                visibility = GONE
                return@Runnable
            }
            animate()
                .alpha(0f)
                .setDuration(FADE_OUT_DURATION)
                .setInterpolator(FastOutLinearInInterpolator())
                .withEndAction { visibility = GONE }
                .start()
        }

    /**
     * Shows the icon of [rating] for 800ms
     * with a quick fade in, brief hold, then gentle fade out.
     */
    fun show(rating: Rating) {
        val (iconRes, tintAttr) =
            when (rating) {
                Rating.AGAIN -> R.drawable.symbol_close_again to CommonR.attr.foundationAnswerAgain
                Rating.HARD -> R.drawable.symbol_check_small_hard to CommonR.attr.foundationAnswerHard
                Rating.GOOD -> R.drawable.symbol_check_good to CommonR.attr.foundationAnswerGood
                Rating.EASY -> R.drawable.symbol_done_all_easy to CommonR.attr.foundationAnswerEasy
                Rating.UNRECOGNIZED -> throw IllegalArgumentException("Invalid rating")
            }
        setImageResource(iconRes)
        imageTintList = ColorStateList.valueOf(MaterialColors.getColor(context, tintAttr, "AnswerFeedback"))
        animate().cancel()
        removeCallbacks(fadeOut)
        visibility = VISIBLE

        if (!Animations.areAnimationsEnabled(context)) {
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            postDelayed(fadeOut, FADE_IN_DURATION + HOLD_DURATION + FADE_OUT_DURATION)
            return
        }

        alpha = 0f
        scaleX = 0.80f
        scaleY = 0.80f
        animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(FADE_IN_DURATION)
            .setInterpolator(OvershootInterpolator(1.6f))
            .withEndAction { postDelayed(fadeOut, HOLD_DURATION) }
            .start()
    }

    companion object {
        private val FADE_IN_DURATION = 150.milliseconds
        private val HOLD_DURATION = 400.milliseconds
        private val FADE_OUT_DURATION = 250.milliseconds
    }
}
