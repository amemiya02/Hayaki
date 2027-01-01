// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.os.SystemClock
import android.text.Layout
import android.view.KeyEvent
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.edit
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.Insets
import androidx.core.net.toUri
import androidx.core.view.ContentInfoCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.size
import androidx.fragment.app.commitNow
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.GeneralClickAction
import androidx.test.espresso.action.Press
import androidx.test.espresso.action.Tap
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.filters.SdkSuppress
import anki.backend.backendError
import anki.collection.opChanges
import anki.scheduler.CardAnswer.Rating
import app.cash.turbine.test
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.browser.CardBrowserFragment
import com.ichi2.anki.common.crashreporting.CrashReportService
import com.ichi2.anki.common.crashreporting.CrashReporter
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.common.utils.annotation.KotlinCleanup
import com.ichi2.anki.deckpicker.DeckFilters
import com.ichi2.anki.deckpicker.DeckPickerViewModel
import com.ichi2.anki.deckpicker.SyncIconState
import com.ichi2.anki.deckpicker.filterAndFlattenDisplay
import com.ichi2.anki.dialogs.DatabaseErrorDialog
import com.ichi2.anki.dialogs.DatabaseErrorDialog.DatabaseErrorDialogType
import com.ichi2.anki.dialogs.DeckPickerConfirmDeleteDeckDialog
import com.ichi2.anki.dialogs.DeckPickerContextMenu.DeckPickerContextMenuOption
import com.ichi2.anki.dialogs.DeckPickerContextMenuResult
import com.ichi2.anki.dialogs.SyncErrorDialog
import com.ichi2.anki.dialogs.setDeckPickerContextMenuResult
import com.ichi2.anki.introduction.WelcomeFragment
import com.ichi2.anki.libanki.Consts.DEFAULT_DECK_ID
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.navigation.AnkiDroidNavigator
import com.ichi2.anki.observability.ChangeManager
import com.ichi2.anki.preferences.AdvancedSettingsFragment
import com.ichi2.anki.preferences.PreferencesFragment
import com.ichi2.anki.reviewreminders.ScheduleRemindersFragment
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.study.FinishedFragment
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.utils.Destination
import com.ichi2.anki.utils.ext.defaultConfig
import com.ichi2.anki.utils.ext.dismissAllDialogFragments
import com.ichi2.testutils.BackendEmulatingOpenConflict
import com.ichi2.testutils.BackupManagerTestUtilities
import com.ichi2.testutils.common.Flaky
import com.ichi2.testutils.common.OS
import com.ichi2.testutils.dispatchTouch
import com.ichi2.testutils.ext.addBasicNoteWithOp
import com.ichi2.testutils.ext.menu
import com.ichi2.testutils.ext.snackbarText
import com.ichi2.testutils.revokeWritePermissions
import com.ichi2.testutils.withWritePermissions
import com.ichi2.ui.AccessibleSearchView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import net.ankiweb.rsdroid.BackendException.BackendDbException.BackendDbCorruptException
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.instanceOf
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.notNullValue
import org.hamcrest.Matchers.nullValue
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

typealias ContextMenuOption = DeckPickerContextMenuOption

@KotlinCleanup("SPMockBuilder")
@RunWith(ParameterizedRobolectricTestRunner::class)
class DeckPickerTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @ParameterizedRobolectricTestRunner.Parameter
    @JvmField // required for Parameter
    var qualifiers: String? = null

    companion object {
        @ParameterizedRobolectricTestRunner.Parameters
        @JvmStatic // required for initParameters
        fun initParameters(): Collection<String> = listOf("normal", "xlarge")
    }

    @Before
    fun before() {
        RuntimeEnvironment.setQualifiers(qualifiers)
        setIntroductionSlidesShown(true)
    }

    @Test
    fun `study shortcut on hidden Default shows the empty deck message`() {
        val other = addDeck("Other")
        col.setDeck(listOf(addBasicNote().firstCard().id), other)
        assertEquals(DEFAULT_DECK_ID, col.decks.selected())
        assertThat(col.sched.deckDueTree().find(DEFAULT_DECK_ID), nullValue())

        deckPicker {
            advanceRobolectricLooperUntil { visibleDeckCount == 1 }
            shadowOf(this).clearNextStartedActivities()

            assertTrue(onKeyUp(KeyEvent.KEYCODE_S, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_S)))
            advanceRobolectricLooperUntil { snackbarText == getString(CommonString.empty_deck) }

            assertEquals(DEFAULT_DECK_ID, col.decks.selected())
            assertThat(shadowOf(this).nextStartedActivity, nullValue())
        }
    }

    @Test
    fun `study shortcut on an empty filtered deck opens the finished screen`() {
        addBasicNote()
        val filtered = col.decks.newFiltered("Filtered")
        BackupManagerTestUtilities.setupSpaceForBackup(targetContext)
        getPreferences().edit { putBoolean("backupPromptDisabled", true) }

        deckPicker {
            advanceRobolectricLooperUntil { visibleDeckCount == 2 }
            shadowOf(this).clearNextStartedActivities()

            assertTrue(onKeyUp(KeyEvent.KEYCODE_S, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_S)))
            composeRule.waitUntil(10_000) {
                ShadowLooper.idleMainLooper()
                currentScreenFragment is FinishedFragment
            }
            assertThat(shadowOf(this).nextStartedActivity, nullValue())
            assertEquals(filtered, col.decks.selected())
        }
    }

    @Test
    fun `receiving opExecuted call doesn't crash if ViewModel is not yet initialized`() {
        // Instantiate DeckPicker directly to simulate a state where the object exists,
        // but Android lifecycle callback (onCreate) have not yet executed.
        DeckPicker()

        assertDoesNotThrow { ChangeManager.notifySubscribers(opChanges { studyQueues = true }, null) }
    }

    @Test
    @SuppressLint("UseKtx")
    fun getPreviousVersionUpgradeFrom201to292() {
        val newVersion = 20900302 // 2.9.2
        val preferences = mock(SharedPreferences::class.java)
        whenever(preferences.getLong(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION, newVersion.toLong()))
            .thenThrow(ClassCastException::class.java)
        whenever(preferences.getInt(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION, newVersion))
            .thenThrow(ClassCastException::class.java)
        whenever(preferences.getString(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION, ""))
            .thenReturn("2.0.1")
        val editor = mock(SharedPreferences.Editor::class.java)
        whenever(preferences.edit()).thenReturn(editor)
        val updated = mock(SharedPreferences.Editor::class.java)
        whenever(editor.remove(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION)).thenReturn(updated)
        ActivityScenario.launch(DeckPicker::class.java).use { scenario ->
            scenario.onActivity { deckPicker: DeckPicker ->
                val previousVersion =
                    deckPicker.viewModel.getPreviousVersion(preferences, newVersion.toLong())
                assertEquals(0, previousVersion)
            }
        }
        verify(editor, times(1)).remove(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION)
        verify(updated, times(1)).apply()
    }

    @Test
    @SuppressLint("UseKtx")
    fun getPreviousVersionUpgradeFrom202to292() {
        val newVersion: Long = 20900302 // 2.9.2
        val preferences = mock(SharedPreferences::class.java)
        whenever(preferences.getLong(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION, newVersion))
            .thenThrow(ClassCastException::class.java)
        whenever(preferences.getInt(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION, 20900203))
            .thenThrow(ClassCastException::class.java)
        whenever(preferences.getString(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION, ""))
            .thenReturn("2.0.2")
        val editor = mock(SharedPreferences.Editor::class.java)
        whenever(preferences.edit()).thenReturn(editor)
        val updated = mock(SharedPreferences.Editor::class.java)
        whenever(editor.remove(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION)).thenReturn(updated)
        ActivityScenario.launch(DeckPicker::class.java).use { scenario ->
            scenario.onActivity { deckPicker: DeckPicker ->
                val previousVersion = deckPicker.viewModel.getPreviousVersion(preferences, newVersion)
                assertEquals(40, previousVersion)
            }
        }
        verify(editor, times(1)).remove(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION)
        verify(updated, times(1)).apply()
    }

    @Test
    @SuppressLint("UseKtx")
    fun getPreviousVersionUpgradeFrom281to291() {
        val prevVersion = 20800301 // 2.8.1
        val newVersion: Long = 20900301 // 2.9.1
        val preferences = mock(SharedPreferences::class.java)
        whenever(preferences.getLong(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION, newVersion))
            .thenThrow(ClassCastException::class.java)
        whenever(preferences.getInt(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION, 20900203))
            .thenReturn(prevVersion)
        val editor = mock(SharedPreferences.Editor::class.java)
        whenever(preferences.edit()).thenReturn(editor)
        val updated = mock(SharedPreferences.Editor::class.java)
        whenever(editor.remove(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION)).thenReturn(updated)
        ActivityScenario.launch(DeckPicker::class.java).use { scenario ->
            scenario.onActivity { deckPicker: DeckPicker ->
                val previousVersion = deckPicker.viewModel.getPreviousVersion(preferences, newVersion)
                assertEquals(prevVersion.toLong(), previousVersion)
            }
        }
        verify(editor, times(1)).remove(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION)
        verify(updated, times(1)).apply()
    }

    @Test
    fun getPreviousVersionUpgradeFrom291to292() {
        val prevVersion: Long = 20900301 // 2.9.1
        val newVersion: Long = 20900302 // 2.9.2
        val preferences = mock(SharedPreferences::class.java)
        whenever(preferences.getLong(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION, newVersion))
            .thenReturn(prevVersion)
        val editor = mock(SharedPreferences.Editor::class.java)
        whenever(preferences.edit()).thenReturn(editor)
        ActivityScenario.launch(DeckPicker::class.java).use { scenario ->
            scenario.onActivity { deckPicker: DeckPicker ->
                val previousVersion = deckPicker.viewModel.getPreviousVersion(preferences, newVersion)
                assertEquals(prevVersion, previousVersion)
            }
        }
        verify(editor, never()).remove(DeckPickerViewModel.PREF_LAST_UPGRADE_VERSION)
    }

    @Test
    fun limitAppliedAfterReview() {
        val sched = col.sched
        val dconf = col.decks.defaultConfig
        assertNotNull(dconf)
        dconf.new.perDay = 10
        col.decks.save(dconf)
        for (i in 0..10) {
            addBasicNote("Which card is this ?", i.toString())
        }
        // This set a card as current card
        sched.card
        ensureCollectionLoadIsSynchronous()

        deckPicker {
            assertEquals(
                10,
                dueTree!!
                    .children[0]
                    .newCount
                    .toLong(),
            )
        }
    }

    @Test
    fun confirmDeckDeletionDeletesEmptyDeck() {
        val did = addDeck("Hello World")
        assertThat("Deck was added", col.decks.count(), equalTo(2))
        deckPicker {
            viewModel.deleteDeck(did).join()
            assertThat("deck was deleted", col.decks.count(), equalTo(1))
        }
    }

    @Test
    fun `deleting a deck blocks deck selection while collection access is queued`() =
        runTest {
            val deleted = addDeck("Deleted")
            val other = addDeck("Other")
            val selected = col.decks.selected()
            lateinit var deckPicker: DeckPicker
            withDeckPicker(deckCount = 0) { deckPicker = it }
            deckPicker.awaitVisibleDecks(listOf(deleted, other))

            val deletion =
                withQueuedCollectionAccess {
                    deckPicker.deleteDeck(deleted).also {
                        // a tap through the window, which ignores touches while the deletion runs
                        val other =
                            composeRule
                                .onNodeWithText("Other")
                                .fetchSemanticsNode()
                                .boundsInRoot.center
                        onView(withId(R.id.deck_list)).perform(
                            GeneralClickAction(Tap.SINGLE, { view ->
                                val origin = IntArray(2).also(view::getLocationOnScreen)
                                floatArrayOf(origin[0] + other.x, origin[1] + other.y)
                            }, Press.FINGER, 0, 0),
                        )
                    }
                }
            deletion.join()

            assertEquals("a deck was selected while deleting", selected, col.decks.selected())
        }

    @Test
    fun `Delete shortcut requests confirmation only in tablet layout`() {
        val deckName = "Deck to delete"
        val deckId = addDeck(deckName, setAsSelected = true)
        col.setDeck(listOf(addBasicNote().firstCard().id), deckId)

        deckPicker {
            val handled = onKeyUp(KeyEvent.KEYCODE_DEL, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
            if (!fragmented) {
                assertFalse(handled)
                assertTrue(supportFragmentManager.fragments.none { it is DeckPickerConfirmDeleteDeckDialog })
                return@deckPicker
            }

            assertTrue(handled)
            advanceRobolectricLooperUntil {
                supportFragmentManager.fragments.any { it is DeckPickerConfirmDeleteDeckDialog && it.dialog?.isShowing == true }
            }
            composeRule.onNodeWithText(getString(CommonString.delete_deck_title)).assertIsDisplayed()
            composeRule.onNode(hasText(deckName, substring = true) and hasAnyAncestor(isDialog())).assertIsDisplayed()
            assertEquals(deckId, col.decks.byName(deckName)?.id)
            assertEquals(1, col.cardCount())

            composeRule.onNodeWithText(TR.sentenceCase.deleteDeck).performClick()
            advanceRobolectricLooperUntil { col.decks.byName(deckName) == null }
            assertEquals(0, col.cardCount())
        }
    }

    @Test
    fun databaseLockedTest() {
        // don't call .onCreate
        val controller = Robolectric.buildActivity(DeckPickerEx::class.java, Intent())
        saveControllerForCleanup(controller)
        val deckPicker = controller.get()
        deckPicker.handleStartupFailure(InitialActivity.StartupFailure.DatabaseLocked)
        assertThat(
            deckPicker.databaseErrorDialog,
            equalTo(DatabaseErrorDialogType.DIALOG_DB_LOCKED),
        )
    }

    /**
     * The 'Database Locked' dialog offers Settings, opened at the Advanced screen, where
     * changing the 'AnkiDroid directory' resolves the conflict (#21051). Without it, the
     * dialog's only button quits the app, contradicting the guidance in its own message.
     */
    @Test
    fun `database locked dialog links to Advanced settings`() {
        val deckPicker = startRegularActivity<DeckPicker>()
        deckPicker.showDatabaseErrorDialog(DatabaseErrorDialogType.DIALOG_DB_LOCKED)
        deckPicker.supportFragmentManager.executePendingTransactions()
        advanceRobolectricLooper()

        val settingsButton =
            composeRule.onNode(hasText(getResourceString(CommonString.settings)) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        shadowOf(deckPicker).clearNextStartedActivities()
        settingsButton.performClick()
        advanceRobolectricLooper()

        composeRule.waitUntil(10_000) {
            (deckPicker.currentScreenFragment as? PreferencesFragment)?.currentPage is AdvancedSettingsFragment
        }
        assertThat(shadowOf(deckPicker).nextStartedActivity, nullValue())
    }

    /** Until the storage setup flow exists (#19552), the user gets recovery options, not a crash */
    @Test
    fun `storage undecided shows load-failure options rather than crashing`() {
        // don't call .onCreate
        val controller = Robolectric.buildActivity(DeckPickerEx::class.java, Intent())
        saveControllerForCleanup(controller)
        val deckPicker = controller.get()
        deckPicker.handleStartupFailure(InitialActivity.StartupFailure.StorageUndecided)
        assertThat(
            deckPicker.databaseErrorDialog,
            equalTo(DatabaseErrorDialogType.DIALOG_LOAD_FAILED),
        )
    }

    @Test
    fun databaseLockedWithPermissionIntegrationTest() {
        val originalCrashReporter = CrashReportService.getReporter()
        val crashReporter = mock(CrashReporter::class.java)
        CrashReportService.setReporter(crashReporter)
        try {
            BackendEmulatingOpenConflict.enable()
            InitialActivityWithConflictTest.setupForDatabaseConflict()
            val d =
                super.startActivityNormallyOpenCollectionWithIntent(
                    DeckPickerEx::class.java,
                    Intent(),
                )
            assertThat(
                "A specific dialog for a conflict should be shown",
                d.databaseErrorDialog,
                equalTo(DatabaseErrorDialogType.DIALOG_DB_LOCKED),
            )
            verifyNoInteractions(crashReporter)
        } finally {
            CrashReportService.setReporter(originalCrashReporter)
            BackendEmulatingOpenConflict.disable()
            InitialActivityWithConflictTest.setupForDefault()
        }
    }

    @Test
    @Ignore("Flaky. Try to unflake now we're using coroutines")
    fun databaseLockedNoPermissionIntegrationTest() {
        // no permissions -> grant permissions -> db locked
        try {
            InitialActivityWithConflictTest.setupForDefault()
            BackendEmulatingOpenConflict.enable()

            deckPickerEx {
                // grant permissions
                InitialActivityWithConflictTest.setupForDatabaseConflict()
                onStoragePermissionGranted()
                assertThat(
                    "A specific dialog for a conflict should be shown",
                    databaseErrorDialog,
                    equalTo(DatabaseErrorDialogType.DIALOG_DB_LOCKED),
                )
            }
        } finally {
            BackendEmulatingOpenConflict.disable()
            InitialActivityWithConflictTest.setupForDefault()
        }
    }

    @Test
    fun doNotShowOptionsMenuWhenCollectionInaccessible() =
        withNullCollection {
            deckPicker {
                viewModel.refreshMenuState()
                assertThat(
                    "Options menu not displayed when collection is inaccessible",
                    viewModel.optionsMenuState,
                    equalTo(null),
                )
            }
        }

    @Test
    fun showOptionsMenuWhenCollectionAccessible() =
        withWritePermissions {
            deckPicker {
                viewModel.refreshMenuState()
                assertThat(
                    "Options menu displayed when collection is accessible",
                    viewModel.optionsMenuState,
                    notNullValue(),
                )
            }
        }

    @Test
    fun onResumeLoadCollectionFailureWithInaccessibleCollection() {
        revokeWritePermissions()
        withNullCollection {
            deckPicker {
                // Neither collection, not its models will be initialized without storage permission

                // assert: Lazy Collection initialization CollectionTask.LoadCollectionComplete fails
                assertFailsWith<Exception> { getColUnsafe }
            }
        }
    }

    @Test
    fun onResumeLoadCollectionSuccessWithAccessibleCollection() =
        withWritePermissions {
            deckPicker {
                assertThat(
                    "Collection initialization ensured by CollectionTask.LoadCollectionComplete",
                    getColUnsafe,
                    notNullValue(),
                )
                assertThat(
                    "Collection Models Loaded",
                    getColUnsafe.notetypes,
                    notNullValue(),
                )
            }
        }

    @Test
    fun `ContextMenu starts expected dialogs when specific options are selected`() =
        deckPicker {
            val didA = addDeck("Deck 1")
            addNoteToDeck(didA)

            selectContextMenuOption(ContextMenuOption.RENAME_DECK, didA)
            assertDialogTitleEquals("Rename deck")
            dismissAllDialogFragments()

            selectContextMenuOption(ContextMenuOption.CREATE_SUBDECK, didA)
            assertDialogTitleEquals("Create subdeck")
            dismissAllDialogFragments()

            selectContextMenuOption(ContextMenuOption.CUSTOM_STUDY, didA)
            assertDialogTitleEquals("Custom study")
            dismissAllDialogFragments()

//            TODO test code enters in a recursion in BasicItemSelectedListener inside ExportDialog
//            supportFragmentManager.selectContextMenuOption(DeckPickerContextMenuOption.EXPORT_DECK, didA)
//            assertAlertDialogTitleEquals("Export")
//            dismissAllDialogFragments()
        }

    /** Simulates a selection in the context menu by setting the specific result in FragmentManager */
    private fun DeckPicker.selectContextMenuOption(
        option: DeckPickerContextMenuOption,
        deckId: DeckId,
    ) = supportFragmentManager.setDeckPickerContextMenuResult(
        DeckPickerContextMenuResult(deckId = deckId, option = option),
    )

    private fun assertDialogTitleEquals(expectedTitle: String) {
        composeRule.onNode(hasText(expectedTitle) and hasAnyAncestor(isDialog())).assertIsDisplayed()
    }

    /** Phones always navigate with the bottom bar; large screens keep the side drawer */
    private fun withBottomNavigationEnabled(action: () -> Unit) = action()

    private fun DeckPicker.openEmbeddedCardBrowser(): CardBrowserFragment {
        val bar = findViewById<DeckBottomBar>(R.id.bottom_navigation)
        composeRule.waitUntil(10_000) { bar.isShown && deckPickerBinding.deckList.isShown }
        composeRule.onNodeWithTag("tab-browser").performClick()
        composeRule.waitUntil(10_000) { currentScreenFragment is CardBrowserFragment }
        return currentScreenFragment as CardBrowserFragment
    }

    /** Long-presses the Deck named [name] on the deck list, and waits for it to become the current Deck */
    private fun DeckPicker.longPressDeck(name: String) {
        advanceRobolectricLooperUntil(lazyMessage = { "Deck '$name' was not shown" }) {
            composeRule.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(name).performTouchInput { longClick() }
        advanceRobolectricLooperUntil { displayedDecks.single { it.lastDeckNameComponent == name }.isSelected }
    }

    private fun keyDownEvent(
        keyCode: Int,
        modifiers: Int,
    ): KeyEvent = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, 0, modifiers)

    @Test
    fun `ContextMenu starts expected activities when specific options are selected`() =
        deckPicker {
            suspend fun DeckPicker.selectContextMenuOptionForActivity(
                option: ContextMenuOption,
                deckId: DeckId,
            ): Intent {
                var result: Any? = null
                merge(viewModel.flowOfDestination, viewModel.flowOfNavigate).test(1.seconds) {
                    selectContextMenuOption(option, deckId)
                    result = awaitItem()
                }
                return when (val emitted = result!!) {
                    is Destination -> emitted.toIntent(this)
                    is com.ichi2.anki.common.destinations.Destination -> AnkiDroidNavigator.toIntent(emitted)
                    else -> error("Unexpected destination type: $emitted")
                }
            }

            val didA = addDeck("Deck 1")
            val didDynamicA = addDynamicDeck("Deck Dynamic 1")

            val noteEditor = selectContextMenuOptionForActivity(DeckPickerContextMenuOption.ADD_CARD, didA)
            assertEquals("com.ichi2.anki.NoteEditorActivity", noteEditor.component!!.className)
            onBackPressedDispatcher.onBackPressed()

            val browser = selectContextMenuOptionForActivity(DeckPickerContextMenuOption.BROWSE_CARDS, didA)
            assertEquals("com.ichi2.anki.CardBrowser", browser.component!!.className)
            onBackPressedDispatcher.onBackPressed()

            // select deck options for a normal deck
            val deckOptionsNormal = selectContextMenuOptionForActivity(DeckPickerContextMenuOption.DECK_OPTIONS, didA)
            assertEquals("com.ichi2.anki.SingleFragmentActivity", deckOptionsNormal.component!!.className)
            onBackPressedDispatcher.onBackPressed()

            // select deck options for a dynamic deck
            val deckOptionsDynamic = selectContextMenuOptionForActivity(DeckPickerContextMenuOption.DECK_OPTIONS, didDynamicA)
            assertEquals("com.ichi2.anki.utils.ConfigAwareSingleFragmentActivity", deckOptionsDynamic.component!!.className)
            onBackPressedDispatcher.onBackPressed()

            val scheduleReminders = selectContextMenuOptionForActivity(DeckPickerContextMenuOption.SCHEDULE_REMINDERS, didA)
            assertEquals("com.ichi2.anki.utils.ConfigAwareSingleFragmentActivity", scheduleReminders.component!!.className)
            onBackPressedDispatcher.onBackPressed()
        }

    @Test
    fun `ContextMenu opens the study options of its deck, in the pane of a large screen`() =
        deckPicker {
            val didA = addDeck("Deck 1")
            addNoteToDeck(didA)
            updateDeckList()
            advanceRobolectricLooper()

            selectContextMenuOption(ContextMenuOption.STUDY_OPTIONS, didA)
            composeRule.waitUntil(10_000) { getColUnsafe.decks.selected() == didA }
            composeRule.waitUntil(10_000) { fragmented || currentScreenFragment is StudyOptionsFlowFragment }

            assertEquals(!fragmented, currentScreenFragment is StudyOptionsFlowFragment)
        }

    @Test
    fun `ContextMenu deletes deck when selecting DELETE_DECK`() =
        deckPicker {
            val didA = addDeck("Deck 1")
            selectContextMenuOption(ContextMenuOption.DELETE_DECK, didA)
            assertThat(getColUnsafe.decks.allNamesAndIds().map { it.id }, not(containsInAnyOrder(didA)))
        }

    @Test
    fun `ContextMenu creates deck shortcut when selecting CREATE_SHORTCUT`() =
        deckPicker {
            val didA = addDeck("Deck 1")
            selectContextMenuOption(ContextMenuOption.CREATE_SHORTCUT, didA)
            // Wait for the shortcut creation to complete
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertEquals(
                "Deck 1",
                ShortcutManagerCompat.getShortcuts(this, ShortcutManagerCompat.FLAG_MATCH_PINNED).first().shortLabel,
            )
        }

    @Test
    @Flaky(OS.ALL)
    fun `ContextMenu unburied cards when selecting UNBURY`() =
        deckPicker {
            TimeManager.reset()
            // stop 'next day' code running, which calls 'unbury'
            updateDeckList()
            val deckId = addDeck("Deck 1")
            getColUnsafe.decks.select(deckId)
            getColUnsafe.notetypes.byName("Basic")!!.did = deckId
            val card = addBasicNote("front", "back").firstCard()
            getColUnsafe.sched.buryCards(listOf(card.id))
            updateDeckList()
            advanceRobolectricLooper()
            assertEquals(1, visibleDeckCount)
            assertTrue(getColUnsafe.sched.haveBuried(), "Deck should have buried cards")
            selectContextMenuOption(ContextMenuOption.UNBURY, deckId)
            kotlin.test.assertFalse(getColUnsafe.sched.haveBuried())
        }

    @Test
    fun `ContextMenu testDynRebuildAndEmpty`() {
        val cardIds = (0..3).map { addBasicNote("$it", "").firstCard().id }
        assertTrue(allCardsInSameDeck(cardIds, 1))
        val deckId = addDynamicDeck("Deck 1")
        col.sched.rebuildFilteredDeck(deckId)
        assertTrue(allCardsInSameDeck(cardIds, deckId))

        deckPicker(expectedDeckIds = listOf(deckId)) {
            selectContextMenuOptionAndAwait(ContextMenuOption.CUSTOM_STUDY_EMPTY, deckId) {
                allCardsInSameDeck(cardIds, 1)
            }

            selectContextMenuOptionAndAwait(ContextMenuOption.CUSTOM_STUDY_REBUILD, deckId) {
                allCardsInSameDeck(cardIds, deckId)
            }
        }
    }

    @Test
    fun `rebuilding a filtered deck refreshes the deck list - issue 14285`() =
        deckPicker {
            repeat(4) { addBasicNote("$it", "") }
            val deckId = addDynamicDeck("Filtered", search = "")
            selectContextMenuOption(ContextMenuOption.CUSTOM_STUDY_EMPTY, deckId)
            advanceRobolectricLooperUntil { dueTree?.find(deckId)?.newCount == 0 }

            selectContextMenuOption(ContextMenuOption.CUSTOM_STUDY_REBUILD, deckId)

            advanceRobolectricLooperUntil { dueTree?.find(deckId)?.newCount == 4 }
        }

    private suspend fun <T> TestScope.withQueuedCollectionAccess(block: suspend () -> T): T {
        val previousQueue = CollectionManager.setTestDispatcher(StandardTestDispatcher(testScheduler), useReentrantLock = false)
        try {
            return block()
        } finally {
            CollectionManager.setTestDispatcher(previousQueue)
        }
    }

    private fun allCardsInSameDeck(
        cardIds: List<Long>,
        deckId: DeckId,
    ): Boolean = cardIds.all { col.getCard(it).did == deckId }

    @Test
    fun checkDisplayOfStudyOptionsOnTablet() {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        val deckPickerEx =
            super.startActivityNormallyOpenCollectionWithIntent(
                DeckPickerEx::class.java,
                Intent(),
            )
        val studyOptionsFragment =
            deckPickerEx.supportFragmentManager.findFragmentById(R.id.studyoptions_fragment) as StudyOptionsFragment?
        assertThat(
            "Study options should show on start on tablet",
            studyOptionsFragment,
            notNullValue(),
        )
        assertThat(
            "DeckPicker should use the fragmented layout on tablet",
            deckPickerEx.fragmented,
            equalTo(true),
        )
    }

    // Menu invalidation can replace the action view, so resolve it on each access.
    private val DeckPicker.searchView: AccessibleSearchView
        get() = menu().findItem(R.id.deck_picker_action_filter).actionView as AccessibleSearchView

    @Test
    fun `dragging next to the tablet divider resizes the panes`() {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        addBasicNote()
        BackupManagerTestUtilities.setupSpaceForBackup(targetContext)
        getPreferences().edit { putBoolean("backupPromptDisabled", true) }
        val deckPicker = startActivityNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        val divider = requireNotNull(deckPicker.binding.resizingDivider)
        val deckPickerPane = deckPicker.deckPickerBinding.root
        val studyPane = requireNotNull(deckPicker.binding.studyoptionsFragment)
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            divider.isShown && divider.width > 0 && divider.height > 0 && deckPicker.sidePanel?.view?.isShown == true
        }
        val deckWidthBefore = deckPickerPane.width
        val studyWidthBefore = studyPane.width
        val location = IntArray(2).also { divider.getLocationInWindow(it) }
        val startX = location[0] + divider.width / 2f - 16 * divider.resources.displayMetrics.density
        val y = location[1] + divider.height / 2f
        val window = deckPicker.window.decorView
        val downTime = SystemClock.uptimeMillis()

        fun sendTouch(
            action: Int,
            x: Float,
            elapsed: Long,
        ) {
            val event = MotionEvent.obtain(downTime, downTime + elapsed, action, x, y, 0)
            try {
                window.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }

        sendTouch(MotionEvent.ACTION_DOWN, startX, 0L)
        for (step in 1..10) {
            sendTouch(MotionEvent.ACTION_MOVE, startX + step * 10f, step * 10L)
        }
        sendTouch(MotionEvent.ACTION_UP, startX + 100f, 200L)

        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            deckPickerPane.width > deckWidthBefore && studyPane.width < studyWidthBefore
        }
    }

    @Test
    fun `deck search stays open while filtering`() {
        addBasicNote()
        repeat(10) { addDeck("Test Deck $it") }

        deckPicker {
            val searchItem = menu().findItem(R.id.deck_picker_action_filter)
            assertTrue(searchItem.isVisible)
            assertTrue(searchItem.expandActionView())

            for ((query, expectedCount) in listOf("s" to 10, "Test Deck 1" to 1, "missing" to 0, "" to 11)) {
                searchView.setQuery(query, false)
                advanceRobolectricLooperUntil(
                    lazyMessage = { "Query '$query' shows $visibleDeckCount decks, expected $expectedCount" },
                ) { visibleDeckCount == expectedCount }

                val currentSearchItem = menu().findItem(R.id.deck_picker_action_filter)
                assertTrue(currentSearchItem.isActionViewExpanded, "Search should stay open for '$query'")
                assertEquals(query, searchView.query.toString())
            }
        }
    }

    @Test
    fun `deck search keeps a visible field when the menu is refreshed`() {
        addBasicNote()
        repeat(10) { addDeck("Test Deck $it") }

        deckPicker {
            assertTrue(menu().findItem(R.id.deck_picker_action_filter).expandActionView())
            composeRule.waitUntil(10_000) { searchView.isAttachedToWindow }
            searchView.setQuery("Test Deck 1", false)
            advanceRobolectricLooperUntil { visibleDeckCount == 1 }

            invalidateOptionsMenu()

            composeRule.waitUntil(10_000) { searchView.isAttachedToWindow }
            assertEquals("Test Deck 1", searchView.query.toString())
            searchView.setQuery("", false)
            advanceRobolectricLooperUntil { visibleDeckCount == 11 }
        }
    }

    @Test
    fun `deck search query is restored after recreation`() {
        addBasicNote()
        repeat(10) { addDeck("Test Deck $it") }

        ActivityScenario.launch(DeckPicker::class.java).use { scenario ->
            lateinit var retainedViewModel: DeckPickerViewModel
            scenario.onActivity { deckPicker ->
                advanceRobolectricLooper()
                retainedViewModel = deckPicker.viewModel
                val searchItem = deckPicker.menu().findItem(R.id.deck_picker_action_filter)
                assertTrue(searchItem.expandActionView())
                deckPicker.searchView.setQuery("Test Deck 1", false)
                advanceRobolectricLooperUntil { deckPicker.visibleDeckCount == 1 }
            }

            scenario.recreate()
            advanceRobolectricLooper()

            scenario.onActivity { deckPicker ->
                assertSame(retainedViewModel, deckPicker.viewModel)
                assertEquals("Test Deck 1", deckPicker.viewModel.deckSearchQuery)
                val searchItem = deckPicker.menu().findItem(R.id.deck_picker_action_filter)
                assertTrue(searchItem.isActionViewExpanded)
                assertEquals("Test Deck 1", deckPicker.searchView.query.toString())
                advanceRobolectricLooperUntil { deckPicker.visibleDeckCount == 1 }
                deckPicker.invalidateOptionsMenu()
            }
            advanceRobolectricLooper()

            scenario.onActivity { deckPicker ->
                val searchItem = deckPicker.menu().findItem(R.id.deck_picker_action_filter)
                assertTrue(searchItem.isActionViewExpanded)
                assertEquals("Test Deck 1", deckPicker.searchView.query.toString())
                assertEquals(1, deckPicker.visibleDeckCount)
                assertTrue(searchItem.collapseActionView())
                assertFalse(deckPicker.viewModel.isDeckSearchExpanded)
                assertEquals("", deckPicker.viewModel.deckSearchQuery)
                advanceRobolectricLooperUntil { deckPicker.visibleDeckCount == 11 }
            }
        }
    }

    @Test
    fun `deck search query is restored before the queued menu refresh`() =
        runTest {
            addBasicNote()
            repeat(10) { addDeck("Test Deck $it") }
            val deckPicker = startRegularActivity<DeckPicker>()
            advanceRobolectricLooper()
            val menu = deckPicker.menu()
            val searchItem = menu.findItem(R.id.deck_picker_action_filter)
            assertTrue(searchItem.expandActionView())
            deckPicker.searchView.setQuery("Test Deck 1", false)
            advanceRobolectricLooperUntil { deckPicker.visibleDeckCount == 1 }

            // A synchronous collection refresh restores the query a second time, masking
            // SearchView clearing it during expansion. Exercise the production queue instead.
            val previousQueue = CollectionManager.setTestDispatcher(StandardTestDispatcher(testScheduler), useReentrantLock = false)
            try {
                menu.clear()
                deckPicker.onCreateOptionsMenu(menu)
                assertFalse(assertNotNull(deckPicker.createMenuJob).isCompleted)

                val restoredSearchItem = menu.findItem(R.id.deck_picker_action_filter)
                assertTrue(restoredSearchItem.isActionViewExpanded)
                assertEquals("Test Deck 1", deckPicker.searchView.query.toString())
                advanceRobolectricLooper()
                assertEquals("Test Deck 1", deckPicker.viewModel.deckSearchQuery)

                advanceUntilIdle()
                advanceRobolectricLooperUntil { deckPicker.visibleDeckCount == 1 }
            } finally {
                CollectionManager.setTestDispatcher(previousQueue)
            }
        }

    @Test
    fun `empty expanded deck search is restored after recreation`() {
        addBasicNote()
        repeat(10) { addDeck("Test Deck $it") }

        ActivityScenario.launch(DeckPicker::class.java).use { scenario ->
            scenario.onActivity { deckPicker ->
                advanceRobolectricLooper()
                assertTrue(deckPicker.menu().findItem(R.id.deck_picker_action_filter).expandActionView())
            }

            scenario.recreate()
            advanceRobolectricLooper()

            scenario.onActivity { deckPicker ->
                val searchItem = deckPicker.menu().findItem(R.id.deck_picker_action_filter)
                assertTrue(searchItem.isActionViewExpanded)
                assertEquals("", deckPicker.searchView.query.toString())
                assertTrue(searchItem.collapseActionView())
            }

            scenario.recreate()
            advanceRobolectricLooper()

            scenario.onActivity { deckPicker ->
                val searchItem = deckPicker.menu().findItem(R.id.deck_picker_action_filter)
                assertFalse(searchItem.isActionViewExpanded)
                advanceRobolectricLooperUntil { deckPicker.visibleDeckCount == 11 }
            }
        }
    }

    @Test
    fun `study options follows the selected deck`() {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        addBasicNote()
        val deckId = addDeck("Another Deck")
        addNoteToDeck(deckId, count = 2)

        deckPicker {
            val studyOptions = assertNotNull(fragment)
            val studyOptionsView = studyOptions.requireView()
            viewModel.selectDeck(deckId).join()
            advanceRobolectricLooper()

            assertSame(studyOptions, fragment)
            assertSame(studyOptionsView, assertNotNull(fragment).requireView())
            assertEquals(deckId, assertNotNull(fragment).viewModel.selectedDeckId)
            composeRule.onNodeWithTag("study_deck_title").assertTextEquals("Another Deck")
            composeRule.onNodeWithTag("study_new").assertTextEquals("2")

            viewModel.selectDeck(1L).join()
            advanceRobolectricLooper()

            assertSame(studyOptionsView, assertNotNull(fragment).requireView())
            assertEquals(1L, studyOptions.viewModel.selectedDeckId)
            composeRule.onNodeWithTag("study_new").assertTextEquals("1")
        }
    }

    @Test
    fun `description wrapping is restored after releasing or cancelling divider drag`() {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        addBasicNote()

        populateLongStudyDescription(1L)
        deckPicker {
            composeRule.onNodeWithTag("study_counts").assertExists()
            val description = findViewById<TextView>(R.id.studyoptions_deck_description)
            val defaultDescription = TextView(this)
            assertEquals(defaultDescription.breakStrategy, description.breakStrategy)
            assertEquals(defaultDescription.hyphenationFrequency, description.hyphenationFrequency)
            val divider = findViewById<View>(R.id.resizing_divider)

            for (endAction in listOf(MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL)) {
                // Restore the view's own settings, including values different from the theme defaults.
                @SuppressLint("WrongConstant")
                description.breakStrategy = Layout.BREAK_STRATEGY_BALANCED
                description.hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_FULL

                divider.dispatchTouch(MotionEvent.ACTION_DOWN)
                repeat(2) { divider.dispatchTouch(MotionEvent.ACTION_MOVE) }
                assertEquals(Layout.BREAK_STRATEGY_SIMPLE, description.breakStrategy)
                assertEquals(Layout.HYPHENATION_FREQUENCY_NONE, description.hyphenationFrequency)

                divider.dispatchTouch(endAction)
                assertEquals(Layout.BREAK_STRATEGY_BALANCED, description.breakStrategy)
                assertEquals(Layout.HYPHENATION_FREQUENCY_FULL, description.hyphenationFrequency)
            }
        }
    }

    @Test
    fun `study options updates after reloading deck counts`() {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        addBasicNote()

        deckPicker {
            val studyOptions = assertNotNull(fragment)
            val initialState = studyOptions.viewModel.state
            assertEquals(1, initialState.dataOrNull()?.numberOfCardsInDeck)

            addBasicNote()
            reloadDecks()

            assertSame(studyOptions, fragment)
            val updatedState = assertNotNull(fragment).viewModel.state
            assertEquals(2, updatedState.dataOrNull()?.numberOfCardsInDeck)
        }
    }

    @Test
    fun `deck reload preserves reminder panel and its dialog`() =
        withReminderPanel { reminders ->
            val dialog = showSyncConflict()

            reloadDecks()

            assertSame(reminders, sidePanel)
            assertTrue(dialog.isShowing)
        }

    @Test
    fun `cancelling sync conflict after reload returns to reminders`() =
        withReminderPanel { reminders ->
            val dialog = showSyncConflict()
            reloadDecks()

            composeRule.onNodeWithText(getString(CommonString.dialog_cancel)).performClick()
            advanceRobolectricLooper()

            assertFalse(dialog.isShowing)
            assertSame(reminders, sidePanel)
        }

    @Test
    fun `reminder toolbar returns to study options after reload`() =
        withReminderPanel { reminders ->
            reloadDecks()

            reminders.navigateUp()
            advanceRobolectricLooper()

            assertNotNull(fragment)
            assertEquals(0, supportFragmentManager.backStackEntryCount)
        }

    @Test
    fun `selecting another deck closes reminders and clears pane navigation history`() =
        withReminderPanel {
            val anotherDeck = addDeck("Another Deck")

            viewModel.selectDeck(anotherDeck).join()
            advanceRobolectricLooper()

            assertEquals(anotherDeck, assertNotNull(fragment).viewModel.selectedDeckId)
            assertEquals(0, supportFragmentManager.backStackEntryCount)
        }

    @Test
    fun `returning from reminders does not accumulate study options subscriptions`() {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        addBasicNote()

        deckPicker {
            val studyOptions = assertNotNull(fragment)
            val state = studyOptions.viewModel.flowOfState as MutableStateFlow<StudyOptionsState>
            val initialSubscriberCount = ChangeManager.subscriberCount
            assertEquals(1, state.subscriptionCount.value)

            repeat(2) {
                selectContextMenuOption(ContextMenuOption.SCHEDULE_REMINDERS, studyOptions.viewModel.selectedDeckId)
                advanceRobolectricLooper()
                val reminders = requireNotNull(sidePanel as? ScheduleRemindersFragment)
                reminders.navigateUp()
                advanceRobolectricLooper()

                assertSame(studyOptions, fragment)
                assertAll(
                    { assertEquals("Active study options state collectors", 1, state.subscriptionCount.value) },
                    { assertEquals("ChangeManager subscriptions", initialSubscriberCount, ChangeManager.subscriberCount) },
                )
            }
        }
    }

    @Test
    fun `returning from reminders restores scroll only for the same deck`() {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        addBasicNote()
        val anotherDeck = addDeck("Another deck")
        addNoteToDeck(anotherDeck, count = 2)

        populateLongStudyDescription(1L)
        populateLongStudyDescription(anotherDeck)
        deckPicker {
            val studyOptions = assertNotNull(fragment)
            for (selectAnotherDeck in listOf(false, true)) {
                scrollStudyTo(200)

                selectContextMenuOption(ContextMenuOption.SCHEDULE_REMINDERS, studyOptions.viewModel.selectedDeckId)
                advanceRobolectricLooper()
                val reminders = assertNotNull(sidePanel as? ScheduleRemindersFragment)
                if (selectAnotherDeck) {
                    viewModel.selectDeck(anotherDeck).join()
                    advanceRobolectricLooper()
                } else {
                    reminders.navigateUp()
                    advanceRobolectricLooper()
                }

                assertSame(studyOptions, fragment)
                assertEquals(if (selectAnotherDeck) anotherDeck else 1L, studyOptions.viewModel.selectedDeckId)
                assertEquals(if (selectAnotherDeck) 0 else 200, studyScrollPosition())
            }
        }
    }

    @Test
    fun `restored study options associates saved scroll with its deck`() {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        addBasicNote()
        val anotherDeck = addDeck("Another deck")
        addNoteToDeck(anotherDeck, count = 2)

        populateLongStudyDescription(1L)
        populateLongStudyDescription(anotherDeck)
        deckPicker {
            for (deckId in listOf(1L, anotherDeck)) {
                val studyOptions = assertNotNull(fragment)
                scrollStudyTo(200)
                val savedState = supportFragmentManager.saveFragmentInstanceState(studyOptions)
                viewModel.selectDeck(deckId).join()
                advanceRobolectricLooper()

                // Recreate the fragment from its saved state, including its view hierarchy.
                val restored = StudyOptionsFragment().apply { setInitialSavedState(savedState) }
                supportFragmentManager.commitNow { replace(R.id.studyoptions_fragment, restored) }
                advanceRobolectricLooper()

                assertEquals(deckId, restored.viewModel.selectedDeckId)
                assertEquals(if (deckId == 1L) 200 else 0, studyScrollPosition())
            }
        }
    }

    private fun populateLongStudyDescription(deckId: Long) {
        val deck = requireNotNull(col.decks.getLegacy(deckId))
        deck.description = "Deck description<br>".repeat(100)
        col.decks.save(deck)
    }

    private fun studyScrollPosition() =
        composeRule
            .onNodeWithTag(
                "study_options_scroll",
            ).fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .value()
            .toInt()

    private fun scrollStudyTo(position: Int) {
        val expandLabel = targetContext.getString(CommonString.expand)
        if (composeRule.onAllNodesWithText(expandLabel).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText(expandLabel).performClick()
            composeRule.waitForIdle()
            // Reset to 0 before scrolling to the exact target offset.
            val current = studyScrollPosition()
            if (current != 0) {
                composeRule.onNodeWithTag("study_options_scroll").performSemanticsAction(SemanticsActions.ScrollBy) {
                    it(0f, -current.toFloat())
                }
            }
        }
        val distance = (position - studyScrollPosition()).toFloat()
        composeRule.onNodeWithTag("study_options_scroll").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
        // The accessibility action schedules the scroll. Wait for its frame before saving the Fragment.
        assertEquals(position, studyScrollPosition())
    }

    private fun withReminderPanel(test: suspend DeckPicker.(ScheduleRemindersFragment) -> Unit) {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        addBasicNote()
        deckPicker {
            selectContextMenuOption(ContextMenuOption.SCHEDULE_REMINDERS, getColUnsafe.decks.selected())
            advanceRobolectricLooper()
            test(requireNotNull(sidePanel as? ScheduleRemindersFragment))
        }
    }

    private val DeckPicker.sidePanel
        get() = supportFragmentManager.findFragmentById(R.id.studyoptions_fragment)

    private suspend fun DeckPicker.reloadDecks() {
        viewModel.reloadDeckCounts().join()
        advanceRobolectricLooper()
    }

    private fun DeckPicker.showSyncConflict(): Dialog {
        showSyncErrorDialog(SyncErrorDialog.Type.DIALOG_SYNC_CONFLICT_RESOLUTION)
        advanceRobolectricLooper()
        return assertNotNull(ShadowDialog.getLatestDialog())
    }

    @Test
    fun `tablet study options pane opens on first visible deck with cards when Default is hidden`() {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        val emptyDeck = addDeck("Alpha Empty")
        val dueDeck = addDeck("Beta Due")
        col.setDeck(listOf(addBasicNote().firstCard().id), dueDeck)
        assertEquals(DEFAULT_DECK_ID, col.decks.selected())
        assertThat(col.sched.deckDueTree().find(DEFAULT_DECK_ID), nullValue())
        assertThat(emptyDeck, notNullValue())

        deckPicker {
            advanceRobolectricLooperUntil { fragment?.viewModel?.selectedDeckId == dueDeck }
            composeRule.onNodeWithTag("study_deck_title").assertTextEquals("Beta Due")
            // Does not mutate the collection's selected deck behind the user's back.
            assertEquals(DEFAULT_DECK_ID, col.decks.selected())
        }
    }

    @Test
    fun `tablet two-pane snackbar stays within the left pane and does not overlap right pane Study button`() {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        addBasicNote()

        deckPicker {
            val studyButton = composeRule.onNodeWithTag("studyoptions_start").assertIsDisplayed()
            val snackbar = assertNotNull(showSnackbar(getString(CommonString.empty_deck)))
            advanceRobolectricLooper()

            val snackbarLocation = IntArray(2).also(snackbar.view::getLocationInWindow)
            val snackbarRight = snackbarLocation[0] + snackbar.view.width
            val leftPaneLocation = IntArray(2).also(deckPickerBinding.root::getLocationInWindow)
            val leftPaneRight = leftPaneLocation[0] + deckPickerBinding.root.width
            val studyButtonLeft = studyButton.fetchSemanticsNode().boundsInWindow.left

            assertTrue(snackbar.view.width > 0, "Snackbar must be laid out")
            assertTrue(
                snackbarRight <= leftPaneRight,
                "Snackbar right ($snackbarRight) must stay within left pane ($leftPaneRight)",
            )
            assertTrue(
                snackbarRight <= studyButtonLeft,
                "Snackbar right ($snackbarRight) must not overlap right-pane Study CTA ($studyButtonLeft)",
            )
        }
    }

    @Test
    fun `study options menu items are only displayed in fragmented mode`() {
        addBasicNote()
        deckPickerEx {
            val isTablet = fragmented
            val menu = menu()
            // S-12: on tablets the right pane owns its own 64dp bar, so StudyOptions items never
            // appear in the left-pane DeckPicker menu in either layout.
            assertThat(
                "custom study must not appear in the Decks toolbar",
                menu.findItem(R.id.action_custom_study),
                nullValue(),
            )
            assertThat(
                "deck options must not appear in the Decks toolbar",
                menu.findItem(R.id.action_deck_or_study_options),
                nullValue(),
            )
            if (isTablet) {
                // S-12: left Decks bar hides Deck-specific rename/delete icons on tablets.
                assertFalse(menu.findItem(R.id.action_deck_rename)?.isVisible == true)
                assertFalse(menu.findItem(R.id.action_deck_delete)?.isVisible == true)
                composeRule.onNodeWithContentDescription(TR.sentenceCase.customStudy).assertIsDisplayed()
                composeRule.onNodeWithContentDescription(TR.sentenceCase.deckOptions).assertIsDisplayed()
            } else {
                composeRule.onNodeWithContentDescription(TR.sentenceCase.customStudy).assertDoesNotExist()
                composeRule.onNodeWithContentDescription(TR.sentenceCase.deckOptions).assertDoesNotExist()
            }
        }
    }

    @Test
    fun `restored study options fragment is pruned when recreated into single pane`() {
        assumeTrue("We are running on a tablet", qualifiers!!.contains("xlarge"))
        ActivityScenario.launch(DeckPicker::class.java).use { scenario ->
            lateinit var viewModel: DeckPickerViewModel
            scenario.onActivity { viewModel = it.viewModel }
            viewModel.awaitStartup()
            scenario.onActivity { deckPicker ->
                assertThat(
                    "side panel fragment should be displayed on tablet",
                    deckPicker.supportFragmentManager.findFragmentById(R.id.studyoptions_fragment),
                    notNullValue(),
                )
            }
            // Fold the device: the activity recreates into the single-pane layout, while
            // FragmentManager restores the saved side panel fragment into it.
            RuntimeEnvironment.setQualifiers("sw320dp")
            scenario.recreate()
            advanceRobolectricLooper()
            scenario.onActivity { deckPicker ->
                assertThat(
                    "restored side panel fragment must be pruned in single-pane layout",
                    deckPicker.supportFragmentManager.findFragmentById(R.id.studyoptions_fragment),
                    nullValue(),
                )
                assertThat(
                    "study options menu items must not leak into the single-pane toolbar",
                    deckPicker.menu().findItem(R.id.action_custom_study),
                    nullValue(),
                )
            }
        }
    }

    @Test
    fun checkIfReturnsTrueWhenAtLeastOneDeckIsDisplayed() {
        addDeck("Hello World")
        // Reason for using 2 as the number of decks -> This deck + Default deck
        assertThat("Deck added", col.decks.count(), equalTo(2))

        deckPicker {
            assertThat(
                "Deck is being displayed",
                hasAtLeastOneDeckBeingDisplayed(),
                equalTo(true),
            )
        }
    }

    @Test
    fun checkIfReturnsFalseWhenNoDeckIsDisplayed() {
        // Only default deck would be there in the count, hence using the value as 1.
        // Default deck does not get displayed in the DeckPicker if the default deck is empty.
        assertThat("Contains only default deck", col.decks.count(), equalTo(1))

        deckPicker {
            assertThat(
                "No deck is being displayed",
                hasAtLeastOneDeckBeingDisplayed(),
                equalTo(false),
            )
        }
    }

    @Test
    fun `long pressed deck is highlighted on phones`() {
        val initiallySelectedDeck = addDeck("Initially selected")
        addDeck("Long pressed")
        col.decks.select(initiallySelectedDeck)

        deckPicker {
            assumeTrue("Not running on tablet", !fragmented)
            longPressDeck("Long pressed")

            composeRule.onNode(hasText("Long pressed") and hasAnyAncestor(isDialog()).not()).assertIsSelected()
        }
    }

    @Test
    fun `unbury is usable - Issue 15050`() {
        // We had an issue where 'Unbury' was not visible
        // This was because the deck selection was not changed when a long press occurred

        // one empty deck to be initially selected, one with cards to check 'unbury' status
        val emptyDeck = addDeck("No Cards")
        val deckWithCards = addDeck("With Cards")
        updateDeckConfig(deckWithCards) { new.bury = true }

        // Add a note with 2 cards in deck "With Cards", one of these cards is to be buried
        col.notetypes.byName("Basic (and reversed card)")!!.also { noteType ->
            col.notetypes.save(noteType.apply { did = deckWithCards })
        }
        addBasicAndReversedNote()

        // Answer 'Easy' for one of the cards, burying the other
        col.decks.select(deckWithCards)
        col.sched.deckDueTree() // ? if not called, decks.select(toSelect) un-buries a card
        col.sched.answerCard(col.sched.card!!, Rating.EASY)
        assertThat("the other card is buried", col.sched.card, nullValue())

        // select a deck with no cards
        col.decks.select(emptyDeck)
        assertThat("unbury is not visible: deck has no cards", !col.sched.haveBuried())

        deckPicker {
            assertThat("deck focus is set", viewModel.focusedDeck, equalTo(emptyDeck))

            // ACT: open up the Deck Context Menu
            longPressDeck("With Cards")

            // ASSERT
            assertThat("unbury is visible: one card is buried", col.sched.haveBuried())
            assertThat("deck focus has changed", viewModel.focusedDeck, equalTo(deckWithCards))
        }
    }

    @Test
    fun `undo menu item is updated after undoableOp call`() =
        deckPicker {
            fun DeckPicker.getUndoTitle() = menu().findItem(R.id.action_undo).title.toString()

            fun waitForMenu() = ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

            suspend fun DeckPicker.undo() {
                undoAndShowSnackbar()
                waitForMenu()
            }

            // enqueue two actions, neither of which affect the study queues
            val note = addBasicNoteWithOp()
            note.updateOp { this.fields[0] = "baz" }

            waitForMenu()
            assertThat(getUndoTitle(), containsString("Update Note"))
            undo()
            assertThat(getUndoTitle(), containsString("Add Note"))
        }

    @Test
    fun `sync is offered only with an account`() =
        deckPicker {
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertThat(viewModel.optionsMenuState?.syncIcon, equalTo(SyncIconState.NotLoggedIn))
            assertFalse(menu().findItem(R.id.action_sync).isVisible, "without an account")

            Prefs.hkey = "hkey"
            updateMenuFromState(menu())

            assertTrue(menu().findItem(R.id.action_sync).isVisible, "with an account")
        }

    @Test
    fun `every action of the former add menu is in the toolbar`() =
        deckPicker {
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            val offered =
                listOf(
                    R.id.action_add_note,
                    R.id.action_create_deck,
                    R.id.action_create_filtered_deck,
                    R.id.action_get_shared_decks,
                ).map { menu().findItem(it) }
            assertTrue(offered.all { it.isVisible })
            assertEquals(
                listOf(
                    getString(CommonString.menu_add_note),
                    with(targetContext) { TR.sentenceCase.createDeck },
                    getString(CommonString.new_dynamic_deck),
                    getString(CommonString.menu_get_shared_decks),
                ),
                offered.map { it.title.toString() },
            )
        }

    @Test
    fun `double tapping Add opens one Note Editor`() =
        deckPicker {
            viewModel.flowOfNavigate.test {
                val add = menu().findItem(R.id.action_add_note)
                repeat(2) {
                    assertTrue(onOptionsItemSelected(add))
                    // the taps are separate events: the first one opens the editor in between
                    ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
                }

                val intent = AnkiDroidNavigator.toIntent(awaitItem())
                assertEquals("com.ichi2.anki.NoteEditorActivity", intent.component!!.className)
                expectNoEvents()
            }
        }

    @Test
    fun `snackbars sit above the Study button, and above the bottom bar without it`() {
        assumeTrue("Not running on tablet", qualifiers != "xlarge")
        withBottomNavigationEnabled {
            deckPicker {
                val button = studyActionBinding.button

                button.isVisible = true
                showSnackbar("test")!!.let { snackbar ->
                    baseSnackbarBuilder.invoke(snackbar)
                    assertThat(snackbar.anchorView, equalTo(button))
                }

                button.isVisible = false
                showSnackbar("test")!!.let { snackbar ->
                    baseSnackbarBuilder.invoke(snackbar)
                    assertThat(snackbar.anchorView, equalTo(binding.bottomNavigation))
                }
            }
        }
    }

    @Test
    fun `the Study button shows only while a Deck has Cards left`() =
        deckPicker {
            advanceRobolectricLooper()
            assertFalse(studyActionBinding.button.isVisible, "no Deck has Cards")

            addBasicNoteWithOp()
            viewModel.reloadDeckCounts().join()
            advanceRobolectricLooper()

            if (fragmented) {
                // S-12: when the right StudyOptions pane is open on tablets, its docked action is
                // the single filled CTA and the left pane's floating Study button stays hidden.
                assertFalse(studyActionBinding.button.isVisible, "Study button stays hidden while the tablet pane is open")
                composeRule.onNodeWithTag("studyoptions_start").assertIsDisplayed()
            } else {
                assertTrue(studyActionBinding.button.isVisible, "a new Card is left")
            }
        }

    @Test
    fun `tablets keep the side drawer and have no bottom bar`() =
        withBottomNavigationEnabled {
            deckPicker {
                assumeTrue("Running on tablet", fragmented)

                assertThat(findViewById<View>(R.id.navdrawer_items_container), notNullValue())
                assertThat(hasNavigationDrawer, equalTo(true))
                assertThat(bottomNavigationEnabled, equalTo(false))
                assertThat(resources.getBoolean(R.bool.bottom_navigation_available), equalTo(false))
                val bottomNavigation = binding.bottomNavigation
                assertThat(bottomNavigation, nullValue())
            }
        }

    @Test
    fun `bottom navigation follows the single pane layout on large screens`() =
        withBottomNavigationEnabled {
            assumeTrue("Only run once", qualifiers == "normal")
            RuntimeEnvironment.setQualifiers("sw480dp-large")
            deckPicker {
                assertThat(fragmented, equalTo(false))
                assertThat(bottomNavigationEnabled, equalTo(true))
                assertThat(resources.getBoolean(R.bool.bottom_navigation_available), equalTo(true))
                assertThat(binding.bottomNavigation, notNullValue())
                assertThat(binding.bottomNavigation!!.visibility, equalTo(View.VISIBLE))
            }
        }

    @Test
    fun `bottom navigation has correct labels`() =
        withBottomNavigationEnabled {
            assumeTrue("Not running on tablet", qualifiers != "xlarge")
            deckPicker {
                listOf("Decks", "Browse", "Stats", "More").forEach { title ->
                    composeRule.onAllNodesWithText(title).onFirst().assertExists()
                }
            }
        }

    @Test
    fun `Alt number shortcuts navigate between bottom navigation destinations`() =
        withBottomNavigationEnabled {
            assumeTrue("Not running on tablet", qualifiers != "xlarge")
            deckPicker {
                val bottomNav = binding.bottomNavigation!!
                val shortcuts =
                    listOf(
                        KeyEvent.KEYCODE_1 to BottomNavController.NavigationItem.HOME,
                        KeyEvent.KEYCODE_2 to BottomNavController.NavigationItem.BROWSER,
                        KeyEvent.KEYCODE_3 to BottomNavController.NavigationItem.STATS,
                        KeyEvent.KEYCODE_4 to BottomNavController.NavigationItem.MORE,
                    )

                shortcuts.forEach { (keyCode, destination) ->
                    val handled = dispatchKeyEvent(keyDownEvent(keyCode, KeyEvent.META_ALT_ON))

                    assertThat("Alt shortcut is handled", handled, equalTo(true))
                    composeRule.waitUntil(10_000) { bottomNav.selectedTab == destination }
                }
            }
        }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun `bottom navigation exposes the complete translated Stats label`() =
        withBottomNavigationEnabled {
            assumeTrue("Not running on tablet", qualifiers != "xlarge")
            deckPicker {
                val label = BottomNavController.NavigationItem.STATS.title(this)
                composeRule.onNodeWithText(label).assertExists()
            }
        }

    @Test
    fun `bottom navigation supports the public card browser`() =
        withBottomNavigationEnabled {
            assumeTrue("Not running on tablet", qualifiers != "xlarge")
            deckPicker {
                openEmbeddedCardBrowser()
                composeRule.onNodeWithContentDescription(getString(R.string.browse_search_cards)).assertIsDisplayed()
            }
        }

    @Test
    fun `tapping a card in the embedded card browser opens the note editor`() =
        withBottomNavigationEnabled {
            assumeTrue("Not running on tablet", qualifiers != "xlarge")
            addBasicNote("Pine")
            BackupManagerTestUtilities.setupSpaceForBackup(targetContext)
            getPreferences().edit { putBoolean("backupPromptDisabled", true) }
            deckPicker {
                openEmbeddedCardBrowser()
                advanceRobolectricLooperUntil { composeRule.onAllNodesWithText("Pine").fetchSemanticsNodes().isNotEmpty() }
                shadowOf(this).clearNextStartedActivities()

                composeRule.onNodeWithText("Pine").performClick()
                composeRule.waitUntil(10_000) {
                    ShadowLooper.idleMainLooper()
                    currentScreenFragment is NoteEditorPaneFragment
                }
                assertThat(shadowOf(this).nextStartedActivity, nullValue())
            }
        }

    @Test
    fun `embedded card browser accounts for system bar insets`() =
        withBottomNavigationEnabled {
            assumeTrue("Not running on tablet", qualifiers != "xlarge")
            deckPicker {
                val browserView = openEmbeddedCardBrowser().requireView()
                val search = composeRule.onNodeWithContentDescription(getString(R.string.browse_search_cards))
                val before = search.getUnclippedBoundsInRoot()

                val insets =
                    WindowInsetsCompat
                        .Builder()
                        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 24, 0, 0))
                        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                        .build()
                ViewCompat.dispatchApplyWindowInsets(browserView, insets)
                advanceRobolectricLooper()

                assertTrue(search.getUnclippedBoundsInRoot().top > before.top)
            }
        }

    @Test
    fun `embedded card browser updates selected row count after deselection`() =
        withBottomNavigationEnabled {
            assumeTrue("Not running on tablet", qualifiers != "xlarge")
            deckPicker {
                addBasicNoteWithOp(fields = listOf("first", "one"))
                addBasicNoteWithOp(fields = listOf("second", "two"))
                openEmbeddedCardBrowser()
                advanceRobolectricLooperUntil { composeRule.onAllNodesWithText("first").fetchSemanticsNodes().isNotEmpty() }
                val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

                composeRule.onNodeWithText("first").performTouchInput { longClick() }
                composeRule.onNodeWithText("second").performClick()
                composeRule.onNode(heading and hasText("2 selected")).assertIsDisplayed()

                composeRule.onNodeWithText("first").performClick()
                composeRule.onNode(heading and hasText("1 selected")).assertIsDisplayed()
            }
        }

    @Test
    fun `embedded card browser can select all decks`() =
        withBottomNavigationEnabled {
            assumeTrue("Not running on tablet", qualifiers != "xlarge")
            val remoteDeck = addDeck("Outside")
            val outside = addBasicNote("Outside result")
            col.setDeck(listOf(outside.firstCard().id), remoteDeck)
            addBasicNote("Inside result")
            deckPicker {
                openEmbeddedCardBrowser()
                advanceRobolectricLooperUntil { composeRule.onAllNodesWithText("Inside result").fetchSemanticsNodes().isNotEmpty() }
                composeRule.onNodeWithText("Outside result").assertDoesNotExist()

                val deckChip = hasContentDescription(TR.decksDeck(), substring = true)
                composeRule.onNode(deckChip).performScrollTo().performClick()
                val defaultChoice = hasText("Default") and isToggleable()
                composeRule.waitUntil(10_000) { composeRule.onAllNodes(defaultChoice).fetchSemanticsNodes().isNotEmpty() }
                composeRule.onNode(defaultChoice).performClick()
                composeRule.onNodeWithText(getString(CommonString.dialog_confirm)).performClick()

                advanceRobolectricLooperUntil { composeRule.onAllNodesWithText("Outside result").fetchSemanticsNodes().isNotEmpty() }
                composeRule.onNodeWithText("Outside result").assertIsDisplayed()
            }
        }

    @Test
    fun `bottom navigation shortcuts are registered in keyboard shortcut help`() =
        withBottomNavigationEnabled {
            assumeTrue("Not running on tablet", qualifiers != "xlarge")
            deckPicker {
                val bottomNavigationShortcuts = shortcuts.shortcuts.filter { it.shortcut.startsWith("Alt+") }

                assertThat(
                    bottomNavigationShortcuts.associate { it.shortcut to it.label },
                    equalTo(
                        mapOf(
                            "Alt+1" to "Deck picker",
                            "Alt+2" to "Card browser",
                            "Alt+3" to "Open statistics",
                            "Alt+4" to "More",
                        ),
                    ),
                )
            }
        }

    @Test
    fun `On a new startup, the App Intro is displayed`() =
        deckPicker(skipIntroduction = false) {
            composeRule.onNodeWithText(getString(CommonString.paper_welcome_title)).assertIsDisplayed()
            assertThat(currentScreenFragment, instanceOf(WelcomeFragment::class.java))
            assertThat(Shadows.shadowOf(this).nextStartedActivity, nullValue())
        }

    @Suppress("RedundantValueArgument")
    @Test
    fun `On not a new startup, the App Intro is not displayed`() =
        deckPicker(skipIntroduction = true) {
            val nextIntent = Shadows.shadowOf(this).nextStartedActivity

            assertThat(
                "No other activity should be started when not a new startup",
                nextIntent,
                equalTo(null),
            )
        }

    @Test
    fun `rotating during first run keeps the welcome screen open`() {
        setIntroductionSlidesShown(false)
        val controller = Robolectric.buildActivity(DeckPicker::class.java, Intent()).setup()
        saveControllerForCleanup(controller)
        val deckPicker = controller.get()
        val welcome = deckPicker.getString(CommonString.paper_welcome_title)
        composeRule.onNodeWithText(welcome).assertIsDisplayed()

        val current = deckPicker.resources.configuration
        val rotated =
            Configuration(current).apply {
                orientation = Configuration.ORIENTATION_LANDSCAPE
                screenWidthDp = current.screenHeightDp
                screenHeightDp = current.screenWidthDp
            }
        assertDoesNotThrow { controller.configurationChange(rotated, deckPicker.resources.displayMetrics) }
        composeRule.onNodeWithText(welcome).assertIsDisplayed()
        assertThat(controller.get().currentScreenFragment, instanceOf(WelcomeFragment::class.java))
    }

    @Test
    fun `startup response is cleared after handling so it does not re-run on resume`() =
        deckPicker {
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertThat(
                "startup response cleared after handling so it does not re-run on resume",
                viewModel.flowOfStartupResponse.value,
                nullValue(),
            )
        }

    @Test
    fun `menu state refresh tolerates a cleared menu`() =
        deckPicker {
            createMenuJob?.join()
            assertNotNull(viewModel.optionsMenuState)
            val menu = menu()
            // Menu invalidation can clear the menu while refreshMenuState is suspended.
            menu.clear()

            updateMenuFromState(menu)

            assertEquals(0, menu.size)
        }

    @Test
    fun `menu state refresh tolerates a removed sync item`() =
        deckPicker {
            createMenuJob?.join()
            assertNotNull(viewModel.optionsMenuState)
            val menu = menu()
            assertNotNull(menu.findItem(R.id.action_undo))
            menu.removeItem(R.id.action_sync)

            updateMenuFromState(menu)

            assertThat(menu.findItem(R.id.action_sync), nullValue())
        }

    @Test
    fun `fatal error arriving after menu creation blanks the options menu`() =
        deckPickerEx {
            assertThat("menu was built normally on startup", lastCreateOptionsMenuResult, equalTo(true))

            // a slow startup check delivers a fatal error once the menu already exists
            viewModel.flowOfStartupResponse.value =
                DeckPickerViewModel.StartupResponse.FatalError(InitialActivity.StartupFailure.DatabaseLocked)
            advanceRobolectricLooper()
            advanceRobolectricLooper()

            assertThat("the failure was handled", databaseErrorDialog, equalTo(DatabaseErrorDialogType.DIALOG_DB_LOCKED))
            assertThat("the menu is rebuilt and blanked", lastCreateOptionsMenuResult, equalTo(false))
        }

    @Test
    fun `success arriving after menu creation refreshes the options menu`() =
        deckPickerEx {
            CollectionManager.closeCollectionBlocking()
            invalidateOptionsMenu()
            advanceRobolectricLooper()
            createMenuJob?.join()
            assertThat("menu built while the collection was closed", viewModel.optionsMenuState, nullValue())

            CollectionManager.getColUnsafe()
            viewModel.flowOfStartupResponse.value = DeckPickerViewModel.StartupResponse.Success
            advanceRobolectricLooper()
            advanceRobolectricLooper()
            createMenuJob?.join()

            assertThat(
                "the menu is rebuilt once startup succeeds",
                viewModel.optionsMenuState?.syncIcon,
                equalTo(SyncIconState.NotLoggedIn),
            )
        }

    /** Regression test for [#20712](https://github.com/ankidroid/Anki-Android/issues/20712) */
    @Test
    fun `SQLiteDatabaseCorruptException in runCatching shows database error dialog`() =
        deckPickerEx {
            runCatching { throw SQLiteDatabaseCorruptException() }
            assertThat(databaseErrorDialog, equalTo(DatabaseErrorDialogType.DIALOG_LOAD_FAILED))
        }

    /** The backend may raise corruption directly, without conversion to a SQLite exception */
    @Test
    fun `BackendDbCorruptException in runCatching shows database error dialog`() =
        deckPickerEx {
            runCatching { throw BackendDbCorruptException(backendError {}) }
            assertThat(databaseErrorDialog, equalTo(DatabaseErrorDialogType.DIALOG_LOAD_FAILED))
        }

    @Test
    fun `creating a deck selects it`() =
        deckPicker {
            showCreateDeckDialog()
            composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("My Deck")
            val create = composeRule.onNodeWithText(getString(CommonString.dialog_positive_create))
            advanceRobolectricLooperUntil { kotlin.runCatching { create.assertIsEnabled() }.isSuccess }
            create.performClick()
            advanceRobolectricLooperUntil { col.decks.byName("My Deck")?.id == col.decks.current().id }

            val newDeckId = col.decks.byName("My Deck")!!.id
            assertThat(
                "the newly created deck should become the current deck",
                col.decks.current().id,
                equalTo(newDeckId),
            )
        }

    enum class CollectionType(
        val assetFile: String,
        private val deckName: String,
    ) {
        SCHEMA_V_16("schema16.anki2", "ThisIsSchema16"),
        SCHEMA_V_250(
            "schema250.anki2",
            "ThisIsSchema250",
        ),
        ;

        fun isCollection(col: com.ichi2.anki.libanki.Collection): Boolean = col.decks.byName(deckName) != null
    }

    internal class DeckPickerEx : DeckPicker() {
        var databaseErrorDialog: DatabaseErrorDialogType? = null
        var optionsMenu: Menu? = null
        var integrityCheckCalled = false

        override fun integrityCheck() {
            integrityCheckCalled = true
        }

        /** result of the last [onCreateOptionsMenu] call: false means the menu was blanked */
        var lastCreateOptionsMenuResult: Boolean? = null

        override fun onCreateOptionsMenu(menu: Menu): Boolean = super.onCreateOptionsMenu(menu).also { lastCreateOptionsMenuResult = it }

        override fun showDatabaseErrorDialog(
            errorDialogType: DatabaseErrorDialogType,
            exceptionData: DatabaseErrorDialog.CustomExceptionData?,
        ) {
            databaseErrorDialog = errorDialogType
        }

        fun onStoragePermissionGranted() {
            onRequestPermissionsResult(
                REQUEST_STORAGE_PERMISSION,
                arrayOf(""),
                intArrayOf(PackageManager.PERMISSION_GRANTED),
            )
        }

        override fun onPrepareOptionsMenu(menu: Menu): Boolean {
            optionsMenu = menu
            return super.onPrepareOptionsMenu(menu)
        }
    }

    @Test
    fun draggingUnsupportedFileShowsImportError() =
        deckPicker {
            val clipData = android.content.ClipData.newRawUri("unsupported", "file:///path/to/image.jpg".toUri())
            val payload =
                ContentInfoCompat
                    .Builder(clipData, ContentInfoCompat.SOURCE_DRAG_AND_DROP)
                    .build()
            ViewCompat.performReceiveContent(findViewById(R.id.pull_to_sync_wrapper), payload)

            assertThat(ShadowDialog.getLatestDialog().isShowing, equalTo(true))
            composeRule.onNodeWithText(getString(CommonString.import_title_error)).assertIsDisplayed()
        }
}

fun RobolectricTest.setIntroductionSlidesShown(shown: Boolean) {
    getPreferences().edit {
        putBoolean(IntroductionActivity.PREF_INTRODUCTION_SLIDES_SHOWN, shown)
    }
}

/**
 * Launches the deck picker, waiting for the initial deck list after successful startup.
 * When supplied, also waits for [expectedDeckIds] in adapter order before running [function].
 * Prepare collection data before calling this helper.
 */
fun RobolectricTest.deckPicker(
    exposeTestData: Boolean = false,
    skipIntroduction: Boolean = true,
    expectedDeckIds: List<DeckId>? = null,
    function: suspend DeckPicker.() -> Unit,
) = runTest {
    setIntroductionSlidesShown(skipIntroduction)
    val deckPicker =
        startActivityNormallyOpenCollectionWithIntent(
            if (exposeTestData) DeckPickerTest.DeckPickerEx::class.java else DeckPicker::class.java,
            Intent(),
        )
    val viewModel = deckPicker.viewModel
    // Startup can stop at permissions, an error dialog, or the app introduction.
    if (!deckPicker.isFinishing && viewModel.startupJob?.isCompleted == true && viewModel.flowOfStartupResponse.value == null) {
        val expectedCount =
            withCol {
                sched.deckDueTree().filterAndFlattenDisplay(DeckFilters.create(viewModel.deckSearchQuery), decks.selected()).size
            }
        RobolectricTest.advanceRobolectricLooperUntil(
            lazyMessage = { "Expected $expectedCount visible decks, got ${deckPicker.visibleDeckCount}" },
        ) { deckPicker.visibleDeckCount == expectedCount }
    }
    expectedDeckIds?.let { deckPicker.awaitVisibleDecks(it) }
    function(deckPicker)
}

/**
 * Runs [function], providing it access to test-only properties from [DeckPickerTest.DeckPickerEx]
 *
 * @see DeckPickerTest.DeckPickerEx
 */
internal fun RobolectricTest.deckPickerEx(
    skipIntroduction: Boolean = true,
    function: suspend DeckPickerTest.DeckPickerEx.() -> Unit,
) = deckPicker(exposeTestData = true, skipIntroduction = skipIntroduction) {
    function(this as DeckPickerTest.DeckPickerEx)
}
