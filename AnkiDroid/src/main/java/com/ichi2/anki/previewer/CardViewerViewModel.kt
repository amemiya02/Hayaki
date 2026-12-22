// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.previewer

import androidx.annotation.VisibleForTesting
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.OnErrorListener
import com.ichi2.anki.cardviewer.CardMediaPlayer
import com.ichi2.anki.cardviewer.MediaErrorHandler
import com.ichi2.anki.launchCatchingIO
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.libanki.TtsPlayer
import com.ichi2.anki.multimedia.getAvTag
import com.ichi2.anki.multimedia.replaceAvRefsWithPlayButtons
import com.ichi2.anki.pages.PostRequestHandler
import com.ichi2.anki.pages.PostRequestUri
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.themes.Themes
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import timber.log.Timber

abstract class CardViewerViewModel(
    val savedStateHandle: SavedStateHandle,
) : ViewModel(),
    OnErrorListener,
    PostRequestHandler {
    override val onError = MutableSharedFlow<String>()
    val onMediaError = MutableSharedFlow<String>()
    val onTtsError = MutableSharedFlow<TtsPlayer.TtsError>()
    val mediaErrorHandler =
        MediaErrorHandler(
            onMediaError = { viewModelScope.launch { onMediaError.emit(it) } },
            onTtsError = { viewModelScope.launch { onTtsError.emit(it) } },
        )

    val eval = MutableSharedFlow<String>()

    val showingAnswer = savedStateHandle.getMutableStateFlow(KEY_SHOWING_ANSWER, false)

    /**
     * Whether a page has shown the current Card. A page created after that shows the same side of it
     * again, whether the view was only covered by another screen or the whole process was recreated.
     */
    var hasShownCard: Boolean
        get() = savedStateHandle[KEY_HAS_SHOWN_CARD] ?: false
        set(value) {
            savedStateHandle[KEY_HAS_SHOWN_CARD] = value
        }

    /** Whether the page of the current view has loaded. What a page is sent before that is lost. */
    @Volatile
    var isPageLoaded = false

    /** Whether there is a page to show a Card: not while another screen covers this one, nor while it loads */
    protected val hasPage get() = isPageLoaded && eval.subscriptionCount.value > 0

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    val cardMediaPlayer =
        CardMediaPlayer(
            javascriptEvaluator = { launchCatchingIO { eval.emit(it) } },
            mediaErrorListener = mediaErrorHandler,
        ).also {
            addCloseable(it)
        }
    abstract var currentCard: Deferred<Card>

    /* *********************************************************************************************
     ************************ Public methods: meant to be used by the View **************************
     ********************************************************************************************* */

    /**
     * Call this after the webView has finished loading the page
     *
     * @param isAfterRecreation whether an earlier page, now destroyed, has shown the current Card. See [hasShownCard]
     */
    abstract fun onPageFinished(isAfterRecreation: Boolean)

    fun setSoundPlayerEnabled(isEnabled: Boolean) {
        viewModelScope.launch {
            cardMediaPlayer.setEnabled(isEnabled)
        }
    }

    fun playSoundFromUrl(url: String) {
        launchCatchingIO {
            getAvTag(currentCard.await(), url)?.let {
                cardMediaPlayer.playOne(it)
            }
        }
    }

    fun onVideoFinished() = cardMediaPlayer.onVideoFinished()

    // A coroutine in the cardMediaPlayer waits for the video to complete
    // This cancels it
    fun onVideoPaused() = cardMediaPlayer.onVideoPaused()

    /* *********************************************************************************************
     *************************************** Internal methods ***************************************
     ********************************************************************************************* */

    protected abstract suspend fun typeAnsFilter(text: String): String

    protected suspend fun bodyClass(): String =
        buildString {
            append(bodyClassForCardOrd(currentCard.await().ord))
            if (Prefs.centerVertically) append(" vertically_centered")
            // Older shared Card Templates use this AnkiDroid-specific Dark selector.
            if (Themes.currentTheme == NightTheme.DARK) append(" ankidroid_dark_mode")
        }

    /** From the [desktop code](https://github.com/ankitects/anki/blob/1ff55475b93ac43748d513794bcaabd5d7df6d9d/qt/aqt/reviewer.py#L358) */
    private suspend fun mungeQA(text: String) = typeAnsFilter(prepareCardTextForDisplay(text))

    @VisibleForTesting
    suspend fun prepareCardTextForDisplay(text: String): String = replaceAvRefsWithPlayButtons(text, currentCard.await())

    protected open suspend fun showQuestion() {
        Timber.v("showQuestion")
        showingAnswer.emit(false)
        mediaErrorHandler.onCardSideChange()

        val card = currentCard.await()
        val (questionData, answer) = withCol { card.question(this) to media.escapeMediaFilenames(card.answer(this)) }
        val question = mungeQA(questionData)

        eval.emit("_showQuestion(${Json.encodeToString(question)}, ${Json.encodeToString(answer)}, '${bodyClass()}');")
    }

    /**
     * Parses the card answer and sends a [eval] request to load it into the `qa` HTML div
     *
     * * [Anki reference](https://github.com/ankitects/anki/blob/c985acb9fe36d3651eb83cf4cfe44d046ec7458f/qt/aqt/reviewer.py#L460)
     * * [Typescript reference](https://github.com/ankitects/anki/blob/c985acb9fe36d3651eb83cf4cfe44d046ec7458f/ts/reviewer/index.ts#L193)
     *
     * @see [stdHtml]
     */
    protected open suspend fun showAnswer() {
        Timber.v("showAnswer()")
        showingAnswer.emit(true)
        mediaErrorHandler.onCardSideChange()

        val card = currentCard.await()
        val answerData = withCol { card.answer(this) }
        val answer = mungeQA(answerData)

        eval.emit("_showAnswer(${Json.encodeToString(answer)}, '${bodyClass()}');")
    }

    override suspend fun handlePostRequest(
        uri: PostRequestUri,
        bytes: ByteArray,
    ): ByteArray =
        when (uri.backendMethodName) {
            null -> throw IllegalArgumentException("Unhandled POST request: $uri")
            "i18nResources" -> withCol { i18nResourcesRaw(bytes) }
            else -> throw IllegalArgumentException("Unhandled Anki request: $uri")
        }

    companion object {
        private const val KEY_SHOWING_ANSWER = "showingAnswer"
        private const val KEY_HAS_SHOWN_CARD = "hasShownCard"
    }
}
