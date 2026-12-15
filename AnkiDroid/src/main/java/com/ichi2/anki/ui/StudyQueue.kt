// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.libanki.sched.Counts
import com.ichi2.anki.libanki.sched.Counts.Queue
import com.ichi2.compose.theme.HayakiSignals

/** New, Learning or Due, as the Engine translates them */
internal fun Queue.title(): String =
    when (this) {
        Queue.NEW -> TR.actionsNew()
        Queue.LRN -> TR.schedulingLearning()
        Queue.REV -> TR.decksReviewHeader()
    }

@Composable
internal fun Queue.label(): String = remember(this) { title() }

/** The queue's signal colour, the same in every Theme */
internal fun Queue.color(signals: HayakiSignals): Color =
    when (this) {
        Queue.NEW -> signals.new
        Queue.LRN -> signals.learning
        Queue.REV -> signals.due
    }

internal fun Counts.of(queue: Queue): Int =
    when (queue) {
        Queue.NEW -> new
        Queue.LRN -> lrn
        Queue.REV -> rev
    }
