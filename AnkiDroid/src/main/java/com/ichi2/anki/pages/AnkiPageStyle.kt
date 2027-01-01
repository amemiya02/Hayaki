// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.content.Context
import android.graphics.Color
import android.webkit.WebResourceResponse
import androidx.core.content.res.use
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.common.android.R
import com.ichi2.utils.toRGBHex
import java.io.SequenceInputStream
import java.util.Locale
import androidx.appcompat.R as AppCompatR
import com.google.android.material.R as MaterialR

/** Hayaki's colours and typeface, served alongside the bundled Anki Pages. */
internal object AnkiPageStyle {
    private const val STYLESHEET = "/hayaki/anki-pages.css"
    internal const val MAX_TEXT_SCALE = 1.6f

    /** Marks [html] with its colour scheme, [page], size of text, and motion preference */
    fun attachTo(
        html: String,
        context: Context,
        page: SvelteKitPage,
    ): String {
        val isLight =
            context.obtainStyledAttributes(R.styleable.ComposeTheme).use {
                it.getBoolean(R.styleable.ComposeTheme_isLightTheme, true)
            }
        val scheme = if (isLight) "light" else "dark"
        // The WebView enlarges the text but not the boxes around it, and no media query tells. Where the
        // text is large, for itself or for the screen, the stylesheet stacks what is side by side.
        val isTextLarge = with(context.resources.configuration) { fontScale >= 1.75f || screenWidthDp / fontScale <= 250 }
        val text = if (isTextLarge) "large" else "normal"
        val scaleAttr = if (context.resources.configuration.fontScale >= 1.3f) """ data-hayaki-scale="130+"""" else ""
        val motionAttr = if (Animations.areAnimationsEnabled(context)) "" else """ data-hayaki-motion="none""""
        return html
            .replaceFirst(
                "<html ",
                """<html data-hayaki-page="$scheme" data-hayaki-route="${page.route}" data-hayaki-text="$text"$scaleAttr$motionAttr """,
            ).replaceFirst("<head>", """<head><meta name="color-scheme" content="$scheme">""")
            .replaceFirst("</head>", """<link rel="stylesheet" href="$STYLESHEET"></head>""")
    }

    /** The stylesheet, at its exact path on the page origin */
    fun responseFor(
        context: Context,
        path: String,
    ): WebResourceResponse? {
        if (path == STYLESHEET) {
            val css = SequenceInputStream(paletteCss(context).byteInputStream(), context.assets.open("anki-pages.css"))
            return WebResourceResponse("text/css", "UTF-8", css).apply {
                // The URL is shared by every page and the active theme can change.
                responseHeaders = mapOf("Cache-Control" to "no-store")
            }
        }
        return null
    }

    private fun paletteCss(context: Context): String =
        buildString {
            appendLine("html[data-hayaki-page] {")

            fun color(
                property: String,
                attr: Int,
                rgb: Boolean = false,
            ) {
                val color = MaterialColors.getColor(context, attr, "Anki Page")
                appendLine("  --hayaki-$property: ${color.toRGBHex()};")
                if (rgb) {
                    appendLine("  --hayaki-$property-rgb: ${Color.red(color)}, ${Color.green(color)}, ${Color.blue(color)};")
                }
            }
            color("paper", R.attr.foundationBackground, rgb = true)
            color("container", MaterialR.attr.colorSurfaceContainerLow)
            color("bar", MaterialR.attr.colorSurfaceContainer)
            color("raised", MaterialR.attr.colorSurfaceContainerHigh)
            color("outline", MaterialR.attr.colorOutline)
            color("tonal", MaterialR.attr.colorSecondaryContainer)
            color("on-tonal", MaterialR.attr.colorOnSecondaryContainer)
            color("ink", R.attr.foundationOnBackground, rgb = true)
            color("muted", R.attr.foundationOnBackgroundMuted)
            color("rule", R.attr.foundationOutline)
            color("primary", R.attr.foundationPrimary, rgb = true)
            color("on-primary", R.attr.foundationOnPrimary)
            color("emphasis", R.attr.foundationEmphasis, rgb = true)
            color("error", AppCompatR.attr.colorError)
            color("new", R.attr.foundationCountNew)
            color("learning", R.attr.foundationCountLearning)
            color("hard", R.attr.foundationAnswerHard)
            color("review", R.attr.foundationCountDue)
            val textScale =
                context.resources.configuration.fontScale
                    .coerceAtMost(MAX_TEXT_SCALE)
            appendLine("  --hayaki-text-scale: ${String.format(Locale.US, "%.2f", textScale)};")
            appendLine("  --hayaki-inset-bottom: 24px;")
            appendLine("}")
        }
}
