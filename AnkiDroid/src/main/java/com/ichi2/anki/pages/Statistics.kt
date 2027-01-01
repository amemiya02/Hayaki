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
import androidx.compose.foundation.layout.width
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
import anki.i18n.GeneratedTranslations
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

    /** Last effective search string applied to the active WebView, to avoid no-op reloads */
    private var lastAppliedSearch: String? = null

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

    @Composable
    override fun LoadingPlaceholder() {
        PagePlaceholderCards(cardHeights = listOf(200.dp, 200.dp, 200.dp))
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

    override fun onCreateWebViewClient(savedInstanceState: Bundle?): PageWebViewClient {
        lastAppliedSearch = null
        return super.onCreateWebViewClient(savedInstanceState).apply {
            onPageFinishedCallbacks.add { webView ->
                markGraphs(webView)
                applyScope(redraw = false)
                if (period != StatisticsPeriod.YEAR) {
                    applyPeriod(period, webView)
                }
            }
        }
    }

    /**
     * Marks every Statistics card with `data-hayaki-graph` by its translated title so the
     * stylesheet can apply Hayaki's chart colour language, keeps SVG axis labels scaled to
     * `12dp * --hayaki-text-scale`, marks Future Due backlog bars, clamps non-zero bars to at least
     * 2px, and hides colliding x-axis ticks. Cards without a match keep Anki's colours.
     */
    private fun markGraphs(webView: WebView) {
        webView.evaluateJavascript(buildMarkGraphsScript(TR), null)
    }

    /**
     * The page opens on the current Deck, and names it again when only the time range is changed.
     * It is given the graphs of [scope] and [customSearch] instead.
     */
    override suspend fun handlePostRequest(
        uri: PostRequestUri,
        bytes: ByteArray,
    ): ByteArray {
        if (uri.backendMethodName != "graphs") return super.handlePostRequest(uri, bytes)
        return try {
            val request = GraphsRequest.parseFrom(bytes)
            if (request.search != CURRENT_DECK_SEARCH) {
                super.handlePostRequest(uri, bytes)
            } else {
                val effectiveSearch = effectiveSearchFor(scope, customSearch)
                val targetDays = if (period == StatisticsPeriod.ALL) 0 else request.days
                super.handlePostRequest(
                    uri,
                    request
                        .copy {
                            search = effectiveSearch
                            days = targetDays
                        }.toByteArray(),
                )
            }
        } finally {
            view?.post { setChartsReloading(false) }
        }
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
        val nextSearch = searchDraft.trim().ifEmpty { null }
        closeSearch()
        if (nextSearch == customSearch) return
        customSearch = nextSearch
        applyScope(redraw = true)
    }

    private fun clearSearch() {
        if (customSearch == null) return
        customSearch = null
        searchDraft = ""
        applyScope(redraw = true)
    }

    private fun onPeriodSelected(selected: StatisticsPeriod) {
        if (period == selected) return
        period = selected
        setChartsReloading(true)
        applyPeriod(selected)
    }

    private fun setChartsReloading(reloading: Boolean) {
        if (view == null) return
        webViewLayout.evaluateJavascript(buildChartsReloadingScript(reloading))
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
        val nextScope =
            when (deck) {
                null -> return
                is SelectableDeck.AllDecks -> null
                is SelectableDeck.Deck -> deck.name
            }
        if (nextScope == scope) return
        scope = nextScope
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
            if (deck != scope || query != customSearch || view == null) return@launchCatchingTask
            val changed = search != lastAppliedSearch
            lastAppliedSearch = search
            val shouldRedraw = redraw && changed
            if (shouldRedraw) setChartsReloading(true)
            showStatisticsOf(search, shouldRedraw)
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
        private val REVIEW_COUNT_PLACEHOLDER_PATTERN = Regex("""987[\s.,\u00a0\u202f]?654""")

        @VisibleForTesting
        internal fun formatReviewCountTemplates(tr: GeneratedTranslations = TR): Pair<String, String> {
            val one = tr.statisticsReviews(1).replaceFirst("1", "{n}")
            val many = tr.statisticsReviews(987654).replace(REVIEW_COUNT_PLACEHOLDER_PATTERN, "{n}")
            return one to many
        }

        @VisibleForTesting
        internal fun buildChartsReloadingScript(reloading: Boolean): String =
            if (reloading) {
                """
                (function () {
                    const container = document.querySelector(".graphs-container");
                    if (!container) return;
                    container.querySelectorAll(".graph svg").forEach((svg) => {
                        const h = svg.getBoundingClientRect().height;
                        if (h > 0) svg.style.minHeight = Math.round(h) + "px";
                    });
                    container.dataset.hayakiReloading = "true";
                })();
                """.trimIndent()
            } else {
                """
                (function () {
                    const container = document.querySelector(".graphs-container");
                    if (!container) return;
                    delete container.dataset.hayakiReloading;
                    container.querySelectorAll(".graph svg").forEach((svg) => {
                        svg.style.minHeight = "";
                    });
                })();
                """.trimIndent()
            }

        @VisibleForTesting
        internal fun buildMarkGraphsScript(tr: GeneratedTranslations = TR): String {
            val titlesJson = JSONObject(graphTitleMap(tr)).toString()
            val (reviewCountOneTemplate, reviewCountManyTemplate) = formatReviewCountTemplates(tr)
            return """
                (function (titles, reviewCountOneTemplate, reviewCountManyTemplate) {
                    const totalExpected = Object.keys(titles).length;
                    const found = new Set();
                    let disconnected = false;
                    const observer = new MutationObserver(run);

                    function parseTranslateX(el) {
                        const m = /translate\(\s*([+-]?[\d.]+)/.exec(el.getAttribute("transform") || "");
                        return m ? parseFloat(m[1]) : NaN;
                    }

                    function markFutureDueBacklog(card) {
                        const svg = card.querySelector("svg");
                        if (!svg) return;
                        const bars = svg.querySelectorAll(".bars rect");
                        let hasDatumX0 = false;
                        for (const rect of bars) {
                            const d = rect.__data__;
                            if (d && typeof d.x0 === "number") {
                                hasDatumX0 = true;
                                if (d.x0 < 0) rect.dataset.hayakiBacklog = "true";
                                else delete rect.dataset.hayakiBacklog;
                            }
                        }
                        if (hasDatumX0) return;
                        const ticks = [...svg.querySelectorAll(".x-ticks .tick")].map((t) => {
                            const raw = (t.textContent || "").replace(/\u2212/g, "-").replace(/[^\d.-]/g, "");
                            return { val: parseFloat(raw), x: parseTranslateX(t) };
                        }).filter((t) => Number.isFinite(t.val) && Number.isFinite(t.x));
                        let zeroX = null;
                        const zeroTick = ticks.find((t) => t.val === 0);
                        if (zeroTick) {
                            zeroX = zeroTick.x;
                        } else if (ticks.length >= 2 && ticks.some((t) => t.val < 0)) {
                            const a = ticks[0];
                            const b = ticks[ticks.length - 1];
                            if (b.val !== a.val) zeroX = a.x - (a.val * (b.x - a.x)) / (b.val - a.val);
                        }
                        for (const rect of bars) {
                            if (zeroX === null) {
                                delete rect.dataset.hayakiBacklog;
                                continue;
                            }
                            const x = parseFloat(rect.getAttribute("x") || "0");
                            const w = parseFloat(rect.getAttribute("width") || "0");
                            if (x + w * 0.5 < zeroX - 0.5) {
                                rect.dataset.hayakiBacklog = "true";
                            } else {
                                delete rect.dataset.hayakiBacklog;
                            }
                        }
                    }

                    function enhanceCalendar(card) {
                        const svg = card.querySelector("svg");
                        if (!svg) return;
                        const daysGroup = svg.querySelector("g.days");
                        const rects = daysGroup ? [...daysGroup.querySelectorAll("rect")] : [];
                        if (!rects.length) return;

                        let wrap = card.querySelector(".hayaki-cal-wrap");
                        let weekdaysCol;
                        let scrollBox;
                        if (!wrap) {
                            wrap = document.createElement("div");
                            wrap.className = "hayaki-cal-wrap";
                            weekdaysCol = document.createElement("div");
                            weekdaysCol.className = "hayaki-cal-weekdays";
                            scrollBox = document.createElement("div");
                            scrollBox.className = "hayaki-cal-scroll";
                            svg.parentNode.insertBefore(wrap, svg);
                            wrap.appendChild(weekdaysCol);
                            wrap.appendChild(scrollBox);
                            scrollBox.appendChild(svg);
                        } else {
                            weekdaysCol = wrap.querySelector(".hayaki-cal-weekdays");
                            scrollBox = wrap.querySelector(".hayaki-cal-scroll");
                        }

                        const weekdayTexts = [...svg.querySelectorAll("g.weekdays text")];
                        if (weekdayTexts.length) {
                            weekdaysCol.innerHTML = "";
                            weekdayTexts.forEach((wt) => {
                                const label = document.createElement("div");
                                label.className = "hayaki-cal-weekday";
                                label.textContent = wt.textContent || "";
                                label.addEventListener("click", () => {
                                    wt.dispatchEvent(new MouseEvent("click", { bubbles: true }));
                                });
                                weekdaysCol.appendChild(label);
                            });
                        }

                        const now = new Date();
                        const todayY = now.getFullYear();
                        const todayM = now.getMonth();
                        const todayD = now.getDate();
                        const cellW = 12;
                        const cellH = 14;
                        const gap = 2;
                        const stepX = cellW + gap;
                        const stepY = cellH + gap;
                        const topPad = 22;

                        let maxCount = 0;
                        let maxWeek = 0;
                        let minWeek = Infinity;
                        for (const r of rects) {
                            const d = r.__data__;
                            if (!d) continue;
                            if (d.count > maxCount) maxCount = d.count;
                            if (d.weekNumber > maxWeek) maxWeek = d.weekNumber;
                            if (d.weekNumber < minWeek) minWeek = d.weekNumber;
                        }
                        if (!Number.isFinite(minWeek)) minWeek = 0;
                        const colCount = Math.max(1, maxWeek - minWeek + 1);
                        const totalW = colCount * stepX + 4;
                        const totalH = topPad + 7 * stepY + 4;

                        svg.setAttribute("viewBox", "0 0 " + totalW + " " + totalH);
                        svg.setAttribute("width", String(totalW));
                        svg.setAttribute("height", String(totalH));
                        svg.style.width = totalW + "px";
                        svg.style.height = totalH + "px";

                        const monthPositions = new Map();
                        const locale = document.documentElement.lang || undefined;
                        const monthFmt = new Intl.DateTimeFormat(locale, { month: "short" });
                        const dayFmt = new Intl.DateTimeFormat(locale, { month: "short", day: "numeric" });
                        let todayX = null;

                        for (const r of rects) {
                            const d = r.__data__;
                            if (!d) continue;
                            const col = d.weekNumber - minWeek;
                            const x = col * stepX + 2;
                            const y = topPad + d.weekDay * stepY;
                            r.setAttribute("x", String(x));
                            r.setAttribute("y", String(y));
                            r.setAttribute("width", String(cellW));
                            r.setAttribute("height", String(cellH));
                            r.setAttribute("rx", "2");
                            r.setAttribute("ry", "2");

                            let level = 0;
                            if (d.count > 0 && maxCount > 0) {
                                const ratio = d.count / maxCount;
                                level = ratio <= 0.2 ? 1 : ratio <= 0.4 ? 2 : ratio <= 0.6 ? 3 : ratio <= 0.8 ? 4 : 5;
                            }
                            r.dataset.hayakiLevel = String(level);

                            if (d.date instanceof Date) {
                                const mKey = d.date.getFullYear() + "-" + d.date.getMonth();
                                if (!monthPositions.has(mKey)) {
                                    monthPositions.set(mKey, { x, label: monthFmt.format(d.date) });
                                }
                                if (d.date.getFullYear() === todayY && d.date.getMonth() === todayM && d.date.getDate() === todayD) {
                                    r.dataset.hayakiToday = "true";
                                    todayX = x;
                                } else {
                                    delete r.dataset.hayakiToday;
                                }
                                const tpl = d.count === 1 ? reviewCountOneTemplate : reviewCountManyTemplate;
                                const countText = tpl.replace("{n}", String(d.count));
                                r.dataset.hayakiDayTip = dayFmt.format(d.date) + " · " + countText;
                            }
                        }

                        let monthsGroup = svg.querySelector("g.hayaki-cal-months");
                        if (!monthsGroup) {
                            monthsGroup = document.createElementNS("http://www.w3.org/2000/svg", "g");
                            monthsGroup.setAttribute("class", "hayaki-cal-months");
                            svg.insertBefore(monthsGroup, daysGroup);
                        }
                        monthsGroup.innerHTML = "";
                        let lastLabelX = -100;
                        for (const { x, label } of monthPositions.values()) {
                            if (x - lastLabelX < 28) continue;
                            const text = document.createElementNS("http://www.w3.org/2000/svg", "text");
                            text.setAttribute("x", String(x));
                            text.setAttribute("y", "14");
                            text.textContent = label;
                            monthsGroup.appendChild(text);
                            lastLabelX = x;
                        }

                        const yearSpan = card.querySelector(".graph > div:has(> span > button) > span:not(:has(> button))");
                        const yearKey = (yearSpan && yearSpan.textContent ? yearSpan.textContent.trim() : "") + ":" + colCount;
                        if (card.dataset.hayakiCalYear !== yearKey) {
                            card.dataset.hayakiCalYear = yearKey;
                            requestAnimationFrame(() => {
                                const maxScroll = Math.max(0, scrollBox.scrollWidth - scrollBox.clientWidth);
                                const rawScroll =
                                    todayX !== null
                                        ? Math.min(maxScroll, Math.max(0, todayX - scrollBox.clientWidth + stepX * 4))
                                        : maxScroll;
                                const isRtl = getComputedStyle(scrollBox).direction === "rtl";
                                scrollBox.scrollLeft = isRtl ? -(maxScroll - rawScroll) : rawScroll;
                            });
                        }
                    }

                    function updateSvgMetrics(svg) {
                        const vb = svg.viewBox && svg.viewBox.baseVal;
                        const rect = svg.getBoundingClientRect();
                        if (vb && vb.width > 0 && rect.width > 0) {
                            svg.style.setProperty("--hayaki-svg-scale", (vb.width / rect.width).toFixed(3));
                        }
                        const bars = svg.querySelectorAll(":is(.bars, .bars0, .bars1, .bars2, .bars3, .bars4) rect");
                        for (const bar of bars) {
                            const h = parseFloat(bar.getAttribute("height") || "0");
                            if (h > 0 && h < 2) {
                                const y = parseFloat(bar.getAttribute("y") || "0");
                                bar.setAttribute("y", String(y - (2 - h)));
                                bar.setAttribute("height", "2");
                            }
                        }
                        const xTicks = [...svg.querySelectorAll(".x-ticks .tick")];
                        let lastRight = -Infinity;
                        for (const tick of xTicks) {
                            tick.style.display = "";
                            const box = tick.getBoundingClientRect();
                            if (box.width === 0) continue;
                            if (box.left < lastRight + 4) {
                                tick.style.display = "none";
                            } else {
                                lastRight = box.right;
                            }
                        }
                    }

                    function enhanceToday(card) {
                        const lines = [...card.querySelectorAll(".legend > div")];
                        for (let i = 1; i < lines.length; i++) {
                            const line = lines[i];
                            let src = line.querySelector(":scope > .hayaki-today-src");
                            let out = line.querySelector(":scope > .hayaki-today-out");
                            if (!src) {
                                src = document.createElement("span");
                                src.className = "hayaki-today-src";
                                src.hidden = true;
                                while (line.firstChild) {
                                    src.appendChild(line.firstChild);
                                }
                                out = document.createElement("span");
                                out.className = "hayaki-today-out";
                                line.appendChild(src);
                                line.appendChild(out);
                            } else if (!out) {
                                out = document.createElement("span");
                                out.className = "hayaki-today-out";
                                line.appendChild(out);
                            }
                            const raw = src.textContent || "";
                            if (line.dataset.hayakiFormatted === raw) continue;
                            line.dataset.hayakiFormatted = raw;
                            out.textContent = "";
                            const parts = raw.split(/(\d+(?:[.,/]\d+)*%?)/g);
                            for (const part of parts) {
                                if (!part) continue;
                                if (/^\d+(?:[.,/]\d+)*%?$/.test(part)) {
                                    const span = document.createElement("span");
                                    span.className = "hayaki-figure";
                                    span.textContent = part;
                                    out.appendChild(span);
                                } else {
                                    out.appendChild(document.createTextNode(part));
                                }
                            }
                        }
                    }

                    function watchCard(card, name) {
                        if (card.dataset.hayakiWatched) return;
                        card.dataset.hayakiWatched = "1";
                        let updating = false;
                        const opts =
                            name === "today"
                                ? { childList: true, subtree: true, characterData: true }
                                : { childList: true, subtree: true, attributes: true, attributeFilter: ["height", "x", "transform"] };
                        const cardObserver = new MutationObserver(refresh);
                        function refresh() {
                            if (updating) return;
                            updating = true;
                            cardObserver.disconnect();
                            try {
                                const svg = card.querySelector("svg");
                                if (name === "today") {
                                    enhanceToday(card);
                                } else if (name === "calendar") {
                                    enhanceCalendar(card);
                                } else if (svg) {
                                    updateSvgMetrics(svg);
                                }
                                if (name === "future-due") markFutureDueBacklog(card);
                            } finally {
                                cardObserver.takeRecords();
                                updating = false;
                                cardObserver.observe(card, opts);
                            }
                        }
                        refresh();
                    }

                    function run() {
                        observer.disconnect();
                        try {
                            const headings = document.querySelectorAll(".graphs-container h1");
                            for (const h1 of headings) {
                                const name = titles[h1.textContent.trim()];
                                if (!name) continue;
                                const card = h1.closest(".container");
                                if (!card) continue;
                                card.dataset.hayakiGraph = name;
                                found.add(name);
                                watchCard(card, name);
                            }
                            if (!disconnected && found.size >= totalExpected) {
                                disconnected = true;
                            }
                        } finally {
                            observer.takeRecords();
                            if (!disconnected && document.body) {
                                observer.observe(document.body, { childList: true, subtree: true });
                            }
                        }
                    }

                    setTimeout(() => {
                        if (!disconnected) {
                            disconnected = true;
                            observer.disconnect();
                        }
                    }, 10000);
                    window.addEventListener("resize", () => {
                        document.querySelectorAll(".graphs-container .container:not([data-hayaki-graph='calendar']) svg").forEach(updateSvgMetrics);
                    });

                    // W-05: touch/drag tooltip positioning (12dp above finger, flipping below near top edge,
                    // written to documentElement so Svelte's cssText flushes cannot wipe it) and active bar
                    // dimming (other bars 45%), dismissing on scroll, outside tap, or dialog.
                    if (!window.hayakiChartTouchInstalled) {
                        window.hayakiChartTouchInstalled = true;
                        let activeTarget = null;
                        let activeSvg = null;
                        let lastClientX = 0;
                        let lastClientY = 0;
                        let syncingTip = false;
                        let observedTip = null;

                        function clearActiveBars() {
                            if (!activeSvg) return;
                            delete activeSvg.dataset.hayakiActiveBar;
                            activeSvg.querySelectorAll("[data-hayaki-active]").forEach((el) => delete el.dataset.hayakiActive);
                            activeSvg = null;
                        }

                        function highlightBar(target) {
                            clearActiveBars();
                            const svg = target && target.closest("svg");
                            if (!svg) return;
                            const hoverCols = target.closest("g.hover-columns");
                            if (hoverCols) {
                                const cols = [...hoverCols.querySelectorAll("rect")];
                                const idx = cols.indexOf(target);
                                if (idx >= 0) {
                                    activeSvg = svg;
                                    svg.dataset.hayakiActiveBar = "true";
                                    const groups = svg.querySelectorAll(":is(.bars, .bars0, .bars1, .bars2, .bars3, .bars4)");
                                    groups.forEach((g) => {
                                        const bar = g.querySelectorAll("rect")[idx];
                                        if (bar) bar.dataset.hayakiActive = "true";
                                    });
                                }
                            }
                        }

                        function positionTooltip(clientX, clientY) {
                            const tip = document.querySelector(".tooltip");
                            if (!tip) return;
                            const w = tip.offsetWidth || 160;
                            const h = tip.offsetHeight || 40;
                            const left = Math.min(Math.max(8, clientX - w / 2), Math.max(8, window.innerWidth - w - 8));
                            const above = clientY - h - 12;
                            const top = above >= 8 ? above : Math.min(Math.max(8, window.innerHeight - h - 8), clientY + 24);
                            document.documentElement.style.setProperty("--hayaki-tip-x", Math.round(left) + "px");
                            document.documentElement.style.setProperty("--hayaki-tip-y", Math.round(top) + "px");
                        }

                        const tipObserver = new MutationObserver(() => {
                            if (syncingTip || !activeTarget) return;
                            syncTipContentAndPosition();
                        });

                        function observeTip(tip) {
                            if (!tip || tip === observedTip) return;
                            tipObserver.disconnect();
                            observedTip = tip;
                            tipObserver.observe(tip, {
                                childList: true,
                                subtree: true,
                                characterData: true,
                                attributes: true,
                                attributeFilter: ["style", "class"],
                            });
                        }

                        function syncTipContentAndPosition() {
                            const tip = document.querySelector(".tooltip");
                            if (!tip) return;
                            observeTip(tip);
                            const dayTip = activeTarget && activeTarget.dataset ? activeTarget.dataset.hayakiDayTip : "";
                            if (dayTip && tip.textContent !== dayTip) {
                                syncingTip = true;
                                tipObserver.disconnect();
                                try {
                                    tip.textContent = dayTip;
                                } finally {
                                    tipObserver.takeRecords();
                                    syncingTip = false;
                                    observedTip = null;
                                    observeTip(tip);
                                }
                            }
                            positionTooltip(lastClientX, lastClientY);
                        }

                        function dismissTooltip() {
                            if (activeTarget) {
                                const prev = activeTarget;
                                activeTarget = null;
                                prev.dispatchEvent(new MouseEvent("mouseout", { bubbles: true }));
                            }
                            const tip = document.querySelector(".tooltip");
                            if (tip) tip.style.opacity = "0";
                            clearActiveBars();
                        }

                        function hitChartTarget(clientX, clientY) {
                            const el = document.elementFromPoint(clientX, clientY);
                            if (!el) return null;
                            return el.closest(".graphs-container g.hover-columns rect, .graphs-container [data-hayaki-graph='calendar'] g.days rect");
                        }

                        function activateTarget(target, clientX, clientY) {
                            lastClientX = clientX;
                            lastClientY = clientY;
                            if (target !== activeTarget) {
                                if (activeTarget) {
                                    activeTarget.dispatchEvent(new MouseEvent("mouseout", { bubbles: true }));
                                }
                                activeTarget = target;
                                highlightBar(target);
                                target.dispatchEvent(new MouseEvent("mousemove", {
                                    bubbles: true,
                                    clientX,
                                    clientY,
                                }));
                                requestAnimationFrame(syncTipContentAndPosition);
                            } else {
                                syncTipContentAndPosition();
                            }
                        }

                        document.addEventListener("pointerdown", (e) => {
                            const target = hitChartTarget(e.clientX, e.clientY);
                            if (target) {
                                activateTarget(target, e.clientX, e.clientY);
                            } else {
                                dismissTooltip();
                            }
                        }, { passive: true });

                        document.addEventListener("pointermove", (e) => {
                            if (e.pointerType === "mouse" && !e.buttons) {
                                const target = hitChartTarget(e.clientX, e.clientY);
                                if (target) activateTarget(target, e.clientX, e.clientY);
                                else if (activeTarget) dismissTooltip();
                                return;
                            }
                            if (!activeTarget) return;
                            const target = hitChartTarget(e.clientX, e.clientY);
                            if (target) activateTarget(target, e.clientX, e.clientY);
                        }, { passive: true });

                        document.addEventListener("touchmove", (e) => {
                            if (!activeTarget || !e.touches || !e.touches.length) return;
                            const t = e.touches[0];
                            const target = hitChartTarget(t.clientX, t.clientY);
                            if (target) activateTarget(target, t.clientX, t.clientY);
                        }, { passive: true });

                        window.addEventListener("scroll", dismissTooltip, { passive: true, capture: true });
                        document.addEventListener("shown.bs.modal", dismissTooltip);
                        window.addEventListener("blur", dismissTooltip);
                    }
                    run();
                })($titlesJson, ${JSONObject.quote(reviewCountOneTemplate)}, ${JSONObject.quote(reviewCountManyTemplate)});
                """.trimIndent()
        }

        /**
         * Maps each Statistics card's translated heading to its `data-hayaki-graph` token.
         * Order mirrors Anki's `routes/graphs/+page.svelte`.
         */
        @VisibleForTesting
        internal fun graphTitleMap(tr: GeneratedTranslations = TR): Map<String, String> =
            linkedMapOf(
                tr.statisticsTodayTitle() to "today",
                tr.statisticsFutureDueTitle() to "future-due",
                tr.statisticsCalendarTitle() to "calendar",
                tr.statisticsReviewsTitle() to "reviews",
                tr.statisticsCountsTitle() to "card-counts",
                tr.statisticsIntervalsTitle() to "intervals",
                tr.statisticsCardStabilityTitle() to "stability",
                tr.statisticsCardDifficultyTitle() to "difficulty",
                tr.statisticsCardEaseTitle() to "ease",
                tr.statisticsCardRetrievabilityTitle() to "retrievability",
                tr.statisticsTrueRetentionTitle() to "true-retention",
                tr.statisticsHoursTitle() to "hours",
                tr.statisticsAnswerButtonsTitle() to "answer-buttons",
                tr.statisticsAddedTitle() to "added",
            )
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
            .padding(horizontal = foundation.spacing.screenMargin, vertical = 4.dp),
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
                    .width(48.dp)
                    .heightIn(min = 40.dp)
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
