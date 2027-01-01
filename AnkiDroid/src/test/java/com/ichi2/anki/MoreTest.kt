// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.core.content.edit
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.dialogs.DatabaseErrorDialog
import com.ichi2.anki.dialogs.DeckPickerMaintenanceDialog
import com.ichi2.anki.dialogs.EmptyCardsDialogFragment
import com.ichi2.anki.dialogs.ImportFileSelectionFragment
import com.ichi2.anki.dialogs.help.HelpDialog
import com.ichi2.anki.export.ExportDialogFragment
import com.ichi2.anki.notetype.ManageNoteTypesFragment
import com.ichi2.anki.preferences.AboutFragment
import com.ichi2.anki.preferences.AccessibilitySettingsFragment
import com.ichi2.anki.preferences.AdvancedSettingsFragment
import com.ichi2.anki.preferences.HeaderFragment
import com.ichi2.anki.preferences.PreferencesActivity
import com.ichi2.anki.preferences.PreferencesFragment
import com.ichi2.anki.preferences.SettingsGroup
import com.ichi2.anki.preferences.SyncSettingsFragment
import com.ichi2.anki.preferences.profiles.SwitchProfilesFragment
import com.ichi2.anki.preferences.toIntent
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.ui.windows.managespace.ManageSpaceFragment
import com.ichi2.themes.HayakiTheme
import io.mockk.every
import io.mockk.mockkObject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.reflect.KClass
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import com.ichi2.anki.common.android.R as CommonR

/** More holds everything that the old More, Settings' first level and the Decks overflow led to. */
@RunWith(AndroidJUnit4::class)
class MoreTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun offerEveryPage() {
        Prefs.isDeveloperOptionsEnabled = true
        Prefs.sharedPrefs.edit { putBoolean(Prefs.key(R.string.pref_enable_switch_profile_key), true) }
    }

    @Test
    fun `every settings page has a row or is reached from the account card`() {
        val pages = MoreRow.visible(inDeckPicker = true).mapNotNull { it.group }
        val fromTheAccountCard = listOf(SettingsGroup.SYNC, SettingsGroup.SWITCH_PROFILE)
        assertEquals(SettingsGroup.entries.toSet(), (pages + fromTheAccountCard).toSet())
        assertEquals(pages.distinct(), pages)
    }

    @Test
    fun `each row opens its settings page and Back returns to the rows`() =
        withSettings { settings ->
            for (row in MoreRow.visible(inDeckPicker = false).filter { it.group != null }) {
                tapRow(row)
                assertPage(settings, requireNotNull(row.group).destination)
                goBack(settings)
                assertPage(settings, HeaderFragment::class)
            }
        }

    @Test
    fun `the account card opens the sync settings, which switch profiles`() =
        withSettings { settings ->
            compose.onNodeWithText("Not signed in", substring = true).performClick()
            assertPage(settings, SyncSettingsFragment::class)
            compose.onNodeWithText(targetContext.getString(CommonString.switch_profile)).performClick()
            assertPage(settings, SwitchProfilesFragment::class)
            goBack(settings)
            assertPage(settings, SyncSettingsFragment::class)
        }

    @Test
    fun `intents into Settings still open their pages`() {
        val pages =
            mapOf(
                PreferencesDestination.Root to HeaderFragment::class,
                PreferencesDestination.About to AboutFragment::class,
                PreferencesDestination.Advanced to AdvancedSettingsFragment::class,
                PreferencesDestination.Accessibility to AccessibilitySettingsFragment::class,
            )
        for ((destination, page) in pages) {
            ActivityScenario.launch<PreferencesActivity>(destination.toIntent(targetContext)).use { scenario ->
                scenario.onActivity { assertPage(it.settings, page) }
            }
        }
    }

    @Test
    fun `the collection's tools run in the deck picker`() {
        // one dialog at a time: each is dismissed before the next row is tapped
        val dialogs =
            mapOf(
                MoreRow.IMPORT to ImportFileSelectionFragment::class,
                MoreRow.EXPORT to ExportDialogFragment::class,
                MoreRow.CHECK_DATABASE to DatabaseErrorDialog::class,
                MoreRow.CHECK_MEDIA to DeckPickerMaintenanceDialog::class,
                MoreRow.EMPTY_CARDS to EmptyCardsDialogFragment::class,
                MoreRow.HELP to HelpDialog::class,
            )
        withMore { deckPicker ->
            for ((row, dialog) in dialogs) {
                tapRow(row)
                compose.waitUntil(10_000) {
                    advanceRobolectricLooper()
                    deckPicker.supportFragmentManager.fragments.any(dialog::isInstance)
                }
                deckPicker.supportFragmentManager.fragments
                    .filterIsInstance<DialogFragment>()
                    .forEach { it.dismissNow() }
                advanceRobolectricLooper()
            }
        }
    }

    @Test
    fun `Note types opens in the same activity`() =
        withMore { deckPicker ->
            tapRow(MoreRow.NOTE_TYPES)
            awaitScreen(deckPicker, ManageNoteTypesFragment::class)
        }

    @Test
    fun `Manage space opens in the same activity`() =
        withMore { deckPicker ->
            tapRow(MoreRow.MANAGE_SPACE)
            awaitScreen(deckPicker, ManageSpaceFragment::class)
        }

    @Test
    fun `tools that need the deck picker are not offered outside it`() {
        val outside = MoreRow.visible(inDeckPicker = false)
        for (row in listOf(MoreRow.IMPORT, MoreRow.EXPORT, MoreRow.CHECK_DATABASE, MoreRow.CHECK_MEDIA, MoreRow.EMPTY_CARDS)) {
            assertFalse(row in outside, "$row")
        }
        assertTrue(MoreRow.NOTE_TYPES in outside)
    }

    @Test
    fun `Developer options needs its switch`() {
        assertTrue(MoreRow.DEVELOPER in MoreRow.visible(inDeckPicker = true))
        // a debug build offers them without the switch
        mockkObject(Prefs) {
            every { Prefs.isDeveloperOptionsEnabled } returns false
            assertFalse(MoreRow.DEVELOPER in MoreRow.visible(inDeckPicker = true))
        }
    }

    @Test
    fun `the search finds tools, pages and the settings on them`() =
        withMore { deckPicker ->
            search(title(MoreRow.CHECK_DATABASE))
            result(title(MoreRow.CHECK_DATABASE)).assertIsDisplayed()
            compose.onNodeWithText(title(MoreRow.GENERAL)).assertDoesNotExist()

            clearSearch()
            search(targetContext.getString(R.string.settings_backups))
            // the page itself, then what is on it
            val results = hasText(targetContext.getString(R.string.settings_backups)) and hasClickAction() and !hasSetTextAction()
            compose.onAllNodes(results).onFirst().assertIsDisplayed()
            val createBackup = targetContext.getString(CommonString.menu_create_backup)
            compose.onNodeWithTag(MORE_LIST_TAG).performScrollToNode(hasText(createBackup))
            result(createBackup).assertIsDisplayed()

            clearSearch()
            search(targetContext.getString(CommonString.card_zoom))
            result(targetContext.getString(CommonString.card_zoom)).performClick()
            awaitScreen(deckPicker, PreferencesFragment::class)
            assertPage(deckPicker.currentScreenFragment as PreferencesFragment, AccessibilitySettingsFragment::class)
        }

    @Test
    fun `a search without a match says so, and Back ends it`() =
        withMore { deckPicker ->
            search("no such setting")
            compose.onNodeWithText(targetContext.getString(R.string.settings_search_empty)).assertIsDisplayed()
            deckPicker.onBackPressedDispatcher.onBackPressed()
            compose.waitForIdle()
            compose.onNodeWithText(title(MoreRow.REVIEWER)).assertIsDisplayed()
            assertTrue(deckPicker.currentScreenFragment is MoreFragment)
        }

    @Test
    fun `Backups makes and restores backups inside the deck picker`() =
        withMore { deckPicker ->
            tapRow(MoreRow.BACKUPS)
            awaitScreen(deckPicker, PreferencesFragment::class)
            compose.onNodeWithText(targetContext.getString(CommonString.menu_create_backup)).assertIsDisplayed()
            compose.onNodeWithText(targetContext.getString(CommonString.backup_restore)).performClick()
            compose.waitUntil(10_000) {
                advanceRobolectricLooper()
                deckPicker.supportFragmentManager.fragments.any { it is DatabaseErrorDialog }
            }
        }

    @Test
    fun `maintenance section groups backups and collection checks`() {
        val sections = MoreSection.entries
        assertEquals(
            listOf(MoreSection.STUDY, MoreSection.COLLECTION, MoreSection.MAINTENANCE, MoreSection.APP, MoreSection.HELP),
            sections,
        )
        val maintenanceRows = MoreRow.visible(inDeckPicker = true).filter { it.section == MoreSection.MAINTENANCE }
        assertEquals(
            listOf(MoreRow.BACKUPS, MoreRow.CHECK_DATABASE, MoreRow.CHECK_MEDIA, MoreRow.EMPTY_CARDS),
            maintenanceRows,
        )
    }

    @Test
    fun `the signed out account card invites sign in`() {
        withSettings {
            compose.onNodeWithText(targetContext.getString(R.string.polish_more_signed_out_summary)).assertIsDisplayed()
            compose.onNodeWithText(CollectionManager.TR.syncSignIn()).assertIsDisplayed()
        }
    }

    @Test
    fun `the account card names the user, the server and the last sync`() {
        Prefs.username = "learner@example.com"
        Prefs.hkey = "key"
        Prefs.lastSuccessfulSyncTime = 1
        withSettings {
            compose.onNodeWithText("learner@example.com · AnkiWeb").assertIsDisplayed()
            compose.onNodeWithText("Synced", substring = true).assertIsDisplayed()
            compose.onNodeWithText(targetContext.getString(CommonString.button_sync)).assertIsDisplayed()
        }
    }

    @Test
    fun `formatShortBackupTime labels today with Today and older dates with date`() {
        val now =
            java.util.Date(
                com.ichi2.anki.common.time.TimeManager.time
                    .intTimeMS(),
            )
        val today = formatShortBackupTime(targetContext, now)
        assertTrue(today.startsWith("Today "), "Expected Today prefix, got: $today")

        val earlier =
            java.util.Date(
                com.ichi2.anki.common.time.TimeManager.time
                    .intTimeMS() - 3L * 24 * 60 * 60 * 1000,
            )
        val formattedEarlier = formatShortBackupTime(targetContext, earlier)
        assertFalse(formattedEarlier.startsWith("Today "), "Expected non-Today label, got: $formattedEarlier")
    }

    @Test
    fun `leaving a More page without changing theme or language does not recreate the activity`() =
        withMore { deckPicker ->
            val more = deckPicker.currentScreenFragment
            tapRow(MoreRow.ABOUT)
            awaitScreen(deckPicker, PreferencesFragment::class)

            deckPicker.onBackPressedDispatcher.onBackPressed()
            awaitScreen(deckPicker, MoreFragment::class)
            advanceRobolectricLooper()

            assertFalse(deckPicker.isDestroyed, "DeckPicker should not recreate when nothing requiring recreation changed")
            assertSame(more, deckPicker.currentScreenFragment)
        }

    @Test
    fun `changing the theme on a More page recreates the activity on return`() {
        val previous = Prefs.hayakiTheme
        try {
            withMore { deckPicker ->
                tapRow(MoreRow.APPEARANCE)
                awaitScreen(deckPicker, PreferencesFragment::class)
                Prefs.hayakiTheme = if (previous == HayakiTheme.SAKURA) HayakiTheme.MATCHA else HayakiTheme.SAKURA

                deckPicker.onBackPressedDispatcher.onBackPressed()
                compose.waitUntil("DeckPicker recreated", 10_000) {
                    advanceRobolectricLooper()
                    deckPicker.isDestroyed
                }

                assertTrue(deckPicker.isDestroyed, "DeckPicker must recreate when the theme changed")
            }
        } finally {
            Prefs.hayakiTheme = previous
        }
    }

    private fun withMore(block: (DeckPicker) -> Unit) =
        withDeckPicker(deckCount = 1) { deckPicker ->
            compose.onNodeWithTag("tab-more").performClick()
            awaitScreen(deckPicker, MoreFragment::class)
            block(deckPicker)
        }

    private fun withSettings(block: (PreferencesFragment) -> Unit) =
        ActivityScenario.launch<PreferencesActivity>(PreferencesActivity.getIntent(targetContext)).use { scenario ->
            lateinit var settings: PreferencesFragment
            scenario.onActivity { settings = it.settings }
            block(settings)
        }

    private val PreferencesActivity.settings get() = fragment as PreferencesFragment

    private fun title(row: MoreRow) = row.title(targetContext)

    private fun tapRow(row: MoreRow) {
        val node = hasText(title(row)) and hasClickAction()
        compose.onNodeWithTag(MORE_LIST_TAG).performScrollToNode(node)
        compose.onNode(node).performClick()
        advanceRobolectricLooper()
    }

    private fun assertPage(
        settings: PreferencesFragment,
        page: KClass<out Fragment>,
    ) {
        compose.waitUntil("${page.simpleName} is open", 10_000) {
            advanceRobolectricLooper()
            page.isInstance(settings.currentPage)
        }
    }

    private fun goBack(settings: PreferencesFragment) {
        settings.requireActivity().onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()
    }

    private fun awaitScreen(
        deckPicker: DeckPicker,
        screen: KClass<out Fragment>,
    ) = compose.waitUntil("${screen.simpleName} is open", 10_000) {
        advanceRobolectricLooper()
        screen.isInstance(deckPicker.currentScreenFragment)
    }

    private val searchField get() = compose.onNodeWithContentDescription(targetContext.getString(R.string.settings_search))

    private fun search(query: String) {
        searchField.performTextInput(query)
        compose.waitForIdle()
    }

    private fun clearSearch() {
        val clear = hasContentDescription(targetContext.getString(CommonR.string.search_field_clear))
        compose.onNodeWithTag(MORE_LIST_TAG).performScrollToNode(clear)
        compose.onNode(clear).performClick()
        compose.waitForIdle()
    }

    private fun result(title: String) = compose.onNode(hasText(title) and hasClickAction() and !hasSetTextAction())
}
