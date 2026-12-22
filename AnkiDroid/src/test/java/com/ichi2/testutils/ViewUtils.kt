// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.testutils

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.test.core.app.ActivityScenario
import com.ichi2.anki.RobolectricTest.Companion.advanceRobolectricLooper

/**
 * Kotlin wrapper for [MotionEvent.obtain] allowing named arguments
 * @see MotionEvent.obtain
 */
@Suppress("SameParameterValue")
private fun obtainMotionEvent(
    downTime: Long,
    eventTime: Long,
    action: Int,
    x: Float,
    y: Float,
    metaState: Int,
): MotionEvent =
    MotionEvent.obtain(
        downTime,
        eventTime,
        action,
        x,
        y,
        metaState,
    )!!

/**
 * Runs [block] with a view displayed in an activity: laid out, and attached to a window so
 * [View.post] executes.
 *
 * @param height the height of the view, in pixels. Defaults to the height of the screen
 * @param createView creates the view. The activity is provided as the context, so the AnkiDroid
 * theme is applied
 */
fun <V : View> withViewOnScreen(
    height: Int = MATCH_PARENT,
    createView: (Context) -> V,
    block: (V) -> Unit,
) {
    Robolectric.registerTestActivity<EmptyAnkiActivity>()
    ActivityScenario.launch(EmptyAnkiActivity::class.java).use { scenario ->
        scenario.onActivity { activity ->
            val view = createView(activity)
            activity.setContentView(view, LayoutParams(MATCH_PARENT, height))
            advanceRobolectricLooper() // lay out
            block(view)
        }
    }
}

/** Dispatches a touch [action], such as [MotionEvent.ACTION_UP], at the view's origin */
fun View.dispatchTouch(action: Int) {
    dispatchTouchEvent(obtainMotionEvent(downTime = 0, eventTime = 0, action = action, x = 0f, y = 0f, metaState = 0))
}
