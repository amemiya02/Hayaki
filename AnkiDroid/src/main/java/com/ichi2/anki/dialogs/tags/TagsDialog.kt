// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.dialogs.tags

import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.Parcelable
import android.text.InputFilter
import android.text.Spanned
import android.view.WindowManager
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.os.BundleCompat
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.analytics.AnalyticsDialogFragment
import com.ichi2.anki.browser.IdsFile
import com.ichi2.anki.common.utils.android.showThemedToast
import com.ichi2.anki.libanki.NoteId
import com.ichi2.anki.libanki.withCollapsedWhitespace
import com.ichi2.anki.model.CardStateFilter
import com.ichi2.anki.utils.ext.requireParcelable
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.dialogs.DialogChoice
import com.ichi2.compose.ui.dialogs.DialogChoiceRow
import com.ichi2.compose.ui.dialogs.TextInputDialog
import com.ichi2.compose.ui.dialogs.createPaperDialog
import com.ichi2.compose.ui.dialogs.createSheetDialog
import com.ichi2.compose.ui.segment
import com.ichi2.utils.DisplayUtils.setDialogKeyboardResize
import com.ichi2.utils.TagsUtil
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import timber.log.Timber
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import com.ichi2.anki.common.android.R as CommonR

class TagsDialog : AnalyticsDialogFragment {
    /**
     * Enum that define all possible types of TagsDialog
     */
    @Parcelize
    enum class DialogType : Parcelable {
        /**
         * Edit tags of note(s)
         */
        EDIT_TAGS,

        /**
         * Filter notes by tags
         */
        FILTER_BY_TAG,

        CUSTOM_STUDY,
    }

    private var type: DialogType? = null
    internal val isEditingTags: Boolean get() = type == DialogType.EDIT_TAGS
    private var picker by mutableStateOf<TagPickerState?>(null)

    @VisibleForTesting
    internal var queryValue by mutableStateOf(TextFieldValue(""))
    private var feedback by mutableStateOf<String?>(null)
    private var addTagDialogOpen by mutableStateOf(false)
    private val listener: TagsDialogListener?

    private var selectedOption by mutableStateOf(CardStateFilter.ALL_CARDS)

    @VisibleForTesting
    val viewModel: TagsDialogViewModel by viewModels {
        viewModelFactory {
            initializer {
                val idsFile = requireArguments().requireParcelable<IdsFile>(ARG_TAGS_FILE)
                val noteIds = idsFile.getIdsOrNull() ?: throw IOException("Tag selection is no longer available")
                val checkedTags =
                    requireNotNull(requireArguments().getStringArrayList(ARG_CHECKED_TAGS)) {
                        "$ARG_CHECKED_TAGS is required"
                    }
                val type = BundleCompat.getParcelable(requireArguments(), ARG_DIALOG_TYPE, DialogType::class.java)
                val isCustomStudying = type != null && type == DialogType.CUSTOM_STUDY
                TagsDialogViewModel(
                    noteIds = noteIds,
                    checkedTags = checkedTags,
                    isCustomStudying = isCustomStudying,
                )
            }
        }
    }

    /**
     * Constructs a new [TagsDialog] that will communicate the results using the provided listener.
     */
    constructor(listener: TagsDialogListener?) {
        this.listener = listener
    }

    /**
     * Constructs a new [TagsDialog] that will communicate the results using Fragment Result API.
     *
     * @see [Fragment Result API](https://developer.android.com/guide/fragments/communicate.fragment-result)
     */
    constructor() {
        listener = null
    }

    /**
     * Construct a tags dialog for a collection of notes
     *
     * @param type the type of dialog @see [DialogType]
     * @return Initialized instance of [TagsDialog]
     */
    fun withArguments(
        context: Context,
        type: DialogType,
        noteIds: List<NoteId> = emptyList(),
        checkedTags: ArrayList<String> = arrayListOf(),
    ): TagsDialog {
        // TODO: checkedTags is unbounded and could exceed the bundle size
        val file = IdsFile(IdsFile.getDirectory(), noteIds, IdsFile.Purpose.TAGS)
        arguments = this.arguments ?: Bundle().apply {
            putParcelable(ARG_TAGS_FILE, file)
            putParcelable(ARG_DIALOG_TYPE, type)
            putStringArrayList(ARG_CHECKED_TAGS, checkedTags)
        }
        return this
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        type = requireArguments().requireParcelable(ARG_DIALOG_TYPE)
        val restoredQuery = savedInstanceState?.getString("tagQuery").orEmpty()
        queryValue = TextFieldValue(restoredQuery, TextRange(restoredQuery.length))
        selectedOption = savedInstanceState?.getString("tagCardState")?.let(CardStateFilter::valueOf) ?: CardStateFilter.ALL_CARDS
        isCancelable = true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("tagQuery", queryValue.text)
        outState.putString("tagCardState", selectedOption.name)
    }

    private val tagsDialogListener: TagsDialogListener
        get() =
            listener
                ?: TagsDialogListener.createFragmentResultSender(parentFragmentManager)

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        // Resolve the selection before creating any controls that could submit an operation.
        try {
            viewModel
        } catch (e: IOException) {
            Timber.w(e, "Failed to read tag dialog IDs")
            showThemedToast(requireContext(), CommonString.something_wrong, false)
            dismiss()
            return super.onCreateDialog(savedInstanceState)
        }
        return createSheetDialog(requireContext()) {
            var showProgress by remember { mutableStateOf(false) }
            LaunchedEffect(viewModel) {
                picker =
                    TagPickerState(viewModel.tags.await()).also {
                        if (queryValue.text.isNotEmpty()) it.filter(queryValue.text)
                    }
            }
            LaunchedEffect(picker) {
                if (picker == null) {
                    delay(600.milliseconds)
                    showProgress = true
                }
            }
            LaunchedEffect(feedback) {
                if (feedback != null) {
                    delay(4_000)
                    feedback = null
                }
            }
            val state = picker
            val colors = MaterialTheme.foundation.colors
            TagPickerSheet(
                title = getString(if (isEditingTags) CommonString.card_details_tags else CommonString.studyoptions_limit_select_tags),
                onDismiss = ::dismiss,
                state = state,
                query = queryValue,
                onQueryChange = { proposed ->
                    val next =
                        if (proposed.composition != null || ' ' !in proposed.text) {
                            proposed
                        } else {
                            val filtered = applyTagFilter(proposed.text)
                            val start = applyTagFilter(proposed.text.take(proposed.selection.start)).length
                            val end = applyTagFilter(proposed.text.take(proposed.selection.end)).length
                            proposed.copy(text = filtered, selection = TextRange(start, end))
                        }
                    val changed = next.text != queryValue.text
                    queryValue = next
                    if (changed) state?.filter(next.text)
                },
                prompt = getString(CommonString.filter_tags),
                confirmLabel = confirmLabel(),
                onConfirm = {
                    if (state != null) {
                        tagsDialogListener.onSelectedTags(
                            state.tags.copyOfCheckedTagList(),
                            state.tags.copyOfPartiallySelectedTagList(),
                            selectedOption,
                        )
                        dismiss()
                    }
                },
                allowAddTag = isEditingTags,
                onAddTag =
                    if (isEditingTags) {
                        { tag ->
                            queryValue = TextFieldValue()
                            addTag(tag)
                        }
                    } else {
                        null
                    },
                onChecked = { state?.let { showMaxTagSelectedNotice(it.tags) } },
                onAddChild = if (isEditingTags) ::createAddTagDialog else null,
                headingEnd =
                    if (state != null) {
                        {
                            Row {
                                if (isEditingTags) {
                                    IconButton(onClick = {
                                        if (queryValue.composition == null && queryValue.text.isNotBlank()) {
                                            val tag = queryValue.text
                                            queryValue = TextFieldValue()
                                            addTag(tag)
                                        } else {
                                            createAddTagDialog(null)
                                        }
                                    }) {
                                        Icon(
                                            painterResource(CommonR.drawable.symbol_add),
                                            getString(CommonString.add_tag),
                                            tint = colors.onBackgroundMuted,
                                        )
                                    }
                                }
                                IconButton(onClick = {
                                    state.toggleAll()
                                    showMaxTagSelectedNotice(state.tags)
                                }) {
                                    Icon(
                                        painterResource(R.drawable.symbol_select_all),
                                        getString(CommonString.check_all_tags),
                                        tint = colors.onBackgroundMuted,
                                    )
                                }
                            }
                        }
                    } else {
                        null
                    },
                headerContent =
                    if (type == DialogType.FILTER_BY_TAG) {
                        {
                            val options =
                                listOf(
                                    CardStateFilter.ALL_CARDS to CommonString.tags_dialog_option_all_cards,
                                    CardStateFilter.NEW to CommonString.tags_dialog_option_new_cards,
                                    CardStateFilter.DUE to CommonString.tags_dialog_option_due_cards,
                                )
                            Column(Modifier.selectableGroup()) {
                                options.forEachIndexed { index, (option, label) ->
                                    Box(Modifier.segment(isFirst = index == 0, isLast = index == options.lastIndex)) {
                                        DialogChoiceRow(
                                            DialogChoice(getString(label)),
                                            checked = selectedOption == option,
                                            onClick = { selectedOption = option },
                                            multiple = false,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        null
                    },
                loadingContent =
                    if (showProgress) {
                        {
                            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                val progress by viewModel.initProgress.collectAsState()
                                val fetching = progress as? TagsDialogViewModel.InitProgress.FetchingNoteTags
                                Text(
                                    fetching?.let { "${it.noteNumber}/${it.noteCount}" } ?: getString(CommonString.dialog_processing),
                                    modifier = Modifier.padding(top = 8.dp),
                                    style = MaterialTheme.foundation.type.caption,
                                    color = colors.onBackgroundMuted,
                                )
                            }
                        }
                    } else {
                        null
                    },
                feedback = feedback,
                hideSearchSemantics = addTagDialogOpen,
            )
        }.also { it.updateSoftInputMode(resources.configuration) }
    }

    private fun showMaxTagSelectedNotice(tags: TagsList) {
        if (type == DialogType.CUSTOM_STUDY && tags.copyOfCheckedTagList().size > 100) {
            // the backend text is long and is more like an explanation and doesn't fit into
            // a snackbar so cut just for the first sentence:
            //  "A maximum of 100 tags can be selected."
            val backendText = withCollapsedWhitespace(TR.errors100TagsMax())
            val firstPointIndex = backendText.indexOf(".")
            val userFacingText =
                if (firstPointIndex < 0) {
                    // backend text was changed so just return the full text
                    backendText
                } else {
                    backendText.substring(0..firstPointIndex)
                }
            feedback = userFacingText
        }
    }

    override fun onResume() {
        super.onResume()
        dialog?.window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        dialog?.updateSoftInputMode(newConfig)
    }

    private fun Dialog.updateSoftInputMode(configuration: Configuration) {
        setDialogKeyboardResize(this, resize = configuration.screenHeightDp >= COMPACT_HEIGHT_DP)
    }

    /**
     * Create an add tag dialog.
     *
     * @param prefixTag: The tag to be prefilled into the EditText section. A trailing '::' will be appended.
     */
    private fun createAddTagDialog(prefixTag: String?) {
        addTagDialogOpen = true
        createPaperDialog(requireContext()) { dialog ->
            val tags by produceState<TagsList?>(null) { value = viewModel.tags.await() }
            val prefix = remember { prefixTag?.let { applyTagFilter("$it ") }.orEmpty() }
            TextInputDialog(
                title = getString(CommonString.add_tag),
                label = TR.actionsName().dropLastWhile { it == ':' },
                confirmText = getString(CommonString.menu_add),
                onDismissRequest = dialog::dismiss,
                initialText = prefix,
                // what is typed comes after the tag above it
                initialSelection = TextRange(prefix.length),
                capitalization = KeyboardCapitalization.None,
                enabled = tags != null,
                transformInput = { input ->
                    if (' ' !in input.text) {
                        input
                    } else {
                        TextFieldValue(
                            applyTagFilter(input.text),
                            selection =
                                TextRange(
                                    applyTagFilter(input.text.take(input.selection.start)).length,
                                    applyTagFilter(input.text.take(input.selection.end)).length,
                                ),
                        )
                    }
                },
                errorMessageFor = { tag ->
                    when {
                        tag.isBlank() -> ""
                        tags?.contains(TagsUtil.getUniformedTag(tag.trim())) == true -> getString(CommonString.tag_already_exists)
                        else -> null
                    }
                },
                onConfirm = {
                    addTag(it)
                    dialog.dismiss()
                },
            )
        }.apply {
            setOnDismissListener { addTagDialogOpen = false }
        }.show()
    }

    private fun applyTagFilter(text: String): String = addTagFilter.filter(text, 0, text.length, null, 0, 0)?.toString() ?: text

    private fun confirmLabel(): String = getString(if (isEditingTags) CommonString.dialog_confirm else CommonString.select)

    @VisibleForTesting
    fun addTag(rawTag: String?) {
        if (rawTag.isNullOrEmpty()) return
        lifecycleScope.launch {
            val tags = viewModel.tags.await()
            val tag = TagsUtil.getUniformedTag(rawTag)
            val feedbackText: String
            if (tags.add(tag)) {
                feedbackText = getString(CommonString.tag_editor_add_feedback, tag, confirmLabel())
            } else {
                feedbackText = getString(CommonString.tag_editor_add_feedback_existing, tag)
            }
            tags.check(tag)
            tags.sort()
            picker?.filter(queryValue.text, expandTarget = tag)
            feedback = feedbackText
        }
    }

    companion object {
        const val ARG_TAGS_FILE = "tagsFile"
        private const val ARG_DIALOG_TYPE = "dialogType"
        private const val ARG_CHECKED_TAGS = "checkedTags"
        private const val COMPACT_HEIGHT_DP = 480

        /**
         * The filter that constrains the inputted tag.
         * Space is not allowed in a tag. For UX of hierarchical tag, inputting a space will instead
         * insert "::" at the cursor. If there are already some colons in front of the cursor,
         * complete to 2 colons. For example:
         *   "tag"   -- input a space --> "tag::"
         *   "tag:"  -- input a space --> "tag::"
         *   "tag::" -- input a space --> "tag::"
         */
        private val addTagFilter =
            InputFilter { source: CharSequence, start: Int, end: Int, dest: Spanned?, destStart: Int, _: Int ->
                if (!source.subSequence(start, end).contains(' ')) {
                    return@InputFilter null
                }
                var previousColonsCnt = 0
                if (dest != null) {
                    val previousPart = dest.take(destStart)
                    if (previousPart.endsWith("::")) {
                        previousColonsCnt = 2
                    } else if (previousPart.endsWith(":")) {
                        previousColonsCnt = 1
                    }
                }
                val sb = StringBuilder()
                for (char in source.subSequence(start, end)) {
                    if (char == ' ') {
                        if (previousColonsCnt == 0) {
                            sb.append("::")
                        } else if (previousColonsCnt == 1) {
                            sb.append(":")
                        }
                    } else {
                        sb.append(char)
                    }
                    previousColonsCnt =
                        if (char == ':') {
                            previousColonsCnt + 1
                        } else {
                            0
                        }
                }
                sb
            }
    }
}
