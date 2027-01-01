// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.study

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.os.BundleCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.setFragmentResultListener
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import anki.collection.OpChanges
import anki.scheduler.UnburyDeckRequest
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.common.destinations.DeferredNavigation
import com.ichi2.anki.common.destinations.ReviewDeckDestination
import com.ichi2.anki.common.destinations.StudyOptionsDestination
import com.ichi2.anki.common.destinations.navigate
import com.ichi2.anki.common.destinations.toIntent
import com.ichi2.anki.dialogs.customstudy.CustomStudyDialog
import com.ichi2.anki.dialogs.customstudy.CustomStudyDialog.CustomStudyAction
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.navigation.finishScreen
import com.ichi2.anki.navigation.hasScreenResultCaller
import com.ichi2.anki.observability.ChangeManager
import com.ichi2.anki.pages.CongratsRefreshState
import com.ichi2.anki.pages.CongratsViewModel
import com.ichi2.anki.pages.UnburyState
import com.ichi2.anki.utils.ext.collectInViewLifecycle
import com.ichi2.anki.utils.ext.showDialogFragment
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.ui.dialogs.DialogChoice
import com.ichi2.compose.ui.dialogs.ErrorDialog
import com.ichi2.compose.ui.dialogs.SingleChoiceDialog
import com.ichi2.compose.ui.dialogs.createPaperDialog
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * The finished screen ([FinishedScreen]): shown when a study session runs out of Cards and when
 * a finished Deck is tapped on the deck list. It replaced the Engine's congratulations page.
 */
class FinishedFragment :
    Fragment(),
    ChangeManager.Subscriber {
    private val viewModel by viewModels<CongratsViewModel>()
    private var openedStudyOptions = false
    private var lastRequestedStudyDeckId: DeckId? = null
    private val sessionSummary: ReviewSessionSummary?
        get() =
            arguments?.let {
                BundleCompat.getParcelable(
                    it,
                    ReviewSessionSummary.EXTRA_SESSION_SUMMARY,
                    ReviewSessionSummary::class.java,
                )
            }

    init {
        ChangeManager.subscribe(this)
    }

    override fun opExecuted(
        changes: OpChanges,
        handler: Any?,
    ) {
        // typically due to 'day rollover'. handler !== viewModel excludes changes this
        // screen caused itself (eg. unburying), which are already handled directly
        if (changes.studyQueues && handler !== viewModel) {
            Timber.i("study queues updated")
            viewModel.onStudyQueuesChanged()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val summary = sessionSummary
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AnkiDroidTheme {
                    val state by viewModel.finishedState.collectAsStateWithLifecycle()
                    state?.let {
                        FinishedScreen(state = it, actions = finishedActions, sessionSummary = summary)
                    }
                }
            }
        }
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        // the fragment outlives its view while another screen covers it, so collecting in its own
        // lifecycle would add one more collector on each return
        viewModel.onError.collectInViewLifecycle { errorMessage ->
            createPaperDialog(requireContext()) { dialog ->
                ErrorDialog(getString(CommonString.vague_error), errorMessage, onDismissRequest = dialog::dismiss)
            }.show()
        }

        viewModel.unburyState.collectInViewLifecycle(Lifecycle.State.CREATED) { state ->
            when (state) {
                UnburyState.OpenStudy -> openStudyScreenAndFinish(useNextDeckStart = false)
                UnburyState.SelectMode -> showUnburyModes()
            }
        }

        viewModel.openStudy.collectInViewLifecycle {
            val nextDeckId =
                viewModel.finishedState.value
                    ?.nextDeck
                    ?.id
            val isNextDeck = lastRequestedStudyDeckId != null && lastRequestedStudyDeckId == nextDeckId
            lastRequestedStudyDeckId = null
            openStudyScreenAndFinish(useNextDeckStart = isNextDeck)
        }

        viewModel.deckOptionsDestination.collectInViewLifecycle { destination -> navigate(destination) }

        // a rebuild triggered elsewhere (eg. deck options) while this screen wasn't visible may
        // have been missed, so recheck on every STARTED entry instead of trusting only the
        // opExecuted callback. Launched from inside repeatOnLifecycle so the collector is
        // guaranteed active before it emits (congratsRefreshState has no replay cache, so
        // emitting with no active collector silently drops the event).
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    // read once per STARTED, not on a timer: a polling loop never lets a
                    // test scheduler's virtual time settle. The screen counts down to the next Card
                    // itself, and asks for a new state when it is ready.
                    viewModel.loadFinishedState()
                    viewModel.refreshIfNeeded()
                }
                viewModel.congratsRefreshState.collect { state ->
                    when (state) {
                        CongratsRefreshState.ReloadPage -> viewModel.loadFinishedState()
                        CongratsRefreshState.DeckHasCardsToStudy -> {
                            if (sessionSummary != null) {
                                viewModel.loadFinishedState()
                            } else {
                                openStudyOptionsAndFinish()
                            }
                        }
                    }
                }
            }
        }

        setFragmentResultListener(REQUEST_CUSTOM_STUDY) { _, bundle ->
            when (CustomStudyAction.fromBundle(bundle)) {
                CustomStudyAction.CUSTOM_STUDY_SESSION,
                CustomStudyAction.EXTEND_STUDY_LIMITS,
                -> openStudyOptionsAndFinish()
            }
        }
    }

    /** Returns once there is something to show */
    internal suspend fun awaitState() {
        viewModel.finishedState.filterNotNull().first()
    }

    private val finishedActions =
        object : FinishedActions {
            override fun onBack() = finishScreen()

            override fun onStudy(deckId: DeckId) {
                lastRequestedStudyDeckId = deckId
                viewModel.onStudy(deckId)
            }

            override fun onCustomStudy() = this@FinishedFragment.onCustomStudy()

            override fun onDeckOptions() = viewModel.onDeckOptions()

            override fun onUnbury() = viewModel.onUnbury()

            override fun onRebuild() = viewModel.onRebuild()

            override fun onEmpty() = viewModel.onEmpty()

            override fun onNextCardReady() = viewModel.onNextCardReady()
        }

    private fun showUnburyModes() {
        val unburyOptions =
            listOf(
                TR.studyingManuallyBuriedCards(),
                TR.studyingBuriedSiblings(),
                TR.studyingAllBuriedCards(),
            )
        val modes = listOf(UnburyDeckRequest.Mode.USER_ONLY, UnburyDeckRequest.Mode.SCHED_ONLY, UnburyDeckRequest.Mode.ALL)
        createPaperDialog(requireContext()) { dialog ->
            SingleChoiceDialog(
                title = TR.studyingWhatWouldYouLikeToUnbury(),
                choices = unburyOptions.map { DialogChoice(it) },
                selectedIndex = null,
                onSelect = { index ->
                    dialog.dismiss()
                    viewModel.onUnburyModeSelected(modes[index])
                },
                onDismissRequest = dialog::dismiss,
            )
        }.show()
    }

    /** Goes straight on to studying the selected Deck. The Deck Picker reopens the study screen itself. */
    private fun openStudyScreenAndFinish(useNextDeckStart: Boolean) {
        Timber.i("opening the study screen")
        val start = if (useNextDeckStart) viewModel.finishedState.value?.nextDeckStart else null
        if (hasScreenResultCaller()) {
            val data = start?.let { Intent().putExtra(EXTRA_STUDY_START, it) }
            finishScreen(RESULT_STUDY_SELECTED_DECK, data)
            return
        }
        val host = requireActivity()
        finishScreen()
        host.startActivity(with(DeferredNavigation) { ReviewDeckDestination.CurrentDeck(start).toIntent() })
    }

    /**
     * Custom study asks for this twice: with its result, and because the study queues changed.
     * Study options must open once.
     */
    private fun openStudyOptionsAndFinish() {
        if (openedStudyOptions) return
        openedStudyOptions = true
        Timber.i("opening study options")
        val host = requireActivity()
        finishScreen()
        host.startActivity(with(DeferredNavigation) { StudyOptionsDestination.toIntent() })
    }

    @androidx.annotation.VisibleForTesting
    internal fun onCustomStudy() {
        launchCatchingTask {
            val customStudy = CustomStudyDialog.createInstance(withCol { decks.selected() }, REQUEST_CUSTOM_STUDY)
            requireActivity().showDialogFragment(customStudy)
        }
    }

    companion object {
        /** The person went on to study the Deck which is now selected */
        const val RESULT_STUDY_SELECTED_DECK = Activity.RESULT_FIRST_USER

        const val EXTRA_STUDY_START = "study_start"

        /** Not the default key: the Deck Picker, which hosts this screen, listens to that one */
        internal const val REQUEST_CUSTOM_STUDY = "FinishedFragment.customStudy"

        fun getIntent(
            context: Context,
            sessionSummary: ReviewSessionSummary? = null,
        ): Intent =
            SingleFragmentActivity.getIntent(
                context,
                fragmentClass = FinishedFragment::class,
                arguments =
                    Bundle().apply {
                        putParcelable(ReviewSessionSummary.EXTRA_SESSION_SUMMARY, sessionSummary)
                    },
            )
    }
}
