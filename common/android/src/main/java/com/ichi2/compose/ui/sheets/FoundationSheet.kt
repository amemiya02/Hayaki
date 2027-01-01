// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.sheets

import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.dialogs.AnkiDroidDialog
import com.ichi2.compose.ui.dialogs.LocalPaperDialogWindow
import com.ichi2.compose.ui.dialogs.createPaperDialog
import com.ichi2.compose.ui.dialogs.createSheetDialog
import com.ichi2.compose.ui.dialogs.paperScrimAmount
import com.ichi2.compose.ui.scrollEdges
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The frame of every sheet: what it is about, then a list. A long list scrolls under the heading, and a drag upwards makes
 * the sheet larger first. Once it is open it never gets smaller, so that nothing moves away from under a finger.
 *
 * In a window of 600dp or more, and in the window of [createPaperDialog], it is a dialog instead: a sheet never opens from
 * inside a dialog. A dialog fragment shows a sheet with [createSheetDialog].
 *
 * @param headingEnd a command at the end of the heading
 * @param head what stays between the heading and the list, such as a search field
 * @param footer what stays below the list
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoundationSheet(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    headingEnd: (@Composable () -> Unit)? = null,
    head: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    list: LazyListState = rememberLazyListState(),
    eyebrow: String? = null,
    content: LazyListScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val motion = MaterialTheme.foundation.motion
    val asDialog = sheetIsDialog()
    val height = remember(asDialog) { SheetHeight(scope, canGrow = !asDialog, settle = { motion.settle() }) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Only once it has slid out: a slide is also cut short by a finger, or by the window being made anew, and then the
    // host may no longer be able to close.
    val slideOut: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { if (it == null) onDismiss() } }
    val body: @Composable () -> Unit = {
        SheetBody(
            height = height,
            title = {
                SheetHeading(
                    title,
                    subtitle,
                    eyebrow,
                    headingEnd,
                    onClose = slideOut.takeIf { !asDialog },
                    Modifier.padding(top = if (asDialog) 24.dp else 0.dp).dragsUp(height),
                )
            },
            // whoever searches needs the room that the keyboard leaves
            head = { head?.let { Box(Modifier.onFocusChanged { if (it.hasFocus) height.growFully() }) { it() } } },
            footer = { footer?.let { Box(Modifier.fillMaxWidth().padding(16.dp)) { it() } } },
        ) {
            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .nestedScroll(height.connection)
                    .scrollEdges(list, bottom = footer != null)
                    // a long list is as high as the sheet lets it be, and the sheet follows a finger
                    .then(if (height.isLong) Modifier else Modifier.animateContentSize(motion.expand())),
                state = list,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (footer == null) 16.dp else 0.dp),
                content = content,
            )
        }
    }
    if (asDialog) {
        SheetAsDialog(onDismiss, body)
    } else {
        SheetAtTheBottom(onDismiss, sheet) {
            SheetHandle(height, slideOut)
            body()
        }
    }
}

/** Whether a sheet is shown as a dialog here: see [FoundationSheet] */
@Composable
fun sheetIsDialog(): Boolean = LocalPaperDialogWindow.current || LocalWindowInfo.current.containerDpSize.width >= DIALOG_FROM_WIDTH

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetAtTheBottom(
    onDismiss: () -> Unit,
    state: SheetState,
    content: @Composable ColumnScope.() -> Unit,
) {
    val foundation = MaterialTheme.foundation
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        sheetMaxWidth = MAX_WIDTH,
        shape = foundation.shapes.dialog.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = foundation.colors.onBackground,
        tonalElevation = 0.dp,
        // Material's place for it is the first stop of a keyboard, with a tooltip as soon as the sheet opens
        dragHandle = null,
    ) {
        ReachTheEdge()
        content()
    }
}

/** With the three buttons the system would lay a white strip over the foot of the sheet */
@Composable
private fun ReachTheEdge() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
    }
}

/** For fingers only: a tap closes the sheet. The heading offers the same to screen readers. */
@Composable
private fun ColumnScope.SheetHandle(
    height: SheetHeight,
    onClose: () -> Unit,
) {
    val close by rememberUpdatedState(onClose)
    val colors = MaterialTheme.foundation.colors
    Box(
        Modifier
            .align(Alignment.CenterHorizontally)
            .pointerInput(Unit) { detectTapGestures { close() } }
            .dragsUp(height)
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .size(32.dp, 4.dp)
            .background(colors.onBackgroundMuted.copy(alpha = 0.4f), CircleShape),
    )
}

@Composable
private fun SheetAsDialog(
    onDismiss: () -> Unit,
    body: @Composable () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val card: @Composable () -> Unit = {
        Surface(
            Modifier
                .widthIn(min = 280.dp, max = MAX_WIDTH)
                .fillMaxWidth()
                .heightIn(max = LocalWindowInfo.current.containerDpSize.height * DIALOG_SHARE),
            shape = foundation.shapes.dialog,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = foundation.colors.onBackground,
            content = body,
        )
    }
    if (LocalPaperDialogWindow.current) {
        Box(Modifier.padding(horizontal = 24.dp, vertical = 16.dp).semantics { dialog() }) { card() }
    } else {
        AnkiDroidDialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            dimAmount = paperScrimAmount(LocalContext.current),
            content = card,
        )
    }
}

/** Wraps and is never cut: a name that takes more than a third of the window scrolls on its own */
@Composable
private fun SheetHeading(
    title: String,
    subtitle: String?,
    eyebrow: String?,
    end: (@Composable () -> Unit)?,
    onClose: (() -> Unit)?,
    modifier: Modifier,
) {
    val foundation = MaterialTheme.foundation
    Row(
        modifier.fillMaxWidth().padding(start = 24.dp, end = if (end == null) 24.dp else 12.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .heightIn(max = LocalWindowInfo.current.containerDpSize.height / 3)
                .verticalScroll(rememberScrollState()),
        ) {
            if (eyebrow != null) {
                Text(
                    eyebrow,
                    Modifier.padding(bottom = 2.dp),
                    style = foundation.type.caption,
                    color = foundation.colors.onBackgroundMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                title,
                Modifier.semantics {
                    heading()
                    if (onClose != null) {
                        dismiss {
                            onClose()
                            true
                        }
                    }
                },
                style = foundation.type.summary,
                color = foundation.colors.onBackground,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    Modifier.padding(top = 4.dp),
                    style = foundation.type.body,
                    color = foundation.colors.onBackgroundMuted,
                )
            }
        }
        end?.invoke()
    }
}

@Composable
private fun SheetBody(
    height: SheetHeight,
    title: @Composable () -> Unit,
    head: @Composable () -> Unit,
    footer: @Composable () -> Unit,
    list: @Composable () -> Unit,
) {
    Layout(listOf(title, head, list, footer)) { (titles, heads, lists, footers), constraints ->
        val highest = height.highest(constraints.maxHeight, this)
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val below = footers.map { it.measure(loose) }
        val fixed = heads.map { it.measure(loose) }
        var above = titles.map { it.measure(loose) } + fixed
        var room = highest - above.sumOf { it.height } - below.sumOf { it.height }
        // between a keyboard and the top of a phone on its side, what was found matters more than the heading
        if (fixed.isNotEmpty() && room < LEAST_LIST.roundToPx()) {
            above = fixed
            room = highest - above.sumOf { it.height } - below.sumOf { it.height }
        }
        val rows = lists.map { it.measure(constraints.copy(minHeight = 0, maxHeight = room.coerceAtLeast(0))) }
        val content = (above + rows + below).sumOf { it.height }
        val actual = height.take(content, highest)
        layout(constraints.maxWidth, actual) {
            var y = 0
            for (part in above + rows) {
                part.placeRelative(0, y)
                y += part.height
            }
            // on the bottom edge, also when the list became shorter
            var bottom = maxOf(actual, content)
            for (part in below.asReversed()) {
                bottom -= part.height
                part.placeRelative(0, bottom)
            }
        }
    }
}

/**
 * How high a sheet is. All of its content shows if that fits into [TALLEST] of the window. Otherwise it opens at [OPENING]
 * and a drag upwards, on it or on its list, brings the rest.
 */
@Stable
private class SheetHeight(
    private val scope: CoroutineScope,
    private val canGrow: Boolean,
    private val settle: () -> FiniteAnimationSpec<Float>,
) {
    /** Whether the content is higher than the window allows */
    var isLong by mutableStateOf(false)
        private set

    /** From [OPENING] (0) to [TALLEST] (1) */
    private var grown by mutableFloatStateOf(0f)

    /** Between these two, in pixels */
    private var span = 0f

    private var opening = 0
    private var reached = 0

    fun highest(
        available: Int,
        density: Density,
    ): Int {
        if (!canGrow) return available
        val handle = with(density) { HANDLE_HEIGHT.roundToPx() }
        val window = available + handle
        opening = (window * OPENING).roundToInt() - handle
        val tallest = (window * TALLEST).roundToInt() - handle
        span = (tallest - opening).toFloat()
        return if (isLong) opening + (span * grown).roundToInt() else tallest
    }

    /** The height for [content], which was measured with [highest] as its limit */
    fun take(
        content: Int,
        highest: Int,
    ): Int {
        var height = content.coerceAtMost(highest)
        if (canGrow && !isLong && content >= highest) {
            isLong = true
            // what became long while it was open stays as high as it is
            if (reached == 0) height = opening else grown = 1f
        }
        reached = maxOf(reached, height)
        return minOf(reached, highest)
    }

    /** @return how much of [distance] upwards made the sheet higher */
    private fun grow(distance: Float): Float {
        if (!canGrow || !isLong || span <= 0f) return 0f
        val used = distance.coerceIn(0f, span * (1f - grown))
        grown = (grown + used / span).coerceAtMost(1f)
        return used
    }

    fun growFully() {
        if (canGrow) scope.launch { animateTo(1f) }
    }

    private suspend fun animateTo(target: Float) = animate(grown, target, animationSpec = settle()) { value, _ -> grown = value }

    private suspend fun release() {
        if (grown > 0f && grown < 1f) animateTo(1f)
    }

    val connection =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset = if (source == NestedScrollSource.UserInput && available.y < 0f) Offset(0f, -grow(-available.y)) else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity {
                release()
                return Velocity.Zero
            }
        }

    /** Follows a finger that starts upwards. Every other drag is the sheet's own, which closes it. */
    suspend fun followDrags(input: PointerInputScope) =
        input.awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start =
                awaitVerticalTouchSlopOrCancellation(down.id) { change, past ->
                    if (past < 0f && canGrow && isLong && grown < 1f) change.consume()
                } ?: return@awaitEachGesture
            verticalDrag(start.id) { change ->
                grow(-change.positionChange().y)
                change.consume()
            }
            scope.launch { release() }
        }
}

/** On the heading too, whose text scrolls on its own when it is very long and would keep the drag to itself */
private fun Modifier.dragsUp(height: SheetHeight) = nestedScroll(height.connection).pointerInput(height) { height.followDrags(this) }

private val DIALOG_FROM_WIDTH = 600.dp
private val MAX_WIDTH = 560.dp

/** Of the height of the window: a dialog at most, a sheet at most, and a long sheet when it opens */
private const val DIALOG_SHARE = 0.8f
private const val TALLEST = 0.9f
private const val OPENING = 0.6f

/** The handle with the space around it */
private val HANDLE_HEIGHT = 28.dp

/** Two rows */
private val LEAST_LIST = 96.dp
