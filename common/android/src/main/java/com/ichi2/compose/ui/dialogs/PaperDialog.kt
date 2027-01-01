// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.dialogs

import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import com.ichi2.anki.common.android.R
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.DestructiveButton
import com.ichi2.compose.ui.PrimaryButton
import com.ichi2.compose.ui.TextAction
import com.ichi2.compose.ui.scrollEdges
import kotlin.math.roundToInt

enum class DialogActionStyle { Text, Filled, Destructive }

data class DialogAction(
    val label: String,
    val onClick: () -> Unit,
    val style: DialogActionStyle = DialogActionStyle.Text,
    val enabled: Boolean = true,
)

/** Stands above the title of a warning or an error, and of nothing else */
data class DialogMark(
    @DrawableRes val icon: Int,
)

/** The padding of the dialog around its content, which a row crosses to run the full width */
internal val LocalDialogInset = compositionLocalOf { 0.dp }

internal val LocalPaperDialogWindow = staticCompositionLocalOf { false }

/**
 * Hosts the same dialog patterns in existing FragmentManager routes and Activity callbacks.
 * The fragment or caller still owns cancellation, restoration and dismissal.
 */
@Suppress("DEPRECATION") // Floating dialog windows resize above the IME on Android 8 and 9.
fun createPaperDialog(
    context: Context,
    onOutsideClick: (() -> Unit)? = null,
    content: @Composable (ComponentDialog) -> Unit,
): ComponentDialog =
    object : ComponentDialog(context) {
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (onOutsideClick != null && event.actionMasked == MotionEvent.ACTION_DOWN) {
                val decor = window?.decorView
                val slop = ViewConfiguration.get(context).scaledWindowTouchSlop
                if (decor != null &&
                    (event.x < -slop || event.y < -slop || event.x > decor.width + slop || event.y > decor.height + slop)
                ) {
                    onOutsideClick()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }.apply {
        val dialog = this
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.apply {
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(paperScrimAmount(context))
            setWindowAnimations(R.style.Animation_AnkiDroidDialog)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        setContentView(
            ComposeView(context).apply {
                id = R.id.paper_dialog_content
                setContent {
                    AnkiDroidTheme {
                        CompositionLocalProvider(LocalPaperDialogWindow provides true) {
                            content(dialog)
                        }
                    }
                }
            },
            android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        // A wrapping window and a fillMaxWidth card can repeatedly remeasure each other.
        // Bound the window to the usable width, including the card's two outer margins.
        val density = context.resources.displayMetrics.density
        val windowWidthDp = minOf(context.resources.configuration.screenWidthDp, 608)
        window?.setLayout((windowWidthDp * density).roundToInt(), WindowManager.LayoutParams.WRAP_CONTENT)
    }

internal fun paperScrimAmount(context: Context): Float {
    val key = context.obtainStyledAttributes(R.styleable.ComposeTheme)
    return try {
        val amount =
            if (key.getBoolean(R.styleable.ComposeTheme_isLightTheme, true)) {
                R.dimen.foundation_dialog_scrim_light
            } else {
                R.dimen.foundation_dialog_scrim_night
            }
        ResourcesCompat.getFloat(context.resources, amount)
    } finally {
        key.recycle()
    }
}

/** Flat paper frame for any combination of dialog pieces.
 * @param scrollContent set to false for a body that manages its own scrolling
 */
@Composable
fun PaperDialog(
    title: String,
    onDismissRequest: () -> Unit,
    actions: List<DialogAction> = emptyList(),
    mark: DialogMark? = null,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    scrollContent: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    if (LocalPaperDialogWindow.current) {
        Box(Modifier.padding(horizontal = 24.dp, vertical = 16.dp).semantics { dialog() }) {
            PaperDialogCard(title, actions, mark, scrollContent, content)
        }
    } else {
        AnkiDroidDialog(
            onDismissRequest = onDismissRequest,
            properties = properties,
            dimAmount = paperScrimAmount(LocalContext.current),
        ) {
            PaperDialogCard(title, actions, mark, scrollContent, content)
        }
    }
}

@Composable
private fun PaperDialogCard(
    title: String,
    actions: List<DialogAction>,
    mark: DialogMark?,
    scrollContent: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val scroll = rememberScrollState()
    val head: @Composable () -> Unit = {
        if (mark != null) PaperDialogMark(mark)
        if (title.isNotEmpty()) DialogTitle(title)
    }
    // the title stays while the content scrolls, unless the window has no room for that
    val titleScrolls = scrollContent && LocalWindowInfo.current.containerDpSize.height / LocalDensity.current.fontScale < LOW_WINDOW
    Surface(
        modifier = Modifier.widthIn(min = 280.dp, max = 560.dp).fillMaxWidth(),
        // Material 3's dialog: a tonal surface container with no outline, in every theme
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = foundation.colors.onBackground,
        shape = foundation.shapes.dialog,
    ) {
        Column(Modifier.padding(top = DIALOG_PADDING, bottom = if (actions.isEmpty()) DIALOG_PADDING else 20.dp)) {
            val inset = Modifier.padding(horizontal = DIALOG_PADDING)
            val titleStays = !titleScrolls && (mark != null || title.isNotEmpty())
            if (titleStays) Column(inset, Arrangement.spacedBy(BLOCK_GAP)) { head() }
            val viewport = Modifier.weight(1f, fill = false).then(if (titleStays) Modifier.gapAbove(BLOCK_GAP) else Modifier)
            Column(
                modifier = (if (scrollContent) viewport.scrollEdges(scroll).verticalScroll(scroll) else viewport).then(inset),
                verticalArrangement = Arrangement.spacedBy(BLOCK_GAP),
            ) {
                if (titleScrolls) head()
                CompositionLocalProvider(LocalDialogInset provides DIALOG_PADDING) {
                    ProvideTextStyle(foundation.type.body) { content() }
                }
            }
            if (actions.isNotEmpty()) DialogActions(actions, inset.padding(top = 24.dp))
        }
    }
}

/** Keeps [gap] above the content, if there is any */
private fun Modifier.gapAbove(gap: Dp): Modifier =
    layout { measurable, constraints ->
        val above = gap.roundToPx()
        val placeable = measurable.measure(constraints.offset(vertical = -above))
        val height = if (placeable.height == 0) 0 else placeable.height + above
        layout(placeable.width, height) { placeable.place(0, height - placeable.height) }
    }

@Composable
private fun PaperDialogMark(mark: DialogMark) {
    // the error container: the accent marks only actions and selection (docs/redesign/ink-and-signal.md §4.1, §4.8)
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(48.dp).background(scheme.errorContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(mark.icon), contentDescription = null, tint = scheme.onErrorContainer)
    }
}

/** The title treatment also used by dialogs with full-screen content. */
@Composable
fun DialogTitle(text: String) {
    val foundation = MaterialTheme.foundation
    Text(text, Modifier.semantics { heading() }, style = foundation.type.dialogTitle, color = foundation.colors.onBackground)
}

@Composable
fun DialogBody(text: CharSequence) {
    if (text is AnnotatedString) Text(text) else Text(text.toString())
}

@Composable
fun DialogDetail(
    text: String,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    Text(text, modifier, style = foundation.type.caption, color = foundation.colors.onBackgroundMuted)
}

/** Side by side at the end of the dialog. If that does not fit, each has the full width, with the main one on top. */
@Composable
fun DialogActions(
    actions: List<DialogAction>,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val safeAction =
        if (actions.any { it.style == DialogActionStyle.Destructive }) {
            actions.indexOfFirst { it.style == DialogActionStyle.Text && it.enabled }
        } else {
            -1
        }
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            actions.forEachIndexed { index, action ->
                val modifier = if (index == safeAction) Modifier.focusProperties { canFocus = true }.focusRequester(focus) else Modifier
                DialogActionButton(action, modifier)
            }
        },
    ) { measurables, constraints ->
        val gap = 8.dp.roundToPx()
        val rowWidth = measurables.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } + gap * (measurables.size - 1)
        if (rowWidth <= constraints.maxWidth) {
            val buttons = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
            val height = buttons.maxOf { it.height }
            layout(constraints.maxWidth, height) {
                var x = constraints.maxWidth - buttons.sumOf { it.width } - gap * (buttons.size - 1)
                buttons.forEach { button ->
                    button.placeRelative(x, (height - button.height) / 2)
                    x += button.width + gap
                }
            }
        } else {
            // their touch targets already keep the buttons apart
            val buttons = measurables.map { it.measure(constraints.copy(minWidth = constraints.maxWidth, minHeight = 0)) }
            layout(constraints.maxWidth, buttons.sumOf { it.height }) {
                var y = 0
                buttons.asReversed().forEach { button ->
                    button.placeRelative(0, y)
                    y += button.height
                }
            }
        }
    }
    if (safeAction >= 0) LaunchedEffect(focus) { focus.requestFocus() }
}

@Composable
private fun DialogActionButton(
    action: DialogAction,
    modifier: Modifier = Modifier,
) {
    val width = modifier.widthIn(min = 64.dp)
    when (action.style) {
        DialogActionStyle.Text -> TextAction(action.label, action.onClick, width, enabled = action.enabled, lines = LABEL_LINES)
        DialogActionStyle.Filled -> PrimaryButton(action.label, action.onClick, width, enabled = action.enabled, lines = LABEL_LINES)
        DialogActionStyle.Destructive ->
            DestructiveButton(action.label, action.onClick, width, enabled = action.enabled, lines = LABEL_LINES)
    }
}

private val DIALOG_PADDING = 24.dp

/** Between the title, the text, a field, a list */
private val BLOCK_GAP = 16.dp

/** Below this height, in dp for text of the usual size, the title scrolls with the content: a phone on its side, or large text */
private val LOW_WINDOW = 480.dp

/** A label that is too long for the whole dialog takes a second line rather than lose its end */
private const val LABEL_LINES = 2
