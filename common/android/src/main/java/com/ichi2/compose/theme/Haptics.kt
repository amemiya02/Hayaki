// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.theme

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * What a finger feels, only where it lands on something that counts: never on tabs, rows, switches, menus and chips.
 * Compose itself gives the one for a long press.
 */
enum class Haptic {
    /** The Study button and a docked main action */
    MAIN_ACTION,

    /** Something is picked up, or put down */
    DRAG_START,
    DRAG_END,

    /** One step of a slider */
    STEP,

    /** The answer is shown, or the Card was known */
    TICK,

    /** Hard */
    HARD,

    /** Again */
    REJECT,
    ;

    val constant: Int
        get() =
            when (this) {
                MAIN_ACTION, HARD -> HapticFeedbackConstants.CONTEXT_CLICK
                TICK -> HapticFeedbackConstants.CLOCK_TICK
                REJECT -> since(Build.VERSION_CODES.R, HapticFeedbackConstants.LONG_PRESS) { HapticFeedbackConstants.REJECT }
                DRAG_START -> since(Build.VERSION_CODES.R, HapticFeedbackConstants.LONG_PRESS) { HapticFeedbackConstants.GESTURE_START }
                DRAG_END -> since(Build.VERSION_CODES.R, HapticFeedbackConstants.CLOCK_TICK) { HapticFeedbackConstants.GESTURE_END }
                STEP ->
                    since(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, HapticFeedbackConstants.CLOCK_TICK) {
                        HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
                    }
            }

    private inline fun since(
        version: Int,
        before: Int,
        constant: () -> Int,
    ): Int = if (Build.VERSION.SDK_INT >= version) constant() else before
}

fun View.perform(haptic: Haptic) {
    performHapticFeedback(haptic.constant)
}
