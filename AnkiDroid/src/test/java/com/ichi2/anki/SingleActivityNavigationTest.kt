// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.browser.CardBrowserPaneFragment
import com.ichi2.anki.browser.IdsFile
import com.ichi2.anki.browser.toIntent
import com.ichi2.anki.common.destinations.BrowserDestination
import com.ichi2.anki.common.destinations.NoteEditorDestination
import com.ichi2.anki.common.ui.TransitionDirection
import com.ichi2.anki.instantnoteeditor.InstantNoteEditorActivity
import com.ichi2.anki.mediacheck.MediaCheckFragment
import com.ichi2.anki.noteeditor.toIntent
import com.ichi2.anki.pages.PageFragment
import com.ichi2.anki.previewer.PreviewerFragment
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import com.ichi2.testutils.BackupManagerTestUtilities
import com.ichi2.testutils.createTransientDirectory
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
class SingleActivityNavigationTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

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
    }

    @Test
    fun `a hosted browser search retains a visible parent for feedback`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val search = BrowserDestination.Search(query = "is:new", allDecks = false).toIntent(deckPicker)
            deckPicker.startActivity(search)
            composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment is CardBrowserPaneFragment }

            composeRule.onNode(hasText("Browse") and !hasTestTag("tab-browser")).assertIsDisplayed()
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
        composeRule.onNode(hasText("Browse") and !hasTestTag("tab-browser")).assertIsDisplayed()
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
}
