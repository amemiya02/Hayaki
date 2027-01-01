// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Parcelable
import android.text.InputType
import android.util.SparseArray
import android.view.ActionMode
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Density
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.common.android.themes.interfaceTypeface
import com.ichi2.anki.common.utils.android.getColorFromAttr
import com.ichi2.anki.common.utils.annotation.KotlinCleanup
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.noteeditor.NoteEditorDuplicateNotice
import com.ichi2.anki.noteeditor.NoteEditorFieldHeader
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.segmentShape
import com.ichi2.ui.AnimationUtil.collapseView
import com.ichi2.ui.AnimationUtil.expandView
import kotlinx.parcelize.Parcelize
import java.util.Locale
import com.ichi2.anki.common.android.R as CommonR

/** A field in its card: the name and the actions, then the text, in a list of cards which share their corners */
@KotlinCleanup("replace _name with `field`")
class FieldEditLine(
    context: Context,
) : LinearLayout(context) {
    val editText = FieldEditText(context)
    private val fieldHeader = ComposeView(context)
    private val fieldFooter = ComposeView(context)

    private var _name by mutableStateOf<String?>(null)
    private var expansionState by mutableStateOf(ExpansionState.EXPANDED)
    var sticky by mutableStateOf<Boolean?>(null)
    var duplicate by mutableStateOf(false)

    var enableAnimation = true

    private val card = GradientDrawable().apply { setColor(getColorFromAttr(context, CommonR.attr.colorSurfaceContainerLow)) }
    private val focusedCornerRadius = 20.dp.toPx(context).toFloat()
    private var restTopRadius = 0f
    private var restBottomRadius = 0f
    private var currentTopRadius = 0f
    private var currentBottomRadius = 0f
    private var cornerAnimator: ValueAnimator? = null

    /** Whether the text has the focus, which rounds all corners to 20dp and outlines the card in the accent */
    var focused = false
        set(value) {
            val changed = field != value
            field = value
            // only the colour changes: the drawable does not make room for an outline it gets later
            val outline = if (value) CommonR.attr.foundationEmphasis else CommonR.attr.colorSurfaceContainerLow
            card.setStroke(2.dp.toPx(context), getColorFromAttr(context, outline))
            if (changed) {
                animateCorners(
                    targetTop = if (value) focusedCornerRadius else restTopRadius,
                    targetBottom = if (value) focusedCornerRadius else restBottomRadius,
                    durationMs = if (value) FOCUS_ENTER_MILLIS else FOCUS_EXIT_MILLIS,
                )
            }
        }

    init {
        orientation = VERTICAL
        focused = false
        background = card
        // What the name, the actions and the text leave of the card leads to the text. A screen reader has the text itself.
        setOnClickListener {
            if (expansionState == ExpansionState.COLLAPSED) toggleExpansionState()
            editText.focusWithKeyboard()
        }
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val accent = getColorFromAttr(context, CommonR.attr.foundationEmphasis)
        editText.apply {
            id = generateViewId()
            background = null
            gravity = Gravity.START or Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 1
            val sidePadding = 16.dp.toPx(context)
            val bottomPadding = 12.dp.toPx(context)
            setPadding(sidePadding, 0, sidePadding, bottomPadding)
            setTextAppearance(CommonR.style.TextAppearance_Foundation_EditorField)
            setTextColor(getColorFromAttr(context, CommonR.attr.foundationOnBackground))
            highlightColor = ColorUtils.setAlphaComponent(accent, SELECTION_ALPHA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                textCursorDrawable?.mutate()?.apply { setTint(accent) }?.let { textCursorDrawable = it }
                textSelectHandle?.mutate()?.apply { setTint(accent) }?.let(::setTextSelectHandle)
                textSelectHandleLeft?.mutate()?.apply { setTint(accent) }?.let(::setTextSelectHandleLeft)
                textSelectHandleRight?.mutate()?.apply { setTint(accent) }?.let(::setTextSelectHandleRight)
            }
            typeface = context.interfaceTypeface()
            init()
        }
        addView(fieldHeader, MATCH_PARENT, WRAP_CONTENT)
        addView(editText, MATCH_PARENT, WRAP_CONTENT)
        addView(fieldFooter, MATCH_PARENT, WRAP_CONTENT)
    }

    /** Rounds the corners of the card for its place in the list */
    fun setPlace(
        isFirst: Boolean,
        isLast: Boolean,
    ) {
        val shape = segmentShape(isFirst, isLast)
        val density = Density(context)
        restTopRadius = shape.topStart.toPx(Size.Zero, density)
        restBottomRadius = shape.bottomStart.toPx(Size.Zero, density)
        cornerAnimator?.cancel()
        applyCornerRadii(
            top = if (focused) focusedCornerRadius else restTopRadius,
            bottom = if (focused) focusedCornerRadius else restBottomRadius,
        )
    }

    private fun animateCorners(
        targetTop: Float,
        targetBottom: Float,
        durationMs: Long,
    ) {
        cornerAnimator?.cancel()
        if (!enableAnimation || !isAttachedToWindow || !Animations.areAnimationsEnabled(context)) {
            applyCornerRadii(targetTop, targetBottom)
            return
        }
        val startTop = currentTopRadius
        val startBottom = currentBottomRadius
        cornerAnimator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = durationMs
                interpolator = STANDARD_INTERPOLATOR
                addUpdateListener { anim ->
                    val fraction = anim.animatedValue as Float
                    applyCornerRadii(
                        top = startTop + (targetTop - startTop) * fraction,
                        bottom = startBottom + (targetBottom - startBottom) * fraction,
                    )
                }
                start()
            }
    }

    private fun applyCornerRadii(
        top: Float,
        bottom: Float,
    ) {
        currentTopRadius = top
        currentBottomRadius = bottom
        card.cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
    }

    override fun onDetachedFromWindow() {
        cornerAnimator?.cancel()
        cornerAnimator = null
        super.onDetachedFromWindow()
    }

    fun bindPresentation(
        onStickyToggle: () -> Unit,
        onAttach: () -> Unit,
        onShowDuplicates: () -> Unit,
    ) {
        fieldHeader.setContent {
            AnkiDroidTheme {
                NoteEditorFieldHeader(
                    label = name.orEmpty(),
                    expanded = expansionState == ExpansionState.EXPANDED,
                    sticky = sticky,
                    onExpandToggle = ::toggleExpansionState,
                    onStickyToggle = onStickyToggle,
                    onAttach = onAttach,
                )
            }
        }
        fieldFooter.setContent {
            AnkiDroidTheme {
                if (duplicate && expansionState == ExpansionState.EXPANDED) {
                    NoteEditorDuplicateNotice(onShowDuplicates)
                }
            }
        }
    }

    private fun toggleExpansionState() {
        expansionState =
            when (expansionState) {
                ExpansionState.EXPANDED -> {
                    collapseView(editText, enableAnimation)
                    if (editText.isFocused) editText.clearFocus()
                    ExpansionState.COLLAPSED
                }
                ExpansionState.COLLAPSED -> {
                    expandView(editText, enableAnimation)
                    ExpansionState.EXPANDED
                }
            }
    }

    fun setActionModeCallbacks(callback: ActionMode.Callback?) {
        editText.customSelectionActionModeCallback = callback
        editText.customInsertionActionModeCallback = callback
    }

    fun setHintLocale(hintLocale: Locale?) {
        if (hintLocale != null) {
            editText.setHintLocale(hintLocale)
        }
    }

    fun setContent(
        content: String?,
        replaceNewline: Boolean,
    ) {
        editText.setContent(content, replaceNewline)
    }

    fun setOrd(i: Int) {
        editText.ord = i
    }

    var name: String?
        get() = _name
        set(name) {
            _name = name
            editText.contentDescription = name
        }

    override fun dispatchSaveInstanceState(container: SparseArray<Parcelable>) {
        dispatchFreezeSelfOnly(container)
    }

    override fun dispatchRestoreInstanceState(container: SparseArray<Parcelable>) {
        dispatchThawSelfOnly(container)
    }

    // keeps platform defined nullability
    @Suppress("RedundantNullableReturnType")
    public override fun onSaveInstanceState(): Parcelable? =
        SavedState(
            state = super.onSaveInstanceState(),
            name = _name,
            content = editText.text?.toString(),
            ord = editText.ord,
            expansionState = expansionState,
            selectionStart = editText.selectionStart,
            selectionEnd = editText.selectionEnd,
        )

    public override fun onRestoreInstanceState(state: Parcelable) {
        if (state !is SavedState) {
            super.onRestoreInstanceState(state)
            return
        }
        super.onRestoreInstanceState(state.superState)
        name = state.name
        setContent(state.content, replaceNewline = false)
        // put the cursor/selection back where it was, ignoring stale out of range values
        val textLength = editText.text?.length ?: 0
        if (state.selectionStart in 0..textLength && state.selectionEnd in 0..textLength) {
            editText.setSelection(state.selectionStart, state.selectionEnd)
        }
        editText.ord = state.ord
        expansionState = state.expansionState
        editText.isVisible = expansionState == ExpansionState.EXPANDED
    }

    @Parcelize
    internal class SavedState(
        val state: Parcelable?,
        val name: String?,
        val content: String?,
        val ord: Int,
        val expansionState: ExpansionState,
        val selectionStart: Int,
        val selectionEnd: Int,
    ) : BaseSavedState(state)

    enum class ExpansionState {
        EXPANDED,
        COLLAPSED,
    }

    companion object {
        private const val FOCUS_ENTER_MILLIS = 200L
        private const val FOCUS_EXIT_MILLIS = 150L
        private const val SELECTION_ALPHA = 71 // ~28% accent highlight
        private val STANDARD_INTERPOLATOR = PathInterpolator(0.2f, 0f, 0f, 1f)
    }
}
