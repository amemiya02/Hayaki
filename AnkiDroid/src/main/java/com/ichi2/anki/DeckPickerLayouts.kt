// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.view.ContextThemeWrapper
import androidx.appcompat.widget.Toolbar
import androidx.compose.ui.platform.ComposeView
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.fragment.app.FragmentContainerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.behavior.HideViewOnScrollBehavior
import com.ichi2.anki.common.utils.android.getColorFromAttr
import com.ichi2.anki.ui.ResizablePaneLayout
import com.ichi2.anki.ui.ResizingDivider
import com.ichi2.anki.common.android.R as CommonR

/** Native containers for the Compose deck list and the adaptive study pane. */
internal class DeckPickerLayout(
    context: Context,
) {
    val root = CoordinatorLayout(context).apply { id = R.id.root_layout }
    val rootLayout: View get() = root
    val deckPickerPane = DeckListLayout(context)
    val toolbarContainer = ComposeView(context).apply { id = R.id.toolbar_container }
    val deckPickerContentWrapper: LinearLayout?
    val bottomNavigation: DeckBottomBar?
    val deckpickerXlView: ResizablePaneLayout?
    val resizingDivider: ResizingDivider?
    val studyoptionsFragment: FragmentContainerView?

    init {
        val content =
            LinearLayout(context).apply {
                id = R.id.deck_picker_content_wrapper
                orientation = LinearLayout.VERTICAL
            }
        if (context.resources.getBoolean(R.bool.bottom_navigation_available)) {
            deckPickerContentWrapper = content
            content.addView(toolbarContainer, MATCH_PARENT, WRAP_CONTENT)
            content.addView(deckPickerPane.root, MATCH_PARENT, MATCH_PARENT)
            root.addView(content, MATCH_PARENT, MATCH_PARENT)
            val bar =
                DeckBottomBar(context).apply {
                    id = R.id.bottom_navigation
                    // the system navigation inset below the bar takes the bar's container colour
                    setBackgroundColor(getColorFromAttr(context, com.google.android.material.R.attr.colorSurfaceContainer))
                    minimumHeight = resources.getDimensionPixelSize(R.dimen.bottom_bar_height)
                    visibility = View.GONE
                }
            root.addView(
                bar,
                CoordinatorLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    gravity = Gravity.BOTTOM
                    behavior = HideViewOnScrollBehavior<DeckBottomBar>()
                },
            )
            bottomNavigation = bar
            deckpickerXlView = null
            resizingDivider = null
            studyoptionsFragment = null
        } else {
            deckPickerContentWrapper = null
            // S-12: left pane owns the Decks 64dp bar so it lines up with the right pane's own 64dp bar.
            deckPickerPane.deckpickerView.addView(toolbarContainer, 0, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            val panes =
                ResizablePaneLayout(context).apply {
                    id = R.id.deckpicker_xl_view
                    orientation = LinearLayout.HORIZONTAL
                    setBackgroundColor(getColorFromAttr(context, android.R.attr.colorBackground))
                }
            val divider = ResizingDivider(context).apply { id = R.id.resizing_divider }
            val overview = FragmentContainerView(context).apply { id = R.id.studyoptions_fragment }
            panes.addView(deckPickerPane.root, LinearLayout.LayoutParams(0, MATCH_PARENT, 3f))
            panes.addView(divider, ResizingDivider.width(context), MATCH_PARENT)
            panes.addView(overview, LinearLayout.LayoutParams(0, MATCH_PARENT, 2f))
            content.addView(panes, MATCH_PARENT, MATCH_PARENT)
            root.addView(content, MATCH_PARENT, MATCH_PARENT)
            bottomNavigation = null
            deckpickerXlView = panes
            resizingDivider = divider
            studyoptionsFragment = overview
        }
    }
}

internal class DeckListLayout(
    context: Context,
) {
    val root = CoordinatorLayout(context).apply { id = R.id.deck_picker_pane }
    val background =
        ImageView(context).apply {
            id = R.id.background
            scaleType = ImageView.ScaleType.CENTER_CROP
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    val deckpickerView =
        LinearLayout(context).apply {
            id = R.id.deckpicker_view
            orientation = LinearLayout.VERTICAL
        }
    val pullToSyncWrapper = SwipeRefreshLayout(context).apply { id = R.id.pull_to_sync_wrapper }
    val deckList = ComposeView(context).apply { id = R.id.deck_list }
    val progressBar =
        ProgressBar(context).apply {
            id = R.id.progress_bar
            visibility = View.GONE
        }
    val studyAction = StudyActionLayout(context)
    val deckPickerContent =
        FrameLayout(context).apply {
            id = R.id.deck_picker_content
            addView(deckList, MATCH_PARENT, MATCH_PARENT)
        }

    init {
        pullToSyncWrapper.addView(deckPickerContent, MATCH_PARENT, MATCH_PARENT)
        deckpickerView.addView(pullToSyncWrapper, MATCH_PARENT, MATCH_PARENT)
        root.addView(background, MATCH_PARENT, MATCH_PARENT)
        root.addView(deckpickerView, MATCH_PARENT, MATCH_PARENT)
        root.addView(
            progressBar,
            CoordinatorLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.CENTER },
        )
        root.addView(studyAction.root, MATCH_PARENT, MATCH_PARENT)
    }
}

/**
 * Holds the Study action over the deck list, at its bottom end. The bottom padding of [root] keeps
 * it clear of the bars and the keyboard, and [button] is what snackbars sit above.
 */
internal class StudyActionLayout(
    context: Context,
) {
    val root =
        FrameLayout(context).apply {
            id = R.id.floating_action_button
            // the button's shadow falls outside its own bounds: let it draw there, not cut square
            clipChildren = false
            clipToPadding = false
        }
    val button =
        ComposeView(context).apply {
            id = R.id.fab_main
            visibility = View.GONE
        }

    init {
        root.addView(
            button,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                val margin = context.layoutDp(16)
                setMargins(margin, margin, margin, margin)
            },
        )
    }
}

internal fun createAppToolbar(
    context: Context,
    theme: Int = CommonR.style.ActionBarStyle,
): FrameLayout =
    FrameLayout(context).apply {
        id = R.id.toolbar_container
        setBackgroundColor(getColorFromAttr(context, CommonR.attr.appBarColor))
        val toolbar =
            Toolbar(ContextThemeWrapper(context, theme)).apply {
                id = R.id.toolbar
                val size = TypedValue()
                if (context.theme.resolveAttribute(androidx.appcompat.R.attr.actionBarSize, size, true)) {
                    minimumHeight = TypedValue.complexToDimensionPixelSize(size.data, resources.displayMetrics)
                }
                setNavigationContentDescription(androidx.appcompat.R.string.abc_action_bar_up_description)
                if (this.context.theme.resolveAttribute(androidx.appcompat.R.attr.homeAsUpIndicator, size, true) && size.resourceId != 0) {
                    navigationIcon = AppCompatResources.getDrawable(this.context, size.resourceId)
                }
                setBackgroundColor(getColorFromAttr(context, CommonR.attr.appBarColor))
            }
        addView(toolbar, MATCH_PARENT, WRAP_CONTENT)
    }

internal fun Context.layoutDp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
