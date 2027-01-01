// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.widget

import android.view.ContextThemeWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.testutils.AndroidTest
import com.ichi2.testutils.targetContext
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class WidgetPreviewBorderTest : AndroidTest {
    @Test
    fun `live preview outline is enabled only in Black appearance`() {
        val light = ContextThemeWrapper(targetContext, DayTheme.LIGHT.styleResId)
        val dark = ContextThemeWrapper(targetContext, NightTheme.DARK.styleResId)
        val black = ContextThemeWrapper(targetContext, NightTheme.BLACK.styleResId)

        assertFalse(shouldShowWidgetPreviewBorder(light), "Light appearance should not draw Black-mode outline")
        assertFalse(shouldShowWidgetPreviewBorder(dark), "Dark appearance should not draw Black-mode outline")
        assertTrue(shouldShowWidgetPreviewBorder(black), "Black appearance must draw 1dp Hairline outline")
    }
}
