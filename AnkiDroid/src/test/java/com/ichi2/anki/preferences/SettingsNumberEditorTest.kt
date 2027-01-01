// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.core.content.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.Prefs
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class SettingsNumberEditorTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun `tapping a slider value opens the number editor and saves a valid number`() {
        val key = targetContext.getString(R.string.card_zoom_preference)
        Prefs.sharedPrefs.edit { putInt(key, 100) }
        val intent = PreferencesActivity.getIntent(targetContext, AccessibilitySettingsFragment::class)
        ActivityScenario.launch<PreferencesActivity>(intent).use {
            val valueButton =
                compose.onAllNodes(
                    hasText(targetContext.getString(CommonString.percentage, "100")) and hasClickAction(),
                )[0]
            valueButton.performScrollTo().performClick()

            val field = compose.onNode(hasSetTextAction())
            val save = compose.onNodeWithText(TR.actionsSave())
            field.assertIsDisplayed()

            // Out of range disables Save and shows range/error message
            field.performTextReplacement("999")
            save.assertIsNotEnabled()
            compose.onNodeWithText(targetContext.getString(CommonString.maximum_value_is, 300)).assertIsDisplayed()

            // Empty disables Save
            field.performTextReplacement("")
            save.assertIsNotEnabled()

            // Valid value enables Save and persists
            field.performTextReplacement("150")
            save.assertIsEnabled().performClick()
            assertEquals(150, Prefs.sharedPrefs.getInt(key, -1))
        }
    }

    @Test
    fun `hardware keyboard Enter confirms only when value is within range`() {
        val key = targetContext.getString(R.string.sync_io_timeout_secs_key)
        Prefs.sharedPrefs.edit { putInt(key, 60) }
        val intent = PreferencesActivity.getIntent(targetContext, SyncSettingsFragment::class)
        ActivityScenario.launch<PreferencesActivity>(intent).use {
            compose.onNode(hasText(TR.preferencesNetworkTimeout()) and hasClickAction()).performScrollTo().performClick()
            val field = compose.onNode(hasSetTextAction())

            // Out of range (below min 30 or above max 99999) must not confirm on Enter
            field.performTextReplacement("5")
            field.performKeyInput { pressKey(Key.Enter) }
            compose.waitForIdle()
            field.assertIsDisplayed()
            assertEquals(60, Prefs.sharedPrefs.getInt(key, -1))

            field.performTextReplacement("100000")
            field.performKeyInput { pressKey(Key.Enter) }
            compose.waitForIdle()
            field.assertIsDisplayed()
            assertEquals(60, Prefs.sharedPrefs.getInt(key, -1))

            field.performTextReplacement("90")
            field.performKeyInput { pressKey(Key.Enter) }
            compose.waitForIdle()
            assertEquals(90, Prefs.sharedPrefs.getInt(key, -1))
        }
    }

    @Test
    fun `holding plus repeats incrementing after 400ms`() {
        val key = targetContext.getString(R.string.sync_io_timeout_secs_key)
        Prefs.sharedPrefs.edit { putInt(key, 60) }
        val intent = PreferencesActivity.getIntent(targetContext, SyncSettingsFragment::class)
        ActivityScenario.launch<PreferencesActivity>(intent).use {
            compose.onNode(hasText(TR.preferencesNetworkTimeout()) and hasClickAction()).performScrollTo().performClick()
            val plus = compose.onNodeWithContentDescription(targetContext.getString(CommonString.plus_sign))
            plus.performTouchInput {
                down(center)
                advanceEventTime(750)
                up()
            }
            compose.waitForIdle()
            compose.onNodeWithText(TR.actionsSave()).performClick()
            val saved = Prefs.sharedPrefs.getInt(key, 60)
            assertTrue(saved > 61, "Expected holding + to repeat increments beyond 61, got $saved")
        }
    }

    @Test
    fun `holding minus until min limit does not break hold-to-repeat on the next hold`() {
        val key = targetContext.getString(R.string.sync_io_timeout_secs_key)
        Prefs.sharedPrefs.edit { putInt(key, 32) }
        val intent = PreferencesActivity.getIntent(targetContext, SyncSettingsFragment::class)
        ActivityScenario.launch<PreferencesActivity>(intent).use {
            compose.onNode(hasText(TR.preferencesNetworkTimeout()) and hasClickAction()).performScrollTo().performClick()
            val minus = compose.onNodeWithContentDescription(targetContext.getString(CommonString.minus_sign))
            val plus = compose.onNodeWithContentDescription(targetContext.getString(CommonString.plus_sign))

            // Hold minus past min (30) so enabled flips true -> false mid-gesture
            minus.performTouchInput {
                down(center)
                advanceEventTime(800)
                up()
            }
            compose.waitForIdle()
            minus.assertIsNotEnabled()

            // Re-enable minus by stepping up 3 times to 33
            repeat(3) { plus.performClick() }
            compose.waitForIdle()
            minus.assertIsEnabled()

            // Hold minus again; repeat must still fire and bring value all the way back to 30
            minus.performTouchInput {
                down(center)
                advanceEventTime(800)
                up()
            }
            compose.waitForIdle()
            compose.onNodeWithText(TR.actionsSave()).performClick()
            assertEquals(30, Prefs.sharedPrefs.getInt(key, -1))
        }
    }

    @Test
    fun `accessibility settings shows a live Rating row preview under answer buttons size`() {
        val intent = PreferencesActivity.getIntent(targetContext, AccessibilitySettingsFragment::class)
        ActivityScenario.launch<PreferencesActivity>(intent).use {
            compose.onNodeWithText(targetContext.getString(CommonString.button_size)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(targetContext.getString(CommonString.ease_button_again)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(targetContext.getString(CommonString.ease_button_hard)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(targetContext.getString(CommonString.ease_button_good)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(targetContext.getString(CommonString.ease_button_easy)).performScrollTo().assertIsDisplayed()
        }
    }
}
