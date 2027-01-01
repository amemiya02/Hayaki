// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import androidx.annotation.IntDef
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import anki.collection.OpChanges
import anki.frontend.SetSchedulingStatesRequest
import anki.i18n.FormatTimespanRequest
import anki.scheduler.CardAnswer
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.AnkiDroidJsAPI
import com.ichi2.anki.AnkiDroidJsAPI.CardDataForJsApi
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonPlurals
import com.ichi2.anki.Flag
import com.ichi2.anki.asyncIO
import com.ichi2.anki.cardviewer.SingleCardSide
import com.ichi2.anki.cardviewer.appendNoSuggestAttributes
import com.ichi2.anki.common.android.appContext
import com.ichi2.anki.common.annotations.NeedsTest
import com.ichi2.anki.common.destinations.BrowserDestination
import com.ichi2.anki.common.destinations.CardInfoDestination
import com.ichi2.anki.common.destinations.CardInfoDestination.EntryPoint
import com.ichi2.anki.common.destinations.DeckOptionsDestination
import com.ichi2.anki.common.destinations.DeckOptionsEntry
import com.ichi2.anki.common.destinations.NoteEditorDestination
import com.ichi2.anki.common.destinations.StatisticsDestination
import com.ichi2.anki.common.destinations.StudyStart
import com.ichi2.anki.launchCatchingIO
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.libanki.CardId
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.Decks
import com.ichi2.anki.libanki.Note
import com.ichi2.anki.libanki.NoteId
import com.ichi2.anki.libanki.UndoStepCounter
import com.ichi2.anki.libanki.sched.CurrentQueueState
import com.ichi2.anki.observability.ChangeManager
import com.ichi2.anki.observability.undoableOp
import com.ichi2.anki.pages.PostRequestUri
import com.ichi2.anki.preferences.reviewer.ViewerAction
import com.ichi2.anki.previewer.CardViewerViewModel
import com.ichi2.anki.previewer.TypeAnswer
import com.ichi2.anki.previewer.typeAnsRe
import com.ichi2.anki.reviewer.BindingProcessor
import com.ichi2.anki.reviewer.CardSide
import com.ichi2.anki.reviewer.FullScreenMode
import com.ichi2.anki.reviewer.ReviewerBinding
import com.ichi2.anki.servicelayer.MARKED_TAG
import com.ichi2.anki.servicelayer.NoteService
import com.ichi2.anki.servicelayer.isBuryNoteAvailable
import com.ichi2.anki.servicelayer.isSuspendNoteAvailable
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.study.ReviewSessionSummary
import com.ichi2.anki.tryRedo
import com.ichi2.anki.tryUndo
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment.Companion.RESULT_DEFAULT
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment.Companion.RESULT_NO_MORE_CARDS
import com.ichi2.anki.ui.windows.reviewer.autoadvance.AnswerAction
import com.ichi2.anki.ui.windows.reviewer.autoadvance.AutoAdvance
import com.ichi2.anki.ui.windows.reviewer.autoadvance.AutoAdvanceAction
import com.ichi2.anki.ui.windows.reviewer.autoadvance.QuestionAction
import com.ichi2.anki.utils.CollectionPreferences
import com.ichi2.anki.utils.ext.answerCard
import com.ichi2.anki.utils.ext.cardStatsNoCardClean
import com.ichi2.anki.utils.ext.flag
import com.ichi2.anki.utils.ext.getLongOrNull
import com.ichi2.anki.utils.ext.setUserFlagForCards
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.intellij.lang.annotations.Language
import timber.log.Timber
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import com.ichi2.anki.common.destinations.Destination as NavigateDestination

class ReviewerViewModel(
    savedStateHandle: SavedStateHandle,
) : CardViewerViewModel(savedStateHandle),
    ChangeManager.Subscriber,
    BindingProcessor<ReviewerBinding, ViewerAction>,
    AutoAdvance.ActionListener {
    @Volatile
    private var queueState: Deferred<CurrentQueueState?> =
        asyncIO {
            withCol {
                // first: the time since the last session is not part of this one
                startTimebox()
                sched.currentQueueState()
            }
        }

    @Volatile
    override var currentCard =
        asyncIO {
            queueState.await()?.topCard
                ?: Card(anki.cards.Card.getDefaultInstance())
        }
    private val repository = StudyScreenRepository()
    private var isInputFocused = false
    private val reviewSession = ReviewSession(savedStateHandle)
    private val mutableFinishResult = MutableStateFlow<FinishResult?>(null)
    internal val finishResultFlow = mutableFinishResult.asStateFlow()

    internal data class FinishResult(
        val code: Int,
        val summary: ReviewSessionSummary? = null,
    )

    val isMarkedFlow = MutableStateFlow(false)
    val flagFlow = MutableStateFlow(Flag.NONE)
    val canBuryNoteFlow = MutableStateFlow(true)
    val canSuspendNoteFlow = MutableStateFlow(true)
    val undoLabelFlow = MutableStateFlow<String?>(null)
    val redoLabelFlow = MutableStateFlow<String?>(null)
    val countsFlow = savedStateHandle.getMutableStateFlow(KEY_COUNTS, StudyCounts())
    val studyBarFlow =
        MutableStateFlow(
            savedStateHandle.get<StudyStart>(ReviewerFragment.ARG_STUDY_START)?.toInitialStudyBarState()
                ?: StudyBarState(isLoaded = false),
        )

    private val mutableDisplayedSide =
        MutableStateFlow(if (showingAnswer.value) DisplayedCardSide.ANSWER else DisplayedCardSide.QUESTION)

    /** Which side of the Card has actually been painted: the answer buttons follow this, while logic follows [showingAnswer]. */
    val displayedSide: StateFlow<DisplayedCardSide> = mutableDisplayedSide.asStateFlow()

    private val mutablePendingRating = MutableStateFlow<Rating?>(null)

    /** The Rating chosen on the current Card while waiting for the next question to paint. */
    val pendingRatingFlow: StateFlow<Rating?> = mutablePendingRating.asStateFlow()

    private val mutableDisplayedCardKey = MutableStateFlow(0)

    /** Changes only when a new Card's question is committed to the screen, resetting button interaction sources. */
    val displayedCardKeyFlow: StateFlow<Int> = mutableDisplayedCardKey.asStateFlow()

    /** Emitted after `_showQuestion` or `_showAnswer` is sent to the WebView so the fragment can schedule a visual state callback. */
    val cardPaintFlow = MutableSharedFlow<CardPaintRequest>(extraBufferCapacity = 1)

    @Volatile
    private var pendingPaint: CardPaintRequest? = null

    @Volatile
    private var questionPaintedSignal =
        CompletableDeferred<Unit>().apply {
            if (showingAnswer.value) complete(Unit)
        }

    private var paintFallbackJob: Job? = null

    val typeAnswerFlow = MutableStateFlow<TypeAnswer?>(null)
    val onTypedAnswerResultFlow = MutableSharedFlow<CompletableDeferred<String>>()
    val onCardUpdatedFlow = MutableSharedFlow<Unit>()
    val navigateFlow = MutableSharedFlow<NavigateDestination>()
    val editNoteTagsFlow = MutableSharedFlow<NoteId>()
    val setDueDateFlow = MutableSharedFlow<CardId>()
    val resetProgressFlow = MutableSharedFlow<CardId>()

    /** The Undo chip after a Rating, and messages that would otherwise cover the Card */
    val studyBarNotices = StudyBarNotices(viewModelScope, showRatings = { Prefs.showAnswerFeedback })
    val voiceRecorderEnabledFlow = MutableStateFlow(false)
    val whiteboardEnabledFlow = MutableStateFlow(false)

    /** Whether the whiteboard's drawing shows, or is hidden to read the Card beneath while it stays on */
    val whiteboardDrawingShownFlow = MutableStateFlow(true)

    /** The Deck being studied: the whiteboard and the voice recorder are remembered for it */
    private val studiedDeckId = asyncIO { withCol { decks.selected() } }
    val replayVoiceFlow = MutableSharedFlow<Unit>()

    /**
     * The timebox is over, and no Card comes up until the person has said whether to go on.
     * Kept until then: this screen may be covered or recreated in the meantime.
     * @see continueAfterTimebox
     */
    val timeBoxReachedFlow = MutableStateFlow<Collection.TimeboxReached?>(null)
    val pageUpFlow = MutableSharedFlow<Unit>()
    val pageDownFlow = MutableSharedFlow<Unit>()
    val statesMutationEvalFlow = MutableSharedFlow<StateMutation>()

    /** Runs the custom scheduler. The page names the [key] in what it says about this run. */
    data class StateMutation(
        val key: String,
        val js: String,
    )

    private val stateMutationSession = repository.generateStateMutationKey()
    private val stateMutationRun = AtomicInteger()

    /** Names the latest run of the custom scheduler: what an earlier one says is not about the states used now */
    internal val stateMutationKey get() = "$stateMutationSession-${stateMutationRun.get()}"
    private val stateMutationJs: Deferred<String> = asyncIO { repository.getCustomSchedulingJs() }
    private var typedAnswer = ""

    private val autoAdvance = AutoAdvance(viewModelScope, this, currentCard)
    private val isHtmlTypeAnswerEnabled = repository.isHtmlTypeAnswerEnabled
    val answerTimer = AnswerTimer()
    private val actionsMutex = Mutex()

    /** How many Cards were rated, buried, suspended or deleted here, to tell which one a waiting action was for */
    @Volatile
    private var cardsDone = 0

    /** Monotonic counter for [displayedCardKey] so Undo/Redo also resets AnswerArea interaction sources. */
    private var displayedCardSequence = 0
    internal var cardTemplateFullscreenMode: FullScreenMode?
        get() = savedStateHandle.get<String>(KEY_TEMPLATE_FULLSCREEN)?.let(FullScreenMode::valueOf)
        set(value) {
            savedStateHandle[KEY_TEMPLATE_FULLSCREEN] = value?.name
        }
    internal var cardTemplateRenderVersion = 0
        private set
    internal var editingNoteId: NoteId?
        get() = savedStateHandle[KEY_EDITING_NOTE_ID]
        set(value) {
            savedStateHandle[KEY_EDITING_NOTE_ID] = value
        }

    /** The Card 'Reset progress' was chosen for. Another one may come up before the dialog is confirmed. */
    internal var resettingCardId: CardId?
        get() = savedStateHandle[KEY_RESETTING_CARD_ID]
        set(value) {
            savedStateHandle[KEY_RESETTING_CARD_ID] = value
        }

    /**
     * A flag that determines if the SchedulingStates in CurrentQueueState are
     * safe to persist in the database when answering a card. This is used to
     * ensure that the custom JS scheduler has persisted its SchedulingStates
     * back to the Reviewer before we save it to the database.
     *
     * This flag is reset when the next card comes up
     * and only completes once we know the custom scheduler has finished its
     * execution, or completes immediately if the custom scheduler has not
     * been configured.
     */
    @Volatile
    private var mutationSignal = CompletableDeferred<Unit>()

    /** Whose states the custom scheduler has changed: it must not start from these, even if it could not say it was done */
    @Volatile
    private var mutatedQueueState: CurrentQueueState? = null

    val isAutoAdvanceEnabledFlow = MutableStateFlow(autoAdvance.isEnabled)
    val answerButtonsNextTimeFlow: MutableStateFlow<AnswerButtonsNextTime?> = MutableStateFlow(null)
    private val shouldShowNextTimes = asyncIO { repository.getShouldShowNextTimes() }
    private val showRemainingCounts = asyncIO { CollectionPreferences.getShowRemainingDueCounts() }

    init {
        ChangeManager.subscribe(this)
        launchCatchingIO {
            val did = studiedDeckId.await()
            whiteboardEnabledFlow.value = repository.isWhiteboardEnabled(did)
            whiteboardDrawingShownFlow.value = repository.isWhiteboardDrawingShown(did)
            voiceRecorderEnabledFlow.value = repository.isRecordVoiceEnabled(did)
        }
        launchCatchingIO {
            updateUndoAndRedoLabels()
            // The height of the answer buttons may increase if `Show button time` is enabled.
            // To ensure consistent height, load the times to match the height of the `Show answer`
            // button with the answer buttons.
            updateNextTimes()
        }
        cardMediaPlayer.setOnMediaGroupCompletedListener {
            if (!autoAdvance.shouldWaitForAudio()) return@setOnMediaGroupCompletedListener

            if (showingAnswer.value) {
                autoAdvance.onShowAnswer()
            } else {
                autoAdvance.onShowQuestion()
            }
        }
    }

    override fun onPageFinished(isAfterRecreation: Boolean) {
        Timber.v("ReviewerViewModel::onPageFinished %b", isAfterRecreation)
        if (timeBoxReachedFlow.value != null) {
            // the page stays empty beneath the message
            hasShownCard = false
            return
        }
        if (isAfterRecreation) {
            launchCatchingIO {
                if (queueState.await() == null) {
                    mutableFinishResult.value = FinishResult(RESULT_NO_MORE_CARDS, reviewSession.summary())
                    return@launchCatchingIO
                }
                if (showingAnswer.value) {
                    showAnswer()
                    // on configuration change: mutationSignal & queueState are retained
                    // on process death: a new queueState/mutationSignal exist. Call
                    // `runStateMutationHook` to ensure mutationSignal completes.
                    if (!mutationSignal.isCompleted) {
                        runStateMutationHook()
                    }
                } else {
                    showQuestion()
                }
                // Covering this screen stopped it, and no audio plays again whose end would start it.
                if (!autoAdvance.isRunning) startAutoAdvance()
                // after process death the study bar is empty again
                queueState.await()?.let { updateStudyBar(currentCard.await(), it) }
            }
        } else {
            launchCatchingIO {
                updateCurrentCard()
            }
        }
    }

    /** The person goes on studying after [timeBoxReachedFlow] */
    fun continueAfterTimebox() {
        launchCatchingIO {
            // the message may have waited longer than a timebox takes
            withCol { startTimebox() }
            timeBoxReachedFlow.value = null
            updateCurrentCard()
        }
    }

    fun onShowAnswer() {
        executeAction(ViewerAction.SHOW_ANSWER)
    }

    internal suspend fun onCardTemplateAction(
        rating: Rating?,
        waitForFlip: Boolean = false,
    ) {
        val requestedCard = currentCard
        val requestedSide = showingAnswer.value
        val requestedQueue = queueState
        val action =
            launchCatchingIO {
                actionsMutex.withLock {
                    if (requestedCard !== currentCard || requestedSide != showingAnswer.value || requestedQueue !== queueState) {
                        return@withLock
                    }
                    val state = requestedQueue.await() ?: return@withLock
                    if (state.timeboxReached != null) return@withLock
                    if (!requestedSide) {
                        // A Card Template script running on screen means the question is already rendered.
                        questionPaintedSignal.complete(Unit)
                        showAnswerInternal()
                    } else if (rating != null) {
                        answerCardInternal(rating)
                    }
                }
            }
        // A template can inspect the answer side as soon as its API call to flip the Card resolves.
        if (waitForFlip && !requestedSide) action.join()
    }

    internal suspend fun getCardDataForJsApi(reportEta: Boolean): CardDataForJsApi {
        val data = CardDataForJsApi()
        val state = queueState.await() ?: return data
        val counts = state.counts
        data.newCardCount = counts.new
        data.lrnCardCount = counts.lrn
        data.revCardCount = counts.rev
        data.eta = if (reportEta) withCol { sched.eta(counts, false) } else 0
        // Intervals are available to templates on the answer side when the collection displays them.
        if (showingAnswer.value) {
            answerButtonsNextTimeFlow.value?.let { times ->
                data.nextTime1 = times.again
                data.nextTime2 = times.hard
                data.nextTime3 = times.good
                data.nextTime4 = times.easy
            }
        }
        return data
    }

    private suspend inline fun withTemplateCard(action: (Card) -> Boolean): Boolean {
        val requestedCard = currentCard
        val requestedQueue = queueState
        return actionsMutex.withLock {
            val state = requestedQueue.await() ?: return@withLock false
            if (requestedCard !== currentCard || requestedQueue !== queueState || state.timeboxReached != null) {
                return@withLock false
            }
            action(requestedCard.await())
        }
    }

    internal suspend fun onCardTemplateCommand(action: ViewerAction): Boolean =
        withTemplateCard {
            when (action) {
                ViewerAction.MARK -> toggleMark()
                ViewerAction.BURY_CARD -> buryCard()
                ViewerAction.BURY_NOTE -> buryNote()
                ViewerAction.SUSPEND_CARD -> suspendCard()
                ViewerAction.SUSPEND_NOTE -> suspendNote()
                ViewerAction.TAG -> editNoteTags()
                else -> error("Unsupported Card action: $action")
            }
            true
        }

    internal suspend fun onCardTemplateToggleFlag(flag: Flag): Boolean =
        withTemplateCard {
            toggleFlag(flag)
            true
        }

    internal suspend fun onCardTemplateSetDue(days: Int): Boolean =
        withTemplateCard { card ->
            studyBarNotices.hideRated()
            undoableOp(handler = this) { sched.reschedCards(listOf(card.id), days, days) }
            studyBarNotices.showMessage(TR.schedulingSetDueDateDone(1))
            updateCurrentCard()
            true
        }

    internal suspend fun onCardTemplateResetProgress(): Boolean =
        withTemplateCard { card ->
            studyBarNotices.hideRated()
            undoableOp(handler = this) { sched.forgetCards(listOf(card.id)) }
            studyBarNotices.showMessage(appContext.resources.getQuantityString(CommonPlurals.reset_cards_dialog_acknowledge, 1, 1))
            updateCurrentCard()
            true
        }

    internal suspend fun onCardTemplateUpdateTags(
        requestedCard: Card,
        noteId: NoteId,
        update: Collection.(Note) -> Unit,
    ): Boolean =
        withTemplateCard { card ->
            if (card !== requestedCard) return@withTemplateCard false
            studyBarNotices.hideRated()
            undoableOp(handler = this) {
                val note = getNote(noteId)
                update(note)
                updateNote(note)
            }
            if (noteId == card.nid) {
                val note = withCol { card.note(this, reload = true) }
                isMarkedFlow.emit(NoteService.isMarked(note))
            }
            true
        }

    internal suspend fun onCardTemplateReload() {
        withTemplateCard {
            if (showingAnswer.value) {
                showAnswer()
            } else {
                resetCardTemplateHooks()
                super.showQuestion()
            }
            true
        }
    }

    fun answerCard(rating: Rating) {
        val action =
            when (rating) {
                Rating.AGAIN -> ViewerAction.ANSWER_AGAIN
                Rating.HARD -> ViewerAction.ANSWER_HARD
                Rating.GOOD -> ViewerAction.ANSWER_GOOD
                Rating.EASY -> ViewerAction.ANSWER_EASY
                Rating.UNRECOGNIZED -> return
            }
        executeAction(action)
    }

    suspend fun getCardId() = currentCard.await().id

    /**
     * Sends an [eval] request to load the card answer, and updates components
     * with behavior specific to the `Answer` card side.
     *
     * @see showAnswer
     */
    private suspend fun showAnswerInternal() {
        Timber.v("ReviewerViewModel::onShowAnswer")
        mutationSignal.await()
        questionPaintedSignal.await()
        if (timeBoxReachedFlow.value != null || queueState.await() == null) return

        val typedAnswerResult = CompletableDeferred<String>()
        if (typeAnswerFlow.value != null) {
            onTypedAnswerResultFlow.emit(typedAnswerResult)
        } else {
            typedAnswerResult.complete("")
        }
        typedAnswer = withTimeoutOrNull(1.seconds) {
            typedAnswerResult.await()
        } ?: ""

        updateNextTimes()
        showAnswer()
        loadAndPlayMedia(CardSide.ANSWER)
        if (!autoAdvance.shouldWaitForAudio()) {
            autoAdvance.onShowAnswer()
        } // else wait for onMediaGroupCompleted

        if (answerTimer.state.value == AnswerTimerState.Hidden) return
        val did = currentCard.await().currentDeckId()
        val stopTimerOnAnswer = withCol { decks.configDictForDeckId(did) }.stopTimerOnAnswer
        if (stopTimerOnAnswer) {
            answerTimer.stop()
        }
    }

    private suspend fun toggleMark() {
        Timber.v("ReviewerViewModel::toggleMark")
        studyBarNotices.hideRated()
        val card = currentCard.await()
        val note = withCol { card.note(this@withCol) }
        NoteService.toggleMark(note, handler = this)
        isMarkedFlow.emit(NoteService.isMarked(note))
    }

    private suspend fun setFlag(flag: Flag) {
        Timber.v("ReviewerViewModel::setFlag")
        studyBarNotices.hideRated()
        val card = currentCard.await()
        undoableOp(handler = this) {
            setUserFlagForCards(listOf(card.id), flag)
        }
        card.setUserFlag(flag.code)
        flagFlow.emit(flag)
    }

    private suspend fun toggleFlag(flag: Flag) {
        Timber.v("ReviewerViewModel::toggleFlag")
        if (flag == flagFlow.value) {
            setFlag(Flag.NONE)
        } else {
            setFlag(flag)
        }
    }

    /** @param key of the [StateMutation] which has finished, whether it worked or not */
    fun onStateMutationCallback(key: String) {
        if (key != stateMutationKey) {
            Timber.i("Ignored the end of an earlier custom scheduler run")
            return
        }
        mutationSignal.complete(Unit)
    }

    private suspend fun emitEditNoteDestination() {
        val cardId = currentCard.await().id
        Timber.i("Opening 'edit note' for card %d", cardId)
        navigateFlow.emit(NoteEditorDestination.EditNoteFromPreviewer(cardId))
    }

    private suspend fun emitAddNoteDestination() {
        Timber.i("Launching 'add note'")
        navigateFlow.emit(NoteEditorDestination.AddNoteFromReviewer())
    }

    private suspend fun emitCardInfoDestination() {
        val cardId = currentCard.await().id
        val destination = CardInfoDestination(cardId, EntryPoint.CURRENT_CARD_STUDY)
        Timber.i("Launching 'card info' for card %d", cardId)
        navigateFlow.emit(destination)
    }

    private suspend fun emitPreviousCardInfoDestination() {
        val previousCardId: CardId? = savedStateHandle.getLongOrNull(KEY_PREVIOUS_CARD_ID)
        if (previousCardId == null) {
            Timber.i("No previous answered card found, ignoring request for 'previous card info'")
            studyBarNotices.showMessage(TR.cardStatsNoCardClean())
            return
        }
        val destination = CardInfoDestination(previousCardId, EntryPoint.PREVIOUS_CARD_STUDY)
        Timber.i("Launching 'previous card info' for card %d", previousCardId)
        navigateFlow.emit(destination)
    }

    @NeedsTest("verify that we show the proper deck option targets for the current card")
    private suspend fun emitDeckOptionsDestination() {
        val deckId = withCol { decks.getCurrentId() }
        val card = currentCard.await()
        val options = getDeckOptionsTargets(deckId, card)
        val isFiltered = options.first { it.deckId == deckId }.isFiltered
        val destination = DeckOptionsDestination(deckId, isFiltered, options)
        Timber.i("Launching 'deck options' for deck %d", deckId)
        navigateFlow.emit(destination)
    }

    /**
     *  Builds the valid(all [DeckOptionsEntry] that have a proper deck name) list of
     *  [DeckOptionsEntry] from which the user can select one to see its deck options.
     *  @param currentDeckId the [DeckId] of the currently selected deck
     *  @param card current card shown in the study screen
     *  See https://github.com/ankitects/anki/blob/b8884bac72aa50fa1189fe0a5079a71574bc5043/qt/aqt/deckoptions.py#L83-L100
     *  for backend implementation and ordering of the entries.
     */
    private suspend fun getDeckOptionsTargets(
        currentDeckId: DeckId,
        card: Card,
    ): List<DeckOptionsEntry> {
        val extraDeckIds = mutableListOf(currentDeckId)
        if (card.oDid != 0L && card.oDid != currentDeckId) {
            extraDeckIds.add(card.oDid)
        }
        if (card.did != currentDeckId) {
            extraDeckIds.add(card.did)
        }
        return withCol {
            extraDeckIds
                .map { deckId ->
                    DeckOptionsEntry(
                        deckId = deckId,
                        name = decks.nameIfExists(deckId),
                        isFiltered = decks.isFiltered(deckId),
                    )
                }.filter { it.name != null }
                .sortedBy { it.isFiltered }
        }
    }

    private suspend fun emitBrowseDestination() {
        val deckId = withCol { decks.getCurrentId() }
        val cardId = currentCard.await().id
        val destination = BrowserDestination.ScrollToCard(deckId, cardId)
        Timber.i("Launching 'browse options' for deck %d", deckId)
        navigateFlow.emit(destination)
    }

    private suspend fun deleteNote() {
        studyBarNotices.hideRated()
        val cardId = currentCard.await().id
        val noteCount =
            undoableOp(handler = this) {
                removeNotes(cardIds = listOf(cardId))
            }.count
        studyBarNotices.showMessage(TR.browsingCardsDeleted(noteCount))
        showNextCard()
    }

    private suspend fun buryCard() {
        studyBarNotices.hideRated()
        val cardId = currentCard.await().id
        val noteCount =
            undoableOp(handler = this) {
                sched.buryCards(cids = listOf(cardId))
            }.count
        studyBarNotices.showMessage(TR.studyingCardsBuried(noteCount))
        showNextCard()
    }

    private suspend fun buryNote() {
        studyBarNotices.hideRated()
        val noteId = currentCard.await().nid
        val noteCount =
            undoableOp(handler = this) {
                sched.buryNotes(nids = listOf(noteId))
            }.count
        studyBarNotices.showMessage(TR.studyingCardsBuried(noteCount))
        showNextCard()
    }

    private suspend fun suspendCard() {
        studyBarNotices.hideRated()
        val cardId = currentCard.await().id
        undoableOp(handler = this) {
            sched.suspendCards(ids = listOf(cardId))
        }.count
        studyBarNotices.showMessage(TR.studyingCardSuspended())
        showNextCard()
    }

    private suspend fun suspendNote() {
        studyBarNotices.hideRated()
        val noteId = currentCard.await().nid
        undoableOp(handler = this) {
            sched.suspendNotes(ids = listOf(noteId))
        }
        studyBarNotices.showMessage(TR.studyingNoteSuspended())
        showNextCard()
    }

    private suspend fun undo() {
        Timber.v("ReviewerViewModel::undo")
        studyBarNotices.hideRated()
        // Choosing the Deck to study is an undo step too; undoing it would switch Decks and end the session.
        if (withCol { undoStatus().undo } == TR.browsingSelectDeck()) {
            studyBarNotices.showMessage(TR.actionsNothingToUndo())
            return
        }
        val did = studiedDeckId.await()
        studyBarNotices.showMessage(
            tryUndo { result ->
                reviewSession.recordUndoOrRedo(this, result, redo = false)
                if (decks.selected() != did && decks.have(did)) decks.select(did)
            },
        )
    }

    private suspend fun redo() {
        Timber.v("ReviewerViewModel::redo")
        studyBarNotices.hideRated()
        if (withCol { undoStatus().redo } == TR.browsingSelectDeck()) {
            studyBarNotices.showMessage(TR.actionsNothingToRedo())
            return
        }
        val did = studiedDeckId.await()
        studyBarNotices.showMessage(
            tryRedo { result ->
                reviewSession.recordUndoOrRedo(this, result, redo = true)
                if (decks.selected() != did && decks.have(did)) decks.select(did)
            },
        )
    }

    @Retention(AnnotationRetention.SOURCE)
    @IntDef(1, 2, 3, 4, 5, 6, 7, 8, 9)
    private annotation class UserAction

    private suspend fun userAction(
        @UserAction number: Int,
    ) {
        eval.emit("ankidroid.userAction($number);")
    }

    fun stopAutoAdvance() {
        Timber.v("ReviewerViewModel::stopAutoAdvance")
        autoAdvance.cancelQuestionAndAnswerActionJobs()
    }

    /** @param hasFocus whether the study screen is in front, without a dialog, a menu or another app over it */
    fun onWindowFocusChanged(hasFocus: Boolean) {
        autoAdvance.isInFront.value = hasFocus
    }

    private suspend fun toggleAutoAdvance() {
        Timber.v("ReviewerViewModel::toggleAutoAdvance")
        autoAdvance.isEnabled = !autoAdvance.isEnabled
        isAutoAdvanceEnabledFlow.value = autoAdvance.isEnabled
        val message =
            if (autoAdvance.isEnabled) {
                TR.actionsAutoAdvanceActivated()
            } else {
                TR.actionsAutoAdvanceDeactivated()
            }
        studyBarNotices.showMessage(message)
        startAutoAdvance()
    }

    /** Starts the wait for the side which is showing, or leaves that to the end of its audio */
    private suspend fun startAutoAdvance() {
        if (autoAdvance.shouldWaitForAudio() && cardMediaPlayer.isPlaying) return

        if (showingAnswer.value) {
            autoAdvance.onShowAnswer()
        } else {
            autoAdvance.onShowQuestion()
        }
    }

    override suspend fun handlePostRequest(
        uri: PostRequestUri,
        bytes: ByteArray,
    ): ByteArray {
        when (val method = uri.ankidroidMethodName) {
            "focusin" -> {
                isInputFocused = true
                return byteArrayOf()
            }
            "focusout" -> {
                isInputFocused = false
                return byteArrayOf()
            }
            "statesMutated" -> {
                onStateMutationCallback(key = bytes.decodeToString())
                return byteArrayOf()
            }
            "showAnswer" -> {
                onCardTemplateAction(null)
                return byteArrayOf()
            }
            "reloadCard" -> {
                onCardTemplateReload()
                return byteArrayOf()
            }
            else ->
                AnkiDroidJsAPI.answerRating(method)?.let { rating ->
                    onCardTemplateAction(rating)
                    return byteArrayOf()
                }
        }
        return when (uri.backendMethodName) {
            "getSchedulingStatesWithContext" -> getSchedulingStatesWithContext()
            "setSchedulingStates" -> setSchedulingStates(bytes)
            else -> super.handlePostRequest(uri, bytes)
        }
    }

    override suspend fun showQuestion() {
        Timber.v("ReviewerViewModel::showQuestion")
        resetCardTemplateHooks()
        super.showQuestion()
        requestSidePaint(DisplayedCardSide.QUESTION)
        // once for each Card that comes up: drawn again, its states have been changed already
        if (!mutationSignal.isCompleted) {
            runStateMutationHook()
        }
        updateMarkIcon()
        updateFlagIcon()
        if (!autoAdvance.shouldWaitForAudio()) {
            autoAdvance.onShowQuestion()
        } // else run in onMediaGroupCompleted
    }

    override suspend fun showAnswer() {
        resetCardTemplateHooks()
        super.showAnswer()
        requestSidePaint(DisplayedCardSide.ANSWER)
    }

    private fun requestSidePaint(side: DisplayedCardSide) {
        val request = CardPaintRequest(currentCard, cardTemplateRenderVersion, side)
        synchronized(this) {
            pendingPaint = request
            paintFallbackJob?.cancel()
            paintFallbackJob =
                viewModelScope.launch {
                    delay(PAINT_FALLBACK_MILLIS)
                    commitSidePainted(request)
                }
        }
        cardPaintFlow.tryEmit(request)
    }

    /** Called from `WebViewCompat.postVisualStateCallback` once the WebView has painted [side] for [card] at [renderVersion]. */
    fun onSidePainted(
        card: Deferred<Card>,
        renderVersion: Int,
        side: DisplayedCardSide,
    ) {
        val current = pendingPaint ?: return
        if (current.card !== card || current.renderVersion != renderVersion || current.side != side) return
        commitSidePainted(current)
    }

    @Synchronized
    private fun commitSidePainted(request: CardPaintRequest) {
        if (pendingPaint !== request) return
        pendingPaint = null
        paintFallbackJob?.cancel()
        paintFallbackJob = null
        mutablePendingRating.value = null
        if (request.side == DisplayedCardSide.QUESTION) {
            mutableDisplayedCardKey.value = ++displayedCardSequence
            mutableDisplayedSide.value = DisplayedCardSide.QUESTION
            questionPaintedSignal.complete(Unit)
        } else {
            mutableDisplayedSide.value = DisplayedCardSide.ANSWER
        }
    }

    private suspend fun resetCardTemplateHooks() {
        cardTemplateRenderVersion++
        eval.emit("resetCardTemplateHooks()")
    }

    private suspend fun runStateMutationHook() {
        val js = stateMutationJs.await()
        // first: an earlier run, which may not have finished, cannot change the states this one starts from
        val key = "$stateMutationSession-${stateMutationRun.incrementAndGet()}"
        if (js.isEmpty() || mutatedQueueState === queueState.await()) {
            if (!mutationSignal.isCompleted) {
                mutationSignal.complete(Unit)
            }
            return
        }
        // https://github.com/ankitects/anki/commit/bd88c6d352dc7aeb4a674029eab7bdda2a821a78
        statesMutationEvalFlow.emit(
            StateMutation(
                key,
                """
                anki.mutateNextCardStates('$key', async (states, customData, ctx) => { $js })
                    .finally(() => fetch("ankidroid/statesMutated", { method: "POST", body: "$key" }));
                """,
            ),
        )
    }

    private suspend fun getSchedulingStatesWithContext(): ByteArray {
        val state = queueState.await() ?: return ByteArray(0)
        return state
            .schedulingStatesWithContext()
            .toBuilder()
            .mergeStates(
                state.states
                    .toBuilder()
                    .mergeCurrent(
                        state.states.current
                            .toBuilder()
                            .setCustomData(state.topCard.customData)
                            .build(),
                    ).build(),
            ).build()
            .toByteArray()
    }

    private suspend fun setSchedulingStates(bytes: ByteArray): ByteArray {
        val state = queueState.await() ?: return ByteArray(0)
        val req = SetSchedulingStatesRequest.parseFrom(bytes)
        // checked after the wait, as the queue may have been read again before it ended
        if (req.key == stateMutationKey) {
            state.states = req.states
            mutatedQueueState = state
        }
        return ByteArray(0)
    }

    private suspend fun answerCardInternal(rating: Rating) {
        Timber.v("ReviewerViewModel::answerCard")
        // The Card first: `updateCurrentCard` changes these in the opposite order.
        val card = currentCard.await()
        mutationSignal.await()
        val state = queueState.await() ?: return
        // The queue was read again, or waits for the timebox message. Even if the same Card is on top,
        // these states are not the ones it was shown with, and the custom scheduler has not seen them.
        if (state.timeboxReached != null || state.topCard !== card) {
            Timber.i("Ignored a Rating: the queue has changed since its Card was shown")
            return
        }

        if (mutableDisplayedSide.value == DisplayedCardSide.ANSWER) {
            mutablePendingRating.value = rating
        }

        lateinit var answer: CardAnswer
        var undoStep = 0
        undoableOp(handler = this) {
            answer = sched.answerCard(card = card, states = state.states, rating)
            sched.answerCard(answer).also {
                reviewSession.recordAnswer(this, answer)
                undoStep = undoStatus().lastStep
            }
        }
        savedStateHandle[KEY_PREVIOUS_CARD_ID] = card.id

        // Every collection call here delays the next Card: what is said about this one comes after it.
        showNextCard()
        studyBarNotices.onRated { ratedNotice(state, answer, undoStep) }
        val wasLeech = withCol { sched.stateIsLeech(answer.newState).also { if (it) card.load(this) } }
        if (wasLeech) {
            val isSuspended = card.queue.code < 0
            onLeech(isSuspended)
        }
    }

    // https://github.com/ankitects/anki/blob/da907053460e2b78c31199f97bbea3cf3600f0c2/qt/aqt/reviewer.py#L954
    private suspend fun onLeech(isSuspended: Boolean) {
        Timber.i("ReviewerViewModel::onLeech (isSuspended = %b)", isSuspended)
        val message = StringBuilder(TR.studyingCardWasALeech())
        if (isSuspended) {
            message.append(" ")
            message.append(TR.studyingItHasBeenSuspended())
        }
        studyBarNotices.showMessage(message.toString(), isLeech = true)
    }

    /** "↶ Good · 3d": the Rating, and when the Card comes back as its button said and in words */
    private suspend fun ratedNotice(
        state: CurrentQueueState,
        answer: CardAnswer,
        undoStep: UndoStepCounter,
    ): StudyBarNotice.Rated {
        val interval = AnswerButtonsNextTime.from(state).forRating(answer.rating)
        val seconds = answer.newState.secondsUntilDue().toFloat()
        val spokenInterval = withCol { backend.formatTimespan(seconds, FormatTimespanRequest.Context.INTERVALS) }
        return StudyBarNotice.Rated(answer.rating, interval, spokenInterval, undoStep)
    }

    /** The Undo chip was tapped: undo the Rating it shows, once, and only if it is still on top */
    fun onUndoChipClicked() {
        val rated = studyBarNotices.takeUndo() ?: return
        launchCatchingIO {
            actionsMutex.withLock {
                val status = withCol { undoStatus() }
                if (!status.undoAvailable || (rated.undoStep != 0 && status.lastStep != rated.undoStep)) return@withLock
                undo()
            }
        }
    }

    private suspend fun loadAndPlayMedia(side: CardSide) {
        Timber.v("ReviewerViewModel::loadAndPlaySounds")
        cardMediaPlayer.loadCardAvTags(currentCard.await())
        cardMediaPlayer.autoplayAllForSide(side)
    }

    private suspend fun updateMarkIcon() {
        Timber.v("ReviewerViewModel::updateMarkIcon")
        val card = currentCard.await()
        val isMarkedValue = withCol { card.note(this@withCol).hasTag(this@withCol, MARKED_TAG) }
        isMarkedFlow.emit(isMarkedValue)
    }

    private suspend fun updateFlagIcon() {
        Timber.v("ReviewerViewModel::updateFlagIcon")
        val card = currentCard.await()
        flagFlow.emit(card.flag)
    }

    /** The current Card is done with: actions which still wait were meant for it */
    private suspend fun showNextCard() {
        cardsDone++
        updateCurrentCard()
    }

    private suspend fun updateCurrentCard() {
        Timber.v("ReviewerViewModel::updateCurrentCard")
        if (timeBoxReachedFlow.value != null) return
        // a custom scheduler run which has not finished was for the states replaced here
        stateMutationRun.incrementAndGet()
        val nextState =
            asyncIO {
                withCol {
                    sched.currentQueueState()
                }
            }
        queueState = nextState
        val state = nextState.await()
        // The Engine says this only once, so it counts even if the queue has changed again since.
        state?.timeboxReached?.let {
            // the last Card is done with: no page may show it again
            hasShownCard = false
            timeBoxReachedFlow.value = it
        }
        // also if another change was told so while this one waited
        if (timeBoxReachedFlow.value != null) {
            mutablePendingRating.value = null
            mutableDisplayedSide.value = DisplayedCardSide.QUESTION
            return
        }
        // The queue has changed again since, and whoever changed it is loading the Card.
        if (queueState !== nextState) return
        if (state == null) {
            mutableFinishResult.value = FinishResult(RESULT_NO_MORE_CARDS, reviewSession.summary())
            return
        }

        val card = state.topCard
        synchronized(this) {
            // Checked again: a newer change sets its Card after this block, never before.
            // The other way round this Card would stay up, and as it is not the queue's it could not be rated.
            if (queueState !== nextState) return
            // 'Show answer' may be pressed while the question loads: reset before, not after.
            // If it was pressed earlier, it is already waiting on the pending signal: keep it.
            if (mutationSignal.isCompleted) {
                mutationSignal = CompletableDeferred()
            }
            if (questionPaintedSignal.isCompleted) {
                questionPaintedSignal = CompletableDeferred()
            }
            // last: whoever sees this Card also waits for its custom scheduler
            currentCard = CompletableDeferred(card)
        }
        // without a page nobody sees this Card: the next page has to load it from the start
        hasShownCard = hasPage
        setupAnswerTimer(card)
        autoAdvance.onCardChange(card)
        onCardUpdatedFlow.emit(Unit) // must be before showQuestion()
        showQuestion()
        loadAndPlayMedia(CardSide.QUESTION)
        canBuryNoteFlow.emit(isBuryNoteAvailable(card))
        canSuspendNoteFlow.emit(isSuspendNoteAvailable(card))
        countsFlow.emit(StudyCounts(state))
        updateStudyBar(card, state)
    }

    /** Deck path, remaining counts, time-remaining estimate and session progress for the study bar */
    private suspend fun updateStudyBar(
        card: Card,
        state: CurrentQueueState,
    ) {
        val counts = state.counts
        val showCounts = showRemainingCounts.await()
        val (deckPath, eta) =
            withCol { Decks.path(decks.name(card.did)) to if (showCounts) sched.eta(counts, false) else -1 }
        if (!showCounts) {
            studyBarFlow.emit(StudyBarState(deckPath = deckPath))
            return
        }
        val remaining = counts.new + counts.lrn + counts.rev
        // an undo takes its Rating back out of the session, so it moves the line back
        val studied = reviewSession.reviewCount()
        val progress = if (studied + remaining == 0) 0f else studied.toFloat() / (studied + remaining)
        val minutesLeft = eta.takeIf { it >= 0 }
        studyBarFlow.emit(
            StudyBarState(
                deckPath = deckPath,
                counts = StudyCounts(state),
                minutesLeft = minutesLeft,
                progress = progress,
            ),
        )
    }

    override suspend fun typeAnsFilter(text: String): String {
        Timber.v("ReviewerViewModel::typeAnsFilter")
        val typeAnswer = TypeAnswer.getInstance(currentCard.await(), text)
        return if (showingAnswer.value) {
            typeAnswerFlow.emit(null)
            typeAnswer?.answerFilter(typedAnswer) ?: text
        } else {
            typeAnswerFlow.emit(typeAnswer)
            if (isHtmlTypeAnswerEnabled) {
                typeAnswer?.let { typeAnsQuestionFilter(text, it) } ?: text
            } else {
                TypeAnswer.removeTags(text)
            }
        }
    }

    // https://github.com/ankitects/anki/blob/da907053460e2b78c31199f97bbea3cf3600f0c2/qt/aqt/reviewer.py#L704
    private fun typeAnsQuestionFilter(
        text: String,
        typeAnswer: TypeAnswer,
    ): String {
        val keyboardAttributes =
            buildString {
                if (typeAnswer.noSuggest) appendNoSuggestAttributes()
            }

        @Suppress("XmlDeprecatedElement") // upstream uses `<center>`
        @Language("HTML")
        val repl =
            """
            <center>
            <input type="text" id="typeans" onkeydown="ankidroid.onTypeAnswerKeyDown(event);" 
               $keyboardAttributes
               style="font-family: '${typeAnswer.font}'; font-size: ${typeAnswer.fontSize}px;">
            </center>
            """.trimIndent()
        return typeAnsRe.replace(text, repl)
    }

    private suspend fun updateUndoAndRedoLabels() {
        Timber.v("ReviewerViewModel::updateUndoAndRedoLabels")
        val status = withCol { undoStatus() }
        val deckSwitch = TR.browsingSelectDeck()
        undoLabelFlow.emit(status.undo?.takeIf { it != deckSwitch }?.let { TR.undoUndoAction(it) })
        redoLabelFlow.emit(status.redo?.takeIf { it != deckSwitch }?.let { TR.undoRedoAction(it) })
        studyBarNotices.dropRatedUnlessStep(status.undoAvailable, status.lastStep)
    }

    private suspend fun updateNextTimes() {
        Timber.v("ReviewerViewModel::updateNextTimes")
        if (!shouldShowNextTimes.await()) return
        val state = queueState.await() ?: return

        val nextTimes = AnswerButtonsNextTime.from(state)
        answerButtonsNextTimeFlow.emit(nextTimes)
    }

    private suspend fun editNoteTags() {
        val noteId = currentCard.await().nid
        editNoteTagsFlow.emit(noteId)
    }

    fun onEditedTags(selectedTags: List<String>) {
        val noteId = editingNoteId ?: return
        editingNoteId = null
        launchCatchingIO {
            val note = withCol { getNote(noteId) }
            if (note.tags == selectedTags) {
                Timber.d("No changed tags")
                return@launchCatchingIO
            }

            val tagsString = selectedTags.joinToString(" ")
            studyBarNotices.hideRated()
            withCol { note.setTagsFromStr(this@withCol, tagsString) }
            undoableOp {
                updateNote(note)
            }
        }
    }

    private suspend fun launchSetDueDate() {
        val cardId = currentCard.await().id
        setDueDateFlow.emit(cardId)
    }

    private suspend fun launchResetProgress() = resetProgressFlow.emit(getCardId())

    private suspend fun setupAnswerTimer(card: Card) {
        val (shouldShowTimer, limitMs) = withCol { card.shouldShowTimer(this) to card.timeLimit(this) }
        answerTimer.configureForCard(shouldShowTimer, limitMs)
    }

    private suspend fun replayMedia() {
        val side = if (showingAnswer.value) SingleCardSide.BACK else SingleCardSide.FRONT
        cardMediaPlayer.replayAll(side)
    }

    private suspend fun toggleWhiteboard() {
        val newValue = !whiteboardEnabledFlow.value
        whiteboardEnabledFlow.value = newValue
        repository.setWhiteboardEnabled(studiedDeckId.await(), newValue)
    }

    fun setWhiteboardDrawingShown(isShown: Boolean) {
        whiteboardDrawingShownFlow.value = isShown
        launchCatchingIO {
            repository.setWhiteboardDrawingShown(studiedDeckId.await(), isShown, whiteboardEnabledFlow.value)
        }
    }

    private suspend fun toggleRecordVoice() {
        val newValue = !voiceRecorderEnabledFlow.value
        voiceRecorderEnabledFlow.value = newValue
        repository.setRecordVoiceEnabled(studiedDeckId.await(), newValue)
    }

    fun executeAction(action: ViewerAction) = executeAction(action, ratesFromQuestion = false)

    /** @param ratesFromQuestion whether a Rating may answer a Card whose answer is not showing */
    private fun executeAction(
        action: ViewerAction,
        ratesFromQuestion: Boolean,
    ) {
        Timber.v("ReviewerViewModel::executeAction %s", action.name)
        val requestedCard = currentCard
        val requestedAfter = cardsDone

        // Actions wait for each other, so the Card this one was meant for may be done with already.
        // The next Card, or the same one if it came straight back, has to be seen first.
        suspend fun onSameCard(act: suspend () -> Unit) {
            val isSameCard = cardsDone == requestedAfter && requestedCard.await().id == currentCard.await().id
            if (!isSameCard || timeBoxReachedFlow.value != null) {
                Timber.i("Ignored %s: its Card is not showing anymore", action.name)
                return
            }
            act()
        }

        suspend fun rate(rating: Rating) =
            onSameCard {
                if (showingAnswer.value || ratesFromQuestion) answerCardInternal(rating)
            }

        launchCatchingIO {
            actionsMutex.withLock {
                when (action) {
                    ViewerAction.ADD_NOTE -> emitAddNoteDestination()
                    ViewerAction.CARD_INFO -> emitCardInfoDestination()
                    ViewerAction.PREVIOUS_CARD_INFO -> emitPreviousCardInfoDestination()
                    ViewerAction.DECK_OPTIONS -> emitDeckOptionsDestination()
                    ViewerAction.EDIT -> emitEditNoteDestination()
                    ViewerAction.TAG -> editNoteTags()
                    ViewerAction.DELETE -> onSameCard { deleteNote() }
                    ViewerAction.MARK -> toggleMark()
                    ViewerAction.REDO -> redo()
                    ViewerAction.UNDO -> undo()
                    ViewerAction.RESCHEDULE_NOTE -> launchSetDueDate()
                    ViewerAction.RESET_PROGRESS -> launchResetProgress()
                    ViewerAction.TOGGLE_AUTO_ADVANCE -> toggleAutoAdvance()
                    ViewerAction.BURY_NOTE -> onSameCard { buryNote() }
                    ViewerAction.BURY_CARD -> onSameCard { buryCard() }
                    ViewerAction.SUSPEND_NOTE -> onSameCard { suspendNote() }
                    ViewerAction.SUSPEND_CARD -> onSameCard { suspendCard() }
                    ViewerAction.UNSET_FLAG -> setFlag(Flag.NONE)
                    ViewerAction.FLAG_RED -> setFlag(Flag.RED)
                    ViewerAction.FLAG_ORANGE -> setFlag(Flag.ORANGE)
                    ViewerAction.FLAG_BLUE -> setFlag(Flag.BLUE)
                    ViewerAction.FLAG_GREEN -> setFlag(Flag.GREEN)
                    ViewerAction.FLAG_PINK -> setFlag(Flag.PINK)
                    ViewerAction.FLAG_TURQUOISE -> setFlag(Flag.TURQUOISE)
                    ViewerAction.FLAG_PURPLE -> setFlag(Flag.PURPLE)
                    ViewerAction.TOGGLE_FLAG_RED -> toggleFlag(Flag.RED)
                    ViewerAction.TOGGLE_FLAG_ORANGE -> toggleFlag(Flag.ORANGE)
                    ViewerAction.TOGGLE_FLAG_BLUE -> toggleFlag(Flag.BLUE)
                    ViewerAction.TOGGLE_FLAG_GREEN -> toggleFlag(Flag.GREEN)
                    ViewerAction.TOGGLE_FLAG_PINK -> toggleFlag(Flag.PINK)
                    ViewerAction.TOGGLE_FLAG_TURQUOISE -> toggleFlag(Flag.TURQUOISE)
                    ViewerAction.TOGGLE_FLAG_PURPLE -> toggleFlag(Flag.PURPLE)
                    ViewerAction.SHOW_ANSWER -> if (!showingAnswer.value) showAnswerInternal()
                    ViewerAction.ANSWER_AGAIN -> rate(Rating.AGAIN)
                    ViewerAction.ANSWER_HARD -> rate(Rating.HARD)
                    ViewerAction.ANSWER_GOOD -> rate(Rating.GOOD)
                    ViewerAction.ANSWER_EASY -> rate(Rating.EASY)
                    ViewerAction.SHOW_HINT -> eval.emit("ankidroid.showHint()")
                    ViewerAction.SHOW_ALL_HINTS -> eval.emit("ankidroid.showAllHints()")
                    ViewerAction.TOGGLE_WHITEBOARD -> toggleWhiteboard()
                    ViewerAction.RECORD_VOICE -> toggleRecordVoice()
                    ViewerAction.REPLAY_VOICE -> replayVoiceFlow.emit(Unit)
                    ViewerAction.PAGE_UP -> pageUpFlow.emit(Unit)
                    ViewerAction.PAGE_DOWN -> pageDownFlow.emit(Unit)
                    ViewerAction.EXIT -> mutableFinishResult.value = FinishResult(RESULT_DEFAULT)
                    ViewerAction.USER_ACTION_1 -> userAction(1)
                    ViewerAction.USER_ACTION_2 -> userAction(2)
                    ViewerAction.USER_ACTION_3 -> userAction(3)
                    ViewerAction.USER_ACTION_4 -> userAction(4)
                    ViewerAction.USER_ACTION_5 -> userAction(5)
                    ViewerAction.USER_ACTION_6 -> userAction(6)
                    ViewerAction.USER_ACTION_7 -> userAction(7)
                    ViewerAction.USER_ACTION_8 -> userAction(8)
                    ViewerAction.USER_ACTION_9 -> userAction(9)
                    ViewerAction.SUSPEND_MENU -> onSameCard { suspendCard() }
                    ViewerAction.BURY_MENU -> onSameCard { buryCard() }
                    ViewerAction.STATISTICS -> navigateFlow.emit(StatisticsDestination)
                    ViewerAction.BROWSE -> emitBrowseDestination()
                    ViewerAction.PLAY_MEDIA -> replayMedia()
                    ViewerAction.FLAG_MENU -> {}
                }
            }
        }
    }

    override fun processAction(
        action: ViewerAction,
        binding: ReviewerBinding,
    ): Boolean {
        Timber.v("ReviewerViewModel::processAction")
        if ((binding.side != CardSide.BOTH && CardSide.fromAnswer(showingAnswer.value) != binding.side) ||
            (binding.isKey && isInputFocused)
        ) {
            return false
        }
        // a binding which also applies to the question rates without showing the answer
        executeAction(action, ratesFromQuestion = !showingAnswer.value)
        return true
    }

    override suspend fun onAutoAdvanceAction(action: AutoAdvanceAction) {
        // A change made on the screen which covers this one brings up a Card, but nobody sees it.
        if (!hasPage) return
        when (action) {
            QuestionAction.SHOW_ANSWER -> executeAction(ViewerAction.SHOW_ANSWER)
            QuestionAction.SHOW_REMINDER -> studyBarNotices.showMessage(TR.studyingQuestionTimeElapsed())
            AnswerAction.BURY_CARD -> executeAction(ViewerAction.BURY_CARD)
            AnswerAction.ANSWER_AGAIN -> executeAction(ViewerAction.ANSWER_AGAIN)
            AnswerAction.ANSWER_GOOD -> executeAction(ViewerAction.ANSWER_GOOD)
            AnswerAction.ANSWER_HARD -> executeAction(ViewerAction.ANSWER_HARD)
            AnswerAction.SHOW_REMINDER -> studyBarNotices.showMessage(TR.studyingAnswerTimeElapsed())
        }
    }

    // Based in https://github.com/ankitects/anki/blob/1f95d030bbc7ebcc004ffe1e2be2a320c9fe1e94/qt/aqt/reviewer.py#L201
    // and https://github.com/ankitects/anki/blob/1f95d030bbc7ebcc004ffe1e2be2a320c9fe1e94/qt/aqt/reviewer.py#L219
    override fun opExecuted(
        changes: OpChanges,
        handler: Any?,
    ) {
        launchCatchingIO {
            updateUndoAndRedoLabels()

            if (handler == this) return@launchCatchingIO

            when {
                changes.studyQueues -> updateCurrentCard()
                changes.noteText -> {
                    val card = currentCard.await()
                    withCol { card.load(this) }
                    cardMediaPlayer.loadCardAvTags(card)
                    updateMarkIcon()
                    if (showingAnswer.value) {
                        showAnswer()
                    } else {
                        showQuestion()
                    }
                }
                changes.card -> {
                    val card = currentCard.await()
                    withCol { card.load(this) }
                    updateFlagIcon()
                }
            }
        }
    }

    companion object {
        private const val KEY_EDITING_NOTE_ID = "editingNoteId"
        private const val KEY_RESETTING_CARD_ID = "resettingCardId"
        private const val KEY_TEMPLATE_FULLSCREEN = "cardTemplateFullscreenMode"
        private const val KEY_PREVIOUS_CARD_ID = "key_previous_card_id"
        private const val KEY_COUNTS = "counts"

        /** Maximum wait for WebView's visual state callback before swapping buttons anyway (120ms Answer Rule). */
        const val PAINT_FALLBACK_MILLIS = 120L
    }
}

enum class DisplayedCardSide { QUESTION, ANSWER }

data class CardPaintRequest(
    val card: Deferred<Card>,
    val renderVersion: Int,
    val side: DisplayedCardSide,
)

private fun StudyStart.toInitialStudyBarState() =
    StudyBarState(
        deckPath = deckPath,
        counts = StudyCounts(newCount = new, learnCount = learning, reviewCount = due, activeQueue = null),
        minutesLeft = minutes,
        progress = 0f,
        isLoaded = true,
    )
