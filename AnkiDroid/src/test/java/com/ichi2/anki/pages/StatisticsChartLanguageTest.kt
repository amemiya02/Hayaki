// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.RobolectricTest
import com.ichi2.compose.theme.BlackSignals
import com.ichi2.compose.theme.DarkSignals
import com.ichi2.compose.theme.HayakiSignals
import com.ichi2.compose.theme.LightSignals
import com.ichi2.testutils.ext.reopenWithLanguage
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies W-02's invariants:
 * 1. Every `TR` graph title in [Statistics.graphTitleMap] exists and matches Anki's bundled
 *    Fluent translations in English, Simplified Chinese and Japanese.
 * 2. Every chart colour in Light, Dark and Black across all ten Themes meets at least 3:1
 *    WCAG non-text contrast against Surface (`colorSurfaceContainerLow`).
 */
@RunWith(AndroidJUnit4::class)
class StatisticsChartLanguageTest : RobolectricTest() {
    @Test
    fun `every graph title in data-hayaki-graph map exists in en, zh-CN and ja`() =
        runTest {
            val expectedKeysByGraph =
                mapOf(
                    "today" to "statistics-today-title",
                    "future-due" to "statistics-future-due-title",
                    "calendar" to "statistics-calendar-title",
                    "reviews" to "statistics-reviews-title",
                    "card-counts" to "statistics-counts-title",
                    "intervals" to "statistics-intervals-title",
                    "stability" to "statistics-card-stability-title",
                    "difficulty" to "statistics-card-difficulty-title",
                    "ease" to "statistics-card-ease-title",
                    "retrievability" to "statistics-card-retrievability-title",
                    "true-retention" to "statistics-true-retention-title",
                    "hours" to "statistics-hours-title",
                    "answer-buttons" to "statistics-answer-buttons-title",
                    "added" to "statistics-added-title",
                )

            val languages = listOf("en", "zh-CN", "ja")
            try {
                for (language in languages) {
                    col.reopenWithLanguage(language)
                    val titleMap = Statistics.graphTitleMap(TR)
                    assertEquals(
                        expectedKeysByGraph.size,
                        titleMap.size,
                        "Duplicate or missing graph titles in $language: $titleMap",
                    )
                    assertEquals(expectedKeysByGraph.keys, titleMap.values.toSet(), "Graph names mismatch in $language")

                    val ftlResources = col.i18nResources(listOf("statistics")).toStringUtf8()
                    for ((title, graphName) in titleMap) {
                        assertTrue(title.isNotBlank(), "Blank title for $graphName in $language")
                        val ftlKey = expectedKeysByGraph.getValue(graphName)
                        assertTrue(
                            "$ftlKey =" in ftlResources,
                            "Fluent resource for $language is missing key $ftlKey (title='$title')",
                        )
                    }
                }
            } finally {
                col.reopenWithLanguage("en")
            }
        }

    @Test
    fun `every chart colour has at least 3 to 1 contrast on Surface in Light, Dark and Black`() {
        val css =
            targetContext.assets
                .open("anki-pages.css")
                .bufferedReader()
                .use { it.readText() }
        val lightSoftMix = extractPercent(css, """html:root\[data-hayaki-page="light"\][^}]*--hayaki-signal-soft-mix:\s*(\d+)%""")
        val darkSoftMix = extractPercent(css, """html:root\[data-hayaki-page="dark"\][^}]*--hayaki-signal-soft-mix:\s*(\d+)%""")
        val accentMix = extractPercent(css, """--hayaki-chart-accent:\s*color-mix\(in srgb,\s*var\(--hayaki-primary\)\s*(\d+)%""")

        val root = File("..").canonicalFile
        val values = JSONObject(File(root, "docs/redesign/material-3.values.json").readText())
        val themes = JSONObject(File(root, "docs/brand/themes.json").readText()).getJSONObject("palettes")

        val modes =
            listOf(
                Triple("light", LightSignals, lightSoftMix),
                Triple("dark", DarkSignals, darkSoftMix),
                Triple("black", BlackSignals, darkSoftMix),
            )
        val surfaces = mapOf("light" to 0xFFFFFFFF.toInt(), "dark" to 0xFF171B22.toInt(), "black" to 0xFF0E1014.toInt())

        for ((mode, signals, softMix) in modes) {
            val surface = surfaces.getValue(mode)
            val mutedHex = values.getJSONObject("colour").getJSONObject(mode).getString("onBackgroundMuted")
            val muted = parseHexColor(mutedHex)
            assertChartColors(mode, surface, signals, softMix, muted)

            val themeMode = if (mode == "light") "light" else "dark"
            for (themeId in themes.keys()) {
                val accent = parseHexColor(themes.getJSONObject(themeId).getString(themeMode))
                val chartAccent = mixSrgb(accent, surface, accentMix)
                val ratio = ColorUtils.calculateContrast(chartAccent, surface)
                assertTrue(
                    ratio >= MIN_NON_TEXT_CONTRAST,
                    "$mode/$themeId chart accent ($accentMix%) contrast is ${"%.2f".format(ratio)}:1, expected >= 3.0:1",
                )
            }
        }
    }

    private fun assertChartColors(
        mode: String,
        surface: Int,
        signals: HayakiSignals,
        softMix: Int,
        muted: Int,
    ) {
        val entries =
            listOf(
                "new" to signals.new.toArgb(),
                "learning" to signals.learning.toArgb(),
                "relearning ($softMix%)" to mixSrgb(signals.learning.toArgb(), surface, softMix),
                "young ($softMix%)" to mixSrgb(signals.due.toArgb(), surface, softMix),
                "mature" to signals.due.toArgb(),
                "hard" to signals.hard.toArgb(),
                "filtered (muted)" to muted,
            )
        for ((name, color) in entries) {
            val ratio = ColorUtils.calculateContrast(color, surface)
            assertTrue(
                ratio >= MIN_NON_TEXT_CONTRAST,
                "$mode $name contrast on Surface is ${"%.2f".format(ratio)}:1, expected >= 3.0:1",
            )
        }
    }

    private fun extractPercent(
        css: String,
        pattern: String,
    ): Int =
        Regex(pattern, RegexOption.DOT_MATCHES_ALL)
            .find(css)
            ?.groupValues
            ?.get(1)
            ?.toInt()
            ?: error("Could not find $pattern in anki-pages.css")

    private fun parseHexColor(hex: String): Int = Color(hex.removePrefix("#").toLong(16) or 0xFF000000).toArgb()

    private fun mixSrgb(
        fg: Int,
        bg: Int,
        percent: Int,
    ): Int {
        val a = percent / 100.0
        val r = (android.graphics.Color.red(fg) * a + android.graphics.Color.red(bg) * (1.0 - a)).roundToInt()
        val g = (android.graphics.Color.green(fg) * a + android.graphics.Color.green(bg) * (1.0 - a)).roundToInt()
        val b = (android.graphics.Color.blue(fg) * a + android.graphics.Color.blue(bg) * (1.0 - a)).roundToInt()
        return android.graphics.Color.rgb(r, g, b)
    }

    @Test
    fun `graph observers disconnect around self-mutations to prevent microtask infinite loops`() {
        val script = Statistics.buildMarkGraphsScript()
        assertTrue(script.contains("cardObserver.disconnect()"), "cardObserver must disconnect while refresh() mutates SVG/DOM")
        assertTrue(script.contains("cardObserver.takeRecords()"), "cardObserver must drain records before re-observing")
        assertTrue(script.contains("observer.disconnect()"), "root observer must disconnect while run() mutates cards")
        assertTrue(script.contains("tipObserver.disconnect()"), "tipObserver must disconnect while syncing tooltip text")
    }

    companion object {
        private const val MIN_NON_TEXT_CONTRAST = 3.0
    }
}
