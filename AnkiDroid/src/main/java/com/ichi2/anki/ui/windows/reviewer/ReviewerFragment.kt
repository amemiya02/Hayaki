// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Spannable
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.VisibleForTesting
import androidx.appcompat.widget.ActionMenuView
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import anki.scheduler.CardAnswer.Rating
import com.google.android.material.snackbar.Snackbar
import com.ichi2.anki.AnkiDroidJsAPI
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CommonString
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.DispatchKeyEventListener
import com.ichi2.anki.Flag
import com.ichi2.anki.R
import com.ichi2.anki.android.AnkiShakeDetector
import com.ichi2.anki.cardviewer.Gesture
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.common.annotations.NeedsTest
import com.ichi2.anki.common.destinations.BrowserDestination
import com.ichi2.anki.common.destinations.DeckOptionsDestination
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.common.destinations.StatisticsDestination
import com.ichi2.anki.common.destinations.StudyStart
import com.ichi2.anki.common.destinations.navigate
import com.ichi2.anki.common.utils.android.isRobolectric
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.dialogs.help.HelpDialog
import com.ichi2.anki.dialogs.showDeckOptionsSelectionDialog
import com.ichi2.anki.dialogs.tags.TagsDialogFactory
import com.ichi2.anki.dialogs.tags.TagsDialogListener
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.Note
import com.ichi2.anki.libanki.NoteId
import com.ichi2.anki.model.CardStateFilter
import com.ichi2.anki.navigation.finishScreen
import com.ichi2.anki.navigation.hasScreenResultCaller
import com.ichi2.anki.navigation.isScreenInFront
import com.ichi2.anki.pages.PostRequestUri
import com.ichi2.anki.preferences.reviewer.ViewerAction
import com.ichi2.anki.preferences.reviewer.WhiteboardAction
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.previewer.CardViewerFragment
import com.ichi2.anki.previewer.SystemBarState
import com.ichi2.anki.previewer.TypeAnswer
import com.ichi2.anki.previewer.cardImageZoomCss
import com.ichi2.anki.previewer.setFrameStyle
import com.ichi2.anki.previewer.stdHtml
import com.ichi2.anki.reviewer.BindingMap
import com.ichi2.anki.reviewer.FullScreenMode
import com.ichi2.anki.reviewer.ReviewerBinding
import com.ichi2.anki.scheduling.ForgetCardsDialog
import com.ichi2.anki.scheduling.SetDueDateDialog
import com.ichi2.anki.scheduling.registerOnForgetHandler
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.FrameStyle
import com.ichi2.anki.settings.enums.HideSystemBars
import com.ichi2.anki.settings.enums.ToolbarPosition
import com.ichi2.anki.snackbar.BaseSnackbarBuilderProvider
import com.ichi2.anki.snackbar.SnackbarBuilder
import com.ichi2.anki.snackbar.setMaxLines
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.study.StudyCompletionUi
import com.ichi2.anki.ui.windows.reviewer.audiorecord.CheckPronunciationFragment
import com.ichi2.anki.ui.windows.reviewer.whiteboard.WhiteboardFragment
import com.ichi2.anki.utils.ext.collectInViewLifecycle
import com.ichi2.anki.utils.ext.sharedPrefs
import com.ichi2.anki.utils.ext.showDialogFragment
import com.ichi2.anki.utils.ext.window
import com.ichi2.anki.utils.openUrl
import com.ichi2.anki.workarounds.SafeWebViewLayout
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.ui.dialogs.ConfirmationDialog
import com.ichi2.compose.ui.dialogs.DialogAction
import com.ichi2.compose.ui.dialogs.DialogChoice
import com.ichi2.compose.ui.dialogs.SingleChoiceDialog
import com.ichi2.compose.ui.dialogs.createPaperDialog
import com.ichi2.themes.Themes
import com.ichi2.ui.TypeAnswerEditText
import com.ichi2.utils.ViewGroupUtils.setRenderWorkaround
import com.squareup.seismic.ShakeDetector
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.json.JSONTokener
import timber.log.Timber
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.reflect.jvm.jvmName
import kotlin.time.Duration.Companion.milliseconds

class ReviewerFragment :
    CardViewerFragment(),
    BaseSnackbarBuilderProvider,
    ActionMenuView.OnMenuItemClickListener,
    DispatchKeyEventListener,
    TagsDialogListener,
    ShakeDetector.Listener {
    override val viewModel: ReviewerViewModel by viewModels()

    @VisibleForTesting
    internal val binding get() = requireView() as ReviewerLayout

    /** Hook for tests to hold or release WebView visual-state paint notifications. */
    @VisibleForTesting
    internal var visualStateCallbackScheduler: ((CardPaintRequest, () -> Unit) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ReviewerLayout(inflater.context)

    override val webViewLayout: SafeWebViewLayout get() = binding.webViewLayout
    private lateinit var bindingMap: BindingMap<ReviewerBinding, ViewerAction>
    private lateinit var reviewerWebViewClient: ReviewerWebViewClient
    private var shakeDetector: AnkiShakeDetector? = null
    private var previousSystemBars: SystemBarState? = null
    private val whiteboardFragment get() = childFragmentManager.findFragmentByTag(WhiteboardFragment::class.jvmName) as? WhiteboardFragment
    private val isBigScreen: Boolean get() = resources.configuration.smallestScreenWidthDp >= 720

    override val baseSnackbarBuilder: SnackbarBuilder = {
        anchorView =
            when {
                binding.typeAnswerContainer.isVisible -> binding.typeAnswerContainer
                binding.answerArea.isVisible -> binding.answerArea
                Prefs.toolbarPosition == ToolbarPosition.BOTTOM -> binding.toolsLayout
                else -> null
            }
    }

    private lateinit var tagsDialogFactory: TagsDialogFactory
    private var templateNavigationDialog: Dialog? = null
    private var timeboxDialog: Dialog? = null
    private var typeAnswerFoldAnimator: ValueAnimator? = null
    private var enterStartedWhileComposing = false

    private val jsApiDelegate =
        lazy {
            AnkiDroidJsAPI(
                context = requireContext(),
                // a Card Template's messages take the study bar's notice slot, off the Card
                showMessage = { viewModel.studyBarNotices.showMessage(it) },
                cardApi =
                    object : AnkiDroidJsAPI.CardApi {
                        override val isDisplayingAnswer: Boolean get() = viewModel.showingAnswer.value
                        override val isFullscreen: Boolean get() = !isTopbarShown
                        override val isTopbarShown: Boolean get() = binding.studyBar.isVisible
                        override val isInNightMode: Boolean get() = Themes.isNightTheme

                        override suspend fun getCard(): Card = viewModel.currentCard.await()

                        override suspend fun getCardData(includeEta: Boolean): AnkiDroidJsAPI.CardDataForJsApi {
                            // The JavaScript API still honors the saved ETA setting from older profiles.
                            val reportEta = includeEta && sharedPrefs().getBoolean(getString(R.string.show_eta_preference), false)
                            return viewModel.getCardDataForJsApi(reportEta)
                        }

                        override suspend fun showOrAnswer(rating: Rating?) {
                            viewModel.onCardTemplateAction(rating, waitForFlip = true)
                        }

                        override suspend fun toggleFlag(flag: Flag): Boolean = viewModel.onCardTemplateToggleFlag(flag)

                        override suspend fun performAction(action: ViewerAction): Boolean = viewModel.onCardTemplateCommand(action)

                        override suspend fun setCardDue(days: Int): Boolean = viewModel.onCardTemplateSetDue(days)

                        override suspend fun resetProgress(): Boolean = viewModel.onCardTemplateResetProgress()

                        override suspend fun updateNoteTags(
                            card: Card,
                            noteId: NoteId,
                            update: Collection.(Note) -> Unit,
                        ): Boolean = viewModel.onCardTemplateUpdateTags(card, noteId, update)

                        override fun searchCard(query: String): Boolean {
                            navigate(BrowserDestination.Search(query, allDecks = false))
                            return true
                        }

                        override fun setFullscreenMode(mode: FullScreenMode): Boolean {
                            viewModel.cardTemplateFullscreenMode = mode
                            applyStudyScreenVisibility()
                            return true
                        }

                        override fun setScrollbar(
                            horizontal: Boolean,
                            enabled: Boolean,
                        ): Boolean = webViewLayout.setScrollbar(horizontal, enabled)

                        override fun showNavigation(): Boolean = showTemplateNavigation()

                        override fun showOptionsMenu(): Boolean = binding.reviewerMenuView.showOptionsMenu()

                        override fun canStartSpeechRecognition(): Boolean = Prefs.allowTemplatesToRecordAudio

                        override fun captureCallback(): (String) -> Unit {
                            val owner = viewLifecycleOwner
                            val layout = webViewLayout
                            val client = reviewerWebViewClient
                            val card = viewModel.currentCard
                            val renderVersion = viewModel.cardTemplateRenderVersion
                            return { script ->
                                if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                                    client === reviewerWebViewClient &&
                                    card === viewModel.currentCard &&
                                    renderVersion == viewModel.cardTemplateRenderVersion
                                ) {
                                    layout.evaluateJavascript(script)
                                }
                            }
                        }
                    },
                showDeveloperMessage = { message ->
                    if (view != null) {
                        showSnackbar(message, Snackbar.LENGTH_INDEFINITE) {
                            setMaxLines(3)
                            setAction(CommonString.reviewer_invalid_api_version_visit_documentation) {
                                openUrl("https://github.com/ankidroid/Anki-Android/wiki".toUri())
                            }
                        }
                    }
                },
            )
        }
    private val jsApi by jsApiDelegate

    override suspend fun handlePostRequest(
        uri: PostRequestUri,
        bytes: ByteArray,
    ): ByteArray {
        if (uri.ankidroidMethodName == "relinquishFocus") {
            focusNativeAnswerField()
            return byteArrayOf()
        }
        val methodName = uri.jsApiMethodName ?: return super.handlePostRequest(uri, bytes)
        return jsApi.handleJsApiRequest(methodName, bytes)
    }

    private fun focusNativeAnswerField() {
        if (Prefs.autoFocusTypeAnswer && binding.typeAnswerContainer.isVisible) {
            binding.typeAnswerEditText.apply {
                requestFocus()
                WindowInsetsControllerCompat(window, this).show(WindowInsetsCompat.Type.ime())
            }
        } else {
            binding.requestFocus()
        }
    }

    override fun onLoadInitialHtml(): String =
        stdHtml(
            context = requireContext(),
            extraJsAssets = listOf("scripts/ankidroid-reviewer.js", "scripts/type-answer.js", "scripts/js-api.js"),
            nightMode = Themes.isNightTheme,
            extraCss = cardImageZoomCss(),
        )

    override fun onStart() {
        super.onStart()
        // not while it only shows through a Back gesture
        if (isScreenInFront()) takeSystemBars()
        shakeDetector?.start()
    }

    override fun onResume() {
        super.onResume()
        if (previousSystemBars == null) takeSystemBars()
    }

    override fun onPause() {
        super.onPause()
        // the screen in front is laid out with its own system bars, also while this one leaves
        if (!isScreenInFront()) restoreSystemBars()
    }

    private fun takeSystemBars() {
        previousSystemBars = SystemBarState(window)
        applySystemBarVisibility()
    }

    private fun restoreSystemBars() {
        previousSystemBars?.restore()
        previousSystemBars = null
    }

    override fun onStop() {
        super.onStop()
        restoreSystemBars()
        if (!requireActivity().isChangingConfigurations) {
            viewModel.stopAutoAdvance()
        }
        shakeDetector?.stop()
        if (jsApiDelegate.isInitialized()) jsApi.cancelSpeechRecognition()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tagsDialogFactory = TagsDialogFactory(this).attachToActivity<TagsDialogFactory>(requireActivity())
        connectWhiteboard()
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)

        // Match the Card frame's cardSheet (Light) or studyCanvas (Dark/Black) before the page paints.
        binding.webViewLayout.setBackgroundColor(binding.cardFrameBackgroundColor)

        binding.backButton.setContent {
            AnkiDroidTheme {
                StudyBackButton(onClick = { finishScreen() })
            }
        }

        setupBindings()
        setupImmersiveInsets()
        setupTypeAnswer()
        setupAnswerButtons()
        setupStudyBar()
        setupMenu()
        setupToolbarPosition()
        applyStudyScreenVisibility()
        setupAnswerTimer()
        setupAutoAdvance()
        setupMargins()
        setupResetProgress()
        setupCheckPronunciation()
        setupActions()
        setupWhiteboard()
        setupTimebox()

        val viewScope = viewLifecycleOwner.lifecycleScope

        // only in front: this page is still there, though paused, while it waits for the finished screen
        viewModel.finishResultFlow.filterNotNull().collectInViewLifecycle(Lifecycle.State.RESUMED) { result ->
            val host = requireActivity()
            // The Deck Picker handles completion when it launched this screen for a result.
            val openFinishedScreen = result.code == RESULT_NO_MORE_CARDS && !hasScreenResultCaller()
            finishScreen(result.code, result.summary?.toIntent())
            if (openFinishedScreen) StudyCompletionUi.openFinishedScreen(host, result.summary)
        }

        viewModel.statesMutationEvalFlow
            .onEach { mutation ->
                // A page which is still loading would fail. It runs the custom scheduler once it has loaded.
                if (!viewModel.isPageLoaded) return@onEach
                // Completion is signaled by `statesMutated`
                webViewLayout.evaluateJavascript(mutation.js) { result ->
                    // eval failed, usually a syntax error
                    // Note: this is `"null"`, not null
                    if ("null" == result) {
                        viewModel.onStateMutationCallback(mutation.key)
                    }
                }
            }.launchIn(viewScope)

        viewModel.showingAnswer
            .onEach { showingAnswer ->
                // reset zoom if flipped
                if (showingAnswer) reviewerWebViewClient.resetZoom()
                if (jsApiDelegate.isInitialized()) jsApi.cancelSpeechRecognition()
                // focus on the whole layout so motion controllers can be captured
                // without navigating the other View elements
                binding.requestFocus()
            }.launchIn(viewScope)

        viewModel.onCardUpdatedFlow
            .onEach {
                // reset zoom if the card changes (incl. bury/suspend)
                reviewerWebViewClient.resetZoom()
                if (jsApiDelegate.isInitialized()) jsApi.cancelSpeechRecognition()
                binding.typeAnswerEditText.text = null
                whiteboardFragment?.resetCanvas()
            }.launchIn(viewScope)

        viewModel.navigateFlow.collectInViewLifecycle { destination ->
            if (destination is DeckOptionsDestination && destination.options.size > 1) {
                requireContext().showDeckOptionsSelectionDialog(destination.options) { selectedOption ->
                    Timber.i("Deck options target selected: ${selectedOption.deckId}")
                    navigate(
                        destination.copy(
                            deckId = selectedOption.deckId,
                            isFiltered = selectedOption.isFiltered,
                        ),
                    )
                }
                return@collectInViewLifecycle
            }
            navigate(destination)
        }

        viewModel.cardPaintFlow.collectInViewLifecycle(Lifecycle.State.STARTED) { request ->
            scheduleVisualStateCallback(request)
        }

        binding.webViewContainer.setFrameStyle()

        // an auto-advancing session must not fall asleep in the middle
        val keepScreenOn = Prefs.keepScreenOn
        viewModel.isAutoAdvanceEnabledFlow.collectInViewLifecycle { isAutoAdvancing ->
            if (keepScreenOn || isAutoAdvancing) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        setRenderWorkaround(requireActivity())
    }

    override fun onWebViewRecreated() {
        if (jsApiDelegate.isInitialized()) jsApi.cancelSpeechRecognition()
        super.onWebViewRecreated()
        binding.webViewLayout.setBackgroundColor(binding.cardFrameBackgroundColor)
        setRenderWorkaround(requireActivity())
    }

    private fun scheduleVisualStateCallback(request: CardPaintRequest) {
        val owner = viewLifecycleOwner
        val client = reviewerWebViewClient
        val onPainted = {
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                client === reviewerWebViewClient &&
                request.card === viewModel.currentCard &&
                request.renderVersion == viewModel.cardTemplateRenderVersion
            ) {
                viewModel.onSidePainted(request.card, request.renderVersion, request.side)
            }
        }
        visualStateCallbackScheduler?.let { scheduler ->
            scheduler(request, onPainted)
            return
        }
        val webView = webViewLayout.getChildAt(0) as? WebView
        if (!isRobolectric && webView != null && WebViewFeature.isFeatureSupported(WebViewFeature.VISUAL_STATE_CALLBACK)) {
            WebViewCompat.postVisualStateCallback(webView, request.renderVersion.toLong()) { onPainted() }
        } else {
            webViewLayout.post { onPainted() }
        }
    }

    override fun onDestroyView() {
        templateNavigationDialog?.dismiss()
        templateNavigationDialog = null
        timeboxDialog?.dismiss()
        timeboxDialog = null
        typeAnswerFoldAnimator?.cancel()
        typeAnswerFoldAnimator = null
        enterStartedWhileComposing = false
        super.onDestroyView()
    }

    private fun setupTypeAnswer() {
        binding.typeAnswerEditText.apply {
            enterStartedWhileComposing = false
            setOnEditorActionListener { view, actionId, event ->
                val isEnterKey = event?.keyCode == KeyEvent.KEYCODE_ENTER || event?.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (isEnterKey) {
                    if (view.isComposingImeText() || enterStartedWhileComposing) return@setOnEditorActionListener true
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        viewModel.onShowAnswer()
                    }
                    return@setOnEditorActionListener true
                }
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    if (event == null) {
                        enterStartedWhileComposing = false
                    } else if (enterStartedWhileComposing) {
                        return@setOnEditorActionListener true
                    }
                    viewModel.onShowAnswer()
                    return@setOnEditorActionListener true
                }
                false
            }
            setOnKeyListener { view, keyCode, event ->
                if (keyCode != KeyEvent.KEYCODE_ENTER && keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    return@setOnKeyListener false
                }
                val composing = (view as? TextView)?.isComposingImeText() == true
                when (event.action) {
                    KeyEvent.ACTION_DOWN -> {
                        enterStartedWhileComposing = composing
                        if (!composing) viewModel.onShowAnswer()
                        true
                    }
                    KeyEvent.ACTION_UP -> {
                        enterStartedWhileComposing = false
                        true
                    }
                    else -> false
                }
            }
            setOnFocusChangeListener { editTextView, hasFocus ->
                binding.setTypeAnswerFocused(hasFocus)
                val insetsController = WindowInsetsControllerCompat(window, editTextView)
                if (hasFocus) {
                    insetsController.show(WindowInsetsCompat.Type.ime())
                } else {
                    enterStartedWhileComposing = false
                    insetsController.hide(WindowInsetsCompat.Type.ime())
                }
            }
        }

        val isHtmlTypeAnswerEnabled = Prefs.isHtmlTypeAnswerEnabled
        val autoFocusTypeAnswer = Prefs.autoFocusTypeAnswer

        /**
         * Sync keyboard suggestions and `imeHintLocales` on the answer field to match
         * [typeInAnswer]. Returns `true` if anything changed (caller should `restartInput()`).
         *
         * @see TypeAnswerEditText.noSuggest
         */
        fun TypeAnswerEditText.syncTypeAnswerProperties(typeInAnswer: TypeAnswer): Boolean {
            var changed = false
            if (noSuggest != typeInAnswer.noSuggest) {
                noSuggest = typeInAnswer.noSuggest
                changed = true
            }
            if (imeHintLocales != typeInAnswer.imeHintLocales) {
                imeHintLocales = typeInAnswer.imeHintLocales
                changed = true
            }
            return changed
        }

        viewModel.typeAnswerFlow.collectInViewLifecycle { typeInAnswer ->
            if (typeInAnswer == null) {
                hideTypeAnswerField()
                return@collectInViewLifecycle
            }

            if (isHtmlTypeAnswerEnabled) {
                if (!autoFocusTypeAnswer) return@collectInViewLifecycle
                webViewLayout.focusOnWebView()
                // `evaluateJavascript()` doesn't trigger the IME unless the WebView
                // has been touched before, so ´loadUrl()` is used instead.
                webViewLayout.loadUrl("javascript:document.getElementById('typeans')?.focus();")
                return@collectInViewLifecycle
            }

            showTypeAnswerField()
            binding.typeAnswerEditText.apply {
                if (syncTypeAnswerProperties(typeInAnswer)) {
                    context?.getSystemService<InputMethodManager>()?.restartInput(this)
                }
                if (autoFocusTypeAnswer) {
                    requestFocus()
                }
            }
        }

        viewModel.onTypedAnswerResultFlow.collectInViewLifecycle { request ->
            if (isHtmlTypeAnswerEnabled) {
                val script = """document.getElementById("typeans").value;"""
                webViewLayout.evaluateJavascript(script) { callback ->
                    // the result is JSON: a string, or `null` if the Card has no field
                    val typedAnswer = JSONTokener(callback).nextValue() as? String
                    request.complete(typedAnswer.orEmpty())
                }
            } else {
                val typedAnswer = binding.typeAnswerEditText.text.toString()
                request.complete(typedAnswer)
            }
        }
    }

    private fun TextView.isComposingImeText(): Boolean {
        val spannable = text as? Spannable ?: return false
        return BaseInputConnection.getComposingSpanStart(spannable) >= 0
    }

    private fun showTypeAnswerField() {
        enterStartedWhileComposing = false
        typeAnswerFoldAnimator?.cancel()
        typeAnswerFoldAnimator = null
        val container = binding.typeAnswerContainer
        container.alpha = 1f
        container.updateLayoutParams<ViewGroup.LayoutParams> { height = ViewGroup.LayoutParams.WRAP_CONTENT }
        container.isVisible = true
    }

    private fun hideTypeAnswerField() {
        typeAnswerFoldAnimator?.cancel()
        typeAnswerFoldAnimator = null
        val container = binding.typeAnswerContainer
        if (!container.isVisible) return
        val startHeight = container.height
        if (!Animations.areAnimationsEnabled(requireContext()) || startHeight <= 0) {
            container.isVisible = false
            container.alpha = 1f
            container.updateLayoutParams<ViewGroup.LayoutParams> { height = ViewGroup.LayoutParams.WRAP_CONTENT }
            return
        }
        typeAnswerFoldAnimator =
            ValueAnimator.ofInt(startHeight, 0).apply {
                duration = TYPE_ANSWER_FOLD_MILLIS
                addUpdateListener { anim ->
                    val current = anim.animatedValue as Int
                    container.updateLayoutParams<ViewGroup.LayoutParams> { height = current }
                    container.alpha = 1f - anim.animatedFraction
                }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            container.isVisible = false
                            container.alpha = 1f
                            container.updateLayoutParams<ViewGroup.LayoutParams> { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                            if (typeAnswerFoldAnimator === animation) typeAnswerFoldAnimator = null
                        }
                    },
                )
                start()
            }
    }

    @NeedsTest("Whiteboard takes priority on key events")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (
            event.action != KeyEvent.ACTION_DOWN ||
            view?.let { binding.typeAnswerEditText }?.isFocused == true
        ) {
            return false
        }
        return whiteboardFragment?.dispatchKeyEvent(event) == true || bindingMap.onKeyDown(event)
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        Timber.v("ReviewerFragment::onMenuItemClick %s", item)
        if (item.hasSubMenu()) return false
        val action = ViewerAction.fromId(item.itemId)
        viewModel.executeAction(action)
        return true
    }

    @NeedsTest("Whiteboard takes priority on shake events")
    override fun hearShake() {
        // Sensor events still arrive while a dialog or another window covers the reviewer.
        if (view?.hasWindowFocus() != true) {
            Timber.d("Ignoring shake: reviewer window does not have focus")
            return
        }

        if (whiteboardFragment?.onScreenShake() != true) {
            bindingMap.onGesture(Gesture.SHAKE)
        }
    }

    private fun setupBindings() {
        bindingMap = BindingMap(sharedPrefs(), ViewerAction.entries, viewModel)
        binding.setOnGenericMotionListener { _, event ->
            bindingMap.onGenericMotionEvent(event)
        }
        if (isBound(Gesture.SHAKE)) {
            shakeDetector = AnkiShakeDetector.createInstance(requireContext(), this)
        }
    }

    private fun isBound(gesture: Gesture): Boolean =
        bindingMap.isBound(gesture) || BindingMap(sharedPrefs(), WhiteboardAction.entries).isBound(gesture)

    private fun setupAnswerButtons() {
        val insetsController = WindowInsetsControllerCompat(window, binding)
        viewModel.showingAnswer
            .onEach { isAnswerShown ->
                if (isAnswerShown && binding.answerArea.isVisible) {
                    insetsController.hide(WindowInsetsCompat.Type.ime())
                }
            }.launchIn(viewLifecycleOwner.lifecycleScope)

        val showHardAndEasyButtons = !Prefs.hideHardAndEasyButtons
        val buttonsHeightPercentage = Prefs.newStudyScreenAnswerButtonSize
        val showAnswerMinimumPressMs = Prefs.showAnswerMinimumPressMs
        val doubleTapIntervalMs = Prefs.doubleTapInterval
        val isInStudyBar = isBigScreen && Prefs.toolbarPosition == ToolbarPosition.BOTTOM
        var hasShownPressHint = false
        val answerArea = binding.answerArea
        answerArea.setContent {
            AnkiDroidTheme {
                val displayedSide by viewModel.displayedSide.collectAsStateWithLifecycle()
                val pendingRating by viewModel.pendingRatingFlow.collectAsStateWithLifecycle()
                val cardKey by viewModel.displayedCardKeyFlow.collectAsStateWithLifecycle()
                val nextTimes by viewModel.answerButtonsNextTimeFlow.collectAsStateWithLifecycle()
                val minWidth = ratingsMinWidth(columns = 2)
                LaunchedEffect(minWidth) { answerArea.minimumWidth = minWidth }
                BoxWithConstraints {
                    AnswerArea(
                        isAnswerShown = displayedSide == DisplayedCardSide.ANSWER,
                        nextTimes = nextTimes,
                        onRatingClicked = { viewModel.answerCard(it) },
                        onShowAnswerClicked = { viewModel.onShowAnswer() },
                        cardKey = cardKey,
                        pendingRating = pendingRating,
                        showHardAndEasyButtons = showHardAndEasyButtons,
                        isNarrow = isInStudyBar && constraints.maxWidth < ratingsMinWidth(columns = 4),
                        inStudyBar = isInStudyBar,
                        buttonsHeightPercentage = buttonsHeightPercentage,
                        onShowAnswerPressTooShort = {
                            if (!hasShownPressHint) {
                                hasShownPressHint = true
                                showMinimumPressHint()
                            }
                        },
                        showAnswerMinimumPressMs = showAnswerMinimumPressMs,
                        doubleTapIntervalMs = doubleTapIntervalMs,
                    )
                }
            }
        }
    }

    /** Says once that Show answer needs a longer press, and where that is set */
    private fun showMinimumPressHint() {
        val message =
            getString(
                CommonString.show_answer_hint_long_press,
                getString(CommonString.pref_show_answer_long_press_time),
            )
        showSnackbar(message) {
            setAction(CommonString.settings) { navigate(PreferencesDestination.Accessibility) }
        }
    }

    private fun setupStudyBar() {
        val repository = StudyScreenRepository()
        binding.studyBarTitles.setContent {
            AnkiDroidTheme {
                val state by viewModel.studyBarFlow.collectAsStateWithLifecycle()
                val notice by viewModel.studyBarNotices.current.collectAsStateWithLifecycle()
                val cardFlag by viewModel.flagFlow.collectAsStateWithLifecycle()
                val isMarked by viewModel.isMarkedFlow.collectAsStateWithLifecycle()
                val flagNames by produceState(emptyMap<Flag, String>()) { value = Flag.queryDisplayNames(requireContext()) }
                val flag = cardFlag.takeUnless { it == Flag.NONE || repository.isFlagShownInToolbar }
                val marks = CardMarks(flag, flagNames[flag], isMarked = isMarked && !repository.isMarkShownInToolbar)
                StudyBarTitles(state, marks = marks, notice = notice, onUndo = viewModel::onUndoChipClicked)
            }
        }
        binding.studyProgress.setContent {
            AnkiDroidTheme {
                val state by viewModel.studyBarFlow.collectAsStateWithLifecycle()
                StudyProgress(state.progress, isLoaded = state.isLoaded)
            }
        }
    }

    private fun setupMenu() {
        binding.reviewerMenuView.apply {
            setup(viewLifecycleOwner.lifecycle, viewModel)
            setOnMenuItemClickListener(this@ReviewerFragment)
        }
    }

    private fun setupImmersiveInsets() {
        if (Prefs.hideSystemBars == HideSystemBars.NONE && viewModel.cardTemplateFullscreenMode == null) return
        val minTopPadding =
            if (Prefs.frameStyle == FrameStyle.CARD && Prefs.toolbarPosition != ToolbarPosition.TOP) {
                8F.dp.toPx(requireContext())
            } else {
                0
            }
        val ignoreDisplayCutout = Prefs.ignoreDisplayCutout
        ViewCompat.setOnApplyWindowInsetsListener(binding) { v, insets ->
            val defaultTypes = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            val typeMask =
                if (ignoreDisplayCutout) {
                    defaultTypes
                } else {
                    defaultTypes or WindowInsetsCompat.Type.displayCutout()
                }
            val bars = insets.getInsets(typeMask)
            // don't let a 'card' frame reach the top of the screen
            val topPadding = max(bars.top, minTopPadding)
            v.updatePadding(
                left = bars.left,
                top = topPadding,
                right = bars.right,
                bottom = bars.bottom,
            )
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun setupToolbarPosition() {
        if (Prefs.toolbarPosition != ToolbarPosition.BOTTOM) return
        binding.mainLayout.removeView(binding.studyBar)
        binding.mainLayout.addView(binding.studyBar)
        // the progress line stays between the Card and the bar
        binding.studyBar.removeView(binding.studyProgress)
        binding.studyBar.addView(binding.studyProgress, 0)
    }

    private fun applyStudyScreenVisibility() {
        val mode = viewModel.cardTemplateFullscreenMode
        val showToolbar =
            if (mode == null) Prefs.toolbarPosition != ToolbarPosition.NONE else mode == FullScreenMode.BUTTONS_AND_MENU
        val showAnswers = if (mode == null) Prefs.showAnswerButtons else mode != FullScreenMode.FULLSCREEN_ALL_GONE
        binding.studyBar.isVisible = showToolbar
        // the study bar shows the Flag and the mark: they are drawn over the Card only without it
        binding.cardIndicators.isVisible = !showToolbar
        binding.answerArea.isVisible = showAnswers
        if (isBigScreen && Prefs.toolbarPosition == ToolbarPosition.BOTTOM) {
            placeTabletAnswerButtons(inToolbar = showToolbar && showAnswers)
        }
        if (mode != null) {
            setupImmersiveInsets()
            applySystemBarVisibility()
        }
    }

    private fun placeTabletAnswerButtons(inToolbar: Boolean) {
        val answerArea = binding.answerArea
        if (inToolbar == (answerArea.parent === binding.toolsLayout)) return
        if (inToolbar) {
            binding.bottomLayout.removeView(answerArea)
            binding.toolsLayout.addView(answerArea)
            answerArea.updateLayoutParams<ConstraintLayout.LayoutParams> {
                // from the start margin that ReviewerLayout sets, at most as far as the timer and the menu
                width = 0
                matchConstraintMaxWidth = 480.dp.toPx(requireContext())
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                endToStart = binding.timer.id
                horizontalBias = 0F
            }
        } else {
            binding.toolsLayout.removeView(answerArea)
            binding.bottomLayout.addView(
                answerArea,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
            )
        }
        binding.reviewerMenuView.updateLayoutParams<ConstraintLayout.LayoutParams> {
            width = if (inToolbar) 0 else ConstraintLayout.LayoutParams.WRAP_CONTENT
            matchConstraintPercentWidth = if (inToolbar) 0.16F else 1F
        }
        binding.studyBarTitles.updateLayoutParams<ConstraintLayout.LayoutParams> {
            endToStart = if (inToolbar) answerArea.id else binding.timer.id
        }
    }

    private fun applySystemBarVisibility() {
        if (previousSystemBars == null) return
        val barsToHide =
            when (viewModel.cardTemplateFullscreenMode) {
                FullScreenMode.BUTTONS_ONLY, FullScreenMode.FULLSCREEN_ALL_GONE -> WindowInsetsCompat.Type.systemBars()
                FullScreenMode.BUTTONS_AND_MENU -> 0
                null ->
                    when (Prefs.hideSystemBars) {
                        HideSystemBars.NONE -> 0
                        HideSystemBars.STATUS_BAR -> WindowInsetsCompat.Type.statusBars()
                        HideSystemBars.NAVIGATION_BAR -> WindowInsetsCompat.Type.navigationBars()
                        HideSystemBars.ALL -> WindowInsetsCompat.Type.systemBars()
                    }
            }
        val window = requireActivity().window
        with(WindowInsetsControllerCompat(window, window.decorView)) {
            systemBarsBehavior =
                if (barsToHide == 0) {
                    WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                } else {
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            show(WindowInsetsCompat.Type.systemBars() and barsToHide.inv())
            if (barsToHide != 0) hide(barsToHide)
        }
    }

    private fun showTemplateNavigation(): Boolean {
        if (templateNavigationDialog?.isShowing == true) return true
        val destinations =
            arrayOf(
                CollectionManager.TR.actionsDecks(),
                CollectionManager.TR.qtMiscBrowse(),
                CollectionManager.TR.qtMiscStats(),
                getString(CommonString.settings),
                getString(CommonString.help),
                getString(CommonString.pref_cat_about_title),
            )
        templateNavigationDialog =
            createPaperDialog(requireContext()) { dialog ->
                SingleChoiceDialog(
                    title = getString(CommonString.navigation),
                    choices = destinations.map { DialogChoice(it) },
                    selectedIndex = null,
                    onDismissRequest = dialog::dismiss,
                    onSelect = { item ->
                        dialog.dismiss()
                        when (item) {
                            0 ->
                                startActivity(
                                    DeckPicker
                                        .getIntent(
                                            requireContext(),
                                        ).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                                )
                            1 -> navigate(BrowserDestination.Open)
                            2 -> navigate(StatisticsDestination)
                            3 -> navigate(PreferencesDestination.Root)
                            4 -> showDialogFragment(HelpDialog.newHelpInstance())
                            5 -> navigate(PreferencesDestination.About)
                        }
                    },
                )
            }.apply { show() }
        return true
    }

    /**
     * Updates margins based on the possible combinations
     * of [Prefs.toolbarPosition], [Prefs.frameStyle] and `Hide answer buttons`
     */
    private fun setupMargins() {
        // AnswerArea owns its 12dp top / 8dp bottom spacing directly.
    }

    private fun setupAnswerTimer() {
        lifecycle.addObserver(viewModel.answerTimer)
        viewModel.answerTimer.state
            .onEach { state ->
                binding.timer.setup(state)
            }.launchIn(viewLifecycleOwner.lifecycleScope)
    }

    private fun setupAutoAdvance() {
        // A menu which opened another screen goes away after this view, which is then not told.
        if (requireActivity().hasWindowFocus()) viewModel.onWindowFocusChanged(true)
        binding.windowFocusListener = viewModel::onWindowFocusChanged
    }

    private fun setupResetProgress() {
        viewModel.resetProgressFlow.collectInViewLifecycle { cardId ->
            viewModel.resettingCardId = cardId
            showDialogFragment(ForgetCardsDialog())
        }
        // TODO handle 'Reset progress' in the ViewModel instead of the activity, once
        //  a mechanism of showing a progress bar if the operation takes too long is implemented
        registerOnForgetHandler { listOfNotNull(viewModel.resettingCardId) }
    }

    private fun setupCheckPronunciation() {
        viewModel.voiceRecorderEnabledFlow.collectInViewLifecycle { isEnabled ->
            if (isEnabled && binding.checkPronunciationContainer.getFragment<CheckPronunciationFragment?>() == null) {
                childFragmentManager.commit {
                    add(binding.checkPronunciationContainer.id, CheckPronunciationFragment())
                }
            }
            binding.checkPronunciationContainer.isVisible = isEnabled
        }
    }

    /**
     * Connects each view of the whiteboard to this screen. Both may be created again without this fragment,
     * so this is called once.
     */
    private fun connectWhiteboard() {
        childFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: FragmentManager,
                    f: Fragment,
                    v: View,
                    savedInstanceState: Bundle?,
                ) {
                    if (f !is WhiteboardFragment) return
                    f.setOnScrollByListener { y ->
                        webViewLayout.scrollVerticallyBy(y)
                    }
                    f.gestureFallbackListener = { gesture -> bindingMap.onGesture(gesture) }
                    f.onDrawingShownChanged = { isShown -> viewModel.setWhiteboardDrawingShown(isShown) }
                    viewModel.whiteboardDrawingShownFlow.collectInViewLifecycle { isShown -> f.setDrawingShown(isShown) }
                }
            },
            false,
        )
    }

    private fun setupWhiteboard() {
        viewModel.whiteboardEnabledFlow.collectInViewLifecycle { isEnabled ->
            val existingFragment = whiteboardFragment
            childFragmentManager.commit {
                if (isEnabled) {
                    if (existingFragment != null) {
                        show(existingFragment)
                    } else {
                        add(R.id.web_view_container, WhiteboardFragment(), WhiteboardFragment::class.jvmName)
                    }
                } else {
                    existingFragment?.let { hide(it) }
                }
            }
        }
    }

    private fun setupTimebox() {
        viewModel.timeBoxReachedFlow.filterNotNull().collectInViewLifecycle { timebox ->
            // still open after a visit to another app
            if (timeboxDialog?.isShowing == true) return@collectInViewLifecycle
            Timber.i("ReviewerFragment: Timebox reached (reps %d - secs %d)", timebox.reps, timebox.secs)

            viewModel.stopAutoAdvance()

            val minutes = (timebox.secs / 60f).roundToInt()
            val message = CollectionManager.TR.studyingCardStudiedIn(timebox.reps) + " " + CollectionManager.TR.studyingMinute(minutes)

            timeboxDialog =
                createPaperDialog(requireContext()) { dialog ->
                    ConfirmationDialog(
                        title = getString(CommonString.timebox_reached_title),
                        message = message,
                        confirm =
                            DialogAction(CollectionManager.TR.studyingContinue(), {
                                Timber.i("ReviewerFragment: Timebox 'Continue'")
                                dialog.dismiss()
                                viewModel.continueAfterTimebox()
                            }),
                        dismissText = CollectionManager.TR.studyingFinish(),
                        onDismissRequest = {
                            Timber.i("ReviewerFragment: Timebox 'Finish'")
                            dialog.dismiss()
                            finishScreen()
                        },
                    )
                }.apply {
                    setCancelable(false)
                    show()
                }
        }
    }

    private fun setupActions() {
        // Without the study bar there is no slot for a notice: show it as a snackbar instead.
        var lastSnackbarNotice: StudyBarNotice? = null
        var activeSnackbar: Snackbar? = null
        viewModel.studyBarNotices.current.collectInViewLifecycle { notice ->
            if (notice == null || binding.studyBar.isVisible) {
                activeSnackbar?.dismiss()
                activeSnackbar = null
                lastSnackbarNotice = null
                return@collectInViewLifecycle
            }
            if (notice === lastSnackbarNotice) return@collectInViewLifecycle
            lastSnackbarNotice = notice
            val snackbar =
                when (notice) {
                    is StudyBarNotice.Rated -> {
                        val rating =
                            getString(
                                when (notice.rating) {
                                    Rating.AGAIN -> CommonString.ease_button_again
                                    Rating.HARD -> CommonString.ease_button_hard
                                    Rating.GOOD -> CommonString.ease_button_good
                                    Rating.EASY, Rating.UNRECOGNIZED -> CommonString.ease_button_easy
                                },
                            )
                        val text = if (notice.interval.isNotEmpty()) "$rating · ${notice.interval}" else rating
                        showSnackbar(text, duration = StudyBarNotices.CHIP_VISIBLE.inWholeMilliseconds.toInt()) {
                            setAction(CollectionManager.TR.undoUndo()) { viewModel.onUndoChipClicked() }
                        }
                    }
                    is StudyBarNotice.Message -> {
                        val duration =
                            if (notice.isLeech) {
                                Snackbar.LENGTH_INDEFINITE
                            } else {
                                StudyBarNotices.MESSAGE_HOLD.inWholeMilliseconds.toInt()
                            }
                        showSnackbar(notice.text, duration = duration)
                    }
                }
            activeSnackbar = snackbar
            snackbar?.addCallback(
                object : Snackbar.Callback() {
                    override fun onShown(sb: Snackbar) {
                        if (activeSnackbar !== sb) sb.dismiss()
                    }
                },
            )
        }

        viewModel.editNoteTagsFlow.collectInViewLifecycle { noteId ->
            if (tagsDialogFactory.show(requireActivity(), noteIds = listOf(noteId))) {
                viewModel.editingNoteId = noteId
            }
        }

        viewModel.setDueDateFlow.collectInViewLifecycle { cardId ->
            SetDueDateDialog.show(requireActivity(), listOf(cardId))
        }

        viewModel.pageUpFlow.collectInViewLifecycle {
            webViewLayout.pageUp()
        }

        viewModel.pageDownFlow.collectInViewLifecycle {
            webViewLayout.pageDown()
        }

        viewModel.isMarkedFlow.collectInViewLifecycle { isMarked ->
            binding.markIcon.isVisible = isMarked
        }
        viewModel.flagFlow.collectInViewLifecycle { flag ->
            binding.flagIcon.setImageResource(flag.drawableRes)
            binding.flagIcon.isVisible = flag != Flag.NONE
        }
    }

    override fun onSelectedTags(
        selectedTags: List<String>,
        indeterminateTags: List<String>,
        stateFilter: CardStateFilter,
    ) = viewModel.onEditedTags(selectedTags)

    override fun onCreateWebViewClient(): CardViewerWebViewClient = ReviewerWebViewClient().also { reviewerWebViewClient = it }

    override fun onFullscreenVideoHidden() = applySystemBarVisibility()

    private inner class ReviewerWebViewClient : CardViewerWebViewClient() {
        // Capture the fresh WebView's scale before any pinch zoom; this includes screen density.
        private val initialScale: Float = if (!isRobolectric) webViewLayout.scale else 1F
        private var scale: Float = initialScale
        private var isScrolling: Boolean = false
        private var isScrollingJob: Job? = null
        private val gestureParser by lazy {
            GestureParser(
                scope = lifecycleScope,
                isDoubleTapEnabled = bindingMap.isBound(Gesture.DOUBLE_TAP),
            )
        }

        /** Resets pinch zoom, leaving the viewport untouched when already at the initial scale. */
        fun resetZoom() {
            val factor = initialScale / scale
            if (abs(factor - 1f) < 0.001f) return
            // zoomBy is asynchronous. Keep _showQuestion/_showAnswer queued until the renderer
            // has reset its visual viewport, otherwise zoom completion can undo answer anchoring.
            val pageScale = initialScale / resources.displayMetrics.density
            webViewLayout.evaluateJavascript("ankidroid.waitForZoomReset($pageScale);")
            webViewLayout.zoomBy(factor.coerceIn(0.01f, 100f))
        }

        init {
            webViewLayout.setOnScrollChangeListener { _, _, _, _, _ ->
                isScrolling = true
                isScrollingJob?.cancel()
                isScrollingJob =
                    lifecycleScope.launch {
                        delay(300.milliseconds)
                        isScrolling = false
                    }
            }
        }

        override fun handleUrl(
            webView: WebView,
            url: Uri,
        ): Boolean {
            return when (url.scheme) {
                "gesture" -> {
                    if (isScrolling) return true
                    gestureParser.parse(url, scale, webView) { gesture ->
                        if (gesture == null) return@parse
                        Timber.v("ReviewerFragment::onGesture %s", gesture)
                        // Stylus mode passes finger input through to the WebView. Whiteboard
                        // bindings still take priority while the whiteboard is visible.
                        if (whiteboardFragment?.takeIf { it.isVisible }?.onGesture(gesture) != true) {
                            bindingMap.onGesture(gesture)
                        }
                    }
                    true
                }
                "ankidroid" -> {
                    when (url.host) {
                        "show-answer" -> viewModel.onShowAnswer()
                    }
                    true
                }
                "signal" -> {
                    when (url.schemeSpecificPart) {
                        "relinquishFocus" -> focusNativeAnswerField()
                        "reload_card_html" -> viewLifecycleOwner.lifecycleScope.launch { viewModel.onCardTemplateReload() }
                        "show_answer" -> viewLifecycleOwner.lifecycleScope.launch { viewModel.onCardTemplateAction(null) }
                        "answer_ease1", "answer_ease2", "answer_ease3", "answer_ease4" -> {
                            val method = "answerEase${url.schemeSpecificPart.last()}"
                            val rating = AnkiDroidJsAPI.answerRating(method)
                            viewLifecycleOwner.lifecycleScope.launch { viewModel.onCardTemplateAction(rating) }
                        }
                        // signal:typefocus is a legacy no-op.
                    }
                    true
                }
                else -> super.handleUrl(webView, url)
            }
        }

        override fun onScaleChanged(
            view: WebView?,
            oldScale: Float,
            newScale: Float,
        ) {
            super.onScaleChanged(view, oldScale, newScale)
            scale = newScale
        }

        override fun onPageFinished(
            view: WebView?,
            url: String?,
        ) {
            super.onPageFinished(view, url)
            Prefs.cardZoom.let {
                if (it == 100) return@let
                val scale = it / 100.0
                val script = """document.body.style.zoom = `$scale`;"""
                view?.evaluateJavascript(script, null)
            }
        }
    }

    companion object {
        const val RESULT_DEFAULT = 50
        const val RESULT_NO_MORE_CARDS = 52
        const val ARG_STUDY_START = "study_start"
        private const val TYPE_ANSWER_FOLD_MILLIS = 90L

        fun getIntent(
            context: Context,
            start: StudyStart? = null,
        ): Intent {
            val arguments =
                start?.let {
                    Bundle().apply { putParcelable(ARG_STUDY_START, it) }
                }
            return CardViewerActivity.getIntent(context, ReviewerFragment::class, arguments)
        }
    }
}
