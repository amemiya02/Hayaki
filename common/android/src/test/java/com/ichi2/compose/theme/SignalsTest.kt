// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.theme

import android.content.Context
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.ichi2.anki.common.android.R
import com.ichi2.anki.common.android.themes.FoundationTest
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * Anki's signals are the same in every Theme, and Compose's copy matches the design values that
 * `tools/foundation/generate_colors.py` checks for contrast.
 */
@RunWith(RobolectricTestRunner::class)
class SignalsTest {
    private val appContext: Context get() = ApplicationProvider.getApplicationContext()

    private val designSignals: JSONObject by lazy {
        JSONObject(FoundationTest.designValuesFile().readText()).getJSONObject("signals")
    }

    @Test
    fun `the signals match the design values in Light, Dark and Black`() {
        for ((name, signals) in listOf("light" to LightSignals, "dark" to DarkSignals, "black" to BlackSignals)) {
            val expected = designSignals.getJSONObject(name)
            val actual =
                mapOf(
                    "new" to signals.new,
                    "learning" to signals.learning,
                    "due" to signals.due,
                    "hard" to signals.hard,
                    "newTint" to signals.newTint,
                    "learningTint" to signals.learningTint,
                    "dueTint" to signals.dueTint,
                    "hardTint" to signals.hardTint,
                ).mapValues { (_, color) -> color.hex() }
            assertEquals(expected.keys().asSequence().toSortedSet(), actual.keys.toSortedSet(), name)
            for ((role, hex) in actual) {
                assertEquals(expected.getString(role).uppercase(), hex, "$name.$role")
            }
        }
    }

    @Test
    fun `the tints are opaque`() {
        for (signals in listOf(LightSignals, DarkSignals, BlackSignals)) {
            for (tint in listOf(signals.newTint, signals.learningTint, signals.dueTint, signals.hardTint)) {
                assertEquals(1f, tint.alpha)
            }
        }
    }

    @Test
    fun `each appearance provides its own signals`() {
        assertEquals(LightSignals, themed(R.style.Theme_Light).toHayakiSignals())
        assertEquals(DarkSignals, themed(R.style.Theme_Dark).toHayakiSignals())
        assertEquals(BlackSignals, themed(R.style.Theme_Dark_Black).toHayakiSignals())
    }

    @Test
    fun `no Theme changes a signal`() {
        val styles =
            R.style::class.java.fields
                .filter { it.name.startsWith("HayakiTheme_") }
                .map { it.name to it.getInt(null) }
        check(styles.size == 27) { "expected the nine other Themes in Light, Dark and Black, found ${styles.map { it.first }}" }
        for ((name, style) in styles) {
            val expected =
                when {
                    name.endsWith("_Light") -> LightSignals
                    name.endsWith("_Dark") -> DarkSignals
                    else -> BlackSignals
                }
            assertEquals(expected, themed(style).toHayakiSignals(), name)
        }
    }

    private fun themed(style: Int) = ContextThemeWrapper(appContext, style)

    private fun Color.hex() = "#%06X".format(toArgb() and 0xFFFFFF)
}
