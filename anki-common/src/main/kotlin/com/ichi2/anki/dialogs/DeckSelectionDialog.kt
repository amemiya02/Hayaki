// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.dialogs

import android.app.Dialog
import android.os.Bundle
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.state.ToggleableState
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.setFragmentResultListener
import anki.collection.opChanges
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.analytics.AnalyticsDialogFragment
import com.ichi2.anki.common.ALL_DECKS_ID
import com.ichi2.anki.common.annotations.NeedsTest
import com.ichi2.anki.deckpicker.DeckFilters
import com.ichi2.anki.dialogs.DeckSelectionDialog.Companion.REQUEST_SELECT_DECK
import com.ichi2.anki.dialogs.DeckSelectionDialog.Companion.RESULT_SELECTED_DECK
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.sched.DeckNode
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.anki.observability.ChangeManager
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.utils.ext.getParcelableCompat
import com.ichi2.anki.utils.ext.requireLongArray
import com.ichi2.anki.utils.ext.setFragmentResultListener
import com.ichi2.anki.withProgress
import com.ichi2.compose.ui.dialogs.DialogAction
import com.ichi2.compose.ui.dialogs.DialogActionStyle
import com.ichi2.compose.ui.dialogs.DialogActions
import com.ichi2.compose.ui.dialogs.createPaperDialog
import com.ichi2.compose.ui.dialogs.createSheetDialog
import com.ichi2.compose.ui.sheets.PickerItem
import com.ichi2.compose.ui.sheets.PickerSheet
import com.ichi2.compose.ui.sheets.sheetIsDialog
import kotlinx.coroutines.Job
import timber.log.Timber

/**
 * A fragment which allows the user to select one or multiple decks from a list of decks. It also
 * provides options to filter the list of decks and add top level or sub decks.
 *
 * @see SelectableDeck
 */
@NeedsTest("simulate 'don't keep activities'")
@NeedsTest("test the ordering of decks in search page in the dialog")
@NeedsTest("test syncing the status of collapsing deck with teh deckPicker")
class DeckSelectionDialog : AnalyticsDialogFragment() {
    private var tree by mutableStateOf<DeckNode?>(null)

    /** Sub-Decks and Decks made here, which the caller could not list */
    private var createdDeckIds by mutableStateOf(longArrayOf())

    /** When several can be chosen: those that are, in the order they were */
    private var checkedDeckIds by mutableStateOf(longArrayOf())

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLongArray(STATE_CREATED_DECK_IDS, createdDeckIds)
        outState.putLongArray(STATE_CHECKED_DECK_IDS, checkedDeckIds)
    }

    private val title: String
        get() =
            requireArguments().getString(ARG_TITLE, null)
                ?: getString(CommonString.select_deck_title)
    private val templateEditorMessage: String?
        get() = requireArguments().getString(ARG_TEMPLATE_EDITOR_MESSAGE, null)
    private val allowMultipleSelection: Boolean
        get() = requireArguments().getBoolean(ARG_ALLOW_MULTIPLE_SELECTION, false)
    private val maxSelection: Int
        get() = requireArguments().getInt(ARG_MAX_SELECTION, Int.MAX_VALUE)
    private val selectedDeckId: DeckId?
        get() = requireArguments().getLong(ARG_SELECTED_DECK_ID, NO_DECK).takeIf { it != NO_DECK }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        isCancelable = true
        createdDeckIds = savedInstanceState?.getLongArray(STATE_CREATED_DECK_IDS) ?: longArrayOf()
        checkedDeckIds = savedInstanceState?.getLongArray(STATE_CHECKED_DECK_IDS) ?: longArrayOf()
        // a sheet never opens from inside a dialog
        return if (requireArguments().getBoolean(ARG_IN_DIALOG)) {
            createPaperDialog(requireContext()) { DeckPicker() }
        } else {
            createSheetDialog(requireContext()) { DeckPicker() }
        }
    }

    @Composable
    private fun DeckPicker() {
        var query by rememberSaveable { mutableStateOf("") }
        // the Decks which are open here and closed in the list of Decks, or the other way round; null until the tree is there
        var toggled by rememberSaveable { mutableStateOf<LongArray?>(null) }
        val allowed = (getDeckIds() + createdDeckIds).toSet()
        LaunchedEffect(createdDeckIds) {
            val read = withCol { sched.deckDueTree() }
            toggled =
                if (toggled == null) {
                    read.closedAbove(selectedDeckId)
                } else {
                    createdDeckIds.lastOrNull()?.let { read.openingAncestorsOf(it, toggled!!) } ?: toggled
                }
            tree = read
        }
        PickerSheet(
            title = title,
            subtitle = templateEditorMessage,
            onDismiss = ::dismiss,
            query = query,
            onQueryChange = { query = it },
            prompt = getString(CommonString.deck_picker_dialog_filter_decks),
            items = tree?.let { deckItems(it, allowed, DeckFilters.create(query), toggled ?: longArrayOf()) },
            expected = allowed.size,
            noMatch = getString(CommonString.deck_picker_no_match),
            current = selectedDeckId,
            onChoose = ::choose,
            onExpand = { item -> toggled = (toggled ?: longArrayOf()).toggle(item.key as DeckId) },
            onLongPress = { item -> (selectableDeck(item.key as DeckId) as? SelectableDeck.Deck)?.let(::showSubDeckDialog) },
            longPressLabel = getString(CommonString.create_subdeck),
            footer = { DialogActions(actions(inDialog = sheetIsDialog())) },
        )
    }

    /** The rows: the whole collection first, then the tree, or what the filters find in it */
    private fun deckItems(
        root: DeckNode,
        allowed: Set<DeckId>,
        filters: DeckFilters,
        toggled: LongArray,
    ): List<PickerItem> {
        fun checked(id: DeckId) = if (allowMultipleSelection) ToggleableState(id in checkedDeckIds) else null

        fun enabled(id: DeckId) = !allowMultipleSelection || id in checkedDeckIds || checkedDeckIds.size < maxSelection

        fun isOpen(deck: DeckNode) = !deck.collapsed xor (deck.did in toggled)
        return buildList {
            val allDecks = TR.sentenceCase.allDecks
            if (ALL_DECKS_ID in allowed && filters.accept(allDecks)) {
                add(PickerItem(ALL_DECKS_ID, allDecks, checked = checked(ALL_DECKS_ID), enabled = enabled(ALL_DECKS_ID), apart = true))
            }

            // the root has no name and is not a Deck: only what is below it is shown
            fun addBelow(
                parent: DeckNode,
                level: Int,
            ) {
                for (deck in parent.children) {
                    val isListed = deck.did in allowed
                    if (isListed && filters.accept(deck.fullDeckName)) {
                        val path = deck.fullDeckName.substringBeforeLast("::", missingDelimiterValue = "")
                        add(
                            PickerItem(
                                key = deck.did,
                                name = deck.lastDeckNameComponent,
                                level = level,
                                path = path.replace("::", " › ").takeIf { filters.isActive() && it.isNotEmpty() },
                                expanded = isOpen(deck).takeIf { !filters.isActive() && deck.drop(1).any { it.did in allowed } },
                                checked = checked(deck.did),
                                enabled = enabled(deck.did),
                            ),
                        )
                    }
                    when {
                        filters.isActive() -> addBelow(deck, level = 0)
                        !isListed -> addBelow(deck, level)
                        isOpen(deck) -> addBelow(deck, level + 1)
                    }
                }
            }
            addBelow(root, level = 0)
        }
    }

    /** The closed Decks that hide [deckId] */
    private fun DeckNode.closedAbove(deckId: DeckId?): LongArray =
        generateSequence(deckId?.let(::find)?.parent?.get()) { it.parent?.get() }
            .filter { !it.isSyntheticDeck && it.collapsed }
            .map { it.did }
            .toList()
            .toLongArray()

    /** Opens every currently closed ancestor of [deckId] while preserving [currentToggled] elsewhere */
    private fun DeckNode.openingAncestorsOf(
        deckId: DeckId,
        currentToggled: LongArray,
    ): LongArray {
        var result = currentToggled
        generateSequence(find(deckId)?.parent?.get()) { it.parent?.get() }
            .filter { !it.isSyntheticDeck }
            .forEach { ancestor ->
                val isOpen = !ancestor.collapsed xor (ancestor.did in result)
                if (!isOpen) result = result.toggle(ancestor.did)
            }
        return result
    }

    private fun actions(inDialog: Boolean): List<DialogAction> =
        buildList {
            if (allowMultipleSelection || inDialog) add(DialogAction(getString(CommonString.dialog_cancel), ::dismiss))
            if (templateEditorMessage != null) {
                add(
                    DialogAction(getString(CommonString.restore_default), {
                        onDeckSelected(null)
                        dismiss()
                    }),
                )
            }
            add(DialogAction(TR.sentenceCase.createDeck, ::showDeckDialog))
            if (allowMultipleSelection) {
                add(
                    DialogAction(
                        getString(CommonString.dialog_confirm),
                        ::confirmSelection,
                        DialogActionStyle.Filled,
                        enabled = checkedDeckIds.isNotEmpty(),
                    ),
                )
            }
        }

    private fun LongArray.toggle(id: Long): LongArray = if (id in this) filterNot { it == id }.toLongArray() else this + id

    private fun getDeckIds(): LongArray = requireArguments().requireLongArray(ARG_DECK_IDS)

    /**
     * Displays a dialog to create a subdeck under the specified parent deck.
     *
     * @param parentDeck The parent deck under which the subdeck will be created
     */
    private fun showSubDeckDialog(parentDeck: SelectableDeck.Deck) {
        val createDeckDialog =
            CreateDeckDialog(
                context = requireActivity(),
                title = getString(CommonString.create_subdeck),
                deckDialogType = CreateDeckDialog.DeckDialogType.SUB_DECK,
                parentId = parentDeck.deckId,
            )
        createDeckDialog.onNewDeckCreated = { did: DeckId -> onNewDeckCreated(did) }
        createDeckDialog.showComposeDialog()
    }

    private fun showDeckDialog() {
        val createDeckDialog =
            CreateDeckDialog(
                context = requireActivity(),
                title = TR.sentenceCase.createDeck,
                deckDialogType = CreateDeckDialog.DeckDialogType.DECK,
                parentId = null,
            )
        createDeckDialog.onNewDeckCreated = { did: DeckId -> onNewDeckCreated(did) }
        createDeckDialog.showComposeDialog()
    }

    /** Chooses the Deck that was just made, as a tap on it would */
    private fun onNewDeckCreated(id: DeckId) {
        // a deck/subdeck was created
        ChangeManager.notifySubscribers(
            opChanges {
                deck = true
                studyQueues = true
            },
            initiator = this,
        )
        if (allowMultipleSelection) {
            createdDeckIds += id
            if (checkedDeckIds.size < maxSelection) checkedDeckIds += id
        } else {
            launchCatchingTask {
                onDeckSelected(SelectableDeck.Deck.fromId(id))
                dismiss()
            }
        }
    }

    private fun onDeckSelected(deck: SelectableDeck?) {
        Timber.d("selected deck '%s'", deck)
        val requestKey = requireArguments().getString(ARG_REQUEST_KEY) ?: REQUEST_SELECT_DECK
        parentFragmentManager.setFragmentResult(
            requestKey,
            Bundle().apply {
                putParcelable(RESULT_SELECTED_DECK, deck)
            },
        )
    }

    private fun choose(item: PickerItem) {
        val id = item.key as DeckId
        if (allowMultipleSelection) {
            checkedDeckIds = checkedDeckIds.toggle(id)
        } else {
            selectableDeck(id)?.let(::onDeckSelected)
            dismiss()
        }
    }

    /** Gives the caller every Deck that is checked, one result for each */
    private fun confirmSelection() {
        checkedDeckIds.toList().mapNotNull(::selectableDeck).forEach(::onDeckSelected)
        dismiss()
    }

    private fun selectableDeck(id: DeckId): SelectableDeck? =
        if (id == ALL_DECKS_ID) SelectableDeck.AllDecks else tree?.find(id)?.let { SelectableDeck.Deck(id, it.fullDeckName) }

    companion object {
        const val TAG = "DeckSelectionDialog"
        const val REQUEST_SELECT_DECK = "request_select_deck"
        const val RESULT_SELECTED_DECK = "arg_selected_deck"
        const val ARG_REQUEST_KEY = "arg_request_key"
        const val ARG_ALLOW_ALL = "arg_allow_all"
        const val ARG_ALLOW_FILTERED = "arg_allow_filtered"
        const val ARG_SKIP_EMPTY_DEFAULT = "arg_skip_empty_default"
        private const val ARG_TITLE = "arg_title"
        private const val ARG_TEMPLATE_EDITOR_MESSAGE = "arg_template_editor_message"
        private const val ARG_DECK_IDS = "arg_deck_ids"
        private const val ARG_ALLOW_MULTIPLE_SELECTION = "arg_allow_multiple_selection"
        private const val ARG_SELECTED_DECK_ID = "arg_selected_deck_id"
        private const val ARG_MAX_SELECTION = "arg_max_selection"
        private const val ARG_IN_DIALOG = "arg_in_dialog"
        private const val STATE_CREATED_DECK_IDS = "created_deck_ids"
        private const val STATE_CHECKED_DECK_IDS = "checked_deck_ids"
        private const val NO_DECK = -1L

        /**
         * Creates a new instance of [DeckSelectionDialog].
         * @param selectedDeckId the Deck that is chosen now, [ALL_DECKS_ID] for the whole collection
         * @param maxSelection how many can be chosen at most, with [allowMultipleSelection]
         * @param inDialog whether it opens from inside a dialog: then it is one too
         */
        fun newInstance(
            title: String? = null,
            templateEditorMessage: String? = null,
            decks: List<SelectableDeck>,
            requestKey: String = REQUEST_SELECT_DECK,
            allowMultipleSelection: Boolean = false,
            allowAll: Boolean = true,
            allowFiltered: Boolean = true,
            skipEmptyDefault: Boolean = false,
            selectedDeckId: DeckId? = null,
            maxSelection: Int = Int.MAX_VALUE,
            inDialog: Boolean = false,
        ): DeckSelectionDialog =
            DeckSelectionDialog().apply {
                arguments =
                    Bundle().apply {
                        putString(ARG_TEMPLATE_EDITOR_MESSAGE, templateEditorMessage)
                        putString(ARG_TITLE, title)
                        putLongArray(ARG_DECK_IDS, decks.map { (it as? SelectableDeck.Deck)?.deckId ?: ALL_DECKS_ID }.toLongArray())
                        putString(ARG_REQUEST_KEY, requestKey)
                        putBoolean(ARG_ALLOW_MULTIPLE_SELECTION, allowMultipleSelection)
                        putBoolean(ARG_ALLOW_ALL, allowAll)
                        putBoolean(ARG_ALLOW_FILTERED, allowFiltered)
                        putBoolean(ARG_SKIP_EMPTY_DEFAULT, skipEmptyDefault)
                        putLong(ARG_SELECTED_DECK_ID, selectedDeckId ?: NO_DECK)
                        putInt(ARG_MAX_SELECTION, maxSelection)
                        putBoolean(ARG_IN_DIALOG, inDialog)
                    }
            }
    }
}

/**
 * Register a fragment result listener to listen for a deck selection.
 * @param requestKey usually [REQUEST_SELECT_DECK], but can be changed to handle situations when
 * there are multiple listeners for this event that do different things in response
 * @param action a lambda that provides the user selected deck
 */
fun FragmentActivity.registerDeckSelectedHandler(
    requestKey: String = REQUEST_SELECT_DECK,
    action: (deck: SelectableDeck?) -> Unit,
) {
    setFragmentResultListener(requestKey) { _, bundle ->
        val selectedDeck = bundle.getParcelableCompat<SelectableDeck?>(RESULT_SELECTED_DECK)
        action(selectedDeck)
    }
}

/**
 * Register a fragment result listener to listen for a deck selection.
 * Note: the fragment result listener is set on [Fragment.getParentFragmentManager]
 * @param requestKey usually [REQUEST_SELECT_DECK], but can be changed to handle situations when
 * there are multiple listeners for this event that do different things in response
 * @param action a lambda that provides the user selected deck
 */
fun Fragment.registerDeckSelectedHandler(
    requestKey: String = REQUEST_SELECT_DECK,
    action: (deck: SelectableDeck?) -> Unit,
) {
    setFragmentResultListener(requestKey) { _, bundle ->
        val selectedDeck = bundle.getParcelableCompat<SelectableDeck?>(RESULT_SELECTED_DECK)
        action(selectedDeck)
    }
}

fun Fragment.registerChildDeckSelectedHandler(
    requestKey: String = REQUEST_SELECT_DECK,
    action: (deck: SelectableDeck?) -> Unit,
) {
    childFragmentManager.setFragmentResultListener(requestKey, this) { _, bundle ->
        val selectedDeck = bundle.getParcelableCompat<SelectableDeck?>(RESULT_SELECTED_DECK)
        action(selectedDeck)
    }
}

/**
 * Displays a [DeckSelectionDialog] for the user to select a deck. Using the default parameters will
 * result in all possible decks('All Decks', normal, filtered and the 'Default' deck) being shown.
 *
 * @param title the title for the selection dialog, uses [CommonString.select_decks_title] if not provided
 * @param asChild if true [DeckSelectionDialog] will start as a child of [Fragment]([Fragment.getChildFragmentManager]
 * will be used to start it). If false, the [FragmentActivity.getSupportFragmentManager] will be used
 * instead to start [DeckSelectionDialog]
 * @param templateEditorMessage an optional message shown only when used by `CardTemplateEditor`
 * @param requestKey specifies the request key to be used for this request
 * @param allowMultipleSelection if selection of multiple decks is permitted
 * @param allowAll shows 'All decks' option if true
 * @param allowFiltered shows filtered decks if true
 * @param skipEmptyDefault if true, hides the 'Default' deck if it has no cards or subdecks
 * @param selectedDeckId the Deck that is chosen now, [ALL_DECKS_ID] for the whole collection: it is marked and in view
 * @param inDialog whether the caller is a dialog itself. The Decks are then in a dialog too, and not in a sheet.
 */
fun Fragment.startDeckSelection(
    title: String? = null,
    asChild: Boolean = false,
    templateEditorMessage: String? = null,
    requestKey: String = REQUEST_SELECT_DECK,
    allowMultipleSelection: Boolean = false,
    allowAll: Boolean = true,
    allowFiltered: Boolean = true,
    skipEmptyDefault: Boolean = false,
    selectedDeckId: DeckId? = null,
    inDialog: Boolean = this is DialogFragment,
): Job =
    launchCatchingTask {
        val decks =
            withProgress {
                val decks: MutableList<SelectableDeck> =
                    SelectableDeck
                        .fromCollection(
                            includeFiltered = allowFiltered,
                            skipEmptyDefault = skipEmptyDefault,
                        ).toMutableList()
                if (allowAll) {
                    decks.add(0, SelectableDeck.AllDecks)
                }
                decks
            }
        val dialog =
            DeckSelectionDialog.newInstance(
                decks = decks,
                title = title,
                templateEditorMessage = templateEditorMessage,
                requestKey = requestKey,
                allowMultipleSelection = allowMultipleSelection,
                allowAll = allowAll,
                allowFiltered = allowFiltered,
                skipEmptyDefault = skipEmptyDefault,
                selectedDeckId = selectedDeckId,
                inDialog = inDialog,
            )
        val targetManager = if (asChild) childFragmentManager else parentFragmentManager
        if (!targetManager.isStateSaved) {
            dialog.show(targetManager, DeckSelectionDialog.TAG)
        }
    }

/**
 * Displays a [DeckSelectionDialog] for the user to select a deck. Using the default parameters will
 * result in all possible decks('All Decks', normal, filtered and the 'Default' deck) being shown.
 *
 * @param title the title for the selection dialog, uses [CommonString.select_decks_title] if not provided
 * @param templateEditorMessage an optional message shown only when used by `CardTemplateEditor`
 * @param requestKey specifies the request key to be used for this request
 * @param allowMultipleSelection if selection of multiple decks is permitted
 * @param allowAll shows 'All decks' option if true
 * @param allowFiltered shows filtered decks if true
 * @param skipEmptyDefault if true, hides the 'Default' deck if it has no cards or subdecks
 * @param selectedDeckId the Deck that is chosen now: it is marked and in view
 * @param maxSelection how many can be chosen at most, with [allowMultipleSelection]
 * @param exclude Decks which are chosen already and are not offered again
 */
fun FragmentActivity.startDeckSelection(
    title: String? = null,
    templateEditorMessage: String? = null,
    requestKey: String = REQUEST_SELECT_DECK,
    allowMultipleSelection: Boolean = false,
    allowAll: Boolean = true,
    allowFiltered: Boolean = true,
    skipEmptyDefault: Boolean = false,
    selectedDeckId: DeckId? = null,
    maxSelection: Int = Int.MAX_VALUE,
    exclude: Collection<DeckId> = emptyList(),
) {
    launchCatchingTask {
        val decks =
            withProgress {
                val decks: MutableList<SelectableDeck> =
                    SelectableDeck
                        .fromCollection(
                            includeFiltered = allowFiltered,
                            skipEmptyDefault = skipEmptyDefault,
                        ).filterTo(mutableListOf()) { it.deckId !in exclude }
                if (allowAll) {
                    decks.add(0, SelectableDeck.AllDecks)
                }
                decks
            }
        val dialog =
            DeckSelectionDialog.newInstance(
                decks = decks,
                title = title,
                templateEditorMessage = templateEditorMessage,
                requestKey = requestKey,
                allowMultipleSelection = allowMultipleSelection,
                allowAll = allowAll,
                allowFiltered = allowFiltered,
                skipEmptyDefault = skipEmptyDefault,
                selectedDeckId = selectedDeckId,
                maxSelection = maxSelection,
            )
        if (!supportFragmentManager.isStateSaved) {
            dialog.show(supportFragmentManager, DeckSelectionDialog.TAG)
        }
    }
}
