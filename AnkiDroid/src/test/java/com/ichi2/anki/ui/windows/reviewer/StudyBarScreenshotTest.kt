// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import anki.scheduler.CardAnswer.Rating
import com.google.testing.junit.testparameterinjector.TestParameter
import com.ichi2.anki.Flag
import com.ichi2.anki.IncludeLanguages
import com.ichi2.anki.LanguageConfig.ARABIC
import com.ichi2.anki.LanguageConfig.JAPANESE
import com.ichi2.anki.LanguageConfig.SIMPLIFIED_CHINESE
import com.ichi2.anki.ScreenshotTest
import com.ichi2.anki.libanki.sched.Counts
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.preview.AnkiDroidPreview
import com.ichi2.testutils.ext.reopenWithLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.robolectric.RuntimeEnvironment

/**
 * The study bar's text in the room that a phone, a small phone and a tablet with the answer buttons in the bar leave it:
 *
 * `./gradlew :AnkiDroid:recordRoborazziPlayDebug -Pscreenshot -Ptheme=light,dark,black --tests '*.StudyBarScreenshotTest'`
 */
@IncludeLanguages(SIMPLIFIED_CHINESE, JAPANESE, ARABIC)
class StudyBarScreenshotTest : ScreenshotTest() {
    @get:Rule
    val composeRule = createComposeRule()

    private val chinese =
        StudyBarState(
            deckPath = listOf("English · CET-6 词汇"),
            counts = StudyCounts(newCount = 0, learnCount = 2, reviewCount = 199, activeQueue = Counts.Queue.REV),
            minutesLeft = 39,
        )
    private val latin = chinese.copy(deckPath = listOf("Biology"))
    private val undoChip = StudyBarNotice.Rated(Rating.GOOD, interval = "3d", spokenInterval = "3 days")

    @Test
    fun titles(
        @TestParameter("1.0", "1.75", "2.0") fontScale: Float,
    ) {
        runBlocking { col.reopenWithLanguage(language.option) }
        RuntimeEnvironment.setFontScale(fontScale)
        composeRule.setContent {
            AnkiDroidPreview(theme.theme) {
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (width in listOf(235.dp, 150.dp, 100.dp)) {
                        val modifier = Modifier.width(width).background(MaterialTheme.foundation.colors.studyCanvas)
                        StudyBarTitles(latin, modifier, CardMarks(Flag.RED))
                        StudyBarTitles(chinese, modifier)
                        StudyBarTitles(chinese, modifier, CardMarks(Flag.GREEN, isMarked = true))
                        StudyBarTitles(chinese, modifier, notice = undoChip)
                    }
                }
            }
        }
        composeRule.waitForIdle()
        captureScreen("titles_$fontScale")
    }
}
