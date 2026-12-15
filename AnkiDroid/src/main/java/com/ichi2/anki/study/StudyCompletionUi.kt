// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.study

import androidx.fragment.app.FragmentActivity

/** Presents the end of a review session in the activity that owns its result. */
object StudyCompletionUi {
    fun openFinishedScreen(
        activity: FragmentActivity,
        sessionSummary: ReviewSessionSummary? = null,
    ) {
        activity.startActivity(FinishedFragment.getIntent(activity, sessionSummary = sessionSummary))
    }

    /** A study screen nobody awaits a result from (opened from a shortcut) ran out of Cards. */
    fun displayFromShortcut(activity: FragmentActivity) {
        openFinishedScreen(activity)
    }
}
