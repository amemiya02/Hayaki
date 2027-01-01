// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintJob
import android.print.PrintManager
import android.view.View
import android.webkit.WebView
import androidx.activity.OnBackPressedCallback
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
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
import com.ichi2.anki.preferences.ScreenTitleAction
import com.ichi2.anki.preferences.ScreenTitleBar
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.updateBottomNavOnScroll
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.SearchField
import com.ichi2.compose.ui.Segments
import com.ichi2.compose.ui.barOverContent
import com.ichi2.compose.ui.focusRing
import org.json.JSONObject
import timber.log.Timber
import com.ichi2.anki.common.android.R as CommonR

class Statistics :
    PageFragment(),
    ScrollsToTop {
    override val pagePath: String = "graphs"
    override val showBack get() = arguments?.getBoolean(ARG_HIDE_BACK_BUTTON) != true

    // The Statistics tab is already laid out above DeckPicker's bottom navigation.
    override val bottomInsetHandledByHost get() = !showBack

    override fun scrollToTop() = view != null && webViewLayout.scrollToTop()

    /** The Deck whose statistics are shown, or null for the whole collection */
    private var scope by mutableStateOf<String?>(null)

    /** The time range applied to the graphs */
    private var period by mutableStateOf(StatisticsPeriod.YEAR)

    /** The active user search query, or null when showing only [scope] */
    private var customSearch by mutableStateOf<String?>(null)

    /** Whether the top bar currently holds the search field */
    private var searching by mutableStateOf(false)

    /** Draft text while [searching] is open */
    private var searchDraft by mutableStateOf("")

    private val closeSearchOnBack =
        object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                closeSearch()
            }
        }

    @Composable
    override fun PageHeader() {
        val foundation = MaterialTheme.foundation
        Column(
            Modifier
                .background(foundation.colors.background)
                .barOverContent(isPageScrolled),
        ) {
            if (searching) {
                val focusRequester = remember { FocusRequester() }
                LaunchedEffect(Unit) { focusRequester.requestFocus() }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .padding(horizontal = foundation.spacing.screenMargin, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    SearchField(
                        query = searchDraft,
                        onQueryChange = { searchDraft = it },
                        prompt = TR.actionsSearch(),
                        modifier = Modifier.focusRequester(focusRequester),
                        onSearch = ::submitSearch,
                        onBack = ::closeSearch,
                    )
                }
            } else {
                ScreenTitleBar(
                    title = stringResource(R.string.statistics_screen_title),
                    onBack = backAction,
                    actions = {
                        ScreenTitleAction(
                            icon = CommonR.drawable.symbol_search,
                            label = TR.actionsSearch(),
                            onClick = ::openSearch,
                        )
                        ScreenTitleAction(
                            icon = R.drawable.symbol_file_export,
                            label = TR.statisticsSavePdf(),
                            onClick = ::exportWebViewContentAsPDF,
                        )
                    },
                )
            }
            StatisticsControlsRow(
                scope = scope,
                customSearch = customSearch,
                period = period,
                onChooseDeck = ::chooseDeck,
                onEditSearch = ::openSearch,
                onClearSearch = ::clearSearch,
                onSelectPeriod = ::onPeriodSelected,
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
        if (savedInstanceState != null) {
            scope = savedInstanceState.getString(STATE_DECK_NAME)
            customSearch = savedInstanceState.getString(STATE_SEARCH)
            period =
                StatisticsPeriod.entries.getOrElse(savedInstanceState.getInt(STATE_PERIOD, 0)) {
                    StatisticsPeriod.YEAR
                }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, closeSearchOnBack)
        super.onViewCreated(view, savedInstanceState)
        registerDeckSelectedHandler(action = ::onDeckSelected)
    }

    override fun onCreateWebViewClient(savedInstanceState: Bundle?) =
        super.onCreateWebViewClient(savedInstanceState).apply {
            onPageFinishedCallbacks.add { webView ->
                markAnswerButtons(webView)
                applyScope(redraw = false)
                if (period != StatisticsPeriod.YEAR) {
                    applyPeriod(period, webView)
                }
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
     * It is given the graphs of [scope] and [customSearch] instead.
     */
    override suspend fun handlePostRequest(
        uri: PostRequestUri,
        bytes: ByteArray,
    ): ByteArray {
        if (uri.backendMethodName != "graphs") return super.handlePostRequest(uri, bytes)
        val request = GraphsRequest.parseFrom(bytes)
        if (request.search != CURRENT_DECK_SEARCH) return super.handlePostRequest(uri, bytes)
        val effectiveSearch = effectiveSearchFor(scope, customSearch)
        val targetDays = if (period == StatisticsPeriod.ALL) 0 else request.days
        return super.handlePostRequest(
            uri,
            request
                .copy {
                    search = effectiveSearch
                    days = targetDays
                }.toByteArray(),
        )
    }

    override fun onPageScrolled(
        webView: View,
        scrollY: Int,
        oldScrollY: Int,
    ) {
        val dy = scrollY - oldScrollY
        // Hiding the bar makes the page taller, which pulls a scroll at the bottom back up.
        // That scroll comes from the resize, not the user: reacting to it would show the bar again.
        if (!webView.scrolledUpToBottom(dy)) updateBottomNavOnScroll(dy)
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

    private fun openSearch() {
        searchDraft = customSearch.orEmpty()
        searching = true
        closeSearchOnBack.isEnabled = true
    }

    private fun closeSearch() {
        searching = false
        closeSearchOnBack.isEnabled = false
    }

    private fun submitSearch() {
        val trimmed = searchDraft.trim()
        customSearch = trimmed.ifEmpty { null }
        closeSearch()
        applyScope(redraw = true)
    }

    private fun clearSearch() {
        customSearch = null
        searchDraft = ""
        applyScope(redraw = true)
    }

    private fun onPeriodSelected(selected: StatisticsPeriod) {
        if (period == selected) return
        period = selected
        applyPeriod(selected)
    }

    private fun applyPeriod(
        selected: StatisticsPeriod,
        webView: WebView? = null,
    ) {
        val script =
            """
            window.hayakiStatisticsPeriodIndex = ${selected.ordinal};
            (function applyPeriod(tries) {
                var radios = document.querySelectorAll('.range-box > div:not(:has(> #statisticsSearchText)) input[type="radio"]');
                var target = radios[window.hayakiStatisticsPeriodIndex];
                if (!target) {
                    if (tries > 0) setTimeout(applyPeriod, 50, tries - 1);
                    return;
                }
                if (!target.checked) {
                    target.checked = true;
                    target.dispatchEvent(new Event("change", { bubbles: true }));
                }
            })(100);
            """.trimIndent()
        if (webView != null) {
            webView.evaluateJavascript(script, null)
        } else {
            webViewLayout.evaluateJavascript(script)
        }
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
        outState.putString(STATE_SEARCH, customSearch)
        outState.putInt(STATE_PERIOD, period.ordinal)
    }

    /**
     * Shows the statistics of [scope] and [customSearch]. Doesn't change the backend's current Deck.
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
        val query = customSearch
        launchCatchingTask {
            val search = effectiveSearchFor(deck, query)
            // another Deck or search may have been chosen, or the screen left, in the meantime
            if (deck == scope && query == customSearch && view != null) showStatisticsOf(search, redraw)
        }
    }

    /** The search for [deck] and its subdecks, or for the whole collection if it is null */
    private suspend fun searchFor(deck: String?) = deck?.let { withCol { buildSearchString(listOf(deckSearchNode(it))) } }.orEmpty()

    private suspend fun effectiveSearchFor(
        deck: String?,
        query: String?,
    ): String {
        val trimmed = query?.trim().orEmpty()
        if (trimmed.isEmpty()) return searchFor(deck)
        val deckPart = searchFor(deck)
        return if (deckPart.isEmpty() || DECK_FILTER_PATTERN.containsMatchIn(trimmed)) {
            trimmed
        } else {
            "$deckPart $trimmed"
        }
    }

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
        private const val STATE_SEARCH = "key_search"
        private const val STATE_PERIOD = "key_period"

        /** The search the page opens with, set in Anki's `routes/graphs/+page.svelte` */
        private const val CURRENT_DECK_SEARCH = "deck:current"

        private val DECK_FILTER_PATTERN = Regex("""(?:^|\s)-?deck:""", RegexOption.IGNORE_CASE)
    }
}

internal enum class StatisticsPeriod {
    YEAR,
    ALL,
}

@Composable
private fun StatisticsControlsRow(
    scope: String?,
    customSearch: String?,
    period: StatisticsPeriod,
    onChooseDeck: () -> Unit,
    onEditSearch: () -> Unit,
    onClearSearch: () -> Unit,
    onSelectPeriod: (StatisticsPeriod) -> Unit,
) {
    val foundation = MaterialTheme.foundation
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = foundation.spacing.screenMargin),
        contentAlignment = Alignment.CenterStart,
    ) {
        val maxChipWidth = (maxWidth - 8.dp) / 2
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (customSearch != null) {
                StatisticsSearchChip(
                    query = customSearch,
                    onClick = onEditSearch,
                    onClear = onClearSearch,
                    modifier = Modifier.widthIn(max = maxChipWidth),
                )
            } else {
                StatisticsDeckChip(
                    deckName = scope,
                    onClick = onChooseDeck,
                    modifier = Modifier.widthIn(max = maxChipWidth),
                )
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Segments(
                    title = stringResource(R.string.statistics_period_title),
                    options = listOf(TR.statisticsRange1YearHistory(), TR.statisticsRangeAllHistory()),
                    selected = period.ordinal,
                    onSelect = { index -> onSelectPeriod(StatisticsPeriod.entries[index]) },
                    role = Role.Tab,
                )
            }
        }
    }
}

@Composable
private fun StatisticsDeckChip(
    deckName: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val shape = foundation.shapes.small
    val interactions = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val label =
        if (deckName == null) {
            with(context) { TR.sentenceCase.allDecks }
        } else {
            Decks.path(deckName).joinToString(" › ")
        }
    Box(
        modifier
            .heightIn(min = foundation.spacing.touchTarget)
            .clickable(interactions, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .clip(shape)
                .background(scheme.secondaryContainer)
                .indication(interactions, ripple())
                .focusRing(interactions, shape)
                .padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = foundation.type.button,
                color = scheme.onSecondaryContainer,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.MiddleEllipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                painterResource(R.drawable.symbol_arrow_drop_down),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = scheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun StatisticsSearchChip(
    query: String,
    onClick: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val shape = foundation.shapes.small
    val interactions = remember { MutableInteractionSource() }
    val clearInteractions = remember { MutableInteractionSource() }
    Box(
        modifier.heightIn(min = foundation.spacing.touchTarget),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .clip(shape)
                .background(scheme.secondaryContainer)
                .focusRing(interactions, shape),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .weight(1f, fill = false)
                    .heightIn(min = 40.dp)
                    .clickable(interactions, ripple(), role = Role.Button, onClick = onClick)
                    .padding(start = 12.dp, end = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = stringResource(R.string.statistics_search_chip, query),
                    style = foundation.type.button,
                    color = scheme.onSecondaryContainer,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
            Box(
                Modifier
                    .size(40.dp)
                    .clickable(clearInteractions, ripple(), role = Role.Button, onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(CommonR.drawable.symbol_close),
                    contentDescription = stringResource(CommonR.string.search_field_clear),
                    modifier = Modifier.size(18.dp),
                    tint = scheme.onSecondaryContainer,
                )
            }
        }
    }
}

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
