// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.theme

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.core.content.withStyledAttributes
import com.ichi2.anki.common.android.R

/**
 * Anki's signals: what a count or a Rating means. Blue is New (and Easy), red is Learning (and
 * Again), green is Due (and Good), amber is Hard.
 *
 * Every Theme shares them, so they live apart from [androidx.compose.material3.ColorScheme]: a
 * Theme picks only Light, Dark or Black and can never override a signal. The values are the
 * `signals` of `docs/redesign/material-3.values.json`, where `tools/foundation/generate_colors.py`
 * checks their contrast.
 *
 * The tints are opaque: each signal composited once over a surface (white in Light, the redesign's
 * `surface-2` in Dark and Black), so a label keeps its contrast over any background. Rating buttons and the Undo chip sit on them.
 */
@Immutable
data class HayakiSignals(
    val new: Color,
    val learning: Color,
    val due: Color,
    val hard: Color,
    val newTint: Color,
    val learningTint: Color,
    val dueTint: Color,
    val hardTint: Color,
)

val LightSignals =
    HayakiSignals(
        new = Color(0xFF1F5BC4),
        learning = Color(0xFFB3261E),
        due = Color(0xFF1B6E3A),
        hard = Color(0xFF7A5900),
        newTint = Color(0xFFDBE5F6),
        learningTint = Color(0xFFF3DCDB),
        dueTint = Color(0xFFDBE8DF),
        hardTint = Color(0xFFEAE4D6),
    )

val DarkSignals =
    HayakiSignals(
        new = Color(0xFFA8C7FA),
        learning = Color(0xFFF2B8B5),
        due = Color(0xFF8BD8A0),
        hard = Color(0xFFF0C36D),
        newTint = Color(0xFF353E4F),
        learningTint = Color(0xFF3F3C45),
        dueTint = Color(0xFF314142),
        hardTint = Color(0xFF3F3E3B),
    )

/** Dark's signals on Black's darker tints */
val BlackSignals =
    DarkSignals.copy(
        newTint = Color(0xFF2D3440),
        learningTint = Color(0xFF373237),
        dueTint = Color(0xFF293634),
        hardTint = Color(0xFF37332C),
    )

/** Provided by [AnkiDroidTheme], next to the Material 3 colour scheme rather than inside it. */
val LocalHayakiSignals = staticCompositionLocalOf { LightSignals }

/**
 * The signals for the active XML theme's appearance (`signalAppearance`: Light, Dark or Black).
 * A theme without the attribute falls back to Light or Dark by `isLightTheme`.
 */
@VisibleForTesting
internal fun Context.toHayakiSignals(): HayakiSignals {
    var signals = LightSignals
    withStyledAttributes(attrs = R.styleable.HayakiSignals) {
        signals =
            when (getInt(R.styleable.HayakiSignals_signalAppearance, -1)) {
                SIGNAL_APPEARANCE_LIGHT -> LightSignals
                SIGNAL_APPEARANCE_DARK -> DarkSignals
                SIGNAL_APPEARANCE_BLACK -> BlackSignals
                else -> if (getBoolean(R.styleable.HayakiSignals_isLightTheme, true)) LightSignals else DarkSignals
            }
    }
    return signals
}

// the values of the `signalAppearance` enum in res/values/foundation.xml
private const val SIGNAL_APPEARANCE_LIGHT = 0
private const val SIGNAL_APPEARANCE_DARK = 1
private const val SIGNAL_APPEARANCE_BLACK = 2
