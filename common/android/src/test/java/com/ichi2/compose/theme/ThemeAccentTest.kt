// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.theme

import android.content.Context
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.ichi2.anki.common.android.R
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.test.assertEquals

/**
 * Every Theme's accent stays clear of Anki's signals and reads on its own colours (docs/redesign/ink-and-signal.md
 * §4.5), checked on the generated resources as the app resolves them, so a resource that drifts
 * from `tools/foundation/generate_colors.py` fails here too.
 *
 * In each of the ten Themes, in Light, Dark and Black:
 * - the accent is at least [MIN_SIGNAL_DISTANCE] from every signal in OKLab, which counts
 *   lightness, chroma and hue; a luminance ratio cannot tell a pale accent from a pale signal
 * - on-accent on the accent, and ink on accent-soft, reach 4.5:1
 * - the accent reaches 3:1 on the canvas and the study canvas
 * - muted ink reaches 4.5:1 on every surface, since captions and zero counts use it
 */
@RunWith(RobolectricTestRunner::class)
class ThemeAccentTest {
    private val appContext: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `every Theme in docs-brand-themes-json has a style in each appearance`() {
        assertEquals(10, themeStyles().size / 3, "ten Themes, in Light, Dark and Black")
    }

    @Test
    fun `each accent stays clear of every signal`() {
        val failures =
            themeStyles().flatMap { (name, style) ->
                val context = ContextThemeWrapper(appContext, style)
                val accent = context.toMaterial3ColorScheme().primary
                val signals = context.toHayakiSignals()
                listOf("new" to signals.new, "learning" to signals.learning, "due" to signals.due, "hard" to signals.hard)
                    .map { (signal, colour) -> Triple(signal, colour, oklabDistance(accent, colour)) }
                    .filter { (_, _, distance) -> distance < MIN_SIGNAL_DISTANCE }
                    .map { (signal, colour, distance) ->
                        "$name: accent ${accent.hex()} is %.3f from $signal ${colour.hex()}".format(distance)
                    }
            }
        assertEquals(emptyList(), failures)
    }

    @Test
    fun `each accent reads on its colours`() {
        val failures =
            themeStyles().flatMap { (name, style) ->
                val context = ContextThemeWrapper(appContext, style)
                val scheme = context.toMaterial3ColorScheme()
                val foundation = context.toFoundation().colors
                buildList {
                    add(Check("onPrimary on primary", scheme.onPrimary, scheme.primary, 4.5))
                    add(Check("onSecondary on secondary", scheme.onSecondary, scheme.secondary, 4.5))
                    add(Check("onTertiary on tertiary", scheme.onTertiary, scheme.tertiary, 4.5))
                    add(Check("foundation onPrimary on primary", foundation.onPrimary, foundation.primary, 4.5))
                    add(Check("accent on background", scheme.primary, scheme.background, 3.0))
                    add(Check("accent on study canvas", scheme.primary, foundation.studyCanvas, 3.0))
                    for ((soft, colour) in listOf(
                        "primaryContainer" to scheme.primaryContainer,
                        "secondaryContainer" to scheme.secondaryContainer,
                        "tertiaryContainer" to scheme.tertiaryContainer,
                        "progressTrack" to foundation.progressTrack,
                    )) {
                        add(Check("ink on $soft", scheme.onSurface, colour, 4.5))
                    }
                    add(Check("onPrimaryContainer on primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer, 4.5))
                    add(Check("onSecondaryContainer on secondaryContainer", scheme.onSecondaryContainer, scheme.secondaryContainer, 4.5))
                }.mapNotNull { it.failure(name) }
            }
        assertEquals(emptyList(), failures)
    }

    @Test
    fun `muted ink reads on every surface`() {
        val failures =
            themeStyles().flatMap { (name, style) ->
                val context = ContextThemeWrapper(appContext, style)
                val scheme = context.toMaterial3ColorScheme()
                val foundation = context.toFoundation().colors
                listOf(
                    "background" to scheme.background,
                    "surface" to scheme.surface,
                    "surfaceVariant" to scheme.surfaceVariant,
                    "surfaceDim" to scheme.surfaceDim,
                    "surfaceBright" to scheme.surfaceBright,
                    "surfaceContainerLowest" to scheme.surfaceContainerLowest,
                    "surfaceContainerLow" to scheme.surfaceContainerLow,
                    "surfaceContainer" to scheme.surfaceContainer,
                    "surfaceContainerHigh" to scheme.surfaceContainerHigh,
                    "surfaceContainerHighest" to scheme.surfaceContainerHighest,
                    "studyCanvas" to foundation.studyCanvas,
                ).flatMap { (surface, colour) ->
                    listOf(
                        Check("onSurfaceVariant on $surface", scheme.onSurfaceVariant, colour, 4.5),
                        Check("onBackgroundMuted on $surface", foundation.onBackgroundMuted, colour, 4.5),
                    )
                }.mapNotNull { it.failure(name) }
            }
        assertEquals(emptyList(), failures)
    }

    private class Check(
        val pair: String,
        val foreground: Color,
        val background: Color,
        val minimum: Double,
    ) {
        fun failure(theme: String): String? {
            val ratio = contrast(foreground, background)
            return if (ratio >= minimum) {
                null
            } else {
                "$theme: $pair (${foreground.hex()} on ${background.hex()}) = %.2f, needs %.1f".format(ratio, minimum)
            }
        }
    }

    /** Each Theme's style in Light, Dark and Black, named like `sakura.dark` */
    private fun themeStyles(): List<Pair<String, Int>> {
        val brand = JSONObject(brandFile().readText())
        val default = brand.getString("default")
        val palettes = brand.getJSONObject("palettes")
        return palettes.keys().asSequence().toList().flatMap { theme ->
            listOf("Light", "Dark", "Black").map { mode ->
                val style =
                    if (theme == default) {
                        when (mode) {
                            "Light" -> R.style.Theme_Light
                            "Dark" -> R.style.Theme_Dark
                            else -> R.style.Theme_Dark_Black
                        }
                    } else {
                        val field = "HayakiTheme_${theme.replaceFirstChar { it.uppercase() }}_$mode"
                        R.style::class.java.getField(field).getInt(null)
                    }
                "$theme.${mode.lowercase()}" to style
            }
        }
    }

    companion object {
        /** The default Theme's dark accent is 0.134 from Learning, its nearest signal (docs/redesign/ink-and-signal.md §4.2) */
        const val MIN_SIGNAL_DISTANCE = 0.12

        fun brandFile(): File {
            var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
            while (dir != null) {
                val candidate = File(dir, "docs/brand/themes.json")
                if (candidate.exists()) return candidate
                dir = dir.parentFile
            }
            error("docs/brand/themes.json not found above ${System.getProperty("user.dir")}")
        }

        private fun Color.hex() = "#%06X".format(toArgb() and 0xFFFFFF)

        private fun Color.channels() = listOf(red, green, blue).map { it.toDouble() }

        private fun linear(channel: Double) = if (channel <= 0.04045) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)

        /** WCAG 2.x relative luminance */
        private fun Color.luminance(): Double {
            val (r, g, b) = channels().map(::linear)
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }

        fun contrast(
            a: Color,
            b: Color,
        ): Double {
            val (la, lb) = a.luminance() to b.luminance()
            return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
        }

        /** sRGB to OKLab, as in `tools/foundation/generate_colors.py` */
        private fun Color.oklab(): List<Double> {
            val (r, g, b) = channels().map(::linear)
            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            return listOf(
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
            )
        }

        fun oklabDistance(
            a: Color,
            b: Color,
        ): Double = sqrt(a.oklab().zip(b.oklab()) { x, y -> (x - y) * (x - y) }.sum())
    }
}
