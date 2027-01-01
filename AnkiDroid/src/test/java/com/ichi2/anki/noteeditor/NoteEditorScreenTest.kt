// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.noteeditor

import android.content.Intent
import android.graphics.Rect
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
import android.widget.EditText
import android.widget.ScrollView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasContentDescriptionExactly
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.core.content.edit
import androidx.core.graphics.get
import androidx.core.view.drawToBitmap
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.FieldEditLine
import com.ichi2.anki.NoteEditorActivity
import com.ichi2.anki.NoteEditorFragment
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.destinations.NoteEditorDestination
import com.ichi2.anki.common.ui.TransitionDirection
import com.ichi2.anki.common.utils.Dp
import com.ichi2.anki.common.utils.android.getColorFromAttr
import com.ichi2.anki.common.utils.dp
import com.ichi2.testutils.dispatchInsets
import com.ichi2.testutils.ext.snackbarText
import com.ichi2.testutils.simulateKeyboard
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import com.ichi2.anki.common.android.R as CommonR

/** What the parts of the editor's screen offer: the action in its bar, the cards of the fields and the formatting bar */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoteEditorScreenTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `Add waits for something in the first field, which can be media alone`() {
        val editor = openEditor().noteEditorFragment
        val add = action(CommonString.menu_add)
        add.assertIsNotEnabled()

        editor.type(1, "only the answer")
        add.assertIsNotEnabled()

        editor.type(0, "cat")
        add.assertIsEnabled()
        editor.type(0, " ")
        add.assertIsNotEnabled()
        editor.type(0, "<b></b>")
        add.assertIsNotEnabled()

        editor.type(0, "<img src=\"cat.jpg\">")
        add.assertIsEnabled()
        editor.type(0, "[sound:cat.mp3]")
        add.assertIsEnabled()
    }

    @Test
    fun `once the Note is added, Add waits again and the first field has the focus`() {
        val editor = openEditor().noteEditorFragment
        editor.type(0, "cat")
        editor.type(1, "meows")
        editor.line(1).editText.requestFocus()

        action(CommonString.menu_add).performClick()
        advanceRobolectricLooper()

        assertEquals(1, col.noteCount())
        action(CommonString.menu_add).assertIsNotEnabled()
        assertTrue(editor.line(0).editText.hasFocus())
        assertTrue(editor.formattingBar.isVisible)
    }

    @Test
    fun `Save is there for a Note with an empty first field`() {
        val card = addBasicNote("cat", "meows").firstCard()
        val editor = openEditor(NoteEditorDestination.EditSelection(listOf(card.id), TransitionDirection.DEFAULT)).noteEditorFragment
        action(CommonString.save).assertIsEnabled()

        editor.type(0, "")
        action(CommonString.save).assertIsEnabled()
    }

    @Test
    fun `Ctrl+Enter on an empty Note says why it is not added`() {
        val editor = openEditor().noteEditorFragment

        assertTrue(editor.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0, KeyEvent.META_CTRL_ON)))
        advanceRobolectricLooper()

        assertEquals(TR.addingTheFirstFieldIsEmpty(), editor.snackbarText)
        assertEquals(0, col.noteCount())
    }

    @Test
    fun `the name of a field collapses it and says so`() {
        val front = openEditor().noteEditorFragment.line(0)
        val name = composeRule.onNode(hasText("Front") and hasClickAction())

        name.assert(clickSays(TR.editingCollapseField())).performClick()
        advanceRobolectricLooper()
        assertFalse(front.editText.isVisible)

        name.assert(clickSays(TR.editingExpandField())).performClick()
        advanceRobolectricLooper()
        assertTrue(front.editText.isVisible)
    }

    @Test
    fun `a tap on the card of a field goes to its text, also when it is collapsed`() {
        val editor = openEditor().noteEditorFragment
        val back = editor.line(1)

        back.performClick()
        advanceRobolectricLooper()
        assertTrue(back.editText.isFocused)

        composeRule.onNode(hasText("Back") and hasClickAction()).performClick()
        advanceRobolectricLooper()
        assertFalse(back.editText.isVisible)
        back.performClick()
        advanceRobolectricLooper()
        assertTrue(back.editText.isVisible && back.editText.isFocused)
    }

    @Test
    fun `the card of the field with the focus has the whole outline, also when it was drawn without`() {
        val back = openEditor().noteEditorFragment.line(1)
        assertEquals(1, back.editText.minLines)
        val outline = back.leftEdge(2)
        assertEquals(1, outline.toSet().size)

        back.editText.requestFocus()

        val accent = getColorFromAttr(back.context, CommonR.attr.foundationEmphasis)
        assertEquals(listOf(accent, accent), back.leftEdge(2))
        back.editText.clearFocus()
        assertEquals(outline, back.leftEdge(2))
    }

    @Test
    fun `a pinned field says it is on`() {
        openEditor()
        val pin = composeRule.onNodeWithContentDescription(targetContext.getString(CommonString.note_editor_toggle_sticky, "Front"))

        // a checkbox is read as "checked", a switch as "on"
        pin.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertIsOff()
        pin.performClick()
        pin.assertIsOn()
    }

    @Test
    fun `the Note Type and the Deck are named for a screen reader`() {
        openEditor()

        for ((label, name) in listOf(TR.notetypesNotetype() to "Basic", TR.decksDeck() to "Default")) {
            composeRule.onNode(hasContentDescription("$label, $name") and hasText(name) and hasClickAction()).assertExists()
        }
    }

    @Test
    fun `the Deck of one of the Note's Cards is named once for a screen reader`() {
        val card = addNoteUsingNoteTypeName("Basic (and reversed card)", "cat", "meows").firstCard()
        openEditor(NoteEditorDestination.EditSelection(listOf(card.id), TransitionDirection.DEFAULT))

        val spoken = "${targetContext.getString(CommonString.CardEditorCardDeck)} Default"
        composeRule.onNode(hasContentDescriptionExactly(spoken) and hasClickAction()).assertExists()
    }

    @Test
    fun `the formatting bar is there while a field has the focus`() {
        val editor = openEditor().noteEditorFragment
        val bar = editor.formattingBar
        assertTrue(bar.isVisible, "the first field has the focus when the editor opens")

        editor.line(0).editText.clearFocus()
        advanceRobolectricLooper()
        assertFalse(bar.isVisible)
        assertEquals(0, editor.spaceBelowFields)

        editor.line(1).editText.requestFocus()
        advanceRobolectricLooper()
        assertTrue(bar.isVisible)
        assertTrue(editor.spaceBelowFields > 0)

        composeRule.onNodeWithContentDescription(targetContext.getString(CommonString.format_insert_bold)).performClick()
        advanceRobolectricLooper()
        assertEquals("<b></b>", editor.getFieldForTest(1).fieldText)
        assertTrue(bar.isVisible)

        composeRule.onNodeWithContentDescription(targetContext.getString(CommonString.insert_heading)).performClick()
        advanceRobolectricLooper()
        assertTrue(bar.isVisible, "behind its dialog")
    }

    @Test
    fun `without touch the focus reaches the formatting bar`() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val editor = openEditor().noteEditorFragment

        assertTrue(editor.requireView().findViewById<View>(R.id.editor_details).requestFocus())
        advanceRobolectricLooper()
        assertTrue(editor.formattingBar.isVisible)

        assertTrue(editor.formattingBar.requestFocus())
        advanceRobolectricLooper()
        assertTrue(editor.formattingBar.isVisible)
    }

    @Test
    fun `the setting still hides the formatting bar`() {
        getPreferences().edit { putBoolean("noteEditorShowToolbar", false) }
        val editor = openEditor().noteEditorFragment

        editor.line(1).editText.requestFocus()
        advanceRobolectricLooper()

        assertFalse(editor.formattingBar.isVisible)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `only the list of fields scrolls, and the field with the focus stays above the bar and the keyboard`() {
        addStandardNoteType("Ten fields", Array(10) { "Field ${it + 1}" }, "{{Field 1}}", "{{Field 2}}")
        val noteType = checkNotNull(col.notetypes.byName("Ten fields"))
        val activity = openEditor { putExtra(NoteEditorFragment.EXTRA_NOTE_TYPE_ID, noteType.id) }
        val editor = activity.noteEditorFragment
        val list = editor.requireView().findViewById<ScrollView>(R.id.note_editor_layout)
        val chips = editor.requireView().findViewById<View>(R.id.editor_selectors)
        // a smooth scroll needs frames, which are not drawn here
        list.isSmoothScrollingEnabled = false
        val last = editor.line(9).editText

        last.requestFocus()
        advanceRobolectricLooper()
        activity.simulateKeyboard()

        assertTrue(list.scrollY > 0)
        val text = last.onScreen()
        assertEquals(last.height, text.height(), "the whole field shows")
        assertTrue(text.top >= chips.onScreen().bottom)
        assertTrue(text.bottom <= editor.formattingBar.onScreen().top)

        val chipsAfterScrolling = chips.onScreen()
        list.scrollTo(0, 0)
        assertEquals(chipsAfterScrolling, chips.onScreen())
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `on a phone on its side, the line being typed shows above the bar and the keyboard`() = checkTypingInLandscape()

    @Test
    @Config(qualifiers = "w411dp-h891dp", fontScale = 1.5f)
    fun `on a phone on its side, the line being typed shows in text half as large again`() = checkTypingInLandscape()

    @Test
    @Config(qualifiers = "w411dp-h891dp", fontScale = 2f)
    fun `on a phone on its side, the line being typed shows in text twice as large`() = checkTypingInLandscape()

    private fun checkTypingInLandscape() {
        val controller = startEditor()
        val activity = controller.get()
        val editor = activity.noteEditorFragment
        val chips = editor.requireView().findViewById<View>(R.id.editor_selectors)
        activity.dispatchInsets(navBarBottom = 24.dp, imeBottom = 300.dp)
        advanceRobolectricLooper()
        assertTrue(chips.isVisible)

        RuntimeEnvironment.setQualifiers("+land")
        controller.configurationChange()
        // the window tells its views, which it does not do here
        activity.window.decorView.dispatchConfigurationChanged(activity.resources.configuration)
        composeRule.waitForIdle()
        advanceRobolectricLooper()
        assertSame(editor, activity.noteEditorFragment, "the editor handles this change itself")
        // Gboard is 237dp high on such a phone
        activity.dispatchInsets(navBarBottom = 24.dp, imeBottom = 240.dp)
        assertFalse(chips.isVisible)
        checkLineBeingTypedShows(editor)

        activity.dispatchInsets(navBarBottom = 24.dp)
        advanceRobolectricLooper()
        assertTrue(chips.isVisible, "once the keyboard is gone")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `the chips follow the height of the window, also when it changes after the insets and without the formatting bar`() {
        getPreferences().edit { putBoolean("noteEditorShowToolbar", false) }
        val activity = openEditor()
        val chips = activity.noteEditorFragment.requireView().findViewById<View>(R.id.editor_selectors)
        activity.dispatchInsets(navBarBottom = 24.dp, imeBottom = 240.dp)

        for ((height, chipsShow) in listOf(891.dp to true, 411.dp to false, 891.dp to true)) {
            activity.window.decorView.layOut(411.dp, height)
            assertEquals(chipsShow, chips.isVisible, "$height")
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `on Android 14 and older, a small phone shows the chips and the line being typed above the keyboard`() {
        val activity = openEditor()
        val editor = activity.noteEditorFragment
        activity.reportHeightWithoutSystemBars(640.dp)

        activity.dispatchInsets(navBarBottom = 48.dp, imeBottom = 299.dp)
        advanceRobolectricLooper()

        assertTrue(editor.requireView().findViewById<View>(R.id.editor_selectors).isVisible)
        checkLineBeingTypedShows(editor)
    }

    @Test
    @Config(qualifiers = "w360dp-h340dp")
    fun `below 175 percent text, long Note Type and Deck names stay on one row with Note Type capped at 40 percent`() {
        val activity = openEditor(extras = longNames())
        activity.reportHeightWithoutSystemBars(340.dp)

        activity.dispatchInsets(navBarBottom = 48.dp)
        advanceRobolectricLooper()

        val (noteType, deck) =
            listOf(TR.notetypesNotetype(), TR.decksDeck()).map {
                composeRule
                    .onNode(hasContentDescription("$it, ", substring = true) and hasClickAction())
                    .fetchSemanticsNode()
                    .boundsInWindow
            }
        assertTrue(deck.left >= noteType.right, "$deck should sit beside $noteType on one line")
        val rowWidth =
            activity.noteEditorFragment
                .requireView()
                .findViewById<View>(R.id.editor_selectors)
                .width
        assertTrue(noteType.width <= rowWidth * 0.41f, "Note Type (${noteType.width}) should be at most 40% of $rowWidth")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 1.75f)
    fun `from 175 percent text, Note Type and Deck stack on two rows`() {
        val activity = openEditor(extras = longNames())
        activity.reportHeightWithoutSystemBars(640.dp)

        activity.dispatchInsets(navBarBottom = 48.dp)
        advanceRobolectricLooper()

        val (noteType, deck) =
            listOf(TR.notetypesNotetype(), TR.decksDeck()).map {
                composeRule
                    .onNode(hasContentDescription("$it, ", substring = true) and hasClickAction())
                    .fetchSemanticsNode()
                    .boundsInWindow
            }
        assertTrue(deck.top >= noteType.bottom, "$deck is not below $noteType")
    }

    /** Before Android 15 the configuration leaves out the status bar and the navigation bar, which has buttons here */
    private fun NoteEditorActivity.reportHeightWithoutSystemBars(window: Dp) {
        resources.configuration.screenHeightDp = (window.dp - 24 - 48).toInt()
    }

    @Test
    @Config(qualifiers = "w411dp-h255dp")
    fun `the upper, smaller part of a split screen has the chips and the line being typed`() = checkSmallWindow()

    @Test
    @Config(qualifiers = "w411dp-h255dp", fontScale = 2f)
    fun `the smaller part of a split screen has the chips and the line being typed in text twice as large`() = checkSmallWindow()

    @Test
    @Config(qualifiers = "w411dp-h299dp")
    fun `the lower, smaller part of a split screen has the chips and the line being typed`() = checkSmallWindow(navBar = 24.dp)

    @Test
    @Config(qualifiers = "w360dp-h315dp")
    fun `half the screen of a small phone has the chips and the line being typed`() = checkSmallWindow(navBar = 48.dp)

    // the smallest window Android gives an app
    @Test
    @Config(qualifiers = "w360dp-h220dp")
    fun `in the smallest window, long names share a row`() = checkSmallWindow(extras = longNames())

    @Test
    @Config(qualifiers = "w360dp-h220dp", fontScale = 2f)
    fun `in the smallest window, long names share a row in text twice as large`() = checkSmallWindow(extras = longNames())

    private fun longNames(): Intent.() -> Unit {
        val noteType = checkNotNull(col.notetypes.byName("Basic (optional reversed card)"))
        val deck = addDeck("Pharmacology::Antibiotics and their mechanisms of action")
        return {
            putExtra(NoteEditorFragment.EXTRA_NOTE_TYPE_ID, noteType.id)
            putExtra(NoteEditorFragment.EXTRA_DID, deck)
        }
    }

    /** A window which is small by itself: closing the keyboard would not bring the chips back */
    private fun checkSmallWindow(
        navBar: Dp = 0.dp,
        extras: Intent.() -> Unit = {},
    ) {
        val activity = openEditor(extras = extras)
        val editor = activity.noteEditorFragment
        val chips = editor.requireView().findViewById<View>(R.id.editor_selectors)

        activity.dispatchInsets(navBarBottom = navBar)
        advanceRobolectricLooper()
        assertTrue(chips.isVisible, "no keyboard is open")
        assertEquals(chips.height, chips.onScreen().height(), "the whole row shows")
        for (label in listOf(TR.notetypesNotetype(), TR.decksDeck())) {
            composeRule.onNode(hasContentDescription("$label, ", substring = true) and hasClickAction()).assertIsDisplayed()
        }
        checkLineBeingTypedShows(editor)

        activity.dispatchInsets(navBarBottom = navBar, imeVisible = true)
        advanceRobolectricLooper()
        assertTrue(chips.isVisible, "the keyboard is over the other app")

        activity.dispatchInsets(navBarBottom = navBar, imeBottom = 100.dp)
        advanceRobolectricLooper()
        assertFalse(chips.isVisible, "the keyboard takes the room")

        activity.dispatchInsets(navBarBottom = navBar)
        advanceRobolectricLooper()
        assertTrue(chips.isVisible, "once the keyboard is gone")
    }

    private fun checkLineBeingTypedShows(editor: NoteEditorFragment) {
        val list = editor.requireView().findViewById<ScrollView>(R.id.note_editor_layout)
        val front = editor.line(0).editText
        list.isSmoothScrollingEnabled = false
        for (text in listOf("one", "one\ntwo\nthree\nfour")) {
            front.setText(text)
            front.setSelection(text.length)
            advanceRobolectricLooper()
            // the end of the scroll to the line: its frames are not drawn here
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            list.computeScroll()

            val line = front.lineBeingTyped()
            val shown = list.onScreen()
            assertTrue(line.top >= shown.top && line.bottom <= shown.bottom, "$line is not in $shown")
            assertTrue(shown.bottom <= editor.formattingBar.onScreen().top)
        }
    }

    @Test
    fun `every tag is shown`() {
        val tags = List(12) { "chapter::section-$it" }
        openEditor { putExtra(NoteEditorFragment.EXTRA_TAGS, tags.toTypedArray()) }

        val shown =
            composeRule
                .onNode(hasText(TR.browsingSidebarTags()) and hasClickAction())
                .fetchSemanticsNode()
                .config[SemanticsProperties.Text]
                .joinToString(" ")
        assertEquals(emptyList(), tags.filter { it !in shown })
    }

    private fun openEditor(
        destination: NoteEditorDestination = NoteEditorDestination.AddNote(),
        extras: Intent.() -> Unit = {},
    ): NoteEditorActivity = startEditor(destination, extras).get()

    private fun startEditor(
        destination: NoteEditorDestination = NoteEditorDestination.AddNote(),
        extras: Intent.() -> Unit = {},
    ): ActivityController<NoteEditorActivity> =
        startActivityControllerNormallyOpenCollectionWithIntent(
            NoteEditorActivity::class.java,
            destination.toIntent(targetContext).apply(extras),
        ).also { advanceRobolectricLooper() }

    /** The button in the app bar, whose title can be the same word */
    private fun action(label: Int) = composeRule.onNode(hasText(targetContext.getString(label)) and hasClickAction())

    private fun NoteEditorFragment.type(
        field: Int,
        text: String,
    ) {
        setFieldValueFromUi(field, text)
        advanceRobolectricLooper()
    }

    private fun NoteEditorFragment.line(field: Int): FieldEditLine =
        generateSequence(getFieldForTest(field).parent) { it.parent }.firstNotNullOf { it as? FieldEditLine }

    private val NoteEditorFragment.formattingBar: View get() = requireView().findViewById(R.id.editor_toolbar)

    /** What the list of fields leaves free for the bar */
    private val NoteEditorFragment.spaceBelowFields: Int
        get() = requireView().height - requireView().findViewById<View>(R.id.note_editor_layout).bottom

    /** The first pixels of the row halfway down */
    private fun View.leftEdge(pixels: Int): List<Int> {
        val picture = drawToBitmap()
        return List(pixels) { picture[it, height / 2] }
    }

    /** Where the line with the cursor is on the screen, also when something covers it */
    private fun EditText.lineBeingTyped(): Rect {
        val line = layout.getLineForOffset(selectionEnd)
        val (left, top) = IntArray(2).also(::getLocationInWindow)
        val textTop = top + totalPaddingTop - scrollY
        return Rect(left, textTop + layout.getLineTop(line), left + width, textTop + layout.getLineBottom(line))
    }

    private fun View.layOut(
        width: Dp,
        height: Dp,
    ) {
        val (widthPx, heightPx) = listOf(width, height).map { it.toPx(context) }
        measure(makeMeasureSpec(widthPx, EXACTLY), makeMeasureSpec(heightPx, EXACTLY))
        layout(0, 0, widthPx, heightPx)
    }

    private fun View.onScreen() = Rect().also { check(getGlobalVisibleRect(it)) { "not on the screen" } }

    private fun clickSays(label: String) =
        SemanticsMatcher("click says \"$label\"") { node -> node.config.getOrNull(SemanticsActions.OnClick)?.label == label }
}
