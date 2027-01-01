// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.platform.app.InstrumentationRegistry
import com.ichi2.compose.ui.preview.AnkiDroidPreview
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HayakiMenuTest {
    @get:Rule
    val compose = createComposeRule()

    private var open by mutableStateOf(false)
    private val chosen = mutableListOf<String>()

    private fun entry(
        label: String,
        enabled: Boolean = true,
        checked: Boolean? = null,
        selected: Boolean? = null,
        submenu: List<List<MenuEntry>>? = null,
    ) = MenuEntry(label, enabled = enabled, checked = checked, selected = selected, submenu = submenu) { chosen += label }

    private fun show(direction: LayoutDirection = LayoutDirection.Ltr) {
        val checks = listOf(listOf(entry("Check database"), entry("Check media")))
        val groups =
            listOf(
                listOf(entry("Undo", enabled = false), entry("Import"), entry("Check", submenu = checks)),
                listOf(entry("Capitalize", checked = true), entry("Red", selected = true)),
            )
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                AnkiDroidPreview {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.align(Alignment.TopEnd)) {
                            TextButton(onClick = { open = true }) { Text("More") }
                            HayakiMenu(open, onDismiss = { open = false }, groups = if (open) groups else emptyList())
                        }
                    }
                }
            }
        }
    }

    private fun press(
        on: String,
        key: Key,
    ) = compose.onNodeWithText(on).performKeyInput { pressKey(key) }

    @Test
    fun `it says what is on, what is current and what cannot be done`() {
        show()
        compose.onNodeWithText("More").performClick()

        compose.onNodeWithText("Undo").assertIsNotEnabled().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Capitalize").assertIsOn()
        compose.onNodeWithText("Red").assertIsSelected()
        val width = compose.onNode(isPopup()).getUnclippedBoundsInRoot().width
        assertTrue(width in 200.dp..280.dp, "$width")
    }

    @Test
    fun `choosing a command closes the menu and does it once`() {
        show()
        compose.onNodeWithText("More").performClick()
        compose.onNodeWithText("Import").performClick()

        compose.onNode(isPopup()).assertDoesNotExist()
        assertEquals(listOf("Import"), chosen)
    }

    @Test
    fun `a submenu takes the menu's place, and its first row leads back`() {
        show()
        compose.onNodeWithText("More").performClick()
        compose.onNodeWithText("Check").performClick()
        compose.onNodeWithText("Import").assertDoesNotExist()
        compose.onNodeWithText("Check database").assertExists()

        compose.onNodeWithText("Check").performClick()
        compose.onNodeWithText("Import").assertExists()
        compose.onNodeWithText("Check").performClick()
        compose.onNodeWithText("Check media").performClick()
        assertEquals(listOf("Check media"), chosen)
        compose.onNode(isPopup()).assertDoesNotExist()
    }

    // with native graphics nothing takes the focus here
    @GraphicsMode(GraphicsMode.Mode.LEGACY)
    @Test
    fun `it can be used from the keyboard, and gives the focus back to its button`() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        show()
        compose.onNodeWithText("More").requestFocus()
        press("More", Key.Enter)

        // the first that can be done
        compose.onNodeWithText("Import").assertIsFocused()
        press("Import", Key.DirectionDown)
        compose.onNodeWithText("Check").assertIsFocused()
        press("Check", Key.DirectionRight)
        compose.onNodeWithText("Check database").assertIsFocused()
        press("Check database", Key.DirectionLeft)
        compose.onNodeWithText("Check").assertIsFocused()
        press("Check", Key.DirectionLeft)

        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNodeWithText("More").assertIsFocused()
        assertEquals(emptyList(), chosen)
    }

    // with native graphics nothing takes the focus here
    @GraphicsMode(GraphicsMode.Mode.LEGACY)
    @Test
    fun `its keys are mirrored in a right-to-left language`() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        show(LayoutDirection.Rtl)
        compose.onNodeWithText("More").requestFocus()
        press("More", Key.Enter)
        press("Import", Key.DirectionDown)
        press("Check", Key.DirectionLeft)
        compose.onNodeWithText("Check database").assertIsFocused()
        press("Check database", Key.DirectionRight)
        press("Check", Key.DirectionRight)
        compose.onNode(isPopup()).assertDoesNotExist()
    }

    @Test
    fun `a custom row renders inside the menu alongside icon rows`() {
        var customTapped = false
        val groups =
            listOf(
                listOf(MenuEntry(content = { TextButton(onClick = { customTapped = true }) { Text("Swatches") } })),
                listOf(MenuEntry("Import", icon = com.ichi2.anki.common.android.R.drawable.symbol_check) { chosen += "Import" }),
            )
        compose.setContent {
            AnkiDroidPreview {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.align(Alignment.TopEnd)) {
                        TextButton(onClick = { open = true }) { Text("More") }
                        HayakiMenu(open, onDismiss = { open = false }, groups = if (open) groups else emptyList())
                    }
                }
            }
        }
        compose.onNodeWithText("More").performClick()
        compose.onNodeWithText("Swatches").performClick()
        assertTrue(customTapped)
        compose.onNodeWithText("Import").performClick()
        assertEquals(listOf("Import"), chosen)
    }
}
