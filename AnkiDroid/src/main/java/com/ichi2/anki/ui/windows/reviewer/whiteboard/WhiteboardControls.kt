// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer.whiteboard

import android.view.Menu
import android.view.MenuItem
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.ui.toMenuGroups
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.HayakiMenu
import com.ichi2.utils.toRGBAHex
import kotlin.math.max
import kotlin.math.min
import com.ichi2.anki.common.android.R as CommonR

/**
 * Floating whiteboard toolbar (S-13):
 * Raised surface (`surfaceContainerHigh`), 1dp Hairline, 20dp corners, 4dp padding, 56dp height
 * (horizontal) / width (vertical), no shadow.
 *
 * Groups (8dp apart): drag handle · Brushes | Eraser | Undo, Redo | Overflow.
 * Every target is 48dp with 16dp corners, chosen tool in Soft Slate. Each brush is a dot in its
 * own colour and true width (clamped 4..24dp) with a 1dp outline when contrast against Raised is
 * below 1.5:1.
 */
@Composable
internal fun WhiteboardControls(
    model: WhiteboardViewModel,
    overflowMenu: () -> Menu,
    onMenuItem: (MenuItem) -> Boolean,
    onEraser: () -> Unit,
    onBrush: (Int) -> Unit,
    onRemoveBrush: (Int) -> Unit,
) {
    val alignment by model.toolbarAlignment.collectAsStateWithLifecycle()
    val canUndo by model.canUndo.collectAsStateWithLifecycle()
    val canRedo by model.canRedo.collectAsStateWithLifecycle()
    val activeTool by model.activeTool.collectAsStateWithLifecycle()
    val activeIndex by model.activeBrushIndex.collectAsStateWithLifecycle()
    val brushes by model.brushes.collectAsStateWithLifecycle()
    val eraser = activeTool as? WhiteboardTool.Eraser
    val ink = eraser ?: model.eraser
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val raised = scheme.surfaceContainerHigh
    val isHorizontal = alignment == ToolbarAlignment.BOTTOM

    val groups: @Composable () -> Unit = {
        DragHandle(isHorizontal = isHorizontal)
        ToolGroup(isHorizontal = isHorizontal) {
            brushes.forEachIndexed { index, brush ->
                val brushColor = Color(brush.color)
                val needsOutline = contrastRatio(brushColor, raised) < MIN_DOT_CONTRAST
                val outlineColor = foundation.colors.outline
                ToolTarget(
                    checked = eraser == null && activeIndex == index,
                    description = brush.color.toRGBAHex(),
                    onClick = { onBrush(index) },
                    onLongClick = { onRemoveBrush(index) },
                ) {
                    Canvas(Modifier.size(MAX_DOT_DIAMETER)) {
                        val diameter = brushDotDiameterPx(brush.width, MIN_DOT_DIAMETER.toPx(), size.minDimension)
                        val radius = diameter / 2f
                        drawCircle(brushColor, radius = radius)
                        if (needsOutline) {
                            drawCircle(outlineColor, radius = radius, style = Stroke(width = 1.dp.toPx()))
                        }
                    }
                }
            }
        }
        ToolTarget(
            checked = eraser != null,
            description = stringResource(CommonString.eraser),
            onClick = onEraser,
        ) {
            Icon(
                painter = painterResource(if (ink.mode == EraserMode.INK) R.drawable.symbol_ink_eraser else R.drawable.symbol_edit_off),
                contentDescription = null,
                tint = foundation.colors.onBackground,
                modifier = Modifier.size(24.dp),
            )
        }
        ToolGroup(isHorizontal = isHorizontal) {
            ToolIconButton(
                icon = R.drawable.symbol_undo,
                description = stringResource(CommonString.undo),
                enabled = canUndo,
                onClick = model::undo,
            )
            ToolIconButton(
                icon = R.drawable.symbol_redo,
                description = stringResource(CommonString.redo),
                enabled = canRedo,
                onClick = model::redo,
            )
        }
        Box {
            var menu by remember { mutableStateOf<Menu?>(null) }
            ToolIconButton(
                icon = CommonR.drawable.symbol_more_vert,
                description = stringResource(CommonString.whiteboard_more_options),
                enabled = true,
                onClick = { menu = overflowMenu() },
            )
            HayakiMenu(
                expanded = menu != null,
                onDismiss = { menu = null },
                groups = menu?.toMenuGroups { onMenuItem(it) }.orEmpty(),
            )
        }
    }

    Surface(
        color = raised,
        contentColor = foundation.colors.onBackground,
        shape = foundation.shapes.group,
        border = BorderStroke(foundation.shapes.hairline, foundation.colors.outline),
        shadowElevation = 0.dp,
    ) {
        if (isHorizontal) {
            Row(
                modifier =
                    Modifier
                        .height(TOOLBAR_SIZE)
                        .horizontalScroll(rememberScrollState())
                        .padding(TOOLBAR_PADDING),
                horizontalArrangement = Arrangement.spacedBy(GROUP_GAP),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                groups()
            }
        } else {
            Column(
                modifier =
                    Modifier
                        .width(TOOLBAR_SIZE)
                        .verticalScroll(rememberScrollState())
                        .padding(TOOLBAR_PADDING),
                verticalArrangement = Arrangement.spacedBy(GROUP_GAP),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                groups()
            }
        }
    }
}

@Composable
private fun DragHandle(isHorizontal: Boolean) {
    val label = stringResource(R.string.whiteboard_drag_handle)
    val tint =
        MaterialTheme.foundation.colors.onBackgroundMuted
            .copy(alpha = HANDLE_ALPHA)
    Box(
        modifier =
            Modifier
                .then(if (isHorizontal) Modifier.padding(start = 6.dp, end = 2.dp) else Modifier.padding(top = 6.dp, bottom = 2.dp))
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .then(if (isHorizontal) Modifier.size(width = 4.dp, height = 32.dp) else Modifier.size(width = 32.dp, height = 4.dp))
                .clip(CircleShape)
                .background(tint),
        )
    }
}

@Composable
private fun ToolGroup(
    isHorizontal: Boolean,
    content: @Composable () -> Unit,
) {
    if (isHorizontal) {
        Row(verticalAlignment = Alignment.CenterVertically) { content() }
    } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

@Composable
private fun ToolTarget(
    checked: Boolean,
    description: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val colors = MaterialTheme.colorScheme
    val shape = foundation.shapes.large
    Box(
        modifier =
            Modifier
                .size(TARGET_SIZE)
                .clip(shape)
                .background(if (checked) colors.secondaryContainer else Color.Transparent)
                .combinedClickable(role = Role.RadioButton, onClick = onClick, onLongClick = onLongClick)
                .semantics {
                    selected = checked
                    contentDescription = description
                },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun ToolIconButton(
    icon: Int,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = MaterialTheme.foundation.shapes.large
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(TARGET_SIZE).clip(shape),
    ) {
        Icon(painterResource(icon), description, Modifier.size(24.dp))
    }
}

/** Brush widths are stored in pixels (1..60); clamp directly to the 4..24dp dot bounds without re-scaling by density. */
internal fun brushDotDiameterPx(
    brushWidthPx: Float,
    minDiameterPx: Float,
    maxDiameterPx: Float,
): Float = brushWidthPx.coerceIn(minDiameterPx, maxDiameterPx)

private fun contrastRatio(
    a: Color,
    b: Color,
): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
}

private val TOOLBAR_SIZE = 56.dp
private val TOOLBAR_PADDING = 4.dp
private val TARGET_SIZE = 48.dp
private val GROUP_GAP = 8.dp
private val MIN_DOT_DIAMETER = 4.dp
private val MAX_DOT_DIAMETER = 24.dp
private const val HANDLE_ALPHA = 0.4f
private const val MIN_DOT_CONTRAST = 1.5f
