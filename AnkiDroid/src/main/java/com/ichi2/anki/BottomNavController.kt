// SPDX-FileCopyrightText: 2026 Shaan Narendran <shaannaren06@gmail.com>
// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import com.ichi2.anki.CollectionManager.TR

private const val DECK_PICKER_SCREEN_NAME = "DeckPicker"
private const val CARD_BROWSER_SCREEN_NAME = "CardBrowser"
private const val STATISTICS_SCREEN_NAME = "Statistics"
private const val MORE_SCREEN_NAME = "MoreFragment"

/** The four top-level destinations shown in the phone's bottom bar. */
object BottomNavController {
    enum class NavigationItem(
        @IdRes val id: Int,
        @DrawableRes val icon: Int,
        /** The destination identifier in the application navigation graph. */
        val tag: String,
        /** Describes the tab in the keyboard shortcuts list; null: its title */
        @StringRes private val shortcutLabelRes: Int?,
        val analyticsScreenName: String,
        /** The filled form of [icon], for the current destination. Not every symbol has one. */
        @DrawableRes val currentIcon: Int = icon,
    ) {
        HOME(
            R.id.nav_home,
            R.drawable.symbol_stacks,
            "home",
            CommonString.deck_picker_group,
            DECK_PICKER_SCREEN_NAME,
            currentIcon = R.drawable.symbol_stacks_filled,
        ),
        BROWSER(
            R.id.nav_browser,
            com.ichi2.anki.common.android.R.drawable.symbol_search,
            "browser",
            CommonString.card_browser_context_menu,
            CARD_BROWSER_SCREEN_NAME,
        ),
        STATS(
            R.id.nav_stats,
            R.drawable.symbol_leaderboard,
            "stats",
            CommonString.open_statistics,
            STATISTICS_SCREEN_NAME,
            currentIcon = R.drawable.symbol_leaderboard_filled,
        ),
        MORE(R.id.nav_more, R.drawable.symbol_more_horiz, "more", null, MORE_SCREEN_NAME),
        ;

        fun title(context: Context): String =
            when (this) {
                HOME -> TR.actionsDecks()
                BROWSER -> TR.qtMiscBrowse()
                STATS -> TR.qtMiscStats()
                MORE -> TR.studyingMore()
            }

        fun shortcutLabel(context: Context): String = shortcutLabelRes?.let(context::getString) ?: title(context)

        companion object {
            fun fromId(
                @IdRes id: Int,
            ): NavigationItem? =
                when (id) {
                    R.id.nav_home -> HOME
                    R.id.nav_browser -> BROWSER
                    R.id.nav_stats -> STATS
                    R.id.nav_more -> MORE
                    else -> null
                }
        }
    }
}
