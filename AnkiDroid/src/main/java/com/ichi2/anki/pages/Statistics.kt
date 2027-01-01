// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintJob
import android.print.PrintManager
import android.view.View
import android.webkit.WebView
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat.getSystemService
import anki.stats.GraphsRequest
import anki.stats.copy
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.ScrollsToTop
import com.ichi2.anki.browser.search.deckSearchNode
import com.ichi2.anki.common.ALL_DECKS_ID
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.common.time.getTimestamp
import com.ichi2.anki.dialogs.registerDeckSelectedHandler
import com.ichi2.anki.dialogs.startDeckSelection
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.libanki.Decks
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.anki.preferences.ScreenTitleBar
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.ui.windows.reviewer.DeckPath
import com.ichi2.anki.updateBottomNavOnScroll
import com.ichi2.compose.theme.foundation
import org.json.JSONObject
import timber.log.Timber

class Statistics :
    PageFragment(),
    ScrollsToTop {
    override val pagePath: String = "graphs"
    override val scrollToolbar = true
    override val showBack get() = arguments?.getBoolean(ARG_HIDE_BACK_BUTTON) != true

    // The Statistics tab is already laid out above DeckPicker's bottom navigation.
    override val bottomInsetHandledByHost get() = !showBack

    override fun scrollToTop() = view != null && webViewLayout.scrollToTop()

    /** The Deck whose statistics are shown, or null for the whole collection */
    private var scope by mutableStateOf<String?>(null)

    @Composable
    override fun PageHeader() {
        val foundation = MaterialTheme.foundation
        Column(Modifier.background(foundation.colors.background)) {
            ScreenTitleBar(TR.statisticsTitle(), onBack = backAction) {
                IconButton(onClick = ::exportWebViewContentAsPDF) {
                    Icon(
                        painterResource(R.drawable.symbol_file_export),
                        contentDescription = TR.statisticsSavePdf(),
                        tint = foundation.colors.onBackgroundMuted,
                    )
                }
            }
            AssistChip(
                onClick = ::chooseDeck,
                label = {
                    val deck = scope
                    if (deck == null) {
                        Text(TR.sentenceCase.allDecks, style = foundation.type.button)
                    } else {
                        DeckPath(Decks.path(deck), maxLines = CHIP_LINES)
                    }
                },
                trailingIcon = {
                    Icon(painterResource(R.drawable.symbol_arrow_drop_down), contentDescription = null, Modifier.size(18.dp))
                },
                colors =
                    AssistChipDefaults.assistChipColors(
                        labelColor = foundation.colors.onBackground,
                        trailingIconContentColor = foundation.colors.onBackgroundMuted,
                    ),
                border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = foundation.colors.outline),
                modifier = Modifier.padding(horizontal = foundation.spacing.screenMargin),
            )
        }
    }

    /** The PrintJob launched by this Fragment */
    // After killing the app, printManager.printJobs can still list active jobs
    private var pendingPrintJob: PrintJob? = null

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        if (savedInstanceState != null) scope = savedInstanceState.getString(STATE_DECK_NAME)
        super.onViewCreated(view, savedInstanceState)
        registerDeckSelectedHandler(action = ::onDeckSelected)
    }

    override fun onCreateWebViewClient(savedInstanceState: Bundle?) =
        super.onCreateWebViewClient(savedInstanceState).apply {
            onPageFinishedCallbacks.add { webView ->
                markAnswerButtons(webView)
                applyScope(redraw = false)
            }
        }

    /**
     * Marks the graph of the Rating buttons for the stylesheet, which draws it in the colours of the
     * Ratings. Only its title tells it from the page's other graphs, and the page adds the graphs some
     * time after it has loaded. Without the mark it keeps Anki's colours.
     */
    private fun markAnswerButtons(webView: WebView) =
        webView.evaluateJavascript(
            """
            (function (title) {
                const observer = new MutationObserver(mark);
                function mark() {
                    const headings = [...document.querySelectorAll(".graphs-container h1")];
                    const heading = headings.find((h1) => h1.textContent.trim() === title);
                    if (!heading) return;
                    heading.closest(".container").dataset.hayakiGraph = "answer-buttons";
                    observer.disconnect();
                }
                observer.observe(document.body, { childList: true, subtree: true });
                mark();
            })(${JSONObject.quote(TR.statisticsAnswerButtonsTitle())});
            """.trimIndent(),
            null,
        )

    /**
     * The page opens on the current Deck, and names it again when only the time range is changed.
     * It is given the graphs of [scope] instead.
     */
    override suspend fun handlePostRequest(
        uri: PostRequestUri,
        bytes: ByteArray,
    ): ByteArray {
        if (uri.backendMethodName != "graphs") return super.handlePostRequest(uri, bytes)
        val request = GraphsRequest.parseFrom(bytes)
        if (request.search != CURRENT_DECK_SEARCH) return super.handlePostRequest(uri, bytes)
        val scopeSearch = searchFor(scope)
        return super.handlePostRequest(uri, request.copy { search = scopeSearch }.toByteArray())
    }

    override fun onWebViewCreated() {
        // Also called when the WebView is recreated after a renderer crash, so the listener is re-attached.
        webViewLayout.setOnScrollChangeListener { webView, _, scrollY, _, oldScrollY ->
            val dy = scrollY - oldScrollY
            // Hiding the bar makes the page taller, which pulls a scroll at the bottom back up.
            // That scroll comes from the resize, not the user: reacting to it would show the bar again.
            if (!webView.scrolledUpToBottom(dy)) updateBottomNavOnScroll(dy)
        }
    }

    /** Prepares and initiates a printing task for the content(stats) displayed in the WebView.
     * It uses the Android PrintManager service to create a print job, based on the content of the WebView.
     * The resulting output is a PDF document. **/
    private fun exportWebViewContentAsPDF() {
        if (pendingPrintJob?.isActive == true) {
            Timber.w("Duplicate print attempted - skipping")
            showSnackbar(CommonString.already_in_progress)
            return
        }
        Timber.i("Saving Stats to PDF")
        val printManager = getSystemService(requireContext(), PrintManager::class.java) ?: return
        val currentDateTime = getTimestamp(TimeManager.time)
        val jobName = "${getString(R.string.app_name)}-stats-$currentDateTime"
        val printAdapter =
            webViewLayout.createPrintDocumentAdapter(jobName) ?: run {
                Timber.w("Skipping stats PDF export; WebView is destroyed")
                return
            }
        pendingPrintJob =
            printManager.print(
                jobName,
                printAdapter,
                PrintAttributes.Builder().build(),
            )
    }

    private fun chooseDeck() {
        launchCatchingTask {
            val current = scope?.let { name -> withCol { decks.idForName(name) } } ?: ALL_DECKS_ID
            startDeckSelection(allowAll = true, allowFiltered = false, skipEmptyDefault = true, selectedDeckId = current)
        }
    }

    private fun onDeckSelected(deck: SelectableDeck?) {
        scope =
            when (deck) {
                null -> return
                is SelectableDeck.AllDecks -> null
                is SelectableDeck.Deck -> deck.name
            }
        applyScope(redraw = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_DECK_NAME, scope)
    }

    /**
     * Shows the statistics of [scope]. Doesn't change the backend's current Deck.
     *
     * The page offers no call for this (issue #3394 in the Anki repository), so its search box is
     * filled in instead: a search for the Deck, or an empty one for the whole collection. The page
     * draws the box some time after it has loaded, hence the retries.
     *
     * @param redraw whether the page has to ask for the graphs again. When it opens it is only told
     * what it shows, as [handlePostRequest] answers its first request with the graphs of [scope].
     */
    private fun applyScope(redraw: Boolean) {
        val deck = scope
        launchCatchingTask {
            val search = searchFor(deck)
            // another Deck may have been chosen, or the screen left, in the meantime
            if (deck == scope && view != null) showStatisticsOf(search, redraw)
        }
    }

    /** The search for [deck] and its subdecks, or for the whole collection if it is null */
    private suspend fun searchFor(deck: String?) = deck?.let { withCol { buildSearchString(listOf(deckSearchNode(it))) } }.orEmpty()

    private fun showStatisticsOf(
        search: String,
        redraw: Boolean,
    ) {
        webViewLayout.evaluateJavascript(
            """
            window.hayakiStatisticsSearch = ${JSONObject.quote(search)};
            (function apply(tries) {
                var textBox = document.getElementById("statisticsSearchText");
                if (!textBox) {
                    if (tries > 0) setTimeout(apply, 50, tries - 1);
                    return;
                }
                textBox.dispatchEvent(new Event("focus"));
                textBox.value = window.hayakiStatisticsSearch;
                textBox.dispatchEvent(new Event("input", { bubbles: true }));
                ${if (redraw) """textBox.dispatchEvent(new Event("change"));""" else ""}
            })(100);
            """.trimIndent(),
            null,
        )
    }

    companion object {
        const val ARG_HIDE_BACK_BUTTON = "hideBackButton"
        private const val STATE_DECK_NAME = "key_deck_name"

        /** The search the page opens with, set in Anki's `routes/graphs/+page.svelte` */
        private const val CURRENT_DECK_SEARCH = "deck:current"
    }
}

/** A Deck's path in the chip wraps once between its levels, then gives way to its last level */
private const val CHIP_LINES = 2

private val PrintJob.isActive: Boolean
    get() = !isCompleted && !isFailed && !isCancelled

/**
 * Whether scrolling up by [dy] left this view at the bottom of its scrollable content.
 *
 * Scrolling up moves away from the bottom, so this only happens when the view grew and scrolled
 * itself back into range.
 */
@VisibleForTesting
internal fun View.scrolledUpToBottom(dy: Int) = dy < 0 && canScrollVertically(-1) && !canScrollVertically(1)
