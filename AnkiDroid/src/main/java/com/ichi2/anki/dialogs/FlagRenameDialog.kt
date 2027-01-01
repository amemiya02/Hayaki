// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2024 Ashish Yadav <mailtoashish693@gmail.com>

package com.ichi2.anki.dialogs

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.ichi2.anki.CommonString
import com.ichi2.anki.Flag
import com.ichi2.anki.R
import com.ichi2.anki.browser.flag
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.HayakiTextField
import com.ichi2.compose.ui.TextAction
import com.ichi2.compose.ui.dialogs.DialogAction
import com.ichi2.compose.ui.dialogs.PaperDialog
import com.ichi2.compose.ui.dialogs.createPaperDialog
import kotlinx.coroutines.launch

/** Renames flags individually, persisting each name when its Save action is selected. */
class FlagRenameDialog : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        createPaperDialog(requireContext()) {
            val foundation = MaterialTheme.foundation
            val colors = foundation.colors
            val names by produceState(emptyMap<Flag, String>()) {
                value = Flag.queryDisplayNames(requireContext()).filterKeys { it != Flag.NONE }
            }
            PaperDialog(
                title = getString(CommonString.rename_flag),
                onDismissRequest = ::dismiss,
                actions = listOf(DialogAction(getString(CommonString.close), ::dismiss)),
            ) {
                names.forEach { (flag, initialName) ->
                    key(flag) {
                        var name by rememberSaveable { mutableStateOf(initialName) }
                        var draft by rememberSaveable { mutableStateOf<String?>(null) }
                        val focus = remember { FocusRequester() }
                        val edit = getString(CommonString.rename_flag)

                        fun saveDraft() {
                            val newName = draft.orEmpty().ifEmpty { name }
                            draft = null
                            if (newName != name) {
                                name = newName
                                val manager = parentFragmentManager
                                requireActivity().lifecycleScope.launch {
                                    flag.rename(newName)
                                    manager.setFragmentResult(REQUEST_RENAMED_FLAGS, Bundle())
                                }
                            }
                        }

                        if (draft == null) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    painterResource(flag.drawableRes),
                                    null,
                                    Modifier.size(20.dp),
                                    tint = colors.flag(flag),
                                )
                                Text(name, Modifier.weight(1f), style = foundation.type.rowTitle, color = colors.onBackground)
                                IconButton(onClick = { draft = name }) {
                                    Icon(painterResource(R.drawable.symbol_edit), edit, tint = colors.onBackgroundMuted)
                                }
                            }
                        } else {
                            HayakiTextField(
                                value = draft.orEmpty(),
                                onValueChange = { draft = it },
                                label = name,
                                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { saveDraft() }),
                            )
                            LaunchedEffect(focus) { focus.requestFocus() }
                            FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            ) {
                                TextAction(getString(CommonString.dialog_cancel), onClick = { draft = null })
                                TextAction(getString(CommonString.save), onClick = ::saveDraft)
                            }
                        }
                    }
                }
            }
        }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        activity?.invalidateOptionsMenu()
        parentFragmentManager.setFragmentResult(REQUEST_RENAMED_FLAGS, Bundle())
    }

    companion object {
        internal const val REQUEST_RENAMED_FLAGS = "renamed_flags"
    }
}
