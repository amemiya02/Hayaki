// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.dialogs

import android.app.Dialog
import android.os.Bundle
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.setFragmentResult
import com.google.android.material.snackbar.Snackbar
import com.ichi2.anki.CardBrowser
import com.ichi2.anki.CommonString
import com.ichi2.anki.browser.search.SavedSearch
import com.ichi2.anki.dialogs.SaveBrowserSearchDialogFragment.Companion.RESULT_SEARCH_QUERY
import com.ichi2.anki.dialogs.SaveBrowserSearchDialogFragment.Companion.RESULT_SEARCH_QUERY_NAME
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.compose.ui.dialogs.TextInputDialog
import com.ichi2.compose.ui.dialogs.createPaperDialog
import timber.log.Timber

/**
 * Dialog that allows the user to save searches made in [CardBrowser] to make them available for
 * easy access.
 *
 * @see CardBrowser
 * @see SavedBrowserSearchesDialogFragment
 */
class SaveBrowserSearchDialogFragment : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        // TODO: validation on duplicate name (case sensitive)
        val searchQuery =
            requireArguments().getString(ARG_SEARCH_QUERY) ?: error("Missing search query")
        return createPaperDialog(requireContext()) {
            TextInputDialog(
                title = getString(CommonString.card_browser_list_my_searches_save),
                label = getString(CommonString.card_browser_list_my_searches_new_name),
                confirmText = getString(CommonString.save),
                errorMessageFor = { name ->
                    getString(CommonString.card_browser_list_my_searches_new_search_error_empty_name).takeIf { name.isEmpty() }
                },
                onDismissRequest = ::dismiss,
                onConfirm = { name ->
                    Timber.d("Saving user search: %s with given name %s", searchQuery, name)
                    setFragmentResult(
                        REQUEST_SAVE_SEARCH,
                        Bundle().apply {
                            putString(RESULT_SEARCH_QUERY, searchQuery)
                            putString(RESULT_SEARCH_QUERY_NAME, name)
                        },
                    )
                    dismiss()
                },
            )
        }
    }

    companion object {
        const val REQUEST_SAVE_SEARCH = "request_save_search"

        /**
         * The actual search query that the user is saving to use later.
         */
        const val RESULT_SEARCH_QUERY = "arg_search_query"

        private const val ARG_SEARCH_QUERY = "arg_search_query"

        /**
         * The name given by the user to the saved search.
         */
        const val RESULT_SEARCH_QUERY_NAME = "arg_search_query_name"

        fun newInstance(searchQuery: String): SaveBrowserSearchDialogFragment =
            SaveBrowserSearchDialogFragment().apply {
                arguments =
                    Bundle().apply {
                        putString(ARG_SEARCH_QUERY, searchQuery)
                    }
            }
    }
}

/**
 * Registers a fragment result listener, [onSaveSearch] should handle creating the requested
 * saved search
 */
fun Fragment.registerSaveSearchHandler(onSaveSearch: (SavedSearch) -> Unit) {
    childFragmentManager.setFragmentResultListener(
        SaveBrowserSearchDialogFragment.REQUEST_SAVE_SEARCH,
        this,
    ) { _, bundle ->
        val savedSearchName =
            bundle.getString(RESULT_SEARCH_QUERY_NAME)
        if (savedSearchName.isNullOrEmpty()) {
            showSnackbar(
                CommonString.card_browser_list_my_searches_new_search_error_empty_name,
                Snackbar.LENGTH_SHORT,
            )
            return@setFragmentResultListener
        }

        val savedSearch =
            SavedSearch(
                name = savedSearchName,
                query = bundle.getString(RESULT_SEARCH_QUERY) ?: return@setFragmentResultListener,
            )

        onSaveSearch(savedSearch)
    }
}
