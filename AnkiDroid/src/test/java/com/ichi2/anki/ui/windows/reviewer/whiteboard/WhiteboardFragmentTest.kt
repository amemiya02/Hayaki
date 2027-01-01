// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer.whiteboard

import android.graphics.Path
import android.os.SystemClock
import android.view.InputDevice
import android.view.Menu
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.appcompat.widget.PopupMenu
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.core.view.isVisible
import androidx.fragment.app.commitNow
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.cardviewer.Gesture
import com.ichi2.anki.preferences.reviewer.WhiteboardAction
import com.ichi2.anki.reviewer.MappableBinding.Companion.toPreferenceString
import com.ichi2.anki.reviewer.ReviewerBinding
import com.ichi2.testutils.launchFragmentInContainer
import com.ichi2.utils.toRGBAHex
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import com.ichi2.anki.common.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class WhiteboardFragmentTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun `two finger tap clears the whiteboard with finger drawing`() = checkTapClearsWhiteboard(Gesture.TWO_FINGER_TAP, fingerCount = 2)

    @Test
    fun `three finger tap clears the whiteboard with finger drawing`() = checkTapClearsWhiteboard(Gesture.THREE_FINGER_TAP, fingerCount = 3)

    @Test
    fun `four finger tap clears the whiteboard with finger drawing`() = checkTapClearsWhiteboard(Gesture.FOUR_FINGER_TAP, fingerCount = 4)

    @Test
    fun `single finger input does not draw in stylus mode`() {
        WhiteboardRepository(getPreferences()).stylusOnlyMode = true
        withWhiteboard { fragment ->
            fragment.dispatchFingerTouch(MotionEvent.ACTION_DOWN, 1)
            fragment.dispatchFingerTouch(MotionEvent.ACTION_MOVE, 1)
            fragment.dispatchFingerTouch(MotionEvent.ACTION_UP, 1)
            assertEquals(emptyList(), fragment.viewModel.paths.value)
        }
    }

    @Test
    fun `hiding toolbar does not crash after view is destroyed`() {
        changeToolbarVisibilityBeforeDestroyingView(isShown = false)
    }

    @Test
    fun `showing toolbar does not crash after view is destroyed`() {
        changeToolbarVisibilityBeforeDestroyingView(isShown = true)
    }

    @Test
    fun `toolbar visibility is no longer observed after view is destroyed`() {
        withWhiteboard { fragment ->
            val viewModel = ViewModelProvider(fragment)[WhiteboardViewModel::class.java]
            fragment.parentFragmentManager.commitNow { detach(fragment) }
            assertNull(fragment.view)

            viewModel.setIsToolbarShown(!viewModel.isToolbarShown.value)
        }
    }

    @Test
    fun `recreated view restores brush when stylus button is no longer pressed`() {
        launchFragmentInContainer<WhiteboardFragment>().use { scenario ->
            lateinit var retainedViewModel: WhiteboardViewModel
            scenario.onFragment { fragment ->
                retainedViewModel = ViewModelProvider(fragment)[WhiteboardViewModel::class.java]
                val view = fragment.whiteboardView
                view.dispatchStylusTouch(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_STYLUS_PRIMARY)
                view.dispatchStylusTouch(MotionEvent.ACTION_UP, MotionEvent.BUTTON_STYLUS_PRIMARY)
                assertIs<WhiteboardTool.Eraser>(retainedViewModel.activeTool.value)
            }

            // The button is released while the old view is unavailable to receive the event.
            scenario.recreate()
            scenario.onFragment { fragment ->
                assertSame(retainedViewModel, ViewModelProvider(fragment)[WhiteboardViewModel::class.java])
                val view = fragment.whiteboardView
                view.dispatchStylusTouch(MotionEvent.ACTION_DOWN)
                assertIs<WhiteboardTool.Brush>(view.activeTool)
            }
        }
    }

    @Test
    fun `recreated view restores brush when stylus button is released mid stroke`() {
        launchFragmentInContainer<WhiteboardFragment>().use { scenario ->
            lateinit var retainedViewModel: WhiteboardViewModel
            scenario.onFragment { fragment ->
                retainedViewModel = ViewModelProvider(fragment)[WhiteboardViewModel::class.java]
                val view = fragment.whiteboardView
                view.dispatchStylusTouch(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_STYLUS_PRIMARY)
                view.dispatchStylusTouch(MotionEvent.ACTION_UP, MotionEvent.BUTTON_STYLUS_PRIMARY)
                assertIs<WhiteboardTool.Eraser>(retainedViewModel.activeTool.value)
            }

            // The button stays held while the activity is recreated and the next stroke begins.
            scenario.recreate()
            scenario.onFragment { fragment ->
                assertSame(retainedViewModel, ViewModelProvider(fragment)[WhiteboardViewModel::class.java])
                val view = fragment.whiteboardView
                view.dispatchStylusTouch(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_STYLUS_PRIMARY)
                assertIs<WhiteboardTool.Eraser>(view.activeTool)

                view.dispatchStylusTouch(MotionEvent.ACTION_MOVE)
                assertIs<WhiteboardTool.Brush>(view.activeTool, "Releasing the button should restore the brush during this stroke")
            }
        }
    }

    @Test
    fun `selecting an identical brush updates toolbar selection`() {
        launchFragmentInContainer<WhiteboardFragment>().use { scenario ->
            scenario.onFragment { fragment ->
                val viewModel = ViewModelProvider(fragment)[WhiteboardViewModel::class.java]
                viewModel.addBrush(viewModel.currentBrushColor)
                assertEquals(viewModel.brushes.value[0], viewModel.brushes.value[1])
            }
            advanceRobolectricLooper()
            scenario.onFragment { fragment ->
                ViewModelProvider(fragment)[WhiteboardViewModel::class.java].setActiveBrush(0)
            }
            advanceRobolectricLooper()
            lateinit var color: String
            scenario.onFragment { fragment -> color = fragment.viewModel.currentBrushColor.toRGBAHex() }
            val tools = compose.onAllNodesWithContentDescription(color)
            tools[0].assertIsSelected()
            scenario.onFragment { fragment -> fragment.viewModel.setActiveBrush(1) }
            tools[1].assertIsSelected()
            tools[0].assertIsNotSelected()
        }
    }

    @Test
    fun `whiteboard toolbar targets are 48dp and brushes do not display raw pixel numbers`() {
        launchFragmentInContainer<WhiteboardFragment>().use { scenario ->
            advanceRobolectricLooper()
            lateinit var color: String
            scenario.onFragment { fragment -> color = fragment.viewModel.currentBrushColor.toRGBAHex() }

            val brushBounds = compose.onAllNodesWithContentDescription(color)[0].getUnclippedBoundsInRoot()
            val eraserBounds =
                compose
                    .onNodeWithContentDescription(
                        targetContext.getString(CommonR.string.eraser),
                    ).getUnclippedBoundsInRoot()
            val undoBounds = compose.onNodeWithContentDescription(targetContext.getString(CommonR.string.undo)).getUnclippedBoundsInRoot()
            assertTrue(brushBounds.right - brushBounds.left >= 48.dp)
            assertTrue(brushBounds.bottom - brushBounds.top >= 48.dp)
            assertTrue(eraserBounds.right - eraserBounds.left >= 48.dp)
            assertTrue(undoBounds.right - undoBounds.left >= 48.dp)
        }
    }

    @Test
    fun `swiping bottom toolbar straight down near left edge hides without teleporting`() {
        val container = FrameLayout(targetContext)
        val toolbar = WhiteboardToolbar(targetContext)
        toolbar.setAlignment(ToolbarAlignment.BOTTOM)
        container.addView(toolbar)
        container.layout(0, 0, 1000, 1600)
        toolbar.layout(50, 1400, 950, 1560)

        val alignments = mutableListOf<ToolbarAlignment>()
        val visibilities = mutableListOf<Boolean>()
        toolbar.onAlignmentChanged = { alignments += it }
        toolbar.onToolbarVisibilityChanged = { visibilities += it }

        val t = SystemClock.uptimeMillis()
        // Start near the left edge of the container (x = 80 < 22% of 1000) and swipe straight down to hide.
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 30f, 50f, 0).apply { offsetLocation(50f, 1400f) }
        val move = MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, 30f, 170f, 0).apply { offsetLocation(50f, 1400f) }
        val up = MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, 30f, 170f, 0).apply { offsetLocation(50f, 1400f) }
        try {
            toolbar.onInterceptTouchEvent(down)
            assertTrue(toolbar.onInterceptTouchEvent(move))
            toolbar.onTouchEvent(move)
            toolbar.onTouchEvent(up)
        } finally {
            down.recycle()
            move.recycle()
            up.recycle()
        }

        assertEquals(emptyList(), alignments, "Downward hide swipe must not teleport toolbar to LEFT")
        assertEquals(listOf(false), visibilities)
    }

    @Test
    fun `cancelled toolbar drag restores state without teleporting or hiding`() {
        val container = FrameLayout(targetContext)
        val toolbar = WhiteboardToolbar(targetContext)
        toolbar.setAlignment(ToolbarAlignment.BOTTOM)
        container.addView(toolbar)
        container.layout(0, 0, 1000, 1600)
        toolbar.layout(200, 1400, 800, 1560)

        val alignments = mutableListOf<ToolbarAlignment>()
        val visibilities = mutableListOf<Boolean>()
        toolbar.onAlignmentChanged = { alignments += it }
        toolbar.onToolbarVisibilityChanged = { visibilities += it }

        val t = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 10f, 50f, 0)
        val move = MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, 750f, -400f, 0)
        val cancel = MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_CANCEL, 750f, -400f, 0)
        try {
            toolbar.onInterceptTouchEvent(down)
            assertTrue(toolbar.onInterceptTouchEvent(move))
            toolbar.onTouchEvent(move)
            toolbar.onTouchEvent(cancel)
        } finally {
            down.recycle()
            move.recycle()
            cancel.recycle()
        }

        assertEquals(emptyList(), alignments, "ACTION_CANCEL must never snap to another edge")
        assertEquals(listOf(true), visibilities)
    }

    @Test
    fun `brush dot diameter uses stored pixel width clamped to 4dp through 24dp`() {
        // 3x density (xxhdpi): 4dp = 12px, 24dp = 72px. A 15px stroke must render at 15px, not 45px.
        assertEquals(15f, brushDotDiameterPx(brushWidthPx = 15f, minDiameterPx = 12f, maxDiameterPx = 72f))
        assertEquals(12f, brushDotDiameterPx(brushWidthPx = 2f, minDiameterPx = 12f, maxDiameterPx = 72f))
        assertEquals(72f, brushDotDiameterPx(brushWidthPx = 90f, minDiameterPx = 12f, maxDiameterPx = 72f))
    }

    private fun checkTapClearsWhiteboard(
        gesture: Gesture,
        fingerCount: Int,
    ) {
        editPreferences {
            putString(WhiteboardAction.CLEAR.preferenceKey, listOf(ReviewerBinding.fromGesture(gesture)).toPreferenceString())
        }
        WhiteboardRepository(getPreferences()).stylusOnlyMode = false
        withWhiteboard { fragment ->
            val view = fragment.whiteboardView
            assertFalse(view.isStylusOnlyMode)
            fragment.viewModel.addPath(Path().apply { lineTo(10f, 10f) })
            assertEquals(1, fragment.viewModel.paths.value.size)

            fragment.tapWithFingers(fingerCount)

            assertEquals(emptyList(), fragment.viewModel.paths.value)
            assertFalse(view.isStylusOnlyMode)
            view.dispatchStylusTouch(MotionEvent.ACTION_DOWN)
            view.dispatchStylusTouch(MotionEvent.ACTION_UP)
            assertEquals(1, fragment.viewModel.paths.value.size, "Stylus drawing should still work")
        }
    }

    private fun WhiteboardFragment.tapWithFingers(fingerCount: Int) {
        dispatchFingerTouch(MotionEvent.ACTION_DOWN, 1)
        for (count in 2..fingerCount) {
            dispatchFingerTouch(
                MotionEvent.ACTION_POINTER_DOWN or ((count - 1) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                count,
            )
        }
        for (count in fingerCount downTo 2) {
            dispatchFingerTouch(
                MotionEvent.ACTION_POINTER_UP or ((count - 1) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                count,
            )
        }
        dispatchFingerTouch(MotionEvent.ACTION_UP, 1)
    }

    private fun WhiteboardFragment.dispatchFingerTouch(
        action: Int,
        pointerCount: Int,
    ) {
        val event =
            MotionEvent.obtain(
                0L,
                0L,
                action,
                pointerCount,
                Array(pointerCount) { index ->
                    MotionEvent.PointerProperties().apply {
                        id = index
                        toolType = MotionEvent.TOOL_TYPE_FINGER
                    }
                },
                Array(pointerCount) { index ->
                    MotionEvent.PointerCoords().apply {
                        x = 50f + index * 20f
                        y = 50f
                    }
                },
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_TOUCHSCREEN,
                0,
            )
        try {
            // Use the parent: rejecting ACTION_DOWN prevents later pointer events reaching the whiteboard.
            requireView().dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun WhiteboardView.dispatchStylusTouch(
        action: Int,
        buttonState: Int = 0,
    ) {
        val properties =
            arrayOf(
                MotionEvent.PointerProperties().apply {
                    id = 0
                    toolType = MotionEvent.TOOL_TYPE_STYLUS
                },
            )
        val coordinates =
            arrayOf(
                MotionEvent.PointerCoords().apply {
                    x = 50f
                    y = 50f
                },
            )
        val event =
            MotionEvent.obtain(
                0L,
                0L,
                action,
                1,
                properties,
                coordinates,
                0,
                buttonState,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_STYLUS,
                0,
            )
        try {
            dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun changeToolbarVisibilityBeforeDestroyingView(isShown: Boolean) {
        WhiteboardRepository(getPreferences()).isToolbarShown = !isShown
        var toolbarUpdated = false
        withWhiteboard { fragment ->
            fragment.whiteboardToolbar.onToolbarVisibilityChanged = { toolbarUpdated = true }
            val viewModel = ViewModelProvider(fragment)[WhiteboardViewModel::class.java]
            viewModel.setIsToolbarShown(isShown)

            // Destroy the view before the posted toolbar update can run.
            fragment.parentFragmentManager.commitNow { detach(fragment) }
            assertNull(fragment.view)
        }
        assertFalse(toolbarUpdated, "the destroyed toolbar should not be updated")
    }

    @Test
    fun `hiding the whiteboard shows the Card beneath and keeps the whiteboard on`() {
        withWhiteboard { fragment ->
            val shownChanges = mutableListOf<Boolean>()
            fragment.onDrawingShownChanged = { shownChanges += it }
            val hide = targetContext.getString(CommonR.string.hide_whiteboard)
            val show = targetContext.getString(CommonR.string.show_whiteboard)

            assertEquals(hide, fragment.overflowMenu().findItem(R.id.action_toggle_drawing).title)
            fragment.onMenuItemClick(fragment.overflowMenu().findItem(R.id.action_toggle_drawing))
            advanceRobolectricLooper()

            assertFalse(fragment.whiteboardView.isVisible, "the drawing is hidden")
            assertTrue(fragment.whiteboardToolbar.isVisible, "the tools stay, to show it again")
            assertEquals(show, fragment.overflowMenu().findItem(R.id.action_toggle_drawing).title)

            fragment.onMenuItemClick(fragment.overflowMenu().findItem(R.id.action_toggle_drawing))
            advanceRobolectricLooper()
            assertTrue(fragment.whiteboardView.isVisible)
            assertEquals(listOf(false, true), shownChanges)
        }
    }

    private fun withWhiteboard(block: (WhiteboardFragment) -> Unit) {
        launchFragmentInContainer<WhiteboardFragment>().use { scenario ->
            scenario.onFragment { fragment -> block(fragment) }
            advanceRobolectricLooper()
        }
    }
}

/** The whiteboard's overflow menu as it would open now */
internal fun WhiteboardFragment.overflowMenu(): Menu =
    PopupMenu(requireContext(), whiteboardToolbar).menu.also {
        prepareOverflowMenu(it)
    }
