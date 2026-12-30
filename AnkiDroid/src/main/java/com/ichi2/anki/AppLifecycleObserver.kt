// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.ichi2.widget.WidgetStatus
import com.ichi2.widget.cardanalysis.CardAnalysisWidget
import com.ichi2.widget.deckpicker.DeckPickerWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber

class AppLifecycleObserver(
    private val context: Context,
) : DefaultLifecycleObserver {
    /** The study queues changed while the app covered the Deck widgets. */
    private var deckWidgetsAreStale = false

    /**
     * Refreshes the Deck widgets, or leaves it to [onStop] while the app covers them: each widget reads
     * the whole Deck tree on the queue the next Card needs.
     */
    fun onStudyQueuesChanged() {
        deckWidgetsAreStale = true
        val appState = ProcessLifecycleOwner.get().lifecycle.currentState
        if (!appState.isAtLeast(Lifecycle.State.STARTED)) refreshStaleDeckWidgets()
    }

    private fun refreshStaleDeckWidgets() {
        if (!deckWidgetsAreStale) return
        deckWidgetsAreStale = false
        DeckPickerWidget.updateDeckPickerWidgets(context)
        CardAnalysisWidget.updateCardAnalysisWidgets(context)
    }

    override fun onStop(owner: LifecycleOwner) {
        super.onStop(owner)

        if (owner.lifecycle.currentState == Lifecycle.State.DESTROYED) return

        // A sync may hold the collection queue. Keep the main thread free to handle
        // WorkManager's foreground service timeout while waiting for the collection.
        owner.lifecycleScope.launch {
            try {
                if (CollectionManager.withOpenColOrNull { true } == true) {
                    WidgetStatus.updateInBackground(context)
                    refreshStaleDeckWidgets()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e)
            }
        }
    }
}
