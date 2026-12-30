// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer.autoadvance

import com.ichi2.anki.asyncIO
import com.ichi2.anki.libanki.Card
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlin.time.Duration

/**
 * Implementation of the `Auto Advance` deck options
 *
 * A timer (in seconds) can be set to automatically trigger an action after it runs out,
 * either in the question side ([QuestionAction]) or in the answer side ([AnswerAction]).
 *
 * If a timer is set to 0, the corresponding action is not triggered.
 *
 * @see AutoAdvanceSettings
 */
class AutoAdvance(
    private val scope: CoroutineScope,
    private val listener: ActionListener,
    initialCard: Deferred<Card>,
) {
    /**
     * Listens to the `Auto Advance` actions set in Deck options,
     * which can be either a [QuestionAction] or a [AnswerAction].
     */
    fun interface ActionListener {
        suspend fun onAutoAdvanceAction(action: AutoAdvanceAction)
    }

    var isEnabled = false
        set(value) {
            field = value
            if (!value) {
                cancelQuestionAndAnswerActionJobs()
            }
        }

    /** Whether the Card can be seen. While a dialog is over it, no side is shown or rated behind that. */
    val isInFront = MutableStateFlow(true)
    private var questionActionJob: Job? = null
    private var answerActionJob: Job? = null

    /** Whether an action is going to be triggered */
    val isRunning get() = questionActionJob?.isActive == true || answerActionJob?.isActive == true

    private var settings =
        scope.asyncIO {
            AutoAdvanceSettings.createInstance(initialCard.await().currentDeckId())
        }

    private suspend fun durationToShowQuestionFor() = settings.await().durationToShowQuestionFor

    private suspend fun durationToShowAnswerFor() = settings.await().durationToShowAnswerFor

    private suspend fun questionAction() = settings.await().questionAction

    private suspend fun answerAction() = settings.await().answerAction

    suspend fun shouldWaitForAudio() = settings.await().waitForAudio

    /** Waits until the Card was [isInFront] for all of [duration]: starts again each time something was over it */
    private suspend fun waitInFront(duration: Duration) {
        isInFront
            .transformLatest { inFront ->
                if (!inFront) return@transformLatest
                delay(duration)
                emit(Unit)
            }.first()
    }

    fun cancelQuestionAndAnswerActionJobs() {
        questionActionJob?.cancel()
        answerActionJob?.cancel()
    }

    fun onCardChange(card: Card) {
        cancelQuestionAndAnswerActionJobs()
        settings =
            scope.asyncIO {
                AutoAdvanceSettings.createInstance(card.currentDeckId())
            }
    }

    suspend fun onShowQuestion() {
        cancelQuestionAndAnswerActionJobs()
        if (!durationToShowQuestionFor().isPositive() || !isEnabled) return

        questionActionJob =
            scope.launch {
                waitInFront(durationToShowQuestionFor())
                listener.onAutoAdvanceAction(questionAction())
            }
    }

    suspend fun onShowAnswer() {
        cancelQuestionAndAnswerActionJobs()
        if (!durationToShowAnswerFor().isPositive() || !isEnabled) return

        answerActionJob =
            scope.launch {
                waitInFront(durationToShowAnswerFor())
                listener.onAutoAdvanceAction(answerAction())
            }
    }
}
