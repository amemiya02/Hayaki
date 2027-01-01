// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2021 Tarek Mohamed <tarekkma@gmail.com>

package com.ichi2.anki.dialogs.tags

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.testing.FragmentScenario
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CommonString
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.browser.IdsFile
import com.ichi2.anki.libanki.testutils.ext.newNote
import com.ichi2.anki.model.CardStateFilter
import com.ichi2.anki.utils.ext.requireParcelable
import com.ichi2.testutils.ParametersUtils
import com.ichi2.testutils.parcelledCopy
import com.ichi2.testutils.saveState
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.lessThan
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import timber.log.Timber
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.ichi2.anki.common.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class TagsDialogTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `confirming removal of a parent does not preserve its display state`() {
        confirmTags(listOf("B B::child"), parentClicks = 1, selected = listOf("B::child"), preserved = emptyList())
    }

    @Test
    fun `confirming unchanged partial selection preserves the original parent tag`() {
        confirmTags(listOf("B B::child", "B::child"), parentClicks = 0, selected = listOf("B::child"), preserved = listOf("B"))
    }

    @Test
    fun `confirming an overridden partial parent does not restore its original selection`() {
        confirmTags(listOf("B B::child", "B::child"), parentClicks = 2, selected = listOf("B::child"), preserved = emptyList())
    }

    @Test
    fun `confirming a partial child does not export a synthetic parent`() {
        confirmTags(listOf("B::child", ""), parentClicks = 0, selected = emptyList(), preserved = listOf("B::child"))
    }

    /** Opens the dialog for the supplied notes, clicks the parent tag, and verifies the confirmed selection. */
    private fun confirmTags(
        noteTags: List<String>,
        parentClicks: Int,
        selected: List<String>,
        preserved: List<String>,
    ) {
        val ids =
            noteTags.mapIndexed { index, tags ->
                addBasicNote("note $index").id.also { col.tags.bulkAdd(listOf(it), tags) }
            }
        val listener = Mockito.mock(TagsDialogListener::class.java)
        val args = TagsDialog().withArguments(targetContext, TagsDialog.DialogType.EDIT_TAGS, ids).requireArguments()
        FragmentScenario.launch(TagsDialog::class.java, args, CommonR.style.Theme_Light, TagsDialogFactory(listener)).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onFragment { fragment ->
                val parent = composeRule.onNodeWithContentDescription("B")
                parent.assertExists()
                repeat(parentClicks) { parent.performClick() }
                composeRule.onNodeWithText(fragment.getString(CommonString.dialog_confirm)).performClick()
                advanceRobolectricLooper()
                Mockito.verify(listener).onSelectedTags(selected, preserved, CardStateFilter.ALL_CARDS)
            }
        }
    }

    @Test
    fun `missing selection dismisses tags dialog without submitting`() = assertUnavailableSelection { assertTrue(delete()) }

    @Test
    fun `truncated selection dismisses tags dialog without submitting`() =
        assertUnavailableSelection {
            writeBytes(readBytes().dropLast(1).toByteArray())
        }

    private fun assertUnavailableSelection(changeFile: IdsFile.() -> Unit) {
        val listener = Mockito.mock(TagsDialogListener::class.java)
        val fragment = TagsDialog(listener).withArguments(targetContext, TagsDialog.DialogType.EDIT_TAGS, listOf(addBasicNote().id))
        fragment.requireArguments().requireParcelable<IdsFile>(TagsDialog.ARG_TAGS_FILE).changeFile()
        Robolectric.buildActivity(FragmentActivity::class.java).use { controller ->
            controller.get().setTheme(CommonR.style.Theme_Light)
            val activity = controller.setup().get()
            fragment.show(activity.supportFragmentManager, "tags")
            advanceRobolectricLooper()
            assertNull(activity.supportFragmentManager.findFragmentByTag("tags"))
            assertEquals(targetContext.getString(CommonString.something_wrong), ShadowToast.getTextOfLatestToast())
            Mockito.verifyNoInteractions(listener)
        }
    }

    @Test
    fun `restoring after selection loss dismisses tags dialog`() {
        val fragment = TagsDialog().withArguments(targetContext, TagsDialog.DialogType.EDIT_TAGS, listOf(addBasicNote().id))
        val file = fragment.requireArguments().requireParcelable<IdsFile>(TagsDialog.ARG_TAGS_FILE)
        val savedState =
            Robolectric.buildActivity(FragmentActivity::class.java).use { controller ->
                controller.get().setTheme(CommonR.style.Theme_Light)
                val activity = controller.setup().get()
                fragment.show(activity.supportFragmentManager, "tags")
                advanceRobolectricLooper()
                controller.saveState().parcelledCopy(FragmentActivity::class.java.classLoader)
            }
        assertTrue(file.delete())
        ShadowToast.reset()
        Robolectric.buildActivity(FragmentActivity::class.java).use { controller ->
            controller.get().setTheme(CommonR.style.Theme_Light)
            val activity = controller.setup(savedState).get()
            advanceRobolectricLooper()
            assertNull(activity.supportFragmentManager.findFragmentByTag("tags"))
            assertEquals(targetContext.getString(CommonString.something_wrong), ShadowToast.getTextOfLatestToast())
        }
    }

    /** The hierarchy policy is covered in TagTreeTest; check the dialog-to-adapter update here. */
    @Test
    fun `adding a tag refreshes its visible checked row`() {
        val args = editTagsArguments(listOf("parent::existing"))
        runTagsDialogScenario(args) { fragment ->
            fragment.addTag("parent::added")
            val list = composeRule.onNode(hasScrollToIndexAction())
            list.performScrollToKey("parent")
            composeRule.onNodeWithText("parent").assertIsDisplayed()
            list.performScrollToKey("parent::added")
            composeRule.onNodeWithText("added").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("parent::added").assertIsOn()
            list.performScrollToKey("parent::existing")
            composeRule.onNodeWithText("existing").assertIsDisplayed()
        }
    }

    @Test // #11089
    fun test_SearchTag_spaceWillBeFilteredCorrectly() {
        val type = TagsDialog.DialogType.FILTER_BY_TAG
        val allTags = listOf("hello::world")
        val checkedTags = arrayListOf<String>()
        val args =
            TagsDialog(ParametersUtils.whatever())
                .withTestArguments(type, checkedTags, allTags)
                .requireArguments()
        val mockListener = Mockito.mock(TagsDialogListener::class.java)
        val factory = TagsDialogFactory(mockListener)
        runTagsDialogScenario(args, factory) { f: TagsDialog ->
            composeRule.onNodeWithContentDescription(f.getString(CommonString.filter_tags)).performClick()
            val input = composeRule.onNode(hasSetTextAction())
            input.performTextReplacement("hello ")
            input.assertTextContains("hello::")
            for (prefix in listOf("hello", "hello:", "hello::", "")) {
                input.performTextReplacement(prefix)
                input.performTextInput(" ")
                input.assertTextContains(if (prefix.isEmpty()) "::" else "hello::")
            }
        }
    }

    @Test
    fun `unicode tags can be serialized 16576`() {
        val type = TagsDialog.DialogType.FILTER_BY_TAG
        val allTags = listOf("02动作状态")

        val args =
            TagsDialog(ParametersUtils.whatever())
                .withTestArguments(type, arrayListOf(), allTags)
                .arguments
        val mockListener = Mockito.mock(TagsDialogListener::class.java)
        val factory = TagsDialogFactory(mockListener)
        FragmentScenario.launch(TagsDialog::class.java, args, CommonR.style.Theme_Light, factory).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onFragment { Timber.d("Dialog successfully opened") }
        }
    }

    @Test
    fun `squeezed dialog does not inflate every tag 22082`() {
        val allTags = (1..50).map { "tag$it" }
        val args =
            TagsDialog(ParametersUtils.whatever())
                .withTestArguments(TagsDialog.DialogType.FILTER_BY_TAG, arrayListOf(), allTags)
                .requireArguments()
        runTagsDialogScenario(args) { f: TagsDialog ->
            f.requireDialog().window!!.setLayout(500, 450)
            composeRule.waitForIdle()
            val drawn = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)).fetchSemanticsNodes()
            assertThat(drawn.size, lessThan(allTags.size))
        }
    }

    @Test
    @Config(qualifiers = "w731dp-h411dp")
    fun `keyboard pans the dialog on a short screen 22082`() {
        runTagsDialogScenario(editTagsArguments()) { f: TagsDialog ->
            assertThat(f.softInputAdjustment, equalTo(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN))
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp")
    fun `keyboard fits the dialog using IME insets on a tall screen`() {
        runTagsDialogScenario(editTagsArguments()) { f: TagsDialog ->
            assertThat(f.softInputAdjustment, equalTo(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING))
            assertThat(f.fitsKeyboardInsets, equalTo(true))
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp")
    fun `rotation switches between fitting the IME and panning 22082`() {
        runTagsDialogScenario(editTagsArguments()) { f: TagsDialog ->
            val portrait = Configuration(f.resources.configuration)
            val landscape =
                Configuration(portrait).apply {
                    screenWidthDp = 914
                    screenHeightDp = 411
                    orientation = Configuration.ORIENTATION_LANDSCAPE
                }
            f.onConfigurationChanged(landscape)

            assertThat(f.softInputAdjustment, equalTo(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN))
            assertThat(f.fitsKeyboardInsets, equalTo(false))

            f.onConfigurationChanged(portrait)
            assertThat(f.softInputAdjustment, equalTo(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING))
            assertThat(f.fitsKeyboardInsets, equalTo(true))
        }
    }

    @get:SuppressLint("NewApi") // These dialog tests run on the target SDK (API 30+).
    private val TagsDialog.fitsKeyboardInsets: Boolean
        get() = requireDialog().window!!.attributes.fitInsetsTypes and WindowInsets.Type.ime() != 0

    private val TagsDialog.softInputAdjustment: Int
        get() = requireDialog().window!!.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST

    private fun editTagsArguments(allTags: List<String> = listOf("a")) =
        TagsDialog(ParametersUtils.whatever())
            .withTestArguments(TagsDialog.DialogType.EDIT_TAGS, arrayListOf(), allTags)
            .requireArguments()

    // these are called 'withTestArguments' due to "extension is shadowed by a member" warnings
    // this is needed so we can pass in 'targetContext' for context.cacheDir
    private fun TagsDialog.withTestArguments(
        type: TagsDialog.DialogType,
        checkedTags: ArrayList<String>,
        allTags: Collection<String>,
    ): TagsDialog {
        val note = col.newNote()
        col.tags.bulkAdd(listOf(note.id), allTags.joinToString(separator = " "))
        col.addNote(note, 0L)
        return withArguments(
            context = targetContext,
            type = type,
            checkedTags = checkedTags,
        )
    }

    @Test
    fun `entering an existing tag shows an error and disables OK`() {
        val existingTag = "a"
        val validTag = "b"
        withAddTagDialog(allTags = listOf(existingTag)) {
            val input = composeRule.onNode(hasSetTextAction())
            val add = composeRule.onNodeWithText(targetContext.getString(CommonString.menu_add))
            input.performTextReplacement(validTag)
            add.assertIsEnabled()
            input.performTextReplacement(existingTag)
            composeRule.onNodeWithText(targetContext.getString(CommonString.tag_already_exists)).assertIsDisplayed()
            add.assertIsNotEnabled()
        }
    }

    @Test
    fun `entering a new valid tag clears the error and enables OK`() {
        val existingTag = "a"
        val validTag = "b"
        withAddTagDialog(allTags = listOf(existingTag)) {
            val input = composeRule.onNode(hasSetTextAction())
            val error = composeRule.onNodeWithText(targetContext.getString(CommonString.tag_already_exists))
            input.performTextReplacement(existingTag)
            error.assertIsDisplayed()
            input.performTextReplacement(validTag)
            error.assertDoesNotExist()
            composeRule.onNodeWithText(targetContext.getString(CommonString.menu_add)).assertIsEnabled()
        }
    }

    @Test
    fun `long-clicking a tag opens the add tag dialog prefilled with the tag as a prefix`() {
        val tag = "parent"
        runTagsDialogScenario(args = editTagsArguments(listOf(tag))) { tagsDialog ->
            composeRule.onNodeWithText(tag).performSemanticsAction(SemanticsActions.OnLongClick)
            advanceRobolectricLooper()
            composeRule.onNode(hasSetTextAction()).assertTextContains("$tag::")
        }
    }

    @Test
    fun `long-clicking a tag is ignored in every dialog type except EDIT_TAGS`() {
        // CUSTOM_STUDY only lists the tags of the notes passed in, so pass a tagged note
        val noteId =
            addBasicNote().id.also {
                col.tags.bulkAdd(
                    noteIds = listOf(it),
                    tags = "tag",
                )
            }
        for (type in TagsDialog.DialogType.entries - TagsDialog.DialogType.EDIT_TAGS) {
            val args =
                TagsDialog()
                    .withArguments(
                        context = targetContext,
                        type = type,
                        noteIds = listOf(noteId),
                    ).requireArguments()
            runTagsDialogScenario(args = args) { tagsDialog ->
                val dialogBefore = ShadowDialog.getLatestDialog()
                val row = composeRule.onNodeWithText("tag")
                assertFalse(SemanticsActions.OnLongClick in row.fetchSemanticsNode().config)
                assertEquals(
                    expected = dialogBefore,
                    actual = ShadowDialog.getLatestDialog(),
                    message = "$type: no add tag dialog should be shown",
                )
            }
        }
    }

    @Test
    fun `filtering and clearing keeps the chosen and unrelated checkbox states`() {
        runTagsDialogScenario(args = editTagsArguments(listOf("alpha", "beta"))) { dialog ->
            val alpha = composeRule.onNodeWithContentDescription("alpha")
            alpha.performClick()
            composeRule.onNodeWithContentDescription(dialog.getString(CommonString.filter_tags)).performClick()
            val search = composeRule.onNode(hasSetTextAction())
            search.performTextReplacement("beta")
            composeRule.onNodeWithContentDescription("beta").assertIsOff()
            search.performTextReplacement("")
            alpha.assertIsOn()
            composeRule.onNodeWithContentDescription("beta").assertIsOff()
        }
    }

    @Test
    fun `typing a new tag offers the inline add row and adds it on tap`() {
        runTagsDialogScenario(args = editTagsArguments(listOf("alpha"))) {
            composeRule.onNodeWithText("Add \"blank\"").assertDoesNotExist()
            val search = composeRule.onNode(hasSetTextAction())
            search.performTextReplacement("gamma")
            composeRule.onNodeWithText("Add \"gamma\"").assertIsDisplayed().performClick()
            advanceRobolectricLooper()
            composeRule.onNodeWithContentDescription("gamma").assertIsOn()
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `a composing input method does not offer or add a half-composed tag`() {
        runTagsDialogScenario(args = editTagsArguments(listOf("alpha"))) { dialog ->
            val search = composeRule.onNode(hasSetTextAction())
            search.performClick()
            dialog.queryValue = TextFieldValue("nihon", selection = TextRange(5), composition = TextRange(0, 5))
            composeRule.waitForIdle()

            composeRule.onNodeWithText("Add \"nihon\"").assertDoesNotExist()
            search.performKeyInput { pressKey(Key.Enter) }
            advanceRobolectricLooper()

            assertNull(dialog.queryValue.composition)
            composeRule.onNodeWithContentDescription("nihon").assertDoesNotExist()
            composeRule.onNodeWithText("Add \"nihon\"").assertIsDisplayed()
        }
    }

    private fun withAddTagDialog(
        allTags: List<String>,
        block: () -> Unit,
    ) {
        runTagsDialogScenario(args = editTagsArguments(allTags)) { tagsDialog ->
            composeRule.onNodeWithContentDescription(tagsDialog.getString(CommonString.add_tag)).performClick()
            advanceRobolectricLooper()
            block()
        }
    }

    private fun runTagsDialogScenario(
        args: Bundle,
        factory: TagsDialogFactory? = null,
        block: (TagsDialog) -> Unit,
    ) {
        FragmentScenario.launch(TagsDialog::class.java, args, CommonR.style.Theme_Light, factory).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            // the tags are read in the background
            composeRule.waitUntil(10_000) {
                advanceRobolectricLooper()
                val confirm = targetContext.getString(CommonString.dialog_confirm)
                val select = targetContext.getString(CommonString.select)
                composeRule
                    .onAllNodes((hasText(confirm) or hasText(select)) and isEnabled())
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            scenario.onFragment { tagsDialog: TagsDialog ->
                block(tagsDialog)
            }
        }
    }
}
