// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import anki.scheduler.SchedulingState
import com.ichi2.anki.libanki.UndoStepCounter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * The one [StudyBarNotice] the study bar shows in place of its counts, and how long it stays.
 * A new notice replaces the one showing.
 *
 * @param showRatings reads the "Show answer feedback" setting: whether a Rating shows the Undo chip
 */
class StudyBarNotices(
    private val scope: CoroutineScope,
    private val showRatings: () -> Boolean,
) {
    private val mutableCurrent = MutableStateFlow<StudyBarNotice?>(null)

    /** The notice showing, or `null` when the counts show */
    val current: StateFlow<StudyBarNotice?> = mutableCurrent.asStateFlow()

    private var hideJob: Job? = null

    /**
     * After a Rating: the Undo chip for [CHIP_VISIBLE]. When [showRatings] is off, [notice] is not
     * even worked out. Either way the Rating is the next answer a leech message was waiting for.
     */
    suspend fun onRated(notice: suspend () -> StudyBarNotice.Rated) {
        if (showRatings()) {
            show(notice(), CHIP_VISIBLE)
        } else {
            hideLeech()
        }
    }

    @Synchronized
    private fun hideLeech() {
        if ((mutableCurrent.value as? StudyBarNotice.Message)?.isLeech == true) hide()
    }

    /** Shows [text] for [MESSAGE_VISIBLE], or until the next Rating when [isLeech] */
    fun showMessage(
        text: String,
        isLeech: Boolean = false,
    ) = show(StudyBarNotice.Message(text, isLeech), if (isLeech) null else MESSAGE_VISIBLE)

    /**
     * The Undo chip was tapped: hides it and returns its Rating, or `null` if the chip had already
     * gone, so a second tap undoes nothing more.
     */
    @Synchronized
    fun takeUndo(): StudyBarNotice.Rated? {
        val rated = mutableCurrent.value as? StudyBarNotice.Rated ?: return null
        hide()
        return rated
    }

    @Synchronized
    fun hide() {
        hideJob?.cancel()
        hideJob = null
        mutableCurrent.value = null
    }

    /** Hides the Undo chip if one is showing, leaving messages untouched. */
    @Synchronized
    fun hideRated() {
        if (mutableCurrent.value is StudyBarNotice.Rated) hide()
    }

    /**
     * Drops the Undo chip once the collection's undo head has moved past the Rating it represents
     * (or undo is no longer available). Stale callbacks from before the Rating are ignored.
     */
    @Synchronized
    fun dropRatedUnlessStep(
        undoAvailable: Boolean,
        lastStep: UndoStepCounter,
    ) {
        val rated = mutableCurrent.value as? StudyBarNotice.Rated ?: return
        if (!undoAvailable || (rated.undoStep != 0 && lastStep > rated.undoStep)) {
            hide()
        }
    }

    @Synchronized
    private fun show(
        notice: StudyBarNotice,
        visibleFor: Duration?,
    ) {
        hideJob?.cancel()
        mutableCurrent.value = notice
        hideJob =
            visibleFor?.let {
                scope.launch {
                    delay(it)
                    mutableCurrent.compareAndSet(notice, null)
                }
            }
    }

    companion object {
        /** The chip grows in, holds, then collapses (docs/redesign/ink-and-signal.md 4.7) */
        val CHIP_ENTER = 180.milliseconds
        val CHIP_HOLD = 1600.milliseconds
        val CHIP_EXIT = 220.milliseconds

        /** A message holds longer than the chip: it has more to read */
        val MESSAGE_HOLD = 2500.milliseconds

        /** How long a notice is shown before it starts to leave: its way in, then its hold */
        val CHIP_VISIBLE = CHIP_ENTER + CHIP_HOLD
        val MESSAGE_VISIBLE = CHIP_ENTER + MESSAGE_HOLD
    }
}

/**
 * Seconds until a Card in this state is due again, as the Engine schedules it: the same reading
 * of the state as libanki's `Scheduler.nextIvl`.
 */
internal fun SchedulingState.secondsUntilDue(): Long =
    when (kindCase) {
        SchedulingState.KindCase.FILTERED ->
            when (filtered.kindCase) {
                SchedulingState.Filtered.KindCase.PREVIEW -> filtered.preview.scheduledSecs.toLong()
                else -> filtered.rescheduling.originalState.secondsUntilDue()
            }
        else -> normal.secondsUntilDue()
    }

private fun SchedulingState.Normal.secondsUntilDue(): Long =
    when (kindCase) {
        SchedulingState.Normal.KindCase.LEARNING -> learning.scheduledSecs.toLong()
        SchedulingState.Normal.KindCase.REVIEW -> review.scheduledDays * SECONDS_PER_DAY
        SchedulingState.Normal.KindCase.RELEARNING -> relearning.learning.scheduledSecs.toLong()
        else -> 0
    }

private const val SECONDS_PER_DAY = 86_400L
