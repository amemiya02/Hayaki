// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import com.ichi2.anki.CheckAccessibility
import com.ichi2.anki.CommonString
import com.ichi2.anki.FontSizeConfig.PERCENT_200
import com.ichi2.anki.IncludeFontSizes
import com.ichi2.anki.IncludeLanguages
import com.ichi2.anki.LanguageConfig.ARABIC
import com.ichi2.anki.LanguageConfig.JAPANESE
import com.ichi2.anki.LanguageConfig.SIMPLIFIED_CHINESE
import com.ichi2.anki.MORE_LIST_TAG
import com.ichi2.anki.R
import com.ichi2.anki.ScreenshotTest
import com.ichi2.anki.web.HttpFetcher
import com.ichi2.testutils.ext.reopenWithLanguage
import io.mockk.every
import io.mockk.mockkObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.Test
import java.io.IOException

@CheckAccessibility
@IncludeLanguages(SIMPLIFIED_CHINESE, JAPANESE, ARABIC)
@IncludeFontSizes(PERCENT_200)
class StudySettingsScreenshotTest : ScreenshotTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun studyingAndToolbarFitTheViewport() {
        setPhoneQualifiers()
        runTest { col.reopenWithLanguage(language.option) }
        ActivityScenario.launch<PreferencesActivity>(PreferencesActivity.getIntent(targetContext)).use {
            compose.onNodeWithTag(MORE_LIST_TAG).performScrollToNode(hasText(targetContext.getString(R.string.settings_studying)))
            compose.onNodeWithText(targetContext.getString(R.string.settings_studying)).performClick()
            advanceRobolectricLooper()
            compose.onNodeWithText(targetContext.getString(CommonString.day_offset_with_description)).assertIsDisplayed()
            captureScreen("studying")
            compose
                .onNode(
                    hasText(targetContext.getString(CommonString.toolbar_actions)) and hasClickAction(),
                ).performScrollTo()
                .performClick()
            advanceRobolectricLooper()
            compose.onNodeWithText(targetContext.getString(CommonString.custom_buttons_setting_always_show)).assertIsDisplayed()
            captureScreen("toolbar")
        }
    }

    @Test
    fun aFailedRwkvDownloadFitsTheViewport() {
        setPhoneQualifiers()
        runTest { col.reopenWithLanguage(language.option) }
        // runTest leaves its own main dispatcher, on which the page would never see a second pass
        Dispatchers.resetMain()
        mockkObject(HttpFetcher) {
            every { HttpFetcher.getOkHttpBuilder(any()) } answers {
                OkHttpClient.Builder().addInterceptor { throw IOException("offline") }
            }
            val intent = PreferencesActivity.getIntent(targetContext, StudyingSettingsFragment::class)
            ActivityScenario.launch<PreferencesActivity>(intent).use {
                compose.onNodeWithText(targetContext.getString(R.string.rwkv_scheduling_title)).performScrollTo().performClick()
                val failed = targetContext.getString(R.string.rwkv_status_download_failed)
                compose.waitUntil(5_000) { compose.onAllNodesWithText(failed).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(failed).performScrollTo()
                scrollPastCutLabel()
                compose.onNodeWithText(failed).assertIsDisplayed()
                captureScreen("rwkv-download-failed")
            }
        }
    }

    @Test
    fun controlsTabsAndBindingEditorFitTheViewport() {
        setPhoneQualifiers()
        runTest { col.reopenWithLanguage(language.option) }
        val intent = PreferencesActivity.getIntent(targetContext, ControlsSettingsFragment::class)
        ActivityScenario.launch<PreferencesActivity>(intent).use {
            compose.onNodeWithText(targetContext.getString(CommonString.gestures_corner_touch)).assertIsDisplayed()
            captureScreen("controls")
            compose
                .onNodeWithText(targetContext.getString(R.string.settings_previewer))
                .performScrollTo()
                .performClick()
                .assertIsSelected()
            compose.onNodeWithText(targetContext.getString(CommonString.previewer_next)).performScrollTo().performClick()
            advanceRobolectricLooper()
            compose.onNodeWithText(targetContext.getString(CommonString.binding_add_key)).performScrollTo().assertIsDisplayed()
            captureScreen("binding-editor")
        }
    }

    /** Shows the whole of a label that the lower edge cuts: a few pixels of it are too little to measure its contrast. */
    private fun scrollPastCutLabel() {
        val labels = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
        val cut =
            labels.fetchSemanticsNodes().indexOfLast {
                val visible = it.boundsInRoot
                visible.height > 0 && it.positionInRoot.y + it.size.height > visible.bottom
            }
        if (cut >= 0) labels[cut].performScrollTo()
    }
}
