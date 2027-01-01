// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.activityViewModels
import com.ichi2.anki.R
import com.ichi2.anki.model.CardsOrNotes
import com.ichi2.anki.utils.ext.requireParcelable
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.themes.Themes

/** Edits the visible browser columns for Cards and Notes independently. */
class BrowserColumnSelectionFragment : DialogFragment() {
    private val viewModel: CardBrowserViewModel by activityViewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.ThemeOverlay_AnkiDroid_AlertDialog_FullScreen)
    }

    override fun onStart() {
        super.onStart()
        requireDialog().window?.let { window ->
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !Themes.isNightTheme
            }
            val content = window.findViewById<View>(android.R.id.content) ?: return@let
            ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { _, insets ->
                ViewCompat.dispatchApplyWindowInsets(content, insets)
                WindowInsetsCompat.CONSUMED
            }
            ViewCompat.requestApplyInsets(window.decorView)
        }
    }

    override fun onDestroyView() {
        dialog?.window?.decorView?.let { ViewCompat.setOnApplyWindowInsetsListener(it, null) }
        super.onDestroyView()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            id = R.id.browser_columns_compose
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AnkiDroidTheme {
                    BrowserColumnsPage(
                        vm = viewModel,
                        initialMode = requireArguments().requireParcelable(ARG_MODE),
                        onClose = ::dismiss,
                    )
                }
            }
        }

    companion object {
        private const val ARG_MODE = "mode"

        fun createInstance(cardsOrNotes: CardsOrNotes): BrowserColumnSelectionFragment =
            BrowserColumnSelectionFragment().apply {
                arguments =
                    Bundle().apply {
                        putParcelable(ARG_MODE, cardsOrNotes)
                    }
            }
    }
}
