// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ichi2.anki.common.android.R
import com.ichi2.compose.theme.foundation
import androidx.appcompat.R as AppCompatR

/**
 * The one search field: round, with no outline until it has the focus.
 *
 * @param prompt what is searched, shown while the field is empty and read out as its name
 * @param container another surface where the field lies on Raised itself
 * @param onBack where the search has the place of a top bar: Back stands in place of the symbol
 */
@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    prompt: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    onSearch: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val ring by animateFloatAsState(if (focused) 1f else 0f, foundation.motion.state(), label = "search field")
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = prompt },
        singleLine = true,
        textStyle = foundation.type.lead.copy(color = colors.onBackground),
        cursorBrush = SolidColor(colors.emphasis),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // without its own action the search is already up to date, so the key only puts the keyboard away
        keyboardActions = KeyboardActions(onSearch = { if (onSearch == null) defaultKeyboardAction(ImeAction.Done) else onSearch() }),
        interactionSource = interactions,
        decorationBox = { editableText ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .background(container, CircleShape)
                    .border(FOCUS_RING, colors.emphasis.copy(alpha = ring), CircleShape)
                    .padding(start = if (onBack == null) 16.dp else 4.dp, end = if (query.isEmpty()) 16.dp else 4.dp),
                // the target of Back already holds 12dp of the space after its symbol
                horizontalArrangement = Arrangement.spacedBy(if (onBack == null) 16.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack == null) {
                    Icon(painterResource(R.drawable.symbol_search), null, Modifier.size(24.dp), colors.onBackgroundMuted)
                } else {
                    IconButton(onBack) {
                        Icon(
                            painterResource(R.drawable.symbol_arrow_back),
                            stringResource(AppCompatR.string.abc_action_bar_up_description),
                            Modifier.size(24.dp),
                            colors.onBackground,
                        )
                    }
                }
                Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    if (query.isEmpty()) {
                        Text(
                            prompt,
                            style = foundation.type.lead,
                            color = colors.onBackgroundMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    editableText()
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            painterResource(R.drawable.symbol_close),
                            stringResource(R.string.search_field_clear),
                            Modifier.size(20.dp),
                            colors.onBackgroundMuted,
                        )
                    }
                }
            }
        },
    )
}
