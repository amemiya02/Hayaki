// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.dialogs

import android.os.Bundle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.SemanticsMatcher.Companion.keyIsDefined
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.edit
import androidx.fragment.app.testing.FragmentScenario
import androidx.fragment.app.testing.FragmentScenario.Companion.launch
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.AnkiDroidApp
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.IntroductionActivity
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.contextmenu.DeckPickerMenuContentProvider
import com.ichi2.anki.dialogs.DeckPickerContextMenu.DeckPickerContextMenuOption
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.testutils.BackupManagerTestUtilities.setupSpaceForBackup
import kotlinx.coroutines.runBlocking
import net.ankiweb.rsdroid.testing.RustBackendLoader
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import timber.log.Timber
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.ichi2.anki.common.android.R as CommonR

/** The screen is tall enough for the whole menu, which composes only the commands in view */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h1400dp")
class DeckPickerContextMenuTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val targetContext: AnkiDroidApp
        get() = ApplicationProvider.getApplicationContext()

    private val scenariosForCleanup = ArrayList<FragmentScenario<*>>()

    @Before
    fun before() {
        // The menu needs native translations, but does not need an open collection.
        RustBackendLoader.ensureSetup()
        val context = ApplicationProvider.getApplicationContext<AnkiDroidApp>()
        context.sharedPrefs().edit { putBoolean(IntroductionActivity.PREF_INTRODUCTION_SLIDES_SHOWN, true) }
        setupSpaceForBackup(context)
    }

    @After
    fun after() {
        for (scenario in scenariosForCleanup) {
            try {
                scenario.close()
            } catch (e: Exception) {
                Timber.e(e, "ignored")
            }
        }
        runBlocking { CollectionManager.discardBackend() }
    }

    @Test
    fun ensure_cannot_be_instantiated_without_expected_arguments() {
        // fails on deck id missing from arguments
        assertFailsWith<IllegalArgumentException> { startContextMenuWithMissingArgument("id") }
        // fails on deck name missing from arguments
        assertFailsWith<IllegalArgumentException> { startContextMenuWithMissingArgument("name") }
        // fails on deck dynamic status missing from arguments
        assertFailsWith<IllegalArgumentException> { startContextMenuWithMissingArgument("dynamic") }
        // fails on deck having buried status missing from arguments
        assertFailsWith<IllegalArgumentException> { startContextMenuWithMissingArgument("hasBuried") }
    }

    /**
     * Create a [Bundle] with static data to be passed as arguments for [DeckPickerContextMenu].
     * One option is excluded to simulate the argument missing.
     *
     * @param excluded a value from [id, name, dynamic, hasBuried] to be removed from the returned
     * bundle. See source code for [DeckPickerContextMenu] for options meaning.
     */
    private fun startContextMenuWithMissingArgument(excluded: String) {
        val arguments =
            Bundle().apply {
                if (excluded != "id") {
                    DeckPickerContextMenu.ARG_DECK_ID to 1000L
                }
                if (excluded != "name") {
                    DeckPickerContextMenu.ARG_DECK_NAME to "Deck"
                }
                if (excluded != "dynamic") {
                    DeckPickerContextMenu.ARG_DECK_IS_DYN to false
                }
                if (excluded != "hasBuried") {
                    DeckPickerContextMenu.ARG_DECK_HAS_BURIED_IN_DECK to false
                }
            }
        launch(arguments)
    }

    @Test
    fun `Shows standard options`() {
        launch(withArguments()).onFragment { fragment ->
            with(fragment.requireContext()) {
                fragment.assertOptionPresent(CommonString.menu_add)
                fragment.assertOptionPresent(CommonString.browse_cards)
                fragment.assertOptionPresent(TR.sentenceCase.renameDeck)
                fragment.assertOptionPresent(TR.sentenceCase.deckOptions)
                fragment.assertOptionPresent(CommonString.export_deck)
                fragment.assertOptionPresent(CommonString.create_shortcut)
                fragment.assertOptionPresent(TR.sentenceCase.deleteDeck)
            }
        }
    }

    private fun DeckPickerContextMenu.assertOptionPresent(optionStringRes: Int) {
        assertOptionPresent(getString(optionStringRes))
    }

    private fun DeckPickerContextMenu.assertOptionPresent(optionTitle: String) {
        assertTrue(
            foundOptions().contains(optionTitle),
            "'$optionTitle' should be present",
        )
    }

    @Test
    fun `DELETE_DECK is the last option in the menu(issue 10283)`() {
        // "Delete deck" was previously close to "Custom study" which caused misclicks.
        // This is less likely at the bottom of the list
        launch(withArguments()).onFragment { fragment ->
            MatcherAssert.assertThat(
                "'Delete deck' should be last item in the menu",
                foundOptions().last(),
                equalTo(with(fragment.requireContext()) { TR.sentenceCase.deleteDeck }),
            )
        }
    }

    @Test
    fun `Shows options to empty and rebuild when deck is dynamic`() {
        launch(withArguments(isDynamic = true)).onFragment { fragment ->
            assertTrue(
                foundOptions().contains(fragment.getString(CommonString.empty_cram_label)),
                "'Empty' should be present when deck is dynamic",
            )
            assertTrue(
                foundOptions().contains(TR.actionsRebuild()),
                "'Rebuild' should be present when deck is dynamic",
            )
        }
    }

    @Test
    fun `Shows option to create subdeck when deck is not dynamic`() {
        launch(withArguments()).onFragment { fragment ->
            assertTrue(
                foundOptions().contains(fragment.getString(CommonString.create_subdeck)),
                "'Create subdeck' should be present when deck is not dynamic",
            )
        }
    }

    @Test
    fun `Shows option to unbury if deck has buried cards`() {
        launch(withArguments(hasBuriedCards = true)).onFragment { fragment ->
            assertTrue(
                foundOptions().contains(TR.studyingUnbury()),
                "'Unbury' should be present when deck has buried cards",
            )
        }
    }

    @Test
    fun `a Deck's commands come in groups, studying first and Delete deck alone at the end`() {
        launch(withArguments())
        assertEquals(
            listOf(
                listOf("Study options", "Deck options", "Custom study"),
                listOf("Add", "Browse cards", "Create subdeck"),
                listOf("Rename deck", "Edit description", "Schedule reminders", "Export deck", "Create shortcut"),
                listOf("Delete deck"),
            ),
            foundGroups(),
        )
    }

    @Test
    fun `a Filtered Deck offers what the Engine can do with it`() {
        launch(withArguments(isDynamic = true, hasBuriedCards = true))
        assertEquals(
            listOf(
                listOf("Study options", "Deck options", "Rebuild", "Empty"),
                listOf("Add", "Browse cards"),
                listOf("Rename deck", "Schedule reminders", "Export deck", "Create shortcut", "Unbury"),
                listOf("Delete deck"),
            ),
            foundGroups(),
        )
    }

    @Test
    fun `every option of DeckPickerMenuContentProvider appears in exactly one sheet group`() {
        for (isDynamic in listOf(false, true)) {
            for (hasBuried in listOf(false, true)) {
                val expected = DeckPickerMenuContentProvider.createOptionGroups(isDynamic, hasBuried).flatten()
                val actualGroups = DeckPickerContextMenu.sheetOptionGroups(isDynamic, hasBuried)
                val flattened = actualGroups.flatten()
                assertEquals(
                    expected.size,
                    flattened.size,
                    "Duplicate or missing option for isDynamic=$isDynamic, hasBuried=$hasBuried",
                )
                assertEquals(expected.toSet(), flattened.toSet())
                assertEquals(listOf(DeckPickerContextMenuOption.DELETE_DECK), actualGroups.last())
            }
        }
    }

    @Test
    fun `the menu names the Deck in a heading with its parents and today's counts`() {
        val args =
            withArguments(deckName = "日本語::N3 語彙").apply {
                putInt(DeckPickerContextMenu.ARG_NEW_COUNT, 8)
                putInt(DeckPickerContextMenu.ARG_LEARN_COUNT, 1)
                putInt(DeckPickerContextMenu.ARG_REVIEW_COUNT, 12)
            }
        launch(args)

        compose.onNodeWithText("N3 語彙").assertIsDisplayed().assert(isHeading())
        compose.onNodeWithText("日本語").assertIsDisplayed()
        compose.onNodeWithText("8 new · 1 learning · 12 due").assertIsDisplayed()
        compose.onNodeWithText(targetContext.getString(CommonString.dialog_cancel)).assertDoesNotExist()
    }

    @Test
    fun `a choice made after a rotation reaches the deck list, once the menu is closed`() {
        val scenario = launch(withArguments(deckId = 7L))
        scenario.recreate()
        val results = mutableListOf<DeckPickerContextMenuResult>()
        scenario.onFragment { fragment ->
            fragment.requireActivity().setDeckPickerContextMenuResultListener {
                assertFalse(fragment.requireDialog().isShowing, "the menu is still open")
                results += it
            }
        }

        compose.onNodeWithText("Study options").performClick()
        compose.waitForIdle()

        assertEquals(listOf(DeckPickerContextMenuResult(7L, DeckPickerContextMenuOption.STUDY_OPTIONS)), results)
    }

    /** The options as they are set apart on the screen: a gap wider than the one between two rows starts a group */
    private fun foundGroups(): List<List<String>> {
        val density = targetContext.resources.displayMetrics.density
        val groups = mutableListOf<MutableList<String>>()
        var end = Float.NEGATIVE_INFINITY
        for (option in optionNodes()) {
            if (option.boundsInRoot.top - end > 4 * density) groups += mutableListOf<String>()
            groups.last() += option.config[SemanticsProperties.Text].single().text
            end = option.boundsInRoot.bottom
        }
        return groups
    }

    private fun launch(arguments: Bundle) =
        launch(DeckPickerContextMenu::class.java, arguments, CommonR.style.Theme_Light).also {
            scenariosForCleanup.add(it)
        }

    private fun foundOptions(): List<String> {
        val cancel = ApplicationProvider.getApplicationContext<AnkiDroidApp>().getString(CommonString.dialog_cancel)
        return optionNodes().flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } } - cancel
    }

    private fun optionNodes(): List<SemanticsNode> =
        compose
            .onAllNodes(expectValue(SemanticsProperties.Role, Role.Button) and keyIsDefined(SemanticsProperties.Text))
            .fetchSemanticsNodes()

    private fun withArguments(
        deckId: DeckId = 1000L,
        deckName: String = "Deck 1",
        isDynamic: Boolean = false,
        hasBuriedCards: Boolean = false,
    ) = Bundle().apply {
        putLong(DeckPickerContextMenu.ARG_DECK_ID, deckId)
        putString(DeckPickerContextMenu.ARG_DECK_NAME, deckName)
        putBoolean(DeckPickerContextMenu.ARG_DECK_IS_DYN, isDynamic)
        putBoolean(DeckPickerContextMenu.ARG_DECK_HAS_BURIED_IN_DECK, hasBuriedCards)
    }
}
