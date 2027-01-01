// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.Manifest
import android.app.Activity
import android.content.ContentProvider
import android.content.Intent
import android.content.pm.ActivityInfo
import android.database.MatrixCursor
import android.os.Build
import android.os.Looper
import android.provider.OpenableColumns
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.BackEventCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.net.toUri
import androidx.fragment.app.Fragment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import anki.frontend.SchedulingStatesWithContext
import anki.frontend.SetSchedulingStatesRequest
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.browser.CardBrowserPaneFragment
import com.ichi2.anki.browser.IdsFile
import com.ichi2.anki.browser.toIntent
import com.ichi2.anki.common.destinations.BrowserDestination
import com.ichi2.anki.common.destinations.NoteEditorDestination
import com.ichi2.anki.common.ui.TransitionDirection
import com.ichi2.anki.common.utils.ext.cardStateCustomizer
import com.ichi2.anki.instantnoteeditor.InstantNoteEditorActivity
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.libanki.CardId
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.mediacheck.MediaCheckFragment
import com.ichi2.anki.model.CardStateFilter
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.anki.navigation.PageView
import com.ichi2.anki.navigation.finishScreen
import com.ichi2.anki.noteeditor.toIntent
import com.ichi2.anki.observability.undoableOp
import com.ichi2.anki.pages.ImageOcclusion
import com.ichi2.anki.pages.PageFragment
import com.ichi2.anki.pages.PostRequestUri
import com.ichi2.anki.previewer.PreviewerFragment
import com.ichi2.anki.reviewreminders.ReviewReminderScope
import com.ichi2.anki.reviewreminders.ScheduleRemindersFragment
import com.ichi2.anki.study.FinishedFragment
import com.ichi2.anki.study.StudyCompletionUi
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import com.ichi2.anki.ui.windows.reviewer.ReviewerViewModel
import com.ichi2.anki.ui.windows.reviewer.StudyScreenRepository
import com.ichi2.testutils.BackupManagerTestUtilities
import com.ichi2.testutils.createTransientDirectory
import com.ichi2.testutils.setSystemAnimationsEnabled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
class SingleActivityNavigationTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    /** Showing a Card needs the media folder */
    override fun getCollectionStorageMode() = CollectionStorageMode.IN_MEMORY_WITH_MEDIA

    @Test
    fun `media check opens in the existing activity and Back returns to Decks`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val deck = composeRule.onNodeWithText("Test Deck 0")
            val mediaCheck = composeRule.onNodeWithText(with(deckPicker) { TR.sentenceCase.checkMediaTitle })
            deck.assertIsDisplayed()

            deckPicker.startActivity(MediaCheckFragment.getIntent(deckPicker))
            advanceRobolectricLooper()

            assertNull(shadowOf(deckPicker).nextStartedActivity)
            mediaCheck.assertIsDisplayed()
            deck.assertDoesNotExist()

            deckPicker.onBackPressedDispatcher.onBackPressed()
            advanceRobolectricLooper()

            deck.assertIsDisplayed()
            mediaCheck.assertDoesNotExist()
            assertFalse(deckPicker.isFinishing)
        }

    @Test
    @Config(sdk = [Build.VERSION_CODES.Q])
    fun `fullscreen reviewer restores system bars when covered or popped`() {
        grantLegacyStorage()
        withDeckPicker(deckCount = 0, withCards = true) { deckPicker ->
            editPreferences {
                putString(
                    getResourceString(R.string.hide_system_bars_key),
                    getResourceString(R.string.hide_system_bars_all_value),
                )
            }
            val originalFlags = deckPicker.systemBarVisibilityFlags

            deckPicker.startActivity(ReviewerFragment.getIntent(deckPicker))
            composeRule.waitUntil(10_000) { (deckPicker.currentScreenFragment as? ReviewerFragment)?.view != null }
            val reviewer = deckPicker.currentScreenFragment as ReviewerFragment
            assertEquals(SYSTEM_BAR_VISIBILITY_FLAGS, deckPicker.systemBarVisibilityFlags)

            deckPicker.startActivity(MediaCheckFragment.getIntent(deckPicker))
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment is MediaCheckFragment && reviewer.view == null }
            assertEquals("system bars on Media Check", originalFlags, deckPicker.systemBarVisibilityFlags)

            deckPicker.onBackPressedDispatcher.onBackPressed()
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment == reviewer && reviewer.view != null }
            assertEquals(SYSTEM_BAR_VISIBILITY_FLAGS, deckPicker.systemBarVisibilityFlags)

            deckPicker.onBackPressedDispatcher.onBackPressed()
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment == null && reviewer.view == null }
            assertEquals("system bars back on Decks", originalFlags, deckPicker.systemBarVisibilityFlags)
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.O)
    @Config(sdk = [Build.VERSION_CODES.Q])
    fun `leaving a fullscreen preview removes the video and restores system bars`() {
        grantLegacyStorage()
        withDeckPicker(deckCount = 0) { deckPicker ->
            val note = addBasicNote()
            val ids = IdsFile(createTransientDirectory(), note.cardIds(col), IdsFile.Purpose.PREVIEW)
            val originalFlags = deckPicker.systemBarVisibilityFlags
            deckPicker.startActivity(PreviewerFragment.getIntent(deckPicker, ids, currentIndex = 0))
            composeRule.waitUntil(10_000) {
                deckPicker.findViewById<ViewGroup>(R.id.web_view_layout)?.getChildAt(0) is WebView
            }
            val previewer = deckPicker.currentScreenFragment as PreviewerFragment
            val webView = deckPicker.findViewById<ViewGroup>(R.id.web_view_layout).getChildAt(0) as WebView
            val video = View(deckPicker)
            checkNotNull(webView.webChromeClient).onShowCustomView(video, null)
            assertEquals(deckPicker.window.decorView, video.parent)
            assertEquals(SYSTEM_BAR_VISIBILITY_FLAGS, deckPicker.systemBarVisibilityFlags)

            deckPicker.onBackPressedDispatcher.onBackPressed()
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment == null && previewer.view == null }
            assertNull(video.parent, "fullscreen video removed from the shared window")
            assertEquals(originalFlags, deckPicker.systemBarVisibilityFlags)
        }
    }

    private fun grantLegacyStorage() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        )
    }

    @Suppress("DEPRECATION") // Before API 30 the insets controller writes these decor view flags.
    private val DeckPicker.systemBarVisibilityFlags: Int
        get() = window.decorView.systemUiVisibility and SYSTEM_BAR_VISIBILITY_FLAGS

    private companion object {
        @Suppress("DEPRECATION")
        const val SYSTEM_BAR_VISIBILITY_FLAGS = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION

        const val DOUBLE_GOOD = "states.good.normal.review.scheduledDays *= 2;"
    }

    @Test
    fun `a hosted browser search retains a visible parent for feedback`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val search = BrowserDestination.Search(query = "is:new", allDecks = false).toIntent(deckPicker)
            deckPicker.startActivity(search)
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment is CardBrowserPaneFragment }

            composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, TR.qtMiscBrowse())).assertIsDisplayed()
            assertTrue(deckPicker.findViewById<View>(R.id.root_layout).isShown)
            assertNull(shadowOf(deckPicker).nextStartedActivity)
        }

    @Test
    fun `the launcher Browse shortcut enters the hosted browser`() {
        ensureCollectionLoadIsSynchronous()
        BackupManagerTestUtilities.setupSpaceForBackup(targetContext)
        setIntroductionSlidesShown(true)
        NavigationDrawerActivity.enablePostShortcut(targetContext)
        val shortcut = ShortcutManagerCompat.getDynamicShortcuts(targetContext).single { it.id == "cardBrowserShortcutId" }
        val entry = shortcut.intents.single()
        assertEquals(IntentHandler.LaunchType.OPEN_BROWSER, IntentHandler.getLaunchType(entry))

        val launch =
            Robolectric.buildActivity(IntentHandler::class.java, entry).use { controller ->
                val handler = controller.create().get()
                shadowOf(handler).nextStartedActivity
            }
        assertEquals(DeckPicker::class.java.name, launch.component?.className)
        val host = startActivityNormallyOpenCollectionWithIntent(DeckPicker::class.java, launch)
        composeRule.waitUntil(10_000) {
            advanceRobolectricLooper()
            host.currentScreenFragment is CardBrowserPaneFragment
        }
        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, TR.qtMiscBrowse())).assertIsDisplayed()
        assertNull(shadowOf(host).nextStartedActivity)
    }

    @Test
    fun `shared text waits for Welcome then opens the Note Editor once`() {
        ensureCollectionLoadIsSynchronous()
        BackupManagerTestUtilities.setupSpaceForBackup(targetContext)
        setIntroductionSlidesShown(false)
        val shared = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "Text from another app")
        val editor = Intent(targetContext, NoteEditorActivity::class.java).putExtras(shared).setAction(shared.action)
        val incoming = DeckPicker.getEntryIntent(targetContext, editor, shared)
        val controller = startActivityControllerNormallyOpenCollectionWithIntent(DeckPicker::class.java, incoming)
        val createDeck = composeRule.onNodeWithText(controller.get().getString(CommonString.paper_welcome_create_deck))
        createDeck.performScrollTo().assertIsDisplayed()
        controller.recreate()
        advanceRobolectricLooper()

        val host = controller.get()
        // the shared text takes the place of a first Deck
        createDeck.performScrollTo().performClick()
        composeRule.waitUntil(10_000) {
            advanceRobolectricLooper()
            host.currentScreenFragment is NoteEditorPaneFragment
        }

        assertEquals(
            "Text from another app",
            (host.currentScreenFragment as NoteEditorPaneFragment).launchIntent.getStringExtra(Intent.EXTRA_TEXT),
        )
        host.onBackPressedDispatcher.onBackPressed()
        composeRule.onNodeWithText(host.getString(CommonString.discard)).performClick()
        composeRule.onAllNodesWithText("Decks").onFirst().assertIsDisplayed()
        assertNull(shadowOf(host).nextStartedActivity)
    }

    @Test
    fun `a second share returns to the existing host and preserves its previous screen`() {
        ensureCollectionLoadIsSynchronous()
        BackupManagerTestUtilities.setupSpaceForBackup(targetContext)
        setIntroductionSlidesShown(true)
        val controller = startActivityControllerNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        val deckPicker = controller.get()
        deckPicker.viewModel.awaitStartup()
        deckPicker.startActivity(MediaCheckFragment.getIntent(deckPicker))
        composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment is MediaCheckFragment }

        val shared = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "A second share")
        val editor = Intent(targetContext, NoteEditorActivity::class.java).putExtras(shared).setAction(shared.action)
        val incoming = DeckPicker.getEntryIntent(targetContext, editor, shared)
        val host = deckPicker.packageManager.getActivityInfo(requireNotNull(incoming.component), 0)
        // A share starts in the sending app's task. Android must find the same DeckPicker across tasks.
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, host.launchMode)
        controller.pause().newIntent(incoming).resume()
        composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment is NoteEditorPaneFragment }

        val noteEditor = deckPicker.currentScreenFragment as NoteEditorPaneFragment
        assertEquals("A second share", noteEditor.launchIntent.getStringExtra(Intent.EXTRA_TEXT))
        deckPicker.onBackPressedDispatcher.onBackPressed()
        composeRule.onNodeWithText(deckPicker.getString(CommonString.discard)).performClick()
        composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment is MediaCheckFragment }
        assertNull(shadowOf(deckPicker).nextStartedActivity)
    }

    @Test
    fun `editing an existing note opens the bundled change note type page`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val note = addBasicNote("Example prompt", "Example answer")
            val editor = NoteEditorDestination.EditSelection(note.cardIds(col), TransitionDirection.DEFAULT)
            deckPicker.startActivity(editor.toIntent(deckPicker))
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment is NoteEditorPaneFragment }

            composeRule.onNodeWithText(note.notetype.name).performClick()
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment is PageFragment }

            val page = deckPicker.currentScreenFragment as PageFragment
            assertEquals(
                "https://appassets.androidplatform.net/change-notetype/${note.noteTypeId}",
                (page.webViewLayout.getChildAt(0) as? WebView)?.url?.substringBefore('#'),
            )
        }

    @Test
    fun `text typed for a new Note survives a visit to its Card Templates, and Back still warns`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val (pane, editor) = deckPicker.openNoteEditor(NoteEditorDestination.AddNote())
            editor.getFieldForTest(0).setText("Unsaved text")

            // the row may be below the fold of a View which Compose can not scroll
            composeRule.onNodeWithText(TR.browsingCards(), substring = true).performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment is CardTemplateEditorFragment && pane.view == null }
            deckPicker.onBackPressedDispatcher.onBackPressed()
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment == pane && editor.view != null }
            advanceRobolectricLooper()

            assertEquals("Unsaved text", editor.getFieldForTest(0).fieldText)
            deckPicker.onBackPressedDispatcher.onBackPressed()
            composeRule.onNodeWithText(deckPicker.getString(CommonString.discard)).assertIsDisplayed()
        }

    @Test
    fun `unsaved text survives rotating twice while another screen covers the Note Editor`() {
        val controller = startDeckPicker()
        val (_, editor) = controller.get().openNoteEditor(NoteEditorDestination.AddNote())
        editor.getFieldForTest(0).setText("Unsaved text")
        controller.get().startActivity(MediaCheckFragment.getIntent(controller.get()))
        composeRule.waitUntil(10_000) { controller.get().currentScreenFragment is MediaCheckFragment && editor.view == null }

        repeat(2) {
            controller.recreate()
            composeRule.waitUntil(10_000) { controller.get().currentScreenFragment is MediaCheckFragment }
            advanceRobolectricLooper()
        }
        controller.get().onBackPressedDispatcher.onBackPressed()
        composeRule.waitUntil(10_000) { (controller.get().currentScreenFragment as? NoteEditorPaneFragment)?.view != null }
        advanceRobolectricLooper()

        val restored = (controller.get().currentScreenFragment as NoteEditorPaneFragment).noteEditorFragment
        assertEquals("Unsaved text", restored.getFieldForTest(0).fieldText)
        assertTrue(restored.hasUnsavedChanges())
    }

    @Test
    fun `Back still warns about changed tags after rotating`() {
        val note = addBasicNote()
        val controller = startDeckPicker()
        val (_, editor) =
            controller.get().openNoteEditor(NoteEditorDestination.EditSelection(note.cardIds(col), TransitionDirection.DEFAULT))
        editor.onSelectedTags(arrayListOf("chosen"), emptyList(), CardStateFilter.ALL_CARDS)

        controller.recreate()
        composeRule.waitUntil(10_000) { (controller.get().currentScreenFragment as? NoteEditorPaneFragment)?.view != null }
        advanceRobolectricLooper()

        val restored = (controller.get().currentScreenFragment as NoteEditorPaneFragment).noteEditorFragment
        assertEquals(listOf("chosen"), restored.selectedTags)
        assertTrue("unsaved changes", restored.hasUnsavedChanges())
    }

    private fun startDeckPicker(): ActivityController<DeckPicker> {
        ensureCollectionLoadIsSynchronous()
        BackupManagerTestUtilities.setupSpaceForBackup(targetContext)
        setIntroductionSlidesShown(true)
        return startActivityControllerNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent()).also {
            it.get().viewModel.awaitStartup()
        }
    }

    @Test
    fun `an edited Note keeps its unsaved text and Deck under another screen`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val note = addBasicNote("Saved text", "Answer")
            val (pane, editor) =
                deckPicker.openNoteEditor(NoteEditorDestination.EditSelection(note.cardIds(col), TransitionDirection.DEFAULT))
            val chosenDeck = SelectableDeck.Deck(col.decks.idForName("Test Deck 0")!!, "Test Deck 0")
            editor.getFieldForTest(0).setText("Unsaved text")
            editor.onDeckSelected(chosenDeck)

            deckPicker.coverWithMediaCheck(pane)
            composeRule.waitUntil(10_000) { editor.view != null }
            advanceRobolectricLooper()

            assertEquals(listOf("Unsaved text", "Answer"), editor.currentFieldStrings.toList())
            assertEquals(chosenDeck.deckId, editor.deckId)
            assertTrue(editor.hasUnsavedChanges())
        }

    @Test
    fun `shared text the user has changed is not shared again on return`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val (pane, editor) = deckPicker.openNoteEditor(NoteEditorDestination.AddInstantNote("Shared text"))
            assertEquals("Shared text", editor.getFieldForTest(0).fieldText)
            editor.getFieldForTest(0).setText("Changed text")
            editor.onSelectedTags(arrayListOf("chosen"), emptyList(), CardStateFilter.ALL_CARDS)

            deckPicker.coverWithMediaCheck(pane)
            composeRule.waitUntil(10_000) { editor.view != null }
            advanceRobolectricLooper()

            assertEquals("Changed text", editor.getFieldForTest(0).fieldText)
            assertEquals(listOf("chosen"), editor.selectedTags)
        }

    @Test
    fun `leaving the image occlusion editor does not open it again`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val image = "content://gallery/image/1".toUri()
            val gallery = mock<ContentProvider>()
            whenever(gallery.query(image, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)).thenAnswer {
                MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf("map.png")) }
            }
            ShadowContentResolver.registerProviderInternal("gallery", gallery)
            shadowOf(deckPicker.contentResolver).registerInputStreamSupplier(image) { "an image".byteInputStream() }
            deckPicker.startActivity(NoteEditorDestination.ImageOcclusion(image).toIntent(deckPicker))
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment is ImageOcclusion }
            val occlusionEditor = deckPicker.currentScreenFragment

            deckPicker.onBackPressedDispatcher.onBackPressed()
            composeRule.onNodeWithText(deckPicker.getString(CommonString.discard)).performClick()
            composeRule.waitUntil(10_000) {
                val screen = deckPicker.currentScreenFragment
                screen !== occlusionEditor && screen?.view != null
            }
            finishMainThreadWork()

            assertEquals(NoteEditorPaneFragment::class, deckPicker.currentScreenFragment?.let { it::class })
        }

    private fun DeckPicker.openNoteEditor(destination: NoteEditorDestination): Pair<NoteEditorPaneFragment, NoteEditorFragment> {
        startActivity(destination.toIntent(this))
        composeRule.waitUntil(10_000) { (currentScreenFragment as? NoteEditorPaneFragment)?.view != null }
        advanceRobolectricLooper()
        val pane = currentScreenFragment as NoteEditorPaneFragment
        return pane to pane.noteEditorFragment
    }

    /** Opens Media Check over [screen], then goes Back to it */
    private fun DeckPicker.coverWithMediaCheck(
        screen: Fragment,
        whileCovered: () -> Unit = {},
    ) {
        startActivity(MediaCheckFragment.getIntent(this))
        composeRule.waitUntil(10_000) { currentScreenFragment is MediaCheckFragment && screen.view == null }
        whileCovered()
        onBackPressedDispatcher.onBackPressed()
        composeRule.waitUntil(10_000) { currentScreenFragment == screen && screen.view != null }
    }

    private fun DeckPicker.openReviewer(): ReviewerFragment {
        startActivity(ReviewerFragment.getIntent(this))
        composeRule.waitUntil(10_000) { (currentScreenFragment as? ReviewerFragment)?.view != null }
        return currentScreenFragment as ReviewerFragment
    }

    /** The Card being studied, or `null` while it loads */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val ReviewerFragment.cardId: CardId?
        get() =
            viewModel.currentCard
                .takeIf { it.isCompleted }
                ?.getCompleted()
                ?.id

    /** Robolectric does not load the page: calls back as a WebView does once it has. */
    private fun ReviewerFragment.finishLoadingPage() {
        val webView = binding.webViewLayout.getChildAt(0) as WebView
        shadowOf(webView).webViewClient.onPageFinished(webView, webView.url)
    }

    @Test
    fun `the answer is still showing after a visit to Media Check`() =
        withDeckPicker(deckCount = 0, withCards = true) { deckPicker ->
            val reviewer = deckPicker.openReviewer()
            val shownSides = CopyOnWriteArrayList<String>()
            val collector =
                CoroutineScope(Dispatchers.Unconfined).launch {
                    reviewer.viewModel.eval
                        .filter { it.startsWith("_show") }
                        .collect { shownSides += it.substringBefore('(') }
                }
            reviewer.finishLoadingPage()
            advanceRobolectricLooperUntil { shownSides.isNotEmpty() }
            reviewer.viewModel.onShowAnswer()
            advanceRobolectricLooperUntil { shownSides.lastOrNull() == "_showAnswer" }

            deckPicker.coverWithMediaCheck(reviewer)
            shownSides.clear()
            reviewer.finishLoadingPage()
            advanceRobolectricLooperUntil { shownSides.isNotEmpty() }
            collector.cancel()

            assertEquals(listOf("_showAnswer"), shownSides)
            assertTrue(reviewer.viewModel.showingAnswer.value)
        }

    @Test
    fun `a typed answer survives a visit to Media Check, unless another Card came up`() {
        editPreferences { putBoolean("useInputTag", false) }
        addBasicWithTypingNote("one", "1")
        addBasicWithTypingNote("two", "2")
        withDeckPicker(deckCount = 0) { deckPicker ->
            val reviewer = deckPicker.openReviewer()
            val answerField = { reviewer.binding.typeAnswerEditText }
            reviewer.finishLoadingPage()
            advanceRobolectricLooperUntil { answerField().isShown }
            val firstCard = checkNotNull(reviewer.cardId)
            answerField().setText("typed")

            deckPicker.coverWithMediaCheck(reviewer)
            reviewer.finishLoadingPage()
            advanceRobolectricLooperUntil { answerField().isShown }
            assertEquals("typed", answerField().text.toString())

            deckPicker.coverWithMediaCheck(reviewer) {
                // announced on the main thread, so this thread must not wait for it
                val change = CoroutineScope(Dispatchers.IO).async { undoableOp { sched.suspendCards(listOf(firstCard)) } }
                advanceRobolectricLooperUntil(lazyMessage = { "the next Card is not up: $change, Card ${reviewer.cardId}" }) {
                    reviewer.cardId.let { it != null && it != firstCard }
                }
            }
            reviewer.finishLoadingPage()
            advanceRobolectricLooperUntil { answerField().isShown && answerField().text.isNullOrEmpty() }
        }
    }

    @Test
    fun `a question seen again is rated as if the study screen had never been left`() {
        col.config.cardStateCustomizer = DOUBLE_GOOD
        val card = addReviewCard("one")
        val interval = goodInterval(card.id)
        val controller = startDeckPicker()
        val reviewer = controller.get().openReviewer()
        val customScheduler = CustomScheduler(reviewer.viewModel)
        val questionsShown = AtomicInteger()
        val collector =
            CoroutineScope(Dispatchers.Unconfined).launch {
                reviewer.viewModel.eval
                    .filter { it.startsWith("_showQuestion(") }
                    .collect { questionsShown.incrementAndGet() }
            }

        fun ReviewerFragment.loadQuestion() {
            val shownBefore = questionsShown.get()
            finishLoadingPage()
            advanceRobolectricLooperUntil { questionsShown.get() > shownBefore }
        }
        reviewer.loadQuestion()
        repeat(2) {
            controller.get().coverWithMediaCheck(reviewer)
            reviewer.loadQuestion()
        }
        controller.recreate()
        composeRule.waitUntil(10_000) { (controller.get().currentScreenFragment as? ReviewerFragment)?.view != null }
        (controller.get().currentScreenFragment as ReviewerFragment).loadQuestion()

        reviewer.viewModel.rateGood()
        advanceRobolectricLooperUntil { col.getCard(card.id).reps > card.reps }
        collector.cancel()
        customScheduler.stop()

        assertEquals("days until the Card comes back", 2 * interval, col.getCard(card.id).ivl)
        assertEquals("runs of the Deck's script", 1, customScheduler.runs)
    }

    @Test
    fun `a Card which comes up while the page loads still goes through the Deck's script`() {
        col.config.cardStateCustomizer = DOUBLE_GOOD
        val cards = listOf(addReviewCard("one"), addReviewCard("two"))
        val intervals = cards.associate { it.id to goodInterval(it.id) }
        withDeckPicker(deckCount = 0) { deckPicker ->
            val reviewer = deckPicker.openReviewer()
            val customScheduler = CustomScheduler(reviewer.viewModel)
            reviewer.finishLoadingPage()
            advanceRobolectricLooperUntil { customScheduler.runs == 1 }
            val firstCard = checkNotNull(reviewer.cardId)
            val nextCard = cards.single { it.id != firstCard }

            deckPicker.coverWithMediaCheck(reviewer)
            customScheduler.isPageLoaded = false
            reviewer.suspendElsewhere(firstCard)
            customScheduler.isPageLoaded = true
            reviewer.finishLoadingPage()
            advanceRobolectricLooperUntil(lazyMessage = { "the script did not run" }) { customScheduler.runs == 2 }

            reviewer.viewModel.rateGood()
            advanceRobolectricLooperUntil { col.getCard(nextCard.id).reps > nextCard.reps }
            customScheduler.stop()
            assertEquals(2 * intervals.getValue(nextCard.id), col.getCard(nextCard.id).ivl)
        }
    }

    @Test
    fun `the Deck's script is not sent to a page which is still loading`() {
        col.config.cardStateCustomizer = DOUBLE_GOOD
        addReviewCard("one")
        withDeckPicker(deckCount = 0) { deckPicker ->
            val reviewer = deckPicker.openReviewer()
            reviewer.viewModel.awaitWorkOf { reviewer.finishLoadingPage() }
            assertTrue("sent to the first page", reviewer.wasSentScript)

            deckPicker.coverWithMediaCheck(reviewer)
            val script = ReviewerViewModel.StateMutation(reviewer.viewModel.stateMutationKey, DOUBLE_GOOD)
            // asked for before this screen was covered, but late
            reviewer.viewModel.awaitWorkOf {
                val request = CoroutineScope(Dispatchers.IO).async { reviewer.viewModel.statesMutationEvalFlow.emit(script) }
                advanceRobolectricLooperUntil { request.isCompleted }
            }
            assertFalse("sent to a page which is still loading", reviewer.wasSentScript)

            reviewer.viewModel.awaitWorkOf { reviewer.finishLoadingPage() }
            assertTrue("sent to the page once it has loaded", reviewer.wasSentScript)
        }
    }

    /** Whether the script was the last thing the page was asked to run: it follows the question */
    private val ReviewerFragment.wasSentScript: Boolean
        get() {
            val webView = binding.webViewLayout.getChildAt(0) as WebView
            return shadowOf(webView).lastEvaluatedJavascript.orEmpty().contains(DOUBLE_GOOD)
        }

    private fun ReviewerViewModel.rateGood() {
        // A new Card is known just before its question shows. Until then the last answer still counts as showing,
        // and 'Show answer' does nothing.
        advanceRobolectricLooperUntil { !showingAnswer.value }
        onShowAnswer()
        advanceRobolectricLooperUntil { showingAnswer.value }
        answerCard(Rating.GOOD)
    }

    private fun addReviewCard(front: String): Card =
        addBasicNote(front).firstCard().update {
            type = CardType.Rev
            queue = QueueType.Rev
            due = 0
            ivl = 10
            factor = 2500
        }

    private fun goodInterval(cardId: CardId): Int =
        col.backend
            .getSchedulingStates(cardId)
            .good.normal.review.scheduledDays

    /** Robolectric runs no JavaScript: does what the page does with the script [DOUBLE_GOOD]. */
    private class CustomScheduler(
        private val viewModel: ReviewerViewModel,
    ) {
        @Volatile
        var isPageLoaded = true

        @Volatile
        var runs = 0
            private set

        private val collector =
            CoroutineScope(Dispatchers.Unconfined).launch {
                viewModel.statesMutationEvalFlow.collect { mutation ->
                    if (!isPageLoaded) return@collect
                    doubleGood(mutation.key)
                    viewModel.onStateMutationCallback(mutation.key)
                }
            }

        private suspend fun doubleGood(key: String) {
            val current = SchedulingStatesWithContext.parseFrom(post("getSchedulingStatesWithContext"))
            val good = current.states.good
            val review = good.normal.review
            val doubled = review.toBuilder().setScheduledDays(2 * review.scheduledDays)
            val normal = good.normal.toBuilder().setReview(doubled)
            val states = current.states.toBuilder().setGood(good.toBuilder().setNormal(normal))
            val request =
                SetSchedulingStatesRequest
                    .newBuilder()
                    .setKey(key)
                    .setStates(states)
                    .build()
            post("setSchedulingStates", request.toByteArray())
            runs++
        }

        private suspend fun post(
            method: String,
            body: ByteArray = byteArrayOf(),
        ) = viewModel.handlePostRequest(PostRequestUri(PostRequestUri.ANKI_PREFIX + method), body)

        fun stop() = collector.cancel()
    }

    /** Suspends the Card as Browse does, and waits until the study screen has dealt with it */
    private fun ReviewerFragment.suspendElsewhere(cardId: CardId) =
        viewModel.awaitWorkOf {
            // announced on the main thread, so this thread must not wait for it
            val change = CoroutineScope(Dispatchers.IO).async { undoableOp { sched.suspendCards(listOf(cardId)) } }
            advanceRobolectricLooperUntil(lazyMessage = { "not announced: $change" }) { change.isCompleted }
        }

    @Test
    fun `a Card suspended while the timebox ran out under another screen cannot be rated on return`() =
        withTimeboxOverUnderMediaCheck { reviewer, suspendedCard ->
            reviewer.viewModel.awaitWorkOf {
                reviewer.viewModel.onShowAnswer()
                reviewer.viewModel.answerCard(Rating.GOOD)
            }

            assertEquals(0, col.getCard(suspendedCard).reps)
        }

    @Test
    fun `the message that the timebox is over waits for the return to the study screen`() =
        withTimeboxOverUnderMediaCheck { reviewer, suspendedCard ->
            val continueStudying = composeRule.onNodeWithText(TR.studyingContinue())
            continueStudying.assertIsDisplayed()

            // the time the message was open does not count
            collectionTime.addM(2)
            continueStudying.performClick()

            advanceRobolectricLooperUntil { reviewer.cardId.let { it != null && it != suspendedCard } }
            continueStudying.assertDoesNotExist()
        }

    /** Goes back to the study screen after its timebox ran out and its Card was suspended on another screen */
    private fun withTimeboxOverUnderMediaCheck(block: (ReviewerFragment, CardId) -> Unit) {
        col.config.set("timeLim", 60)
        // alike, so that the Engine accepts the states of one for the other
        addReviewCard("one")
        addReviewCard("two")
        withDeckPicker(deckCount = 0) { deckPicker ->
            val reviewer = deckPicker.openReviewer()
            reviewer.viewModel.awaitWorkOf { reviewer.finishLoadingPage() }
            val card = checkNotNull(reviewer.cardId)
            deckPicker.coverWithMediaCheck(reviewer) {
                collectionTime.addM(2)
                reviewer.suspendElsewhere(card)
            }
            reviewer.viewModel.awaitWorkOf { reviewer.finishLoadingPage() }
            block(reviewer, card)
        }
    }

    @Test
    fun `the message that the timebox is over survives rotating, and the next Card can be rated after it`() {
        col.config.set("timeLim", 60)
        addBasicNote("one")
        addBasicNote("two")
        val controller = startDeckPicker()
        val reviewer = controller.get().openReviewer()
        val viewModel = reviewer.viewModel
        viewModel.awaitWorkOf { reviewer.finishLoadingPage() }
        val firstCard = checkNotNull(reviewer.cardId)
        collectionTime.addM(2)
        viewModel.awaitWorkOf { viewModel.rateGood() }
        val continueStudying = composeRule.onNodeWithText(TR.studyingContinue())
        continueStudying.assertIsDisplayed()

        controller.recreate()
        composeRule.waitUntil(10_000) { (controller.get().currentScreenFragment as? ReviewerFragment)?.view != null }
        val rotated = controller.get().currentScreenFragment as ReviewerFragment
        viewModel.awaitWorkOf { rotated.finishLoadingPage() }
        continueStudying.assertIsDisplayed()

        continueStudying.performClick()
        advanceRobolectricLooperUntil { rotated.cardId.let { it != null && it != firstCard } }
        val nextCard = checkNotNull(rotated.cardId)
        rotated.viewModel.rateGood()
        advanceRobolectricLooperUntil { col.getCard(nextCard).reps == 1 }
        assertEquals(1, col.getCard(firstCard).reps)
    }

    @Test
    fun `Ratings leave the covered Deck list alone and it reloads once on return`() {
        addBasicNote("one")
        addBasicNote("two")
        withDeckPicker(deckCount = 0) { deckPicker ->
            val reloads = AtomicInteger()
            val collector =
                CoroutineScope(Dispatchers.Unconfined).launch {
                    deckPicker.viewModel.flowOfDecksReloaded.collect { reloads.incrementAndGet() }
                }
            // the one at the start is replayed to every collector
            advanceRobolectricLooperUntil { reloads.get() > 0 }
            val newCards = {
                deckPicker.viewModel.flowOfDeckListScreen.value
                    ?.queuesToday
                    ?.new
            }
            assertEquals(2, newCards())
            val reviewer = deckPicker.openReviewer()
            reviewer.finishLoadingPage()
            advanceRobolectricLooperUntil { reviewer.cardId != null }
            val firstCard = checkNotNull(reviewer.cardId)
            reloads.set(0)

            deckPicker.viewModel.awaitWorkOf {
                reviewer.viewModel.onShowAnswer()
                advanceRobolectricLooperUntil { reviewer.viewModel.showingAnswer.value }
                reviewer.viewModel.answerCard(Rating.EASY)
                // every screen was told of the Rating before the next Card came up
                advanceRobolectricLooperUntil { reviewer.cardId.let { it != null && it != firstCard } }
            }
            assertEquals("reloads behind the study screen", 0, reloads.get())

            deckPicker.viewModel.awaitWorkOf {
                deckPicker.onBackPressedDispatcher.onBackPressed()
                composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment == null && reloads.get() > 0 }
                finishMainThreadWork()
            }
            collector.cancel()

            assertEquals("reloads on return", 1, reloads.get())
            assertEquals(1, newCards())
        }
    }

    private fun finishMainThreadWork() {
        advanceRobolectricLooper()
        composeRule.waitForIdle()
        advanceRobolectricLooper()
    }

    @Test
    fun `returning to the study screen sets up its whiteboard once`() {
        StudyScreenRepository().isWhiteboardEnabled = true
        withDeckPicker(deckCount = 0, withCards = true) { deckPicker ->
            val reviewer = deckPicker.openReviewer()
            val listeners = { reviewer.viewModel.whiteboardDrawingShownFlow.subscriptionCount.value }
            // each listener is added on the main thread as the whiteboard's view starts
            advanceRobolectricLooperUntil { listeners() > 0 }
            finishMainThreadWork()
            val listenersAtFirst = listeners()

            deckPicker.coverWithMediaCheck(reviewer)
            advanceRobolectricLooperUntil { listeners() > 0 }
            finishMainThreadWork()

            assertEquals(listenersAtFirst, listeners())
        }
    }

    @Test
    fun `instant share dispatches to the existing host and opens the full editor there`() {
        val host = openFullEditorFromInstantShare("Shared instant note")
        host.onBackPressedDispatcher.onBackPressed()
        composeRule.onNodeWithText(host.getString(CommonString.discard)).performClick()
        composeRule.waitUntil(10_000) { host.currentScreenFragment is MediaCheckFragment }
        assertTrue(shadowOf(host).isTaskMovedToBack)
    }

    @Test
    fun `saving shared text in the full editor returns to the sender`() =
        runTest {
            val text = "A shared note saved in the full editor"
            val host = openFullEditorFromInstantShare(text)
            val notesBefore = col.noteCount()
            val add = host.getString(CommonString.menu_add)
            composeRule.onNode(hasText(add) and hasClickAction()).performClick()

            advanceUntilIdle()
            composeRule.waitUntil(10_000) {
                advanceRobolectricLooper()
                host.currentScreenFragment is MediaCheckFragment
            }
            assertEquals(notesBefore + 1, col.noteCount())
            assertTrue(shadowOf(host).isTaskMovedToBack)
        }

    private fun openFullEditorFromInstantShare(text: String): DeckPicker {
        ensureCollectionLoadIsSynchronous()
        BackupManagerTestUtilities.setupSpaceForBackup(targetContext)
        setIntroductionSlidesShown(true)
        val controller = startActivityControllerNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        val host = controller.get()
        host.viewModel.awaitStartup()
        host.startActivity(MediaCheckFragment.getIntent(host))
        composeRule.waitUntil(10_000) { host.currentScreenFragment is MediaCheckFragment }

        val shared =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
        val entry =
            Robolectric.buildActivity(InstantNoteEditorActivity::class.java, shared).use { controller ->
                val handler = controller.create().get()
                assertTrue(handler.isFinishing)
                shadowOf(handler).nextStartedActivity
            }
        assertEquals(DeckPicker::class.java.name, entry.component?.className)
        controller.pause().newIntent(entry).resume()
        val openEditor = composeRule.onNodeWithContentDescription(getResourceString(CommonString.open_note_editor))
        openEditor.assertIsDisplayed().performClick()
        composeRule.waitUntil(10_000) { host.currentScreenFragment is NoteEditorPaneFragment }
        assertEquals(
            text,
            (host.currentScreenFragment as NoteEditorPaneFragment).launchIntent.getStringExtra(Intent.EXTRA_TEXT),
        )
        assertNull(shadowOf(host).nextStartedActivity)
        return host
    }

    @Test
    fun `first run opens Welcome and continues to Decks in the same activity`() {
        setIntroductionSlidesShown(false)
        val deckPicker = startActivityNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        assertNull(shadowOf(deckPicker).nextStartedActivity)
        composeRule.onNodeWithText(deckPicker.getString(CommonString.paper_welcome_create_deck)).performScrollTo().performClick()
        advanceRobolectricLooper()

        composeRule.onAllNodesWithText(deckPicker.getString(CommonString.paper_dialog_deck_name)).onFirst().assertExists()

        composeRule.onAllNodesWithText("Decks").onFirst().assertIsDisplayed()
        assertFalse(deckPicker.isFinishing)
        assertNull(shadowOf(deckPicker).nextStartedActivity)
    }

    /** Steps through a change of screen by hand: the clock stands still otherwise */
    private fun inSteps(block: () -> Unit) {
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        block()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    private fun after(millis: Long) {
        // what a frame finds out, such as the new current screen, has to reach the next one
        repeat((millis / 16).toInt()) {
            composeRule.mainClock.advanceTimeByFrame()
            advanceRobolectricLooper()
        }
    }

    private fun DeckPicker.openMediaCheck(): MediaCheckFragment {
        startActivity(MediaCheckFragment.getIntent(this))
        composeRule.waitUntil(10_000) { (currentScreenFragment as? MediaCheckFragment)?.view != null }
        return currentScreenFragment as MediaCheckFragment
    }

    @Test
    fun `a screen that is left is drawn until it has gone, but no longer the current one`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val mediaCheck = deckPicker.openMediaCheck()
            inSteps {
                deckPicker.onBackPressedDispatcher.onBackPressed()
                after(100)
                assertNull(deckPicker.currentScreenFragment)
                assertTrue("still drawn", mediaCheck.view?.isAttachedToWindow == true)
                assertFalse("its menu and keys are gone", mediaCheck.isResumed)

                after(300)
                assertNull(mediaCheck.view)
                assertFalse(mediaCheck.isAdded)
            }
        }

    @Test
    fun `a screen that is covered is gone as soon as it is out of sight`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val decks = deckPicker.binding.deckPickerContentWrapper!!
            inSteps {
                deckPicker.startActivity(MediaCheckFragment.getIntent(deckPicker))
                after(48)
                assertTrue(deckPicker.currentScreenFragment is MediaCheckFragment)
                assertTrue("still drawn", decks.isShown)
                // NavHost would hold it for longer, in case the new page is slow
                after(200)
                assertFalse(decks.isShown)
            }
        }

    @Test
    fun `with animations removed a change of screen is a cut`() {
        setSystemAnimationsEnabled(false)
        withDeckPicker(deckCount = 1) { deckPicker ->
            val mediaCheck = deckPicker.openMediaCheck()
            inSteps {
                deckPicker.onBackPressedDispatcher.onBackPressed()
                after(64)
                assertNull(mediaCheck.view)
                assertTrue(deckPicker.binding.deckPickerContentWrapper!!.isShown)
            }
        }
    }

    @Test
    fun `a result arrives once, when its screen is left`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val results = mutableListOf<Int>()
            val launcher =
                deckPicker.activityResultRegistry.register("test", ActivityResultContracts.StartActivityForResult()) {
                    results += it.resultCode
                }
            launcher.launch(MediaCheckFragment.getIntent(deckPicker))
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment?.view != null }
            val screen = deckPicker.currentScreenFragment!!
            inSteps {
                screen.finishScreen(Activity.RESULT_OK)
                after(60)
                assertEquals(listOf(Activity.RESULT_OK), results)
                // as when a button of the page that leaves is tapped again
                screen.finishScreen(Activity.RESULT_CANCELED)
                after(400)
            }
            assertEquals(listOf(Activity.RESULT_OK), results)
            assertNull(deckPicker.currentScreenFragment)
        }

    @Test
    fun `a second change of screen before the first has ended leads to the last one`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val first = deckPicker.openMediaCheck()
            inSteps {
                deckPicker.onBackPressedDispatcher.onBackPressed()
                after(60)
                deckPicker.startActivity(MediaCheckFragment.getIntent(deckPicker))
                after(60)
                deckPicker.startActivity(ScheduleRemindersFragment.getIntent(deckPicker, ReviewReminderScope.Global))
                after(60)
            }
            assertTrue(deckPicker.currentScreenFragment is ScheduleRemindersFragment)
            assertTrue(deckPicker.currentScreenFragment!!.isResumed)
            assertFalse(first.isAdded)
            assertFalse(deckPicker.binding.deckPickerContentWrapper!!.isShown)

            repeat(2) { deckPicker.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitUntil(10_000) { deckPicker.binding.deckPickerContentWrapper!!.isShown }
            assertNull(deckPicker.currentScreenFragment)
        }

    @Test
    fun `a screen that was leaving when the activity was recreated does not come back`() {
        val controller = startDeckPicker()
        controller.get().openMediaCheck()
        inSteps {
            controller.get().onBackPressedDispatcher.onBackPressed()
            after(60)
            controller.recreate()
            advanceRobolectricLooper()
        }
        val deckPicker = controller.get()
        composeRule.waitUntil(10_000) { deckPicker.binding.deckPickerContentWrapper!!.isShown }
        assertNull(deckPicker.currentScreenFragment)
        assertEquals(emptyList<Fragment>(), deckPicker.supportFragmentManager.fragments.filterIsInstance<MediaCheckFragment>())
    }

    @Test
    fun `the Back gesture shows where it leads from a Note without changes, and can be let go`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val note = addBasicNote("Saved text", "Answer")
            val (pane, editor) =
                deckPicker.openNoteEditor(NoteEditorDestination.EditSelection(note.cardIds(col), TransitionDirection.DEFAULT))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            val decks = deckPicker.binding.deckPickerContentWrapper!!

            deckPicker.holdBackGesture()
            assertTrue("Decks show behind the Note", decks.isShown)
            assertEquals(pane, deckPicker.currentScreenFragment)
            deckPicker.onBackPressedDispatcher.dispatchOnBackCancelled()
            composeRule.waitForIdle()
            advanceRobolectricLooper()
            assertFalse("the Note is back in its place", decks.isShown)
            assertTrue(pane.isResumed)

            editor.getFieldForTest(0).setText("Unsaved text")
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            deckPicker.holdBackGesture()
            assertFalse("a draft is asked about first", decks.isShown)
            deckPicker.onBackPressedDispatcher.onBackPressed()
            composeRule.onNodeWithText(deckPicker.getString(CommonString.discard)).performClick()
            composeRule.waitUntil(10_000) { decks.isShown && deckPicker.currentScreenFragment == null }
        }

    private fun DeckPicker.holdBackGesture() {
        onBackPressedDispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT))
        onBackPressedDispatcher.dispatchOnBackProgressed(BackEventCompat(200f, 300f, 0.5f, BackEventCompat.EDGE_LEFT))
        composeRule.waitForIdle()
        advanceRobolectricLooper()
    }

    @Test
    fun `the study screen stays until the finished one has something to say`() =
        withDeckPicker(deckCount = 1, withCards = true) { deckPicker ->
            val reviewer = deckPicker.openReviewer()
            // while Cards are left, the finished screen leads back to them
            col.sched.suspendCards(col.findCards(""))
            inSteps {
                reviewer.finishScreen(ReviewerFragment.RESULT_NO_MORE_CARDS)
                StudyCompletionUi.openFinishedScreen(deckPicker)
                repeat(20) { if (deckPicker.currentScreenFragment !is FinishedFragment) after(16) }
                assertTrue("shows ${deckPicker.currentScreenFragment}", deckPicker.currentScreenFragment is FinishedFragment)
                assertTrue("no empty canvas between the two", reviewer.view?.isAttachedToWindow == true)
                after(600)
                assertNull(reviewer.view)
            }
            assertTrue(deckPicker.currentScreenFragment!!.isResumed)
        }

    @Test
    fun `what is touched on a page that leaves is the page in front`() {
        val front = View(targetContext).apply { isClickable = true }
        val page = PageView(targetContext, View.generateViewId())
        var touches = 0
        front.setOnTouchListener { _, _ -> (++touches > 0) }
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 5f, 5f, 0)

        page.dispatchTouchEvent(down)
        assertEquals(0, touches)
        page.handsOverTo = { front }
        page.dispatchTouchEvent(down)
        assertEquals(1, touches)
    }
}
