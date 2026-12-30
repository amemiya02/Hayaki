// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Intent
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.content.edit
import anki.decks.SetDeckCollapsedRequest
import com.google.testing.junit.testparameterinjector.TestParameter
import com.ichi2.anki.FontSizeConfig.PERCENT_200
import com.ichi2.anki.LanguageConfig.ARABIC
import com.ichi2.anki.LanguageConfig.JAPANESE
import com.ichi2.anki.LanguageConfig.SIMPLIFIED_CHINESE
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.time.SECONDS_PER_DAY
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.dialogs.DeckPickerContextMenu
import com.ichi2.anki.dialogs.customstudy.CustomStudyDialog
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.settings.PrefsRepository
import com.ichi2.anki.utils.ext.showDialogFragment
import com.ichi2.testutils.BackupManagerTestUtilities
import com.ichi2.testutils.ext.reopenWithLanguage
import com.ichi2.themes.HayakiTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.RuntimeEnvironment

/**
 * The deck list against the Core Loop Mockups (`docs/redesign/core-loop/decks-*.png`), with the
 * Mockup's Decks, with long Chinese and Japanese names, and for a Newcomer, across the Quality Bar:
 *
 * `./gradlew :AnkiDroid:recordRoborazziPlayDebug -Pscreenshot -Ptheme=light,dark,black --tests '*.DeckPickerScreenshotTest'`
 */
@CheckAccessibility
@IncludeLanguages(SIMPLIFIED_CHINESE, JAPANESE, ARABIC)
@IncludeFontSizes(PERCENT_200)
class DeckPickerScreenshotTest : DeckListScreenshotTest() {
    /** The Mockup's sample Decks: one done for today, two collapsed, one expanded with the current sub-Deck */
    @Test
    fun decks() {
        seedMockupDecks()
        showDeckList("decks")
    }

    /** The Mockup's Decks in a Theme other than Hayaki: its accent marks actions and the current Deck only */
    @Test
    fun decks_matcha() {
        // at 200% the last Deck lies behind the bottom bar, where its contrast cannot be measured
        assumeTrue(fontSize == FontSizeConfig.NORMAL)
        PrefsRepository(targetContext).hayakiTheme = HayakiTheme.MATCHA
        seedMockupDecks()
        showDeckList("decks_matcha")
    }

    /** Long names wrap beside their own counts. */
    @Test
    fun long_names() {
        studiedToday(31, deck = addDeck("唐诗三百首 · 全本精选（附注释、译文与赏析）"))
        deck("汉语水平考试 HSK 5 级核心词汇 2500 · 分课练习::第 11–20 课：生词、固定搭配与例句", new = 15, learning = 4, due = 38)
        deck("汉语水平考试 HSK 5 级核心词汇 2500 · 分课练习::听力与阅读", new = 0, learning = 0, due = 24)
        val current = deck("日本語能力試験 N2 文法・語彙・読解 総合対策::第3章 敬語と複合動詞の使い分け", new = 10, learning = 5, due = 90)
        deck("日本語能力試験 N2 文法・語彙・読解 総合対策::読解練習", new = 10, learning = 0, due = 58)
        expand("汉语水平考试 HSK 5 级核心词汇 2500 · 分课练习")
        expand("日本語能力試験 N2 文法・語彙・読解 総合対策")
        col.decks.select(current)

        // At 200% the Decks run under the Study button; at the end of the list they clear it
        showDeckList("long_names") { scrollDeckListToEnd() }
    }

    /** Everything studied for today: the strip says when there is more, and no Study button shows */
    @Test
    fun caught_up() {
        studiedToday(9, deck = addDeck("Anatomy"))
        showDeckList("caught_up")
    }

    /** A Newcomer with no Decks */
    @Test
    fun empty() {
        showDeckList("empty")
    }
}

/**
 * The deck list scrolled: the Study button keeps only its icon, and the headings stay at the top.
 * The contrast check would measure the Deck that has slid half under the headings, so it is not run.
 */
@IncludeLanguages(SIMPLIFIED_CHINESE, JAPANESE, ARABIC)
@IncludeFontSizes(PERCENT_200)
class DeckPickerScrolledScreenshotTest : DeckListScreenshotTest() {
    @Test
    fun scrolled() {
        seedMockupDecks()
        repeat(12) { deck("Deck ${it + 1}", new = it, learning = 0, due = 2 * it) }
        showDeckList("scrolled") { scrollDeckListToEnd() }
    }
}

/**
 * The deck list, a Deck's menu and Custom Study at the widths and text sizes between those of [DeckPickerScreenshotTest],
 * with names of one line to three.
 */
@IncludeLanguages(SIMPLIFIED_CHINESE, JAPANESE, ARABIC)
class DeckListSizesScreenshotTest : DeckListScreenshotTest() {
    @TestParameter("320", "360", "411")
    lateinit var width: String

    @TestParameter("100", "130", "175", "200")
    lateinit var textPercent: String

    @Before
    override fun setUp() {
        super.setUp()
        RuntimeEnvironment.setQualifiers("+w${width}dp")
        RuntimeEnvironment.setFontScale(textPercent.toFloat() / 100)
    }

    @Test
    fun sizes() {
        runBlocking { col.reopenWithLanguage(language.option) }
        // the new collection has its Note Types in that language too, and [deck] adds Basic Notes
        col.notetypes.current().let {
            it.name = "Basic"
            col.notetypes.save(it)
        }
        studiedToday(9, deck = addDeck("English · CET-6 词汇"))
        val pharmacology = deck("Pharmacology · Antibiotics and their mechanisms of action", new = 12, learning = 3, due = 108)
        deck("中文 · HSK 5 汉字", new = 8, learning = 0, due = 6)
        deck("日本語::JLPT N2 単語", new = 6, learning = 13, due = 7)
        deck("日本語::文法 · 新完全マスター", new = 6, learning = 0, due = 24)
        expand("日本語")
        col.decks.select(pharmacology)
        val size = "${width}dp_$textPercent"
        showDeckList("decks_$size") {
            showDialogFragment(runBlocking { DeckPickerContextMenu.newInstance(pharmacology) })
            composeRule.waitForIdle()
            advanceRobolectricLooper()
            captureScreen("menu_$size")
            supportFragmentManager.popBackStackImmediate()
            showDialogFragment(CustomStudyDialog.createInstance(pharmacology))
            composeRule.waitForIdle()
            advanceRobolectricLooper()
            composeRule.waitForIdle()
            captureScreen("custom_study_$size")
            supportFragmentManager.popBackStackImmediate()
            composeRule.waitForIdle()
        }
    }
}

/** Seeds Decks with chosen counts and opens the deck list */
abstract class DeckListScreenshotTest : ScreenshotTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    override fun setUp() {
        super.setUp()
        ensureCollectionLoadIsSynchronous()
        setIntroductionSlidesShown(true)
        BackupManagerTestUtilities.setupSpaceForBackup(targetContext)
        // suppress the periodic 'backup your collection' prompt so the screenshot is just the activity
        targetContext.sharedPrefs().edit { putBoolean("backupPromptDisabled", true) }
    }

    @After
    override fun tearDown() {
        super.tearDown()
        BackupManagerTestUtilities.reset()
    }

    protected fun seedMockupDecks() {
        studiedToday(9, deck = addDeck("Anatomy"))
        deck("English::Vocabulary", new = 7, learning = 0, due = 9)
        deck("中文::HSK 4", new = 8, learning = 2, due = 6)
        val current = deck("日本語::N3 語彙", new = 6, learning = 3, due = 7)
        deck("日本語::文法", new = 6, learning = 0, due = 4)
        expand("日本語")
        col.decks.select(current)
    }

    protected fun showDeckList(
        name: String,
        beforeCapture: DeckPicker.() -> Unit = {},
    ) {
        val deckPicker = startActivityNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        advanceRobolectricLooperUntil(lazyMessage = { "the deck list should be shown" }) {
            deckPicker.viewModel.flowOfDeckListScreen.value != null
        }
        deckPicker.beforeCapture()
        composeRule.waitForIdle()
        advanceRobolectricLooper()
        captureScreen(name)
    }

    /**
     * Adds a Deck holding [new] new Cards, [learning] Cards in learning and [due] review Cards
     * due today
     */
    protected fun deck(
        name: String,
        new: Int,
        learning: Int,
        due: Int,
    ): DeckId {
        val deckId = addDeck(name)

        fun cards(count: Int) = List(count) { addBasicNote("$name $it", "back").firstCard().id }.onEach { col.setDeck(listOf(it), deckId) }
        cards(new)
        cards(due).forEach {
            // a review Card due on the collection's first day: due today by the test clock, which the
            // deck list's counts follow (the Engine's own day is the real one)
            col.db.execute("update cards set type = 2, queue = 2, due = 0, ivl = 3 where id = ?", it)
        }
        cards(learning).forEach {
            // an intraday learning Card, due now
            col.db.execute("update cards set type = 1, queue = 1, due = ?, left = 1001 where id = ?", TimeManager.time.intTime(), it)
        }
        return deckId
    }

    protected fun scrollDeckListToEnd() {
        composeRule.onNode(hasScrollAction()).performTouchInput { repeat(3) { swipeUp() } }
        composeRule.waitForIdle()
    }

    protected fun expand(name: String) =
        col.decks.setCollapsed(col.decks.id(name), collapsed = false, SetDeckCollapsedRequest.Scope.REVIEWER)

    /** Logs [count] reviews in the Engine's today, of a Card in [deck] which is then done for today */
    protected fun studiedToday(
        count: Int,
        deck: DeckId,
    ) {
        val dayStart = (col.sched.dayCutoff - SECONDS_PER_DAY) * 1000
        val card = addBasicNote("studied", "today").firstCard().id
        col.setDeck(listOf(card), deck)
        repeat(count) {
            col.db.execute(
                "insert into revlog (id, cid, usn, ease, ivl, lastIvl, factor, time, type) values (?, ?, -1, 3, 1, 0, 2500, 6000, 1)",
                dayStart + 1 + it,
                card,
            )
        }
        // studied: not due again today
        col.sched.suspendCards(listOf(card))
    }
}
